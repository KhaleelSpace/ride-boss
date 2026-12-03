import { after, before, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { prisma } from '../db/prisma.js';
import { AuthService } from '../modules/auth/auth.service.js';
import { AdminService } from '../modules/admin/admin.service.js';
import { FreeTrialService } from '../modules/trial/free-trial.service.js';
import {
  AccountStatus,
  AdminRole,
  DeviceStatus,
  MembershipStatus,
  PaymentStatus,
} from '../types/index.js';

const createdUserIds: string[] = [];
const createdAdminIds: string[] = [];
const createdPlanIds: string[] = [];

function tokenFor(email: string) {
  return `dev_mock_token_${email}`;
}

function googleSubFor(email: string) {
  return `google_sub_${email}`;
}

async function createUser(email: string, withDevice = true) {
  const user = await prisma.user.create({
    data: {
      googleSub: googleSubFor(email),
      email,
      name: email.split('@')[0],
      accountStatus: AccountStatus.ACTIVE,
    },
  });
  createdUserIds.push(user.id);

  let device = null;
  if (withDevice) {
    device = await prisma.device.create({
      data: {
        userId: user.id,
        installationUuid: `real-install-${randomUUID()}`,
        deviceFingerprint: `real-fp-${randomUUID()}`,
        model: 'Customer Real Phone',
        androidVersion: 'Android Test',
        status: DeviceStatus.AUTHORIZED,
      },
    });
  }
  return { user, device };
}

async function createTrustedAdminDevice() {
  const email = `admin-device-${randomUUID()}@example.com`;
  const admin = await prisma.admin.create({
    data: {
      email,
      passwordHash: 'test-only-hash',
      name: 'Trusted Device Admin',
      role: AdminRole.SUPER_ADMIN,
      mustChangePassword: false,
    },
  });
  createdAdminIds.push(admin.id);

  const user = await prisma.user.create({
    data: {
      googleSub: googleSubFor(email),
      email,
      name: 'Trusted Device Admin',
      accountStatus: AccountStatus.ACTIVE,
    },
  });
  createdUserIds.push(user.id);

  const device = await prisma.device.create({
    data: {
      userId: user.id,
      installationUuid: `samsung-install-${randomUUID()}`,
      deviceFingerprint: `samsung-fp-${randomUUID()}`,
      model: 'Samsung Test Device',
      androidVersion: 'Android Test',
      status: DeviceStatus.AUTHORIZED,
    },
  });

  await AdminService.setAdminTestDevice({
    adminId: admin.id,
    deviceId: device.id,
    enabled: true,
    reason: 'Backend multi-account test fixture',
  });

  return { admin, user, device };
}

async function login(
  email: string,
  installationUuid: string,
  deviceFingerprint: string,
  takeover?: {
    confirmSessionTakeover?: boolean;
    expectedActiveSessionIds?: string[];
    expectedActiveDeviceIds?: string[];
  }
) {
  return AuthService.loginWithGoogle(
    {
      idToken: tokenFor(email),
      installationUuid,
      deviceFingerprint,
      deviceModel: 'Test Login Phone',
      androidVersion: 'Android Test',
      ipAddress: '127.0.0.1',
      ...takeover,
    },
    () => 'test-access-token'
  );
}

before(async () => {
  await prisma.$connect();
});

after(async () => {
  if (createdAdminIds.length > 0) {
    await prisma.adminAuditLog.deleteMany({
      where: { adminId: { in: createdAdminIds } },
    });
  }
  for (const userId of createdUserIds.reverse()) {
    await prisma.user.delete({ where: { id: userId } }).catch(() => undefined);
  }
  for (const planId of createdPlanIds.reverse()) {
    await prisma.plan.delete({ where: { id: planId } }).catch(() => undefined);
  }
  for (const adminId of createdAdminIds.reverse()) {
    await prisma.admin.delete({ where: { id: adminId } }).catch(() => undefined);
  }
  await prisma.$disconnect();
});

describe('Trusted Admin Test Device multi-account binding exception', () => {
  it('SUPER_ADMIN still requires explicit confirmation and has only one active phone session', async () => {
    const email = `single-session-super-admin-${randomUUID()}@example.com`;
    const admin = await prisma.admin.create({
      data: {
        email,
        passwordHash: 'test-only-hash',
        name: 'Single Session Super Admin',
        role: AdminRole.SUPER_ADMIN,
        mustChangePassword: false,
      },
    });
    createdAdminIds.push(admin.id);
    const { user } = await createUser(email, false);

    const first = await login(email, 'admin-phone-a-' + randomUUID(), 'admin-fp-a-' + randomUUID());
    assert.equal(first.user.adminRole, AdminRole.SUPER_ADMIN);
    const firstSessionId = first.refreshToken.split('.')[0];
    const firstSession = await prisma.session.findUnique({ where: { id: firstSessionId } });
    assert.ok(firstSession);
    assert.equal(firstSession?.revokedAt, null);

    let challengeDetails: any;
    await assert.rejects(
      () => login(email, 'admin-phone-b-' + randomUUID(), 'admin-fp-b-' + randomUUID()),
      (error: any) => {
        assert.equal(error.code, 'SESSION_TAKEOVER_REQUIRED');
        challengeDetails = error.details;
        return true;
      }
    );

    // Cancel is represented by not submitting the confirmation. It cannot revoke
    // the original Admin session or create the second phone's device record.
    const stillActive = await prisma.session.findUnique({ where: { id: firstSessionId } });
    assert.equal(stillActive?.revokedAt, null);
    assert.equal(
      await prisma.device.count({ where: { userId: user.id, installationUuid: { startsWith: 'admin-phone-b-' } } }),
      0
    );

    assert.equal(
      await AuthService.hasUnlimitedAdminDevices(email, AdminRole.SUPER_ADMIN),
      false,
      'even SUPER_ADMIN has no unlimited simultaneous-device exemption'
    );
    assert.equal(
      await AuthService.hasUnlimitedAdminDevices('ridebossofficial@gmail.com', AdminRole.SUPER_ADMIN),
      false,
      'the official owner account has the same one-active-session policy'
    );
    assert.equal(
      await AuthService.hasUnlimitedAdminDevices('khaleelspace@gmail.com', AdminRole.SUPER_ADMIN),
      false,
      'the linked Admin driver login has the same one-active-session policy'
    );

    const secondInstallationUuid = 'admin-phone-b-' + randomUUID();
    const secondFingerprint = 'admin-fp-b-' + randomUUID();
    const second = await login(email, secondInstallationUuid, secondFingerprint, {
      confirmSessionTakeover: true,
      expectedActiveSessionIds: challengeDetails.expectedActiveSessionIds,
      expectedActiveDeviceIds: challengeDetails.expectedActiveDeviceIds,
    });
    assert.equal(second.user.adminRole, AdminRole.SUPER_ADMIN);

    const [oldSession, activeSessions, oldDevice, newDevices] = await Promise.all([
      prisma.session.findUnique({ where: { id: firstSessionId } }),
      prisma.session.findMany({
        where: { userId: user.id, revokedAt: null, expiresAt: { gt: new Date() } },
      }),
      prisma.device.findUnique({ where: { id: firstSession!.deviceId } }),
      prisma.device.findMany({ where: { userId: user.id }, orderBy: { registeredAt: 'asc' } }),
    ]);
    assert.ok(oldSession?.revokedAt, 'old Admin session is revoked only after explicit confirmation');
    assert.equal(activeSessions.length, 1);
    assert.equal(activeSessions[0].deviceId, second.device.id);
    assert.ok(oldDevice, 'previous Admin device record is retained');
    assert.equal(oldDevice?.status, DeviceStatus.AUTHORIZED);
    assert.equal(newDevices.length, 2);
  });

  it('SUPER_ADMIN Debug/Release fingerprint change on the same trusted installation requires confirmation and preserves the Admin Test Device role', async () => {
    const trusted = await createTrustedAdminDevice();
    const first = await login(
      trusted.user.email,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );
    assert.equal(first.user.adminRole, AdminRole.SUPER_ADMIN);
    const firstSessionId = first.refreshToken.split('.')[0];
    await AuthService.logout(firstSessionId);

    let challengeDetails: any;
    const changedFingerprint = 'release-fingerprint-' + randomUUID();
    await assert.rejects(
      () => login(trusted.user.email, trusted.device.installationUuid, changedFingerprint),
      (error: any) => {
        assert.equal(error.code, 'SESSION_TAKEOVER_REQUIRED');
        assert.deepEqual(error.details.expectedActiveSessionIds, []);
        assert.ok(error.details.expectedActiveDeviceIds.includes(trusted.device.id));
        challengeDetails = error.details;
        return true;
      }
    );

    const confirmed = await login(
      trusted.user.email,
      trusted.device.installationUuid,
      changedFingerprint,
      {
        confirmSessionTakeover: true,
        expectedActiveSessionIds: challengeDetails.expectedActiveSessionIds,
        expectedActiveDeviceIds: challengeDetails.expectedActiveDeviceIds,
      }
    );
    assert.equal(confirmed.user.adminRole, AdminRole.SUPER_ADMIN);
    assert.equal(confirmed.isAdminTestDevice, true);

    const [deviceAfter, activeSessions] = await Promise.all([
      prisma.device.findUnique({ where: { id: trusted.device.id } }),
      prisma.session.findMany({
        where: { userId: trusted.user.id, revokedAt: null, expiresAt: { gt: new Date() } },
      }),
    ]);
    assert.equal(deviceAfter?.status, DeviceStatus.ADMIN_TEST_DEVICE);
    assert.equal(deviceAfter?.deviceFingerprint, trusted.device.deviceFingerprint);
    assert.equal(activeSessions.length, 1);
    assert.equal(activeSessions[0].deviceId, trusted.device.id);
  });

  it('SUPER_ADMIN returning from a logged-out trusted Admin Test Device still confirms a new phone', async () => {
    const trusted = await createTrustedAdminDevice();
    const first = await login(
      trusted.user.email,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );
    assert.equal(first.user.adminRole, AdminRole.SUPER_ADMIN);
    const firstSessionId = first.refreshToken.split('.')[0];
    await AuthService.logout(firstSessionId);

    let challengeDetails: any;
    await assert.rejects(
      () => login(
        trusted.user.email,
        'owner-return-phone-' + randomUUID(),
        'owner-return-fingerprint-' + randomUUID()
      ),
      (error: any) => {
        assert.equal(error.code, 'SESSION_TAKEOVER_REQUIRED');
        assert.deepEqual(error.details.expectedActiveSessionIds, []);
        assert.ok(error.details.expectedActiveDeviceIds.includes(trusted.device.id));
        challengeDetails = error.details;
        return true;
      }
    );

    const confirmed = await login(
      trusted.user.email,
      'owner-return-phone-confirmed-' + randomUUID(),
      'owner-return-fingerprint-confirmed-' + randomUUID(),
      {
        confirmSessionTakeover: true,
        expectedActiveSessionIds: challengeDetails.expectedActiveSessionIds,
        expectedActiveDeviceIds: challengeDetails.expectedActiveDeviceIds,
      }
    );
    assert.equal(confirmed.user.adminRole, AdminRole.SUPER_ADMIN);

    const [activeSessions, oldTestDevice, deviceRows] = await Promise.all([
      prisma.session.findMany({
        where: { userId: trusted.user.id, revokedAt: null, expiresAt: { gt: new Date() } },
      }),
      prisma.device.findUnique({ where: { id: trusted.device.id } }),
      prisma.device.findMany({ where: { userId: trusted.user.id } }),
    ]);
    assert.equal(activeSessions.length, 1);
    assert.ok(oldTestDevice, 'the trusted Admin Test Device record is preserved');
    assert.equal(oldTestDevice?.status, DeviceStatus.ADMIN_TEST_DEVICE);
    assert.ok(deviceRows.length >= 2);
  });

  it('normal device plus new normal account still creates one authorized binding', async () => {
    const email = `normal-new-${randomUUID()}@example.com`;
    const { user } = await createUser(email, false);
    const installationUuid = `normal-install-${randomUUID()}`;
    const fingerprint = `normal-fp-${randomUUID()}`;

    const result = await login(email, installationUuid, fingerprint);

    assert.equal(result.isAdminTestDevice, false);
    assert.equal(result.device.status, DeviceStatus.AUTHORIZED);

    const devices = await prisma.device.findMany({ where: { userId: user.id } });
    assert.equal(devices.length, 1);
    assert.equal(devices[0].installationUuid, installationUuid);
    assert.equal(devices[0].deviceFingerprint, fingerprint);
    assert.equal(devices[0].status, DeviceStatus.AUTHORIZED);
  });

  it('normal device remains rejected when the account is bound elsewhere', async () => {
    const email = `normal-bound-${randomUUID()}@example.com`;
    await createUser(email, true);

    await assert.rejects(
      () => login(email, `other-install-${randomUUID()}`, `other-fp-${randomUUID()}`),
      (err: any) => {
        assert.equal(err.code, 'SESSION_TAKEOVER_REQUIRED');
        assert.ok(Array.isArray(err.details?.expectedActiveDeviceIds));
        assert.equal(err.details.expectedActiveDeviceIds.length, 1);
        assert.deepEqual(err.details.expectedActiveSessionIds, []);
        return true;
      }
    );
  });

  it('trusted Admin Test Device allows a bound customer without replacing or adding customer binding', async () => {
    const trusted = await createTrustedAdminDevice();
    const email = `bound-customer-${randomUUID()}@example.com`;
    const { user, device: realDevice } = await createUser(email, true);

    const beforeDevices = await prisma.device.findMany({
      where: { userId: user.id },
      orderBy: { registeredAt: 'asc' },
    });

    const result = await login(
      email,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );

    assert.equal(result.isAdminTestDevice, true);
    assert.equal(result.device.id, trusted.device.id);
    assert.equal(result.user.adminRole, null);

    const afterDevices = await prisma.device.findMany({
      where: { userId: user.id },
      orderBy: { registeredAt: 'asc' },
    });
    assert.equal(afterDevices.length, beforeDevices.length);
    assert.equal(afterDevices.length, 1);
    assert.equal(afterDevices[0].id, realDevice!.id);
    assert.equal(afterDevices[0].installationUuid, realDevice!.installationUuid);
    assert.equal(afterDevices[0].deviceFingerprint, realDevice!.deviceFingerprint);
    assert.equal(afterDevices[0].status, DeviceStatus.AUTHORIZED);

    const audit = await prisma.adminAuditLog.findFirst({
      where: {
        action: 'ADMIN_TEST_DEVICE_LOGIN',
        targetId: user.id,
      },
      orderBy: { timestamp: 'desc' },
    });
    assert.ok(audit);
    assert.equal(audit?.targetType, 'User');
    assert.match(audit?.newValue || '', /accountEmail/);
    assert.doesNotMatch(audit?.newValue || '', /accessToken|refreshToken/i);
  });

  it('trusted device can switch repeatedly across customer accounts without creating Samsung bindings', async () => {
    const trusted = await createTrustedAdminDevice();
    const firstEmail = `switch-a-${randomUUID()}@example.com`;
    const secondEmail = `switch-b-${randomUUID()}@example.com`;
    const first = await createUser(firstEmail, true);
    const second = await createUser(secondEmail, true);

    const firstLogin = await login(
      firstEmail,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );
    await AuthService.logout(firstLogin.refreshToken.split('.')[0]);

    const secondLogin = await login(
      secondEmail,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );
    await AuthService.logout(secondLogin.refreshToken.split('.')[0]);

    const firstAgain = await login(
      firstEmail,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );

    assert.equal(firstAgain.isAdminTestDevice, true);
    assert.equal((await prisma.device.count({ where: { userId: first.user.id } })), 1);
    assert.equal((await prisma.device.count({ where: { userId: second.user.id } })), 1);
  });

  it('account switching alone does not change trial membership payment or real-device data', async () => {
    const trusted = await createTrustedAdminDevice();
    const email = `data-safe-${randomUUID()}@example.com`;
    const { user, device } = await createUser(email, true);
    const now = new Date();
    const expiry = new Date(now.getTime() + 3 * 24 * 60 * 60 * 1000);

    const membership = await prisma.membership.create({
      data: {
        userId: user.id,
        status: MembershipStatus.ACTIVE,
        startDate: now,
        expiryDate: expiry,
      },
    });
    const trial = await prisma.freeTrialClaim.create({
      data: {
        userId: user.id,
        deviceFingerprint: device!.deviceFingerprint!,
        installationUuidSnapshot: device!.installationUuid,
        startedAt: new Date(now.getTime() - 2 * 24 * 60 * 60 * 1000),
        expiresAt: new Date(now.getTime() - 24 * 60 * 60 * 1000),
      },
    });
    const plan = await prisma.plan.create({
      data: {
        name: '3 Days Access',
        pricePaise: 7900,
        durationDays: 3,
        displayOrder: 999,
        isEnabled: true,
      },
    });
    createdPlanIds.push(plan.id);
    const payment = await prisma.payment.create({
      data: {
        orderId: `RB_ADMIN_TEST_${randomUUID()}`,
        userId: user.id,
        planId: plan.id,
        amountPaise: 7900,
        planNameSnapshot: plan.name,
        pricePaiseSnapshot: plan.pricePaise,
        durationDaysSnapshot: plan.durationDays,
        status: PaymentStatus.SUCCESS,
        provider: 'UPI_MANUAL',
        utr: `UTR${Date.now()}`,
        isMembershipApplied: true,
        membershipAppliedAt: now,
        verifiedAt: now,
      },
    });

    const result = await login(
      email,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );
    await AuthService.logout(result.refreshToken.split('.')[0]);

    const [membershipAfter, trialAfter, paymentAfter, devicesAfter] = await Promise.all([
      prisma.membership.findUnique({ where: { id: membership.id } }),
      prisma.freeTrialClaim.findUnique({ where: { id: trial.id } }),
      prisma.payment.findUnique({ where: { id: payment.id } }),
      prisma.device.findMany({ where: { userId: user.id } }),
    ]);

    assert.equal(membershipAfter?.status, membership.status);
    assert.equal(membershipAfter?.expiryDate.toISOString(), membership.expiryDate.toISOString());
    assert.equal(trialAfter?.startedAt.toISOString(), trial.startedAt.toISOString());
    assert.equal(trialAfter?.expiresAt.toISOString(), trial.expiresAt.toISOString());
    assert.equal(paymentAfter?.orderId, payment.orderId);
    assert.equal(paymentAfter?.utr, payment.utr);
    assert.equal(paymentAfter?.isMembershipApplied, true);
    assert.equal(devicesAfter.length, 1);
    assert.equal(devicesAfter[0].id, device!.id);
    assert.equal(devicesAfter[0].status, DeviceStatus.AUTHORIZED);
  });

  it('real Free Trial activation on trusted device affects the customer normally without creating a Samsung binding', async () => {
    const trusted = await createTrustedAdminDevice();
    const email = `trial-action-${randomUUID()}@example.com`;
    const { user } = await createUser(email, false);

    const loginResult = await login(
      email,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );
    const sessionId = loginResult.refreshToken.split('.')[0];
    const session = await prisma.session.findUnique({ where: { id: sessionId } });
    assert.ok(session);

    const status = await FreeTrialService.getStatus(user.id, trusted.device.id);
    assert.equal(status.eligible, true);

    const started = await FreeTrialService.start(user.id, trusted.device.id);
    assert.equal(started.active, true);

    const [claim, membership, customerDeviceCount] = await Promise.all([
      prisma.freeTrialClaim.findUnique({ where: { userId: user.id } }),
      prisma.membership.findUnique({ where: { userId: user.id } }),
      prisma.device.count({ where: { userId: user.id } }),
    ]);

    assert.ok(claim);
    assert.equal(claim?.deviceFingerprint, trusted.device.deviceFingerprint);
    assert.equal(membership?.status, MembershipStatus.ACTIVE);
    assert.equal(customerDeviceCount, 0);
  });

  it('existing Admin device reset still resets customer binding and revokes trusted test session only for that customer', async () => {
    const trusted = await createTrustedAdminDevice();
    const email = `reset-customer-${randomUUID()}@example.com`;
    const { user, device } = await createUser(email, true);

    const loginResult = await login(
      email,
      trusted.device.installationUuid,
      trusted.device.deviceFingerprint!
    );
    const sessionId = loginResult.refreshToken.split('.')[0];

    await AdminService.resetUserDevice({
      adminId: trusted.admin.id,
      userId: user.id,
      reason: 'Regression: customer requested normal device reset',
    });

    const [realDeviceAfter, trustedAfter, sessionAfter] = await Promise.all([
      prisma.device.findUnique({ where: { id: device!.id } }),
      prisma.device.findUnique({ where: { id: trusted.device.id } }),
      prisma.session.findUnique({ where: { id: sessionId } }),
    ]);

    assert.equal(realDeviceAfter?.status, DeviceStatus.RESET);
    assert.equal(trustedAfter?.status, DeviceStatus.ADMIN_TEST_DEVICE);
    assert.ok(sessionAfter?.revokedAt);
  });

  it('enabling another Admin Test Device revokes the previous trust so only one remains', async () => {
    const first = await createTrustedAdminDevice();

    const secondEmail = `second-admin-device-${randomUUID()}@example.com`;
    const secondAdmin = await prisma.admin.create({
      data: {
        email: secondEmail,
        passwordHash: 'test-only-hash',
        name: 'Second Test Admin',
        role: AdminRole.SUPER_ADMIN,
        mustChangePassword: false,
      },
    });
    createdAdminIds.push(secondAdmin.id);
    const secondUser = await prisma.user.create({
      data: {
        googleSub: googleSubFor(secondEmail),
        email: secondEmail,
        name: 'Second Test Admin',
        accountStatus: AccountStatus.ACTIVE,
      },
    });
    createdUserIds.push(secondUser.id);
    const secondDevice = await prisma.device.create({
      data: {
        userId: secondUser.id,
        installationUuid: `second-samsung-${randomUUID()}`,
        deviceFingerprint: `second-samsung-fp-${randomUUID()}`,
        status: DeviceStatus.AUTHORIZED,
      },
    });

    await AdminService.setAdminTestDevice({
      adminId: secondAdmin.id,
      deviceId: secondDevice.id,
      enabled: true,
      reason: 'Move trusted test-device designation',
    });

    const [firstAfter, secondAfter, trustedCount] = await Promise.all([
      prisma.device.findUnique({ where: { id: first.device.id } }),
      prisma.device.findUnique({ where: { id: secondDevice.id } }),
      prisma.device.count({ where: { status: DeviceStatus.ADMIN_TEST_DEVICE } }),
    ]);

    assert.equal(firstAfter?.status, DeviceStatus.AUTHORIZED);
    assert.equal(secondAfter?.status, DeviceStatus.ADMIN_TEST_DEVICE);
    assert.equal(trustedCount, 1);
  });
});
