import test from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';
import { PaymentService } from '../modules/payment/payment.service.js';

const prefix = 'staging-safety-';

async function cleanup() {
  await prisma.paymentWebhookEvent.deleteMany({ where: { orderId: { startsWith: prefix } } });
  await prisma.membershipGrant.deleteMany({ where: { userId: { startsWith: prefix } } });
  await prisma.payment.deleteMany({ where: { userId: { startsWith: prefix } } });
  await prisma.membership.deleteMany({ where: { userId: { startsWith: prefix } } });
  await prisma.plan.deleteMany({ where: { id: { startsWith: prefix } } });
  await prisma.user.deleteMany({ where: { id: { startsWith: prefix } } });
}

test('staging payment safety disables external UPI/PhonePe handoff while preserving server order creation', async () => {
  assert.equal(process.env.PAYMENT_EXTERNAL_HANDOFF_ENABLED, 'false');
  await cleanup();
  const previousConfig = await prisma.appConfig.findUnique({ where: { id: 'singleton_config' } });
  try {
    await prisma.user.create({
      data: {
        id: `${prefix}user`,
        googleSub: `${prefix}google`,
        email: `${prefix}user@example.invalid`,
        emailVerified: true,
        name: 'Synthetic staging safety user',
        accountStatus: 'PENDING_PAYMENT',
      },
    });
    await prisma.plan.create({
      data: {
        id: `${prefix}plan`,
        name: 'Synthetic staging plan',
        pricePaise: 7900,
        durationDays: 3,
        isEnabled: true,
        displayOrder: 99,
        isArchived: false,
      },
    });
    await prisma.appConfig.upsert({
      where: { id: 'singleton_config' },
      update: {
        upiId: 'PRODUCTION_LIKE_VALUE_MUST_BE_IGNORED',
        merchantDisplayRef: 'PRODUCTION_LIKE_VALUE_MUST_BE_IGNORED',
        paymentMode: 'PHONEPE',
      },
      create: {
        id: 'singleton_config',
        upiId: 'PRODUCTION_LIKE_VALUE_MUST_BE_IGNORED',
        merchantDisplayRef: 'PRODUCTION_LIKE_VALUE_MUST_BE_IGNORED',
        paymentMode: 'PHONEPE',
      },
    });

    const response: any = await PaymentService.createOrder({
      userId: `${prefix}user`,
      deviceId: `${prefix}device`,
      planId: `${prefix}plan`,
      idempotencyKey: `${prefix}idempotency-0001`,
    });

    assert.equal(response.provider, 'UPI_MANUAL');
    assert.equal(response.upiId, '');
    assert.equal(response.merchantDisplayRef, 'STAGING_PAYMENT_DISABLED');
    assert.equal(response.upiQrString, null);
    assert.equal(response.phonePeConfigured, false);
    assert.match(response.instructions, /External payment handoff is disabled/i);

    const payment = await prisma.payment.findUniqueOrThrow({ where: { orderId: response.orderId } });
    assert.equal(payment.upiIdUsed, null);
    assert.equal(payment.isMembershipApplied, false);
  } finally {
    await cleanup();
    if (previousConfig) {
      await prisma.appConfig.update({
        where: { id: 'singleton_config' },
        data: {
          upiId: previousConfig.upiId,
          merchantDisplayRef: previousConfig.merchantDisplayRef,
          paymentMode: previousConfig.paymentMode,
          paymentInstructions: previousConfig.paymentInstructions,
          upiEnabled: previousConfig.upiEnabled,
        },
      });
    } else {
      await prisma.appConfig.deleteMany({ where: { id: 'singleton_config' } });
    }
  }
});

