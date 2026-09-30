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

async function login(email: string, installationUuid: string, deviceFingerprint: string) {
  return AuthService.loginWithGoogle(
    {
      idToken: tokenFor(email),
      installationUuid,
      deviceFingerprint,
      deviceModel: 'Test Login Phone',
      androidVersion: 'Android Test',
      ipAddress: '127.0.0.1',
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
        assert.equal(err.code, 'DEVICE_MISMATCH');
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

  it('allows multiple trusted Super Admin devices without revoking earlier trusted devices', async () => {
    const first = await createTrustedAdminDevice();

    const secondDevice = await prisma.device.create({
      data: {
        userId: first.user.id,
        installationUuid: `second-admin-device-${randomUUID()}`,
        deviceFingerprint: `second-admin-fp-${randomUUID()}`,
        status: DeviceStatus.AUTHORIZED,
      },
    });

    await AdminService.setAdminTestDevice({
      adminId: first.admin.id,
      deviceId: secondDevice.id,
      enabled: true,
      reason: 'Allow another trusted Super Admin phone',
    });

    const [firstAfter, secondAfter] = await Promise.all([
      prisma.device.findUnique({ where: { id: first.device.id } }),
      prisma.device.findUnique({ where: { id: secondDevice.id } }),
    ]);

    assert.equal(firstAfter?.status, DeviceStatus.ADMIN_TEST_DEVICE);
    assert.equal(secondAfter?.status, DeviceStatus.ADMIN_TEST_DEVICE);
  });

  it('Super Admin customer login by email keeps the customer normal device binding unchanged', async () => {
    const trusted = await createTrustedAdminDevice();
    const email = `admin-customer-login-${randomUUID()}@example.com`;
    const { user, device: customerDevice } = await createUser(email, true);

    const beforeDevices = await prisma.device.findMany({
      where: { userId: user.id },
      orderBy: { registeredAt: 'asc' },
    });

    const result = await AuthService.loginAsCustomerFromAdminTestDevice(
      {
        actorUserId: trusted.user.id,
        deviceId: trusted.device.id,
        identifier: email,
        userAgent: 'Admin Test',
        ipAddress: '127.0.0.1',
      },
      () => 'test-access-token'
    );

    assert.equal(result.user.id, user.id);
    assert.equal(result.user.adminRole, null);
    assert.equal(result.device.id, trusted.device.id);
    assert.equal(result.isAdminTestDevice, true);

    const afterDevices = await prisma.device.findMany({
      where: { userId: user.id },
      orderBy: { registeredAt: 'asc' },
    });

    assert.equal(afterDevices.length, beforeDevices.length);
    assert.equal(afterDevices.length, 1);
    assert.equal(afterDevices[0].id, customerDevice!.id);
    assert.equal(afterDevices[0].installationUuid, customerDevice!.installationUuid);
    assert.equal(afterDevices[0].deviceFingerprint, customerDevice!.deviceFingerprint);
    assert.equal(afterDevices[0].status, DeviceStatus.AUTHORIZED);

    const trustedAfter = await prisma.device.findUnique({ where: { id: trusted.device.id } });
    assert.equal(trustedAfter?.userId, trusted.user.id);
    assert.equal(trustedAfter?.status, DeviceStatus.ADMIN_TEST_DEVICE);

    const audit = await prisma.adminAuditLog.findFirst({
      where: {
        action: 'ADMIN_CUSTOMER_LOGIN',
        targetId: user.id,
      },
      orderBy: { timestamp: 'desc' },
    });
    assert.ok(audit);
  });

  it('Super Admin customer login accepts an exact normalized mobile number', async () => {
    const trusted = await createTrustedAdminDevice();
    const email = `admin-mobile-login-${randomUUID()}@example.com`;
    const { user, device: customerDevice } = await createUser(email, true);
    const uniqueTail = String(Math.floor(Math.random() * 900000000) + 100000000);
    const mobile = `9${uniqueTail}`.slice(0, 10);

    await prisma.user.update({
      where: { id: user.id },
      data: { mobileNumber: mobile },
    });

    const result = await AuthService.loginAsCustomerFromAdminTestDevice(
      {
        actorUserId: trusted.user.id,
        deviceId: trusted.device.id,
        identifier: `+91 ${mobile}`,
        userAgent: 'Admin Test',
        ipAddress: '127.0.0.1',
      },
      () => 'test-access-token'
    );

    assert.equal(result.user.id, user.id);

    const afterDevices = await prisma.device.findMany({ where: { userId: user.id } });
    assert.equal(afterDevices.length, 1);
    assert.equal(afterDevices[0].id, customerDevice!.id);
    assert.equal(afterDevices[0].status, DeviceStatus.AUTHORIZED);
  });
});
