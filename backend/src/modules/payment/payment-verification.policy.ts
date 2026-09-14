import crypto from 'crypto';
import { config } from '../../config/env.js';

export interface ProviderCompletionEvidence {
  paymentState: 'COMPLETED' | 'FAILED' | 'PENDING';
  providerTransactionId?: string;
  amountPaise?: number;
}

export interface ExpectedPaymentFacts {
  orderId: string;
  amountPaise: number;
  currency: string;
  recipient: string;
  claimedReference?: string | null;
}

export interface ManualVerificationAttestation {
  verifiedReference: string;
  verifiedAmountPaise: number;
  verifiedCurrency: string;
  verifiedRecipient: string;
  verifiedOrderId: string;
  merchantRecordConfirmed: boolean;
  verificationSource: string;
}

export function normalizePaymentReference(value: string | null | undefined): string {
  return (value || '').trim();
}

export function paymentReferenceFingerprint(value: string): string {
  return crypto
    .createHmac('sha256', config.JWT_ACCESS_SECRET)
    .update(normalizePaymentReference(value))
    .digest('hex')
    .slice(0, 16);
}

export function maskPaymentRecipient(value: string): string {
  const recipient = (value || '').trim();
  if (recipient.length <= 6) return recipient ? '***' : '';
  return `${recipient.slice(0, 3)}***${recipient.slice(-3)}`;
}

export function isAuthoritativeProviderCompletion(
  evidence: ProviderCompletionEvidence,
  expectedAmountPaise: number
): boolean {
  const reference = normalizePaymentReference(evidence.providerTransactionId);
  return evidence.paymentState === 'COMPLETED' &&
    reference.length > 0 &&
    Number.isInteger(evidence.amountPaise) &&
    Number(evidence.amountPaise) === expectedAmountPaise;
}

export function validateManualVerificationAttestation(
  expected: ExpectedPaymentFacts,
  attestation: ManualVerificationAttestation
): { reference: string; verificationSource: string } {
  const reference = normalizePaymentReference(attestation.verifiedReference);
  const claimedReference = normalizePaymentReference(expected.claimedReference);
  const source = (attestation.verificationSource || '').trim();

  if (!attestation.merchantRecordConfirmed) {
    throw new Error('Merchant or bank transaction record must be independently confirmed before approval.');
  }
  if (reference.length < 4 || reference.length > 40) {
    throw new Error('A verified UPI reference / transaction ID is required.');
  }
  if (!claimedReference) {
    throw new Error('No user-submitted payment reference claim exists for this order.');
  }
  if (reference !== claimedReference) {
    throw new Error('Verified merchant reference does not match the reference submitted for this order.');
  }
  if (attestation.verifiedOrderId !== expected.orderId) {
    throw new Error('Verified merchant record does not match this payment order.');
  }
  if (attestation.verifiedAmountPaise !== expected.amountPaise) {
    throw new Error('Verified merchant amount does not match the expected order amount.');
  }
  if ((attestation.verifiedCurrency || '').trim().toUpperCase() !== expected.currency.trim().toUpperCase()) {
    throw new Error('Verified merchant currency does not match the expected order currency.');
  }
  if ((attestation.verifiedRecipient || '').trim().toLowerCase() !== expected.recipient.trim().toLowerCase()) {
    throw new Error('Verified merchant recipient does not match the recipient captured for this order.');
  }
  if (!expected.recipient.trim()) {
    throw new Error('Payment recipient is unavailable; manual verification cannot safely approve this order.');
  }
  if (source.length < 3) {
    throw new Error('Verification source is required, for example merchant app or bank statement.');
  }

  return { reference, verificationSource: source };
}

export function looksLikePaidRecoveryGrant(source: string | undefined, reason: string | undefined): boolean {
  const normalizedSource = (source || '').trim().toUpperCase();
  const normalizedReason = (reason || '').trim();
  return normalizedSource === 'PAYMENT' ||
    /\bUTR\b|transaction\s*(id|reference)|paid[- ]plan recovery|already[- ]paid|payment recovery/i.test(normalizedReason);
}
