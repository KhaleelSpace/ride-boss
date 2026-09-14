import test from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';
import { buildApp } from '../app.js';

async function clearCheckoutTestData() {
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

async function createPlan(name: string, pricePaise: number, durationDays: number) {
  return prisma.plan.create({
    data: { name, pricePaise, durationDays, isEnabled: true, displayOrder: durationDays },
  });
}

async function createAuthenticatedUser(app: any, suffix: string) {
  const user = await prisma.user.create({
    data: {
      googleSub: `google-checkout-${suffix}`,
      email: `checkout-${suffix}@example.com`,
      emailVerified: true,
      name: `Checkout ${suffix}`,
      accountStatus: 'PENDING_PAYMENT',
    },
  });
  const device = await prisma.device.create({
    data: {
      userId: user.id,
      installationUuid: `installation-${suffix}`,
      status: 'AUTHORIZED',
    },
  });
  const session = await prisma.session.create({
    data: {
      userId: user.id,
      deviceId: device.id,
      refreshTokenHash: `refresh-${suffix}`,
      refreshTokenFamilyId: `family-${suffix}`,
      expiresAt: new Date(Date.now() + 60 * 60 * 1000),
    },
  });
  const token = app.jwt.sign({
    sub: user.id,
    sid: session.id,
    deviceId: device.id,
    type: 'access',
  });
  return { user, device, session, token };
}

function createOrder(app: any, token: string, planId: string, idempotencyKey: string) {
  return app.inject({
    method: 'POST',
    url: '/api/v1/payments/create-order',
    headers: { authorization: `Bearer ${token}` },
    payload: { planId, idempotencyKey },
  });
}

test('real PostgreSQL create-order idempotency', async (t) => {
  const app = await buildApp();
  try {
    await t.test('concurrent same-key requests return one committed order', async () => {
      await clearCheckoutTestData();
      const plan = await createPlan('3 Days', 7900, 3);
      const actor = await createAuthenticatedUser(app, 'concurrent');
      const key = 'idem-concurrent-00000001';

      const [first, second] = await Promise.all([
        createOrder(app, actor.token, plan.id, key),
        createOrder(app, actor.token, plan.id, key),
      ]);

      assert.equal(first.statusCode, 200);
      assert.equal(second.statusCode, 200);
      assert.equal(first.json().data.orderId, second.json().data.orderId);
      assert.deepEqual(first.json().data, second.json().data);
      assert.equal(
        await prisma.payment.count({ where: { userId: actor.user.id, createIdempotencyKey: key } }),
        1
      );
    });

    await t.test('retry after a committed response is lost returns the original order', async () => {
      await clearCheckoutTestData();
      const plan = await createPlan('15 Days', 19900, 15);
      const actor = await createAuthenticatedUser(app, 'lost-response');
      const key = 'idem-lost-response-00001';

      const committedButIgnored = await createOrder(app, actor.token, plan.id, key);
      assert.equal(committedButIgnored.statusCode, 200);
      const retry = await createOrder(app, actor.token, plan.id, key);

      assert.equal(retry.statusCode, 200);
      assert.equal(retry.json().data.orderId, committedButIgnored.json().data.orderId);
      assert.deepEqual(retry.json().data, committedButIgnored.json().data);
      assert.equal(await prisma.payment.count({ where: { userId: actor.user.id } }), 1);
    });

    await t.test('reusing a key with incompatible checkout details returns conflict', async () => {
      await clearCheckoutTestData();
      const planA = await createPlan('3 Days', 7900, 3);
      const planB = await createPlan('30 Days', 34900, 30);
      const actor = await createAuthenticatedUser(app, 'conflict');
      const key = 'idem-incompatible-000001';

      const first = await createOrder(app, actor.token, planA.id, key);
      const conflicting = await createOrder(app, actor.token, planB.id, key);

      assert.equal(first.statusCode, 200);
      assert.equal(conflicting.statusCode, 409);
      assert.equal(conflicting.json().error.code, 'IDEMPOTENCY_CONFLICT');
      assert.equal(await prisma.payment.count({ where: { userId: actor.user.id } }), 1);
      const stored = await prisma.payment.findFirstOrThrow({ where: { userId: actor.user.id } });
      assert.equal(stored.planId, planA.id);
    });

    await t.test('the same idempotency key is isolated between authenticated users', async () => {
      await clearCheckoutTestData();
      const plan = await createPlan('3 Days', 7900, 3);
      const actorA = await createAuthenticatedUser(app, 'user-a');
      const actorB = await createAuthenticatedUser(app, 'user-b');
      const key = 'idem-user-isolation-00001';

      const [first, second] = await Promise.all([
        createOrder(app, actorA.token, plan.id, key),
        createOrder(app, actorB.token, plan.id, key),
      ]);

      assert.equal(first.statusCode, 200);
      assert.equal(second.statusCode, 200);
      assert.notEqual(first.json().data.orderId, second.json().data.orderId);
      assert.equal(await prisma.payment.count({ where: { createIdempotencyKey: key } }), 2);
    });

    await t.test('an intentional new checkout key creates a new order for the same user and plan', async () => {
      await clearCheckoutTestData();
      const plan = await createPlan('3 Days', 7900, 3);
      const actor = await createAuthenticatedUser(app, 'new-checkout');

      const first = await createOrder(app, actor.token, plan.id, 'idem-new-checkout-000001');
      const second = await createOrder(app, actor.token, plan.id, 'idem-new-checkout-000002');

      assert.equal(first.statusCode, 200);
      assert.equal(second.statusCode, 200);
      assert.notEqual(first.json().data.orderId, second.json().data.orderId);
      assert.equal(await prisma.payment.count({ where: { userId: actor.user.id } }), 2);
    });
  } finally {
    await clearCheckoutTestData();
    await app.close();
    await prisma.$disconnect();
  }
});
