import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { buildApp } from '../app.js';
import {
  canonicalizePaymentReference,
  isAuthoritativeProviderCompletion,
  looksLikePaidRecoveryGrant,
  manualPaymentIdentity,
  resolveManualRejectionReason,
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
    claimedReference: 'UTR: REF-12345',
    ...overrides,
  };
}

function attestation(overrides: Record<string, any> = {}) {
  return {
    verifiedReference: 'Transaction ID: REF-12345',
    merchantRecordConfirmed: true,
    verificationSource: 'MERCHANT_TRANSACTION_HISTORY',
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
      verifiedPaymentIdentity: null,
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
            payment.verifiedPaymentIdentity === where.verifiedPaymentIdentity &&
            (!where.isMembershipApplied || payment.isMembershipApplied)
          ) return payment;
        }
        return null;
      },
      update: async ({ where, data }: any) => {
        const payment = Array.from(payments.values()).find((p) => p.id === where.id);
        if (!payment) throw new Error('payment missing');
        if (data.verifiedPaymentIdentity) {
          const duplicate = Array.from(payments.values()).find(
            (p) => p.id !== payment.id && p.verifiedPaymentIdentity === data.verifiedPaymentIdentity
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
        if (grants.some((grant) => grant.paymentId === data.paymentId)) throw { code: 'P2002' };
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
      try { return await work(tx); } finally { release(); }
    },
    async getPaymentByOrderId(orderId: string) { return payments.get(orderId) || null; },
  };

  return { payments, memberships, grants, audits, addPayment, deps };
}

describe('Ride Boss payment verification safeguards', () => {
  it('well-formed user reference is still unverified without receiving-record confirmation', () => {
    assert.throws(
      () => validateManualVerificationAttestation(expectedPayment(), attestation({ merchantRecordConfirmed: false })),
      /receiving merchant or bank transaction record/i
    );
  });

  it('canonical receiving-side identity ignores labels, separators and case', () => {
    assert.equal(canonicalizePaymentReference('UTR: 1234-56 ab'), '123456AB');
    assert.equal(canonicalizePaymentReference('Transaction ID 123456AB'), '123456AB');
    assert.equal(manualPaymentIdentity('Ref # 1234-56ab'), 'MANUAL_UPI:123456AB');
  });

  it('customer claim must correspond to independently verified receiving reference without approving payment', async () => {
    const fake = createFakeVerificationDb();
    fake.addPayment('ORDER_MISMATCH', 'USER_MISMATCH', 'UTR: 9999-0000');

    await assert.rejects(
      () => ManualPaymentVerificationService.approvePayment(
        {
          adminId: 'ADMIN_1',
          orderId: 'ORDER_MISMATCH',
          ...attestation({ verifiedReference: 'Transaction ID: 1111-2222' }),
        },
        fake.deps
      ),
      (error: any) => {
        assert.equal(error?.code, 'VALIDATION_ERROR');
        assert.match(error?.message || '', /does not match/i);
        return true;
      }
    );

    const payment = fake.payments.get('ORDER_MISMATCH');
    assert.equal(payment.status, 'PENDING');
    assert.equal(payment.isMembershipApplied, false);
    assert.equal(payment.verifiedPaymentIdentity, null);
    assert.equal(payment.providerTransactionId, null);
    assert.equal(fake.memberships.size, 0, 'mismatched reference must not activate membership');
    assert.equal(fake.grants.length, 0, 'mismatched reference must not create a membership grant');
    assert.equal(fake.audits.length, 0, 'mismatched reference must not record an approval audit');
  });

  it('verification source is a preset rather than a mandatory typed comment', () => {
    const matchingExpected = expectedPayment();
    const matchingAttestation = attestation();

    assert.throws(
      () => validateManualVerificationAttestation(
        matchingExpected,
        { ...matchingAttestation, verificationSource: 'I checked it manually' }
      ),
      /supported receiving-side verification source/i
    );

    const accepted = validateManualVerificationAttestation(
      matchingExpected,
      { ...matchingAttestation, verificationSource: 'BANK_TRANSACTION_RECORD' }
    );
    assert.equal(accepted.verificationSource, 'BANK_TRANSACTION_RECORD');
  });

  it('provider completion requires a real transaction reference and exact amount', () => {
    assert.equal(isAuthoritativeProviderCompletion({ paymentState: 'COMPLETED', providerTransactionId: '', amountPaise: 7900 }, 7900), false);
    assert.equal(isAuthoritativeProviderCompletion({ paymentState: 'COMPLETED', providerTransactionId: 'PROVIDER123', amountPaise: 19900 }, 7900), false);
    assert.equal(isAuthoritativeProviderCompletion({ paymentState: 'COMPLETED', providerTransactionId: 'PROVIDER123', amountPaise: 7900 }, 7900), true);
  });

  it('generic admin grants cannot masquerade as paid-plan recovery', () => {
    assert.equal(looksLikePaidRecoveryGrant('ADMIN', 'Support extension'), false);
    assert.equal(looksLikePaidRecoveryGrant('ADMIN', 'Verified UTR: REF123'), true);
    assert.equal(looksLikePaidRecoveryGrant('PAYMENT', 'anything'), true);
  });

  it('rejection requires a supported preset reason', () => {
    assert.equal(resolveManualRejectionReason('AMOUNT_MISMATCH'), 'Amount does not match the order');
    assert.throws(() => resolveManualRejectionReason('free typed comment'), /supported rejection reason/i);
  });

  it('one independently verified incoming payment activates exactly once under repeated approvals', async () => {
    const fake = createFakeVerificationDb();
    fake.addPayment('ORDER_A', 'USER_A', 'REF12345');
    const request = { adminId: 'ADMIN_1', orderId: 'ORDER_A', ...attestation({ verifiedReference: 'REF12345' }) };
    const [first, second] = await Promise.all([
      ManualPaymentVerificationService.approvePayment(request, fake.deps),
      ManualPaymentVerificationService.approvePayment(request, fake.deps),
    ]);
    assert.equal(fake.grants.length, 1);
    assert.equal(fake.payments.get('ORDER_A').isMembershipApplied, true);
    assert.equal([first.alreadyApplied, second.alreadyApplied].filter(Boolean).length, 1);
    assert.equal(fake.audits.length, 1);
    assert.equal(fake.audits[0].newValue.includes('REF12345'), false, 'audit must not store raw payment reference');
  });

  it('same receiving transaction on different orders cannot grant twice even when formatted differently', async () => {
    const fake = createFakeVerificationDb();
    fake.addPayment('ORDER_A', 'USER_A', 'UTR: 1234-5678');
    fake.addPayment('ORDER_B', 'USER_B', 'Transaction ID 12345678');

    await ManualPaymentVerificationService.approvePayment(
      { adminId: 'ADMIN_1', orderId: 'ORDER_A', ...attestation({ verifiedReference: '12345678' }) },
      fake.deps
    );

    await assert.rejects(
      () => ManualPaymentVerificationService.approvePayment(
        { adminId: 'ADMIN_2', orderId: 'ORDER_B', ...attestation({ verifiedReference: 'Ref #1234-5678' }) },
        fake.deps
      ),
      (error: any) => {
        assert.equal(error?.code, 'IDEMPOTENCY_CONFLICT');
        assert.match(error?.message || '', /already been used|concurrent payment decision/i);
        return true;
      }
    );
    assert.equal(fake.grants.length, 1, 'duplicate verified payment must not create a second membership grant');
    assert.equal(fake.payments.get('ORDER_B').isMembershipApplied, false);
    assert.equal(fake.payments.get('ORDER_B').status, 'PENDING', 'rejected duplicate attempt must not mutate order status');
    assert.equal(fake.payments.get('ORDER_B').verifiedPaymentIdentity, null, 'rejected duplicate attempt must not claim verified identity');
    assert.equal(fake.payments.get('ORDER_B').providerTransactionId, null, 'rejected duplicate attempt must not store receiving reference');
  });

  it('database schema contains canonical identity and exactly-once grant constraints', () => {
    const schema = readFileSync(new URL('../../prisma/schema.prisma', import.meta.url), 'utf8');
    assert.match(schema, /verifiedPaymentIdentity\s+String\?\s+@unique/);
    assert.match(schema, /paymentId\s+String\?\s+@unique/);
    assert.match(schema, /linkedUserId\s+String\?\s+@unique/);
    assert.match(schema, /utr\s+String\?/);
    assert.doesNotMatch(schema, /utr\s+String\?\s+@unique/);
  });

  it('manual approval endpoint is admin-authenticated', async () => {
    const app = await buildApp();
    try {
      const response = await app.inject({ method: 'POST', url: '/api/v1/admin/payments/ORDER_A/approve', payload: attestation() });
      assert.equal(response.statusCode, 401);
    } finally {
      await app.close();
    }
  });
});
