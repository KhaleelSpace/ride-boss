import test from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';

async function expectUniqueViolation(work: () => Promise<unknown>) {
  await assert.rejects(work, (error: any) => {
    assert.equal(error?.code, 'P2002');
    return true;
  });
}

test('PR #5 additive migration preserves representative legacy data', async () => {
  const users = await prisma.user.count({ where: { id: { startsWith: 'rehearsal-' } } });
  const payments = await prisma.payment.findMany({
    where: { id: { in: ['rehearsal-payment-a', 'rehearsal-payment-b'] } },
    orderBy: { id: 'asc' },
  });
  const grants = await prisma.membershipGrant.count({
    where: { id: { in: ['rehearsal-grant-a', 'rehearsal-grant-b'] } },
  });

  assert.equal(users, 4);
  assert.equal(payments.length, 2);
  assert.equal(grants, 2);
  assert.equal(payments[0].amountPaise, 7900);
  assert.equal(payments[1].amountPaise, 7900);
  assert.equal(payments[0].upiIdUsed, 'SYNTHETIC_REHEARSAL_MARKER');
  assert.equal(payments[1].upiIdUsed, 'SYNTHETIC_REHEARSAL_MARKER');
  assert.equal(payments[0].verifiedPaymentIdentity, null);
  assert.equal(payments[1].verifiedPaymentIdentity, null);
  assert.equal(payments[0].createIdempotencyKey, null);
  assert.equal(payments[1].createIdempotencyKey, null);
});

test('canonical verified-payment identity uniqueness is database enforced', async () => {
  await prisma.payment.update({
    where: { id: 'rehearsal-payment-a' },
    data: { verifiedPaymentIdentity: 'MANUAL_UPI:REHEARSAL-UNIQUE-CHECK' },
  });
  try {
    await expectUniqueViolation(() =>
      prisma.payment.update({
        where: { id: 'rehearsal-payment-b' },
        data: { verifiedPaymentIdentity: 'MANUAL_UPI:REHEARSAL-UNIQUE-CHECK' },
      })
    );
  } finally {
    await prisma.payment.update({
      where: { id: 'rehearsal-payment-a' },
      data: { verifiedPaymentIdentity: null },
    });
  }
});

test('checkout idempotency uniqueness is user-scoped', async () => {
  const key = 'rehearsal-idempotency-key-0001';
  await prisma.payment.update({
    where: { id: 'rehearsal-payment-a' },
    data: { createIdempotencyKey: key, createIntentFingerprint: 'fixture-fingerprint-a' },
  });
  try {
    await expectUniqueViolation(() =>
      prisma.payment.create({
        data: {
          id: 'rehearsal-payment-same-user-duplicate',
          orderId: 'REHEARSAL_ORDER_SAME_USER_DUPLICATE',
          userId: 'rehearsal-payer-a',
          planId: 'rehearsal-plan-3',
          amountPaise: 7900,
          currency: 'INR',
          planNameSnapshot: 'Synthetic 3 Days',
          pricePaiseSnapshot: 7900,
          durationDaysSnapshot: 3,
          status: 'PENDING',
          provider: 'UPI_MANUAL',
          upiIdUsed: null,
          isMembershipApplied: false,
          createIdempotencyKey: key,
          createIntentFingerprint: 'fixture-fingerprint-duplicate',
        },
      })
    );

    const otherUser = await prisma.payment.create({
      data: {
        id: 'rehearsal-payment-other-user-same-key',
        orderId: 'REHEARSAL_ORDER_OTHER_USER_SAME_KEY',
        userId: 'rehearsal-payer-b',
        planId: 'rehearsal-plan-3',
        amountPaise: 7900,
        currency: 'INR',
        planNameSnapshot: 'Synthetic 3 Days',
        pricePaiseSnapshot: 7900,
        durationDaysSnapshot: 3,
        status: 'PENDING',
        provider: 'UPI_MANUAL',
        upiIdUsed: null,
        isMembershipApplied: false,
        createIdempotencyKey: key,
        createIntentFingerprint: 'fixture-fingerprint-b',
      },
    });
    assert.equal(otherUser.userId, 'rehearsal-payer-b');
    await prisma.payment.delete({ where: { id: otherUser.id } });
  } finally {
    await prisma.payment.update({
      where: { id: 'rehearsal-payment-a' },
      data: { createIdempotencyKey: null, createIntentFingerprint: null },
    });
  }
});

test('linked Owner/Admin user uniqueness is database enforced', async () => {
  const first = await prisma.admin.create({
    data: {
      id: 'rehearsal-temp-admin-a',
      email: 'rehearsal-admin-a@example.invalid',
      passwordHash: 'synthetic-not-a-credential',
      name: 'Synthetic Admin A',
      role: 'ADMIN',
      linkedUserId: 'rehearsal-owner-user',
      mustChangePassword: false,
    },
  });
  try {
    await expectUniqueViolation(() =>
      prisma.admin.create({
        data: {
          id: 'rehearsal-temp-admin-b',
          email: 'rehearsal-admin-b@example.invalid',
          passwordHash: 'synthetic-not-a-credential',
          name: 'Synthetic Admin B',
          role: 'ADMIN',
          linkedUserId: 'rehearsal-owner-user',
          mustChangePassword: false,
        },
      })
    );
  } finally {
    await prisma.admin.delete({ where: { id: first.id } });
  }
});
