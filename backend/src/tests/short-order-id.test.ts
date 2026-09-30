import { after, before, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { prisma } from '../db/prisma.js';
import { AdminService } from '../modules/admin/admin.service.js';
import { PaymentService } from '../modules/payment/payment.service.js';
import { CryptoUtils } from '../utils/crypto.js';
import { extractShortOrderSuffix, formatDisplayOrderId } from '../utils/order-id.js';
import { AccountStatus, PaymentStatus } from '../types/index.js';

const createdUserIds: string[] = [];
const createdPlanIds: string[] = [];
const createdAdminIds: string[] = [];

async function createUser() {
  const suffix = randomUUID();
  const user = await prisma.user.create({
    data: {
      googleSub: `short-order-${suffix}`,
      email: `short-order-${suffix}@example.com`,
      name: 'Short Order Test Driver',
      accountStatus: AccountStatus.PENDING_PAYMENT,
    },
  });
  createdUserIds.push(user.id);
  return user;
}

async function createPlan() {
  const plan = await prisma.plan.create({
    data: {
      name: '3 Days Access',
      durationDays: 3,
      pricePaise: 7900,
      displayOrder: 901,
      isEnabled: true,
    },
  });
  createdPlanIds.push(plan.id);
  return plan;
}

async function createPendingPayment(params: {
  userId: string;
  planId: string;
  orderId: string;
  utr?: string | null;
}) {
  return prisma.payment.create({
    data: {
      orderId: params.orderId,
      userId: params.userId,
      planId: params.planId,
      amountPaise: 7900,
      currency: 'INR',
      planNameSnapshot: '3 Days Access',
      pricePaiseSnapshot: 7900,
      durationDaysSnapshot: 3,
      status: PaymentStatus.PENDING,
      provider: 'UPI_MANUAL',
      utr: params.utr ?? null,
      isMembershipApplied: false,
    },
  });
}

before(async () => {
  await prisma.$connect();
});

after(async () => {
  if (createdAdminIds.length) {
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

describe('Ride Boss short customer-facing Order ID', () => {
  it('formats existing full IDs as RB plus uppercase final 8 characters', () => {
    const full = 'RB_ORD_1790726480_539052d8';
    assert.equal(formatDisplayOrderId(full), 'RB-539052D8');
    assert.equal(formatDisplayOrderId('RB_ORD_1790726480_abcd12ef'), 'RB-ABCD12EF');
    assert.equal(extractShortOrderSuffix('RB-539052D8'), '539052D8');
    assert.equal(extractShortOrderSuffix('539052d8'), '539052D8');
  });

  it('newly generated internal orders keep full authoritative IDs while deriving a short display ID', () => {
    const full = CryptoUtils.generateOrderId();
    assert.match(full, /^RB_ORD_\d+_[a-f0-9]{8}$/);
    assert.match(formatDisplayOrderId(full), /^RB-[A-F0-9]{8}$/);
    assert.notEqual(full, formatDisplayOrderId(full));
  });

  it('Admin search accepts short prefixed, bare suffix, and original full Order ID', async () => {
    const user = await createUser();
    const plan = await createPlan();
    const full = 'RB_ORD_1790726480_539052d8';
    await createPendingPayment({ userId: user.id, planId: plan.id, orderId: full });

    for (const search of ['RB-539052D8', '539052D8', full]) {
      const result = await AdminService.getPayments({ search, archived: false, page: 1, limit: 20 });
      assert.equal(result.total, 1);
      assert.equal(result.payments[0].orderId, full);
      assert.equal(result.payments[0].displayOrderId, 'RB-539052D8');
    }
  });

  it('rejects ambiguous short Order ID matches instead of resolving the wrong payment', async () => {
    const user = await createUser();
    const plan = await createPlan();
    await createPendingPayment({
      userId: user.id,
      planId: plan.id,
      orderId: 'RB_ORD_1790726500_abcdef12',
    });
    await createPendingPayment({
      userId: user.id,
      planId: plan.id,
      orderId: 'RB_ORD_1790726600_abcdef12',
    });

    await assert.rejects(
      () => AdminService.getPayments({ search: 'RB-ABCDEF12', archived: false, page: 1, limit: 20 }),
      (err: any) => {
        assert.equal(err.code, 'VALIDATION_ERROR');
        assert.match(err.message, /ambiguous/i);
        return true;
      }
    );
  });

  it('UTR submission, Admin approval, and idempotency continue using the full authoritative Order ID', async () => {
    const user = await createUser();
    const plan = await createPlan();
    const admin = await prisma.admin.create({
      data: {
        email: `short-order-admin-${randomUUID()}@example.com`,
        passwordHash: 'test-only-password-hash',
        name: 'Short Order Test Admin',
        role: 'SUPER_ADMIN',
        mustChangePassword: false,
      },
    });
    createdAdminIds.push(admin.id);

    const full = `RB_ORD_1790726700_${randomUUID().replace(/-/g, '').slice(0, 8)}`;
    const utr = `UTR${Date.now()}`;
    await createPendingPayment({ userId: user.id, planId: plan.id, orderId: full });

    const submitted = await PaymentService.submitUtr({
      userId: user.id,
      orderId: full,
      utr,
    });
    assert.equal(submitted.orderId, full);
    assert.equal(submitted.displayOrderId, formatDisplayOrderId(full));
    assert.equal(submitted.utr, utr);

    const approved = await AdminService.approvePayment({
      adminId: admin.id,
      orderId: full,
      utr,
      reason: 'Short Order ID regression approval',
    });
    if (!('payment' in approved) || !approved.payment) {
      throw new Error('Expected first Admin approval to apply the payment.');
    }
    assert.equal(approved.payment.orderId, full);
    assert.equal(approved.payment.status, PaymentStatus.SUCCESS);
    assert.equal(approved.payment.isMembershipApplied, true);

    const second = await AdminService.approvePayment({
      adminId: admin.id,
      orderId: full,
      utr,
      reason: 'Short Order ID regression retry',
    });
    assert.equal(second.alreadyApplied, true);
    assert.equal(second.orderId, full);

    const grantCount = await prisma.membershipGrant.count({
      where: { paymentId: approved.payment.id },
    });
    assert.equal(grantCount, 1);
  });

  it('Admin Payment Ledger source renders the short Order ID as the primary visible value', () => {
    const adminSource = readFileSync(
      new URL('../../public/admin.js', import.meta.url),
      'utf8'
    );

    assert.match(
      adminSource,
      /pm\.displayOrderId\s*\|\|\s*formatDisplayOrderId\(pm\.orderId\)/
    );
    assert.match(adminSource, /title=\{pm\.orderId\}/);
  });

  it('new payment responses expose displayOrderId but keep full ID in the external UPI reference', async () => {
    const user = await createUser();
    const plan = await createPlan();

    const created = await PaymentService.createOrder({
      userId: user.id,
      deviceId: 'test-device',
      planId: plan.id,
    });

    assert.equal(created.displayOrderId, formatDisplayOrderId(created.orderId));
    assert.match(created.displayOrderId, /^RB-[A-F0-9]{8}$/);

    const decodedQr = decodeURIComponent(created.upiQrString || '');
    assert.ok(decodedQr.includes(created.orderId));
    assert.ok(decodedQr.includes(`RideBoss-${created.orderId}`));

    const stored = await prisma.payment.findUnique({ where: { orderId: created.orderId } });
    assert.equal(stored?.orderId, created.orderId);
  });
});
