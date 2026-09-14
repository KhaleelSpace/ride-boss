import crypto from 'crypto';
import { config } from '../../config/env.js';

export const MANUAL_VERIFICATION_SOURCES = [
  'MERCHANT_TRANSACTION_HISTORY',
  'BANK_TRANSACTION_RECORD',
] as const;

export type ManualVerificationSource = (typeof MANUAL_VERIFICATION_SOURCES)[number];

export const MANUAL_REJECTION_REASONS = {
  PAYMENT_NOT_FOUND: 'Payment not found in receiving record',
  REFERENCE_MISMATCH: 'Reference does not match receiving record',
  AMOUNT_MISMATCH: 'Amount does not match the order',
  RECIPIENT_MISMATCH: 'Payment was sent to a different recipient',
  DUPLICATE_PAYMENT: 'Incoming payment was already used',
  VERIFICATION_FAILED: 'Receiving record could not be verified',
} as const;

export type ManualRejectionReasonCode = keyof typeof MANUAL_REJECTION_REASONS;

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
  merchantRecordConfirmed: boolean;
  verificationSource: string;
}

export function normalizePaymentReference(value: string | null | undefined): string {
  return (value || '').trim();
}

/**
 * Canonical identity for a receiving-side UPI transaction reference.
 * Customer-entered labels/punctuation are not trusted. Known display labels are
 * removed only when separated from the identifier, then formatting separators
 * are removed and the remaining identifier is upper-cased.
 */
export function canonicalizePaymentReference(value: string | null | undefined): string {
  let reference = normalizePaymentReference(value).normalize('NFKC').toUpperCase();
  if (!reference) return '';

  const labelPrefix = /^(?:(?:UPI\s+)?(?:UTR|RRN|REFERENCE|REF|TRANSACTION\s+ID|TRANSACTION|TXN\s+ID|TXN|PAYMENT\s+ID|PAYMENT))\s*(?:[:#-]\s*|\s+)/i;
  for (let i = 0; i < 2; i += 1) {
    const next = reference.replace(labelPrefix, '').trim();
    if (next === reference) break;
    reference = next;
  }

  return reference.replace(/[^A-Z0-9]/g, '');
}

export function manualPaymentIdentity(value: string): string {
  const canonical = canonicalizePaymentReference(value);
  return canonical ? `MANUAL_UPI:${canonical}` : '';
}

export function phonePePaymentIdentity(value: string): string {
  const canonical = canonicalizePaymentReference(value);
  return canonical ? `PHONEPE:${canonical}` : '';
}

export function paymentReferenceFingerprint(value: string): string {
  const canonical = canonicalizePaymentReference(value) || normalizePaymentReference(value);
  return crypto
    .createHmac('sha256', config.JWT_ACCESS_SECRET)
    .update(canonical)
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
): {
  canonicalReference: string;
  verifiedPaymentIdentity: string;
  verificationSource: ManualVerificationSource;
} {
  if (!attestation.merchantRecordConfirmed) {
    throw new Error('The receiving merchant or bank transaction record must be independently confirmed before approval.');
  }

  const canonicalReference = canonicalizePaymentReference(attestation.verifiedReference);
  const canonicalClaim = canonicalizePaymentReference(expected.claimedReference);
  if (canonicalReference.length < 4 || canonicalReference.length > 40) {
    throw new Error('A receiving-side UPI reference / transaction ID is required.');
  }
  if (!canonicalClaim) {
    throw new Error('No user-submitted payment reference claim exists for this order.');
  }
  if (canonicalReference !== canonicalClaim) {
    throw new Error('The independently verified receiving-side reference does not match the reference claimed for this order.');
  }
  if (!expected.recipient.trim()) {
    throw new Error('Payment recipient is unavailable; manual verification cannot safely approve this order.');
  }

  const source = String(attestation.verificationSource || '').trim().toUpperCase() as ManualVerificationSource;
  if (!MANUAL_VERIFICATION_SOURCES.includes(source)) {
    throw new Error('Choose a supported receiving-side verification source.');
  }

  return {
    canonicalReference,
    verifiedPaymentIdentity: manualPaymentIdentity(canonicalReference),
    verificationSource: source,
  };
}

export function resolveManualRejectionReason(code: string): string {
  const key = String(code || '').trim().toUpperCase() as ManualRejectionReasonCode;
  const reason = MANUAL_REJECTION_REASONS[key];
  if (!reason) {
    throw new Error('Choose a supported rejection reason. If verification is uncertain, leave the payment Pending.');
  }
  return reason;
}

export function looksLikePaidRecoveryGrant(source: string | undefined, reason: string | undefined): boolean {
  const normalizedSource = (source || '').trim().toUpperCase();
  const normalizedReason = (reason || '').trim();
  return normalizedSource === 'PAYMENT' ||
    /\bUTR\b|transaction\s*(id|reference)|paid[- ]plan recovery|already[- ]paid|payment recovery/i.test(normalizedReason);
}
