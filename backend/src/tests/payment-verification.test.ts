import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { buildApp } from '../app.js';
import {
  isAuthoritativeProviderCompletion,
  looksLikePaidRecoveryGrant,
  validateManualVerificationAttestation,
} from '../modules/payment/payment-verification.policy.js';
import {
  ManualPaymentVerificationService,
  type ManualVerificationDependencies,
} from '../modules/payment/manual-payment-verification.service.js';

function expectedPayment(overrides: Record<string, any> = {}) {
  return {
    orderId: 'ORDER_A',
    amountPaise: 7900,
    currency: 'INR',
    recipient: 'merchant@upi',
    claimedReference: 'REF12345',
    ...overrides,
  };
}

function attestation(overrides: Record<string, any> = {}) {
  return {
    verifiedReference: 'REF12345',
    verifiedAmountPaise: 7900,
    verifiedCurrency: 'INR',
    verifiedRecipient: 'merchant@upi',
    verifiedOrderId: 'ORDER_A',
    merchantRecordConfirmed: true,
    verificationSource: 'Merchant bank statement',
    ...overrides,
  };
}

function createFakeVerificationDb() {
  const payments = new Map<string, any>();
  const memberships = new Map<string, any>();
  const grants: any[] = [];
  const audits: any[] = [];
  let queue: Promise<void> = Promise.resolve();

  const addPayment = (orderId: string, userId: string, utr = 'REF12345') => {
    const payment = {
      id: `payment-${orderId}`,
      orderId,
      userId,
      planId: 'plan-3',
      amountPaise: 7900,
      currency: 'INR',
      planNameSnapshot: '3 Days',
      pricePaiseSnapshot: 7900,
      durationDaysSnapshot: 3,
      provider: 'UPI_MANUAL',
      upiIdUsed: 'merchant@upi',
      utr,
      providerTransactionId: null,
      status: 'PENDING',
      isMembershipApplied: false,
      user: { id: userId, accountStatus: 'PENDING_PAYMENT' },
      plan: { id: 'plan-3' },
    };
    payments.set(orderId, payment);
    return payment;
  };

  const tx = {
    payment: {
      findUnique: async ({ where }: any) => payments.get(where.orderId) || null,
      findFirst: async ({ where }: any) => {
        for (const payment of payments.values()) {
          if (
            payment.id !== where.id?.not &&
            payment.providerTransactionId === where.providerTransactionId &&
            (!where.isMembershipApplied || payment.isMembershipApplied)
          ) {
            return payment;
          }
        }
        return null;
      },
      update: async ({ where, data }: any) => {
        const payment = Array.from(payments.values()).find((p) => p.id === where.id);
        if (!payment) throw new Error('payment missing');
        if (data.providerTransactionId) {
          const duplicate = Array.from(payments.values()).find(
            (p) => p.id !== payment.id && p.providerTransactionId === data.providerTransactionId
          );
          if (duplicate) throw { code: 'P2002' };
        }
        Object.assign(payment, data);
        return payment;
      },
    },
    membership: {
      findUnique: async ({ where }: any) => memberships.get(where.userId) || null,
      create: async ({ data }: any) => {
        const membership = { id: `membership-${data.userId}`, ...data };
        memberships.set(data.userId, membership);
        return membership;
      },
      update: async ({ where, data }: any) => {
        const membership = Array.from(memberships.values()).find((m) => m.id === where.id);
        if (!membership) throw new Error('membership missing');
        Object.assign(membership, data);
        return membership;
      },
    },
    membershipGrant: {
      create: async ({ data }: any) => {
        if (grants.some((grant) => grant.paymentId === data.paymentId)) {
          throw { code: 'P2002' };
        }
        const grant = { id: `grant-${grants.length + 1}`, ...data };
        grants.push(grant);
        return grant;
      },
    },
    user: {
      update: async ({ where, data }: any) => {
        for (const payment of payments.values()) {
          if (payment.userId === where.id) Object.assign(payment.user, data);
        }
        return { id: where.id, ...data };
      },
    },
    adminAuditLog: {
      create: async ({ data }: any) => {
        audits.push(data);
        return { id: `audit-${audits.length}`, ...data };
      },
    },
  };

  const deps: ManualVerificationDependencies = {
    async runSerializable<T>(work: (transaction: any) => Promise<T>): Promise<T> {
      let release!: () => void;
      const previous = queue;
      queue = new Promise<void>((resolve) => { release = resolve; });
      await previous;
      try {
        return await work(tx);
      } finally {
        release();
      }
    },
    async getPaymentByOrderId(orderId: string) {
      return payments.get(orderId) || null;
    },
  };

  return { payments, memberships, grants, audits, addPayment, deps };
}

describe('Ride Boss payment verification safeguards', () => {
  it('well-formed user reference is still unverified without merchant record confirmation', () => {
    assert.throws(
      () => validateManualVerificationAttestation(
        expectedPayment(),
        attestation({ merchantRecordConfirmed: false })
      ),
      /merchant or bank transaction record/i
    );
  });

  it('manual verification rejects mismatched amount, order, recipient and reference', () => {
    assert.throws(
      () => validateManualVerificationAttestation(expectedPayment(), attestation({ verifiedAmountPaise: 19900 })),
      /amount/i
    );
    assert.throws(
      () => validateManualVerificationAttestation(expectedPayment(), attestation({ verifiedOrderId: 'ORDER_B' })),
      /order/i
    );
    assert.throws(
      () => validateManualVerificationAttestation(expectedPayment(), attestation({ verifiedRecipient: 'other@upi' })),
      /recipient/i
    );
    assert.throws(
      () => validateManualVerificationAttestation(expectedPayment(), attestation({ verifiedReference: 'OTHER123' })),
      /reference/i
    );
  });

  it('provider completion requires a real transaction reference and exact amount', () => {
    assert.equal(
      isAuthoritativeProviderCompletion(
        { paymentState: 'COMPLETED', providerTransactionId: '', amountPaise: 7900 },
        7900
      ),
      false
    );
    assert.equal(
      isAuthoritativeProviderCompletion(
        { paymentState: 'COMPLETED', providerTransactionId: 'PROVIDER123', amountPaise: 19900 },
        7900
      ),
      false
    );
    assert.equal(
      isAuthoritativeProviderCompletion(
        { paymentState: 'COMPLETED', providerTransactionId: 'PROVIDER123', amountPaise: 7900 },
        7900
      ),
      true
    );
  });

  it('generic admin grants cannot masquerade as paid-plan recovery', () => {
    assert.equal(looksLikePaidRecoveryGrant('ADMIN', 'Support extension'), false);
    assert.equal(looksLikePaidRecoveryGrant('ADMIN', 'Verified UTR: REF123'), true);
    assert.equal(looksLikePaidRecoveryGrant('PAYMENT', 'anything'), true);
  });

  it('one independently verified incoming payment activates exactly once under concurrent approvals', async () => {
    const fake = createFakeVerificationDb();
    fake.addPayment('ORDER_A', 'USER_A');

    const request = {
      adminId: 'ADMIN_1',
      orderId: 'ORDER_A',
      ...attestation(),
    };

    const [first, second] = await Promise.all([
      ManualPaymentVerificationService.approvePayment(request, fake.deps),
      ManualPaymentVerificationService.approvePayment(request, fake.deps),
    ]);

    assert.equal(fake.grants.length, 1);
    assert.equal(fake.payments.get('ORDER_A').isMembershipApplied, true);
    assert.equal([first.alreadyApplied, second.alreadyApplied].filter(Boolean).length, 1);
    assert.equal(fake.audits.length, 1);
    assert.equal(fake.audits[0].verifiedReference, undefined, 'audit must not store raw payment reference');
  });

  it('same claimed reference on different orders is allowed until verification but cannot grant twice', async () => {
    const fake = createFakeVerificationDb();
    fake.addPayment('ORDER_A', 'USER_A', 'REF12345');
    fake.addPayment('ORDER_B', 'USER_B', 'REF12345');

    await ManualPaymentVerificationService.approvePayment(
      { adminId: 'ADMIN_1', orderId: 'ORDER_A', ...attestation() },
      fake.deps
    );

    await assert.rejects(
      () => ManualPaymentVerificationService.approvePayment(
        {
          adminId: 'ADMIN_2',
          orderId: 'ORDER_B',
          ...attestation({ verifiedOrderId: 'ORDER_B' }),
        },
        fake.deps
      ),
      /already been used/i
    );

    assert.equal(fake.grants.length, 1);
    assert.equal(fake.payments.get('ORDER_B').isMembershipApplied, false);
  });

  it('database schema contains exactly-once constraints for verified reference and grant', () => {
    const schema = readFileSync(new URL('../../prisma/schema.prisma', import.meta.url), 'utf8');
    assert.match(schema, /providerTransactionId\s+String\?\s+@unique/);
    assert.match(schema, /paymentId\s+String\?\s+@unique/);
    assert.match(schema, /utr\s+String\?/);
    assert.doesNotMatch(schema, /utr\s+String\?\s+@unique/);
  });

  it('manual approval endpoint is admin-authenticated', async () => {
    const app = await buildApp();
    try {
      const response = await app.inject({
        method: 'POST',
        url: '/api/v1/admin/payments/ORDER_A/approve',
        payload: attestation(),
      });
      assert.equal(response.statusCode, 401);
    } finally {
      await app.close();
    }
  });
});
