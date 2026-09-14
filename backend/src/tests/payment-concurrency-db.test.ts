import test from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';
import { buildApp } from '../app.js';

async function clearPaymentTestData() {
  await prisma.adminAuditLog.deleteMany();
  await prisma.membershipGrant.deleteMany();
  await prisma.paymentWebhookEvent.deleteMany();
  await prisma.payment.deleteMany();
  await prisma.membership.deleteMany();
  await prisma.session.deleteMany();
  await prisma.device.deleteMany();
  await prisma.admin.deleteMany();
  await prisma.user.deleteMany();
  await prisma.plan.deleteMany();
}

async function createActorsAndPlan() {
  const ownerUser = await prisma.user.create({
    data: { googleSub: 'google-owner', email: 'owner-test@example.com', emailVerified: true, name: 'Owner Test', accountStatus: 'PENDING_PAYMENT' },
  });
  const coAdminUser = await prisma.user.create({
    data: { googleSub: 'google-coadmin', email: 'coadmin-test@example.com', emailVerified: true, name: 'Co Admin Test', accountStatus: 'PENDING_PAYMENT' },
  });
  const regularUser = await prisma.user.create({
    data: { googleSub: 'google-regular', email: 'regular-test@example.com', emailVerified: true, name: 'Regular Test', accountStatus: 'PENDING_PAYMENT' },
  });
  const owner = await prisma.admin.create({
    data: { email: ownerUser.email, passwordHash: 'not-used-in-test', name: ownerUser.name, role: 'SUPER_ADMIN', mustChangePassword: false, linkedUserId: ownerUser.id },
  });
  const coAdmin = await prisma.admin.create({
    data: { email: coAdminUser.email, passwordHash: 'not-used-in-test', name: coAdminUser.name, role: 'ADMIN', mustChangePassword: false, linkedUserId: coAdminUser.id },
  });
  const plan = await prisma.plan.create({
    data: { name: '3 Days', pricePaise: 7900, durationDays: 3, isEnabled: true, displayOrder: 1 },
  });
  return { ownerUser, coAdminUser, regularUser, owner, coAdmin, plan };
}

async function createCustomer(email: string, suffix: string) {
  return prisma.user.create({
    data: { googleSub: `google-${suffix}`, email, emailVerified: true, name: `Customer ${suffix}`, accountStatus: 'PENDING_PAYMENT' },
  });
}

async function createPayment(orderId: string, userId: string, plan: any, claim: string) {
  return prisma.payment.create({
    data: {
      orderId,
      userId,
      planId: plan.id,
      amountPaise: plan.pricePaise,
      currency: 'INR',
      planNameSnapshot: plan.name,
      pricePaiseSnapshot: plan.pricePaise,
      durationDaysSnapshot: plan.durationDays,
      status: 'PENDING',
      provider: 'UPI_MANUAL',
      upiIdUsed: 'merchant-test@upi',
      utr: claim,
      isMembershipApplied: false,
    },
  });
}

function approveBody(reference: string) {
  return {
    verifiedReference: reference,
    verificationSource: 'MERCHANT_TRANSACTION_HISTORY',
    merchantRecordConfirmed: true,
  };
}

function bearer(token: string) { return { authorization: `Bearer ${token}` }; }

test('real PostgreSQL payment approval concurrency matrix', async (t) => {
  const app = await buildApp();
  try {
    await t.test('server-enforced Owner/Admin and Co-Admin access resolves only linked verified users', async () => {
      await clearPaymentTestData();
      const actors = await createActorsAndPlan();
      const ownerAndroidToken = (app as any).jwt.sign({ sub: actors.ownerUser.id, sid: 'android-owner', deviceId: 'device-owner', type: 'access' });
      const coAdminAndroidToken = (app as any).jwt.sign({ sub: actors.coAdminUser.id, sid: 'android-co', deviceId: 'device-co', type: 'access' });
      const regularToken = (app as any).jwt.sign({ sub: actors.regularUser.id, sid: 'regular', deviceId: 'device-r', type: 'access' });

      const ownerAccess = await app.inject({ method: 'GET', url: '/api/v1/admin/payment-access', headers: bearer(ownerAndroidToken) });
      const coAccess = await app.inject({ method: 'GET', url: '/api/v1/admin/payment-access', headers: bearer(coAdminAndroidToken) });
      const denied = await app.inject({ method: 'GET', url: '/api/v1/admin/payment-access', headers: bearer(regularToken) });
      assert.equal(ownerAccess.statusCode, 200);
      assert.equal(ownerAccess.json().data.displayRole, 'Owner/Admin');
      assert.equal(coAccess.statusCode, 200);
      assert.equal(coAccess.json().data.displayRole, 'Co-Admin');
      assert.equal(denied.statusCode, 403);
    });

    await t.test('same order approved twice and Android Owner races website Co-Admin grants exactly once', async () => {
      await clearPaymentTestData();
      const actors = await createActorsAndPlan();
      const customer = await createCustomer('same-order@example.com', 'same-order');
      await createPayment('ORDER-SAME', customer.id, actors.plan, 'UTR: 1111-2222');
      const ownerAndroidToken = (app as any).jwt.sign({ sub: actors.ownerUser.id, sid: 'android-owner', deviceId: 'device-owner', type: 'access' });
      const coAdminWebToken = (app as any).jwt.sign({ sub: actors.coAdmin.id, email: actors.coAdmin.email, role: actors.coAdmin.role, mustChangePassword: false, type: 'admin_session' });

      const [androidResult, webResult] = await Promise.all([
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-SAME/approve', headers: bearer(ownerAndroidToken), payload: approveBody('Transaction ID: 11112222') }),
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-SAME/approve', headers: bearer(coAdminWebToken), payload: approveBody('Ref # 1111 2222') }),
      ]);
      assert.equal(androidResult.statusCode, 200);
      assert.equal(webResult.statusCode, 200);
      assert.equal(await prisma.membershipGrant.count({ where: { payment: { orderId: 'ORDER-SAME' } } }), 1);
      const payment = await prisma.payment.findUniqueOrThrow({ where: { orderId: 'ORDER-SAME' } });
      assert.equal(payment.isMembershipApplied, true);
      assert.equal(payment.status, 'SUCCESS');

      const [androidView, webView] = await Promise.all([
        app.inject({ method: 'GET', url: '/api/v1/admin/payments?status=SUCCESS&limit=50', headers: bearer(ownerAndroidToken) }),
        app.inject({ method: 'GET', url: '/api/v1/admin/payments?status=SUCCESS&limit=50', headers: bearer(coAdminWebToken) }),
      ]);
      assert.equal(androidView.statusCode, 200);
      assert.equal(webView.statusCode, 200);
      for (const view of [androidView, webView]) {
        const authoritative = view.json().data.payments.find((entry: any) => entry.orderId === 'ORDER-SAME');
        assert.ok(authoritative, 'both interfaces must receive the authoritative approved order');
        assert.equal(authoritative.status, 'SUCCESS');
        assert.equal(authoritative.isMembershipApplied, true);
        assert.ok(authoritative.verifiedBy, 'authoritative result must expose the recorded admin decision');
      }
    });

    await t.test('same received transaction cannot be applied to different orders/accounts despite labels or formatting', async () => {
      await clearPaymentTestData();
      const actors = await createActorsAndPlan();
      const userA = await createCustomer('a@example.com', 'a');
      const userB = await createCustomer('b@example.com', 'b');
      await createPayment('ORDER-A', userA.id, actors.plan, 'UTR: 3333-4444');
      await createPayment('ORDER-B', userB.id, actors.plan, 'Transaction ID 33334444');
      const ownerToken = (app as any).jwt.sign({ sub: actors.ownerUser.id, sid: 'a', deviceId: 'd-a', type: 'access' });
      const coToken = (app as any).jwt.sign({ sub: actors.coAdmin.id, email: actors.coAdmin.email, role: actors.coAdmin.role, mustChangePassword: false, type: 'admin_session' });

      const results = await Promise.all([
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-A/approve', headers: bearer(ownerToken), payload: approveBody('33334444') }),
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-B/approve', headers: bearer(coToken), payload: approveBody('Reference: 3333 4444') }),
      ]);
      const statuses = results.map((r) => r.statusCode).sort();
      assert.deepEqual(statuses, [200, 409]);
      assert.equal(await prisma.membershipGrant.count(), 1);
      assert.equal(await prisma.payment.count({ where: { isMembershipApplied: true } }), 1);
      const losingOrder = await prisma.payment.findFirstOrThrow({ where: { isMembershipApplied: false } });
      assert.equal(losingOrder.status, 'PENDING');
      assert.equal(losingOrder.verifiedPaymentIdentity, null);
      assert.equal(losingOrder.providerTransactionId, null);
    });

    await t.test('timeout-style retry after committed approval is idempotent', async () => {
      await clearPaymentTestData();
      const actors = await createActorsAndPlan();
      const customer = await createCustomer('retry@example.com', 'retry');
      await createPayment('ORDER-RETRY', customer.id, actors.plan, '55556666');
      const token = (app as any).jwt.sign({ sub: actors.ownerUser.id, sid: 'retry', deviceId: 'd-r', type: 'access' });
      const first = await app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-RETRY/approve', headers: bearer(token), payload: approveBody('5555-6666') });
      const retry = await app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-RETRY/approve', headers: bearer(token), payload: approveBody('UTR: 55556666') });
      assert.equal(first.statusCode, 200);
      assert.equal(retry.statusCode, 200);
      assert.equal(await prisma.membershipGrant.count(), 1);
      assert.equal(retry.json().data.alreadyApplied, true);
    });

    await t.test('conflicting approval and rejection cannot both commit', async () => {
      await clearPaymentTestData();
      const actors = await createActorsAndPlan();
      const customer = await createCustomer('conflict@example.com', 'conflict');
      await createPayment('ORDER-CONFLICT', customer.id, actors.plan, '77778888');
      const ownerToken = (app as any).jwt.sign({ sub: actors.ownerUser.id, sid: 'owner-c', deviceId: 'd-c', type: 'access' });
      const coToken = (app as any).jwt.sign({ sub: actors.coAdmin.id, email: actors.coAdmin.email, role: actors.coAdmin.role, mustChangePassword: false, type: 'admin_session' });

      const [approve, reject] = await Promise.all([
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-CONFLICT/approve', headers: bearer(ownerToken), payload: approveBody('77778888') }),
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-CONFLICT/reject', headers: bearer(coToken), payload: { reasonCode: 'PAYMENT_NOT_FOUND' } }),
      ]);
      assert.deepEqual([approve.statusCode, reject.statusCode].sort(), [200, 409]);
      const payment = await prisma.payment.findUniqueOrThrow({ where: { orderId: 'ORDER-CONFLICT' } });
      const grants = await prisma.membershipGrant.count({ where: { paymentId: payment.id } });
      assert.ok((payment.status === 'SUCCESS' && grants === 1) || (payment.status === 'FAILED' && grants === 0));
    });

    await t.test('two distinct legitimate payments for the same member can both be approved exactly once', async () => {
      await clearPaymentTestData();
      const actors = await createActorsAndPlan();
      const customer = await createCustomer('renew@example.com', 'renew');
      await createPayment('ORDER-ONE', customer.id, actors.plan, 'AAA11111');
      await createPayment('ORDER-TWO', customer.id, actors.plan, 'BBB22222');
      const ownerToken = (app as any).jwt.sign({ sub: actors.ownerUser.id, sid: 'owner-renew', deviceId: 'd-o', type: 'access' });
      const coToken = (app as any).jwt.sign({ sub: actors.coAdmin.id, email: actors.coAdmin.email, role: actors.coAdmin.role, mustChangePassword: false, type: 'admin_session' });

      const [one, two] = await Promise.all([
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-ONE/approve', headers: bearer(ownerToken), payload: approveBody('AAA11111') }),
        app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER-TWO/approve', headers: bearer(coToken), payload: approveBody('BBB22222') }),
      ]);
      assert.equal(one.statusCode, 200);
      assert.equal(two.statusCode, 200);
      assert.equal(await prisma.membershipGrant.count({ where: { userId: customer.id } }), 2);
      const membership = await prisma.membership.findUniqueOrThrow({ where: { userId: customer.id } });
      assert.ok(membership.expiryDate.getTime() - Date.now() > 5.5 * 24 * 60 * 60 * 1000);
    });
  } finally {
    await clearPaymentTestData();
    await app.close();
    await prisma.$disconnect();
  }
});
