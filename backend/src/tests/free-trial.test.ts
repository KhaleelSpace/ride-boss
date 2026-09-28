import { after, before, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { prisma } from '../db/prisma.js';
import { FreeTrialService } from '../modules/trial/free-trial.service.js';
import { PaymentService } from '../modules/payment/payment.service.js';
import {
  AccountStatus,
  GrantSource,
  MembershipStatus,
  PaymentStatus,
} from '../types/index.js';

const DAY_MS = 24 * 60 * 60 * 1000;
const createdUserIds: string[] = [];
const createdPlanIds: string[] = [];
const createdAdminIds: string[] = [];

async function createDriver(options?: {
  email?: string;
  fingerprint?: string;
  accountStatus?: string;
}) {
  const suffix = randomUUID();
  const user = await prisma.user.create({
    data: {
      googleSub: `trial-test-${suffix}`,
      email: options?.email || `trial-${suffix}@example.com`,
      name: 'Trial Test Driver',
      accountStatus: options?.accountStatus || AccountStatus.PENDING_PAYMENT,
    },
  });
  createdUserIds.push(user.id);

  const device = await prisma.device.create({
    data: {
      userId: user.id,
      installationUuid: `install-${suffix}`,
      deviceFingerprint: options?.fingerprint || `fingerprint-${suffix}`,
      model: 'Trial Test Device',
      androidVersion: 'Android Test',
      status: 'AUTHORIZED',
    },
  });

  return { user, device };
}

async function createPlan(durationDays = 3, pricePaise = 7900) {
  const plan = await prisma.plan.create({
    data: {
      name: `Trial Test Plan ${randomUUID()}`,
      durationDays,
      pricePaise,
      displayOrder: 999,
      isEnabled: true,
    },
  });
  createdPlanIds.push(plan.id);
  return plan;
}

async function createSuccessfulPaidHistory(params: {
  userId: string;
  active: boolean;
}) {
  const { userId, active } = params;
  const plan = await createPlan();
  const now = new Date();
  const expiryDate = new Date(now.getTime() + (active ? 3 * DAY_MS : -DAY_MS));

  const membership = await prisma.membership.create({
    data: {
      userId,
      status: active ? MembershipStatus.ACTIVE : MembershipStatus.EXPIRED,
      startDate: new Date(now.getTime() - 5 * DAY_MS),
      expiryDate,
    },
  });

  const payment = await prisma.payment.create({
    data: {
      orderId: `RB_TRIAL_TEST_${randomUUID()}`,
      userId,
      planId: plan.id,
      amountPaise: plan.pricePaise,
      planNameSnapshot: plan.name,
      pricePaiseSnapshot: plan.pricePaise,
      durationDaysSnapshot: plan.durationDays,
      status: PaymentStatus.SUCCESS,
      provider: 'UPI_MANUAL',
      providerTransactionId: `TXN_${randomUUID()}`,
      utr: `UTR${Math.floor(Math.random() * 1_000_000_000)}`,
      isMembershipApplied: true,
      membershipAppliedAt: now,
      verifiedAt: now,
    },
  });

  await prisma.membershipGrant.create({
    data: {
      userId,
      membershipId: membership.id,
      paymentId: payment.id,
      source: GrantSource.PAYMENT,
      planId: plan.id,
      planNameSnapshot: plan.name,
      pricePaiseSnapshot: plan.pricePaise,
      durationDaysSnapshot: plan.durationDays,
      previousExpiry: null,
      newExpiry: expiryDate,
      reason: 'Trial feature test verified paid membership',
    },
  });

  return { plan, membership, payment };
}

before(async () => {
  await prisma.$connect();
});

after(async () => {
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

describe('Ride Boss one-day free trial', () => {
  it('activates an eligible never-paid driver for exactly 24 hours with no Payment row', async () => {
    const { user, device } = await createDriver();

    const eligibility = await FreeTrialService.getStatus(user.id, device.id);
    assert.equal(eligibility.eligible, true);
    assert.equal(eligibility.reasonCode, 'ELIGIBLE');

    const activated = await FreeTrialService.start(user.id, device.id);
    assert.equal(activated.started, true);
    assert.equal(activated.alreadyStarted, false);
    assert.equal(activated.active, true);
    assert.ok(activated.startedAt);
    assert.ok(activated.expiresAt);
    assert.equal(
      activated.expiresAt!.getTime() - activated.startedAt!.getTime(),
      DAY_MS
    );

    const paymentCount = await prisma.payment.count({ where: { userId: user.id } });
    assert.equal(paymentCount, 0);

    const grant = await prisma.membershipGrant.findFirst({
      where: { userId: user.id, source: GrantSource.FREE_TRIAL },
    });
    assert.ok(grant);
    assert.equal(grant!.paymentId, null);
    assert.equal(grant!.planId, null);
    assert.equal(grant!.planNameSnapshot, '1 Day Free Trial');
    assert.equal(grant!.pricePaiseSnapshot, 0);
    assert.equal(grant!.durationDaysSnapshot, 1);

    const membership = await prisma.membership.findUnique({ where: { userId: user.id } });
    assert.equal(membership?.status, MembershipStatus.ACTIVE);
    assert.equal(membership?.expiryDate.getTime(), activated.expiresAt!.getTime());
  });

  it('is idempotent for double tap and timeout/retry', async () => {
    const { user, device } = await createDriver();

    const first = await FreeTrialService.start(user.id, device.id);
    const retry = await FreeTrialService.start(user.id, device.id);

    assert.equal(retry.alreadyStarted, true);
    assert.equal(retry.startedAt?.getTime(), first.startedAt?.getTime());
    assert.equal(retry.expiresAt?.getTime(), first.expiresAt?.getTime());

    assert.equal(
      await prisma.freeTrialClaim.count({ where: { userId: user.id } }),
      1
    );
    assert.equal(
      await prisma.membershipGrant.count({
        where: { userId: user.id, source: GrantSource.FREE_TRIAL },
      }),
      1
    );
  });

  it('collapses simultaneous start requests to one claim and one grant', async () => {
    const { user, device } = await createDriver();

    const [a, b] = await Promise.all([
      FreeTrialService.start(user.id, device.id),
      FreeTrialService.start(user.id, device.id),
    ]);

    assert.equal(a.startedAt?.getTime(), b.startedAt?.getTime());
    assert.equal(a.expiresAt?.getTime(), b.expiresAt?.getTime());
    assert.equal(
      await prisma.freeTrialClaim.count({ where: { userId: user.id } }),
      1
    );
    assert.equal(
      await prisma.membershipGrant.count({
        where: { userId: user.id, source: GrantSource.FREE_TRIAL },
      }),
      1
    );
  });

  it('does not reset eligibility after reinstall or Owner Admin device reset', async () => {
    const { user, device } = await createDriver();
    const first = await FreeTrialService.start(user.id, device.id);

    await prisma.device.update({
      where: { id: device.id },
      data: { installationUuid: `reinstall-${randomUUID()}` },
    });

    const afterReinstall = await FreeTrialService.start(user.id, device.id);
    assert.equal(afterReinstall.startedAt?.getTime(), first.startedAt?.getTime());
    assert.equal(afterReinstall.alreadyStarted, true);

    await prisma.device.update({
      where: { id: device.id },
      data: { status: 'RESET' },
    });
    const replacement = await prisma.device.create({
      data: {
        userId: user.id,
        installationUuid: `replacement-${randomUUID()}`,
        deviceFingerprint: `replacement-fingerprint-${randomUUID()}`,
        status: 'AUTHORIZED',
        model: 'Replacement Device',
      },
    });

    const afterReset = await FreeTrialService.start(user.id, replacement.id);
    assert.equal(afterReset.startedAt?.getTime(), first.startedAt?.getTime());
    assert.equal(
      await prisma.freeTrialClaim.count({ where: { userId: user.id } }),
      1
    );
  });

  it('blocks a second Google account on a device fingerprint that already used the trial', async () => {
    const sharedFingerprint = `shared-${randomUUID()}`;
    const firstDriver = await createDriver({ fingerprint: sharedFingerprint });
    await FreeTrialService.start(firstDriver.user.id, firstDriver.device.id);

    const secondDriver = await createDriver({ fingerprint: sharedFingerprint });
    const status = await FreeTrialService.getStatus(
      secondDriver.user.id,
      secondDriver.device.id
    );
    assert.equal(status.eligible, false);
    assert.equal(status.reasonCode, 'DEVICE_ALREADY_USED');

    await assert.rejects(
      () => FreeTrialService.start(secondDriver.user.id, secondDriver.device.id),
      (err: any) =>
        err?.code === 'FREE_TRIAL_NOT_ELIGIBLE' &&
        err?.details?.reasonCode === 'DEVICE_ALREADY_USED'
    );
  });

  it('never restarts an expired trial', async () => {
    const { user, device } = await createDriver();
    const first = await FreeTrialService.start(user.id, device.id);
    const expiredAt = new Date(Date.now() - 60_000);

    await prisma.freeTrialClaim.update({
      where: { userId: user.id },
      data: { expiresAt: expiredAt },
    });
    await prisma.membership.update({
      where: { userId: user.id },
      data: { status: MembershipStatus.EXPIRED, expiryDate: expiredAt },
    });

    const retry = await FreeTrialService.start(user.id, device.id);
    assert.equal(retry.active, false);
    assert.equal(retry.alreadyStarted, true);
    assert.equal(retry.startedAt?.getTime(), first.startedAt?.getTime());
    assert.equal(
      await prisma.membershipGrant.count({
        where: { userId: user.id, source: GrantSource.FREE_TRIAL },
      }),
      1
    );
  });

  it('rejects an active paid membership without overwriting it', async () => {
    const { user, device } = await createDriver();
    const paid = await createSuccessfulPaidHistory({ userId: user.id, active: true });

    const beforeExpiry = paid.membership.expiryDate.getTime();
    const status = await FreeTrialService.getStatus(user.id, device.id);
    assert.equal(status.reasonCode, 'ACTIVE_MEMBERSHIP');

    await assert.rejects(
      () => FreeTrialService.start(user.id, device.id),
      (err: any) => err?.details?.reasonCode === 'ACTIVE_MEMBERSHIP'
    );

    const membership = await prisma.membership.findUnique({ where: { userId: user.id } });
    assert.equal(membership?.expiryDate.getTime(), beforeExpiry);
  });

  it('permanently rejects an expired former paid customer', async () => {
    const { user, device } = await createDriver();
    await createSuccessfulPaidHistory({ userId: user.id, active: false });

    const status = await FreeTrialService.getStatus(user.id, device.id);
    assert.equal(status.eligible, false);
    assert.equal(status.reasonCode, 'PREVIOUS_PAID_CUSTOMER');
  });

  it('does not treat failed or cancelled unapplied payment attempts as previous paid usage', async () => {
    const { user, device } = await createDriver();
    const plan = await createPlan();

    for (const status of [PaymentStatus.FAILED, PaymentStatus.CANCELLED]) {
      await prisma.payment.create({
        data: {
          orderId: `RB_FAILED_TRIAL_TEST_${randomUUID()}`,
          userId: user.id,
          planId: plan.id,
          amountPaise: plan.pricePaise,
          planNameSnapshot: plan.name,
          pricePaiseSnapshot: plan.pricePaise,
          durationDaysSnapshot: plan.durationDays,
          status,
          provider: 'UPI_MANUAL',
          isMembershipApplied: false,
        },
      });
    }

    const eligibility = await FreeTrialService.getStatus(user.id, device.id);
    assert.equal(eligibility.eligible, true);
    assert.equal(eligibility.reasonCode, 'ELIGIBLE');
  });

  it('rejects Lifetime Free and Admin accounts', async () => {
    const lifetime = await createDriver();
    const lifetimeExpiry = new Date('2099-12-31T23:59:59.999Z');
    const membership = await prisma.membership.create({
      data: {
        userId: lifetime.user.id,
        status: MembershipStatus.ACTIVE,
        startDate: new Date(),
        expiryDate: lifetimeExpiry,
      },
    });
    await prisma.membershipGrant.create({
      data: {
        userId: lifetime.user.id,
        membershipId: membership.id,
        source: GrantSource.ADMIN_LIFETIME_FREE,
        planNameSnapshot: 'Free User',
        pricePaiseSnapshot: 0,
        durationDaysSnapshot: 0,
        newExpiry: lifetimeExpiry,
        reason: 'Lifetime test',
      },
    });

    const lifetimeStatus = await FreeTrialService.getStatus(
      lifetime.user.id,
      lifetime.device.id
    );
    assert.equal(lifetimeStatus.reasonCode, 'LIFETIME_FREE');

    const admin = await createDriver();
    const adminRow = await prisma.admin.create({
      data: {
        email: admin.user.email,
        passwordHash: 'not-used-in-test',
        name: 'Trial Admin',
        role: 'ADMIN',
        mustChangePassword: false,
      },
    });
    createdAdminIds.push(adminRow.id);

    const adminStatus = await FreeTrialService.getStatus(admin.user.id, admin.device.id);
    assert.equal(adminStatus.reasonCode, 'ADMIN_ACCOUNT');
  });

  it('extends a paid purchase from the active trial expiry', async () => {
    const { user, device } = await createDriver();
    const trial = await FreeTrialService.start(user.id, device.id);
    const plan = await createPlan(3, 7900);

    const payment = await prisma.payment.create({
      data: {
        orderId: `RB_AFTER_TRIAL_${randomUUID()}`,
        userId: user.id,
        planId: plan.id,
        amountPaise: plan.pricePaise,
        planNameSnapshot: plan.name,
        pricePaiseSnapshot: plan.pricePaise,
        durationDaysSnapshot: plan.durationDays,
        status: PaymentStatus.PENDING,
        provider: 'UPI_MANUAL',
        isMembershipApplied: false,
      },
    });

    await PaymentService.applyVerifiedPaymentMembership({
      orderId: payment.orderId,
      providerTransactionId: `PAID_AFTER_TRIAL_${randomUUID()}`,
      amountPaise: plan.pricePaise,
    });

    const membership = await prisma.membership.findUnique({ where: { userId: user.id } });
    assert.equal(
      membership?.expiryDate.getTime(),
      trial.expiresAt!.getTime() + 3 * DAY_MS
    );
  });

  it('uses database/server time and never accepts a device-supplied clock', async () => {
    const { user, device } = await createDriver();

    const [{ before }] = await prisma.$queryRaw<Array<{ before: Date }>>`
      SELECT CURRENT_TIMESTAMP AS "before"
    `;
    const started = await FreeTrialService.start(user.id, device.id);
    const [{ after }] = await prisma.$queryRaw<Array<{ after: Date }>>`
      SELECT CURRENT_TIMESTAMP AS "after"
    `;

    assert.ok(started.startedAt);
    assert.ok(started.serverNow);
    assert.ok(started.startedAt!.getTime() >= before.getTime());
    assert.ok(started.startedAt!.getTime() <= after.getTime());
    assert.equal(started.expiresAt!.getTime() - started.startedAt!.getTime(), DAY_MS);
  });
});
