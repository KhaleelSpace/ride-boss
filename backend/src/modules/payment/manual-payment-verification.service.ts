import { Prisma } from '@prisma/client';
import { prisma } from '../../db/prisma.js';
import {
  AccountStatus,
  ErrorCodes,
  GrantSource,
  MembershipStatus,
  PaymentStatus,
} from '../../types/index.js';
import {
  ManualVerificationAttestation,
  maskPaymentRecipient,
  paymentReferenceFingerprint,
  resolveManualRejectionReason,
  validateManualVerificationAttestation,
} from './payment-verification.policy.js';

export interface ManualPaymentApprovalInput extends ManualVerificationAttestation {
  adminId: string;
  actorSurface?: string;
  orderId: string;
}

export interface ManualPaymentRejectionInput {
  adminId: string;
  actorSurface?: string;
  orderId: string;
  reasonCode: string;
}

export interface ManualVerificationDependencies {
  runSerializable<T>(work: (tx: any) => Promise<T>): Promise<T>;
  getPaymentByOrderId(orderId: string): Promise<any>;
}

const defaultDependencies: ManualVerificationDependencies = {
  runSerializable: <T>(work: (tx: any) => Promise<T>) =>
    prisma.$transaction(work, {
      isolationLevel: Prisma.TransactionIsolationLevel.Serializable,
    }),
  getPaymentByOrderId: (orderId: string) =>
    prisma.payment.findUnique({ where: { orderId } }),
};

function isRetryableConcurrencyError(error: any): boolean {
  return error?.code === 'P2034' || error?.code === 'P2002';
}

function roleLabel(role: string | undefined): string {
  return role === 'SUPER_ADMIN' ? 'Owner/Admin' : role === 'ADMIN' ? 'Co-Admin' : (role || 'Admin');
}

export class ManualPaymentVerificationService {
  static async getReconciliation(orderId: string) {
    const payment = await prisma.payment.findUnique({
      where: { orderId },
      select: {
        id: true,
        orderId: true,
        amountPaise: true,
        currency: true,
        planNameSnapshot: true,
        durationDaysSnapshot: true,
        provider: true,
        upiIdUsed: true,
        utr: true,
        providerTransactionId: true,
        status: true,
        isMembershipApplied: true,
        createdAt: true,
        user: { select: { id: true, name: true, email: true } },
      },
    });
    if (!payment) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
    }

    return {
      orderId: payment.orderId,
      amountPaise: payment.amountPaise,
      amountRupees: payment.amountPaise / 100,
      currency: payment.currency,
      recipient: payment.upiIdUsed || '',
      claimedReference: payment.utr || null,
      verifiedReference: payment.providerTransactionId || null,
      expectedPaymentNote: `RideBoss-${payment.orderId}`,
      planName: payment.planNameSnapshot,
      durationDays: payment.durationDaysSnapshot,
      provider: payment.provider,
      status: payment.status,
      isMembershipApplied: payment.isMembershipApplied,
      createdAt: payment.createdAt,
      user: payment.user,
      instructions: [
        'The customer reference is an unverified claim, not proof of payment.',
        'Independently locate the incoming payment in Merchant transaction history or a Bank transaction record.',
        'Confirm the exact amount/currency, intended recipient, order payment note, and receiving-side transaction reference before approval.',
      ],
    };
  }

  static async enrichPaymentPage(page: any) {
    const ids = (page?.payments || []).map((payment: any) => payment.id).filter(Boolean);
    if (ids.length === 0) return page;

    const rows = await prisma.payment.findMany({
      where: { id: { in: ids } },
      select: {
        id: true,
        currency: true,
        upiIdUsed: true,
        orderId: true,
        verifiedByAdminId: true,
        verifiedAt: true,
        providerTransactionId: true,
      },
    });
    const adminIds = Array.from(new Set(rows.map((row) => row.verifiedByAdminId).filter(Boolean))) as string[];
    const admins = adminIds.length
      ? await prisma.admin.findMany({
          where: { id: { in: adminIds } },
          select: { id: true, name: true, role: true },
        })
      : [];
    const adminById = new Map(admins.map((admin) => [admin.id, admin]));
    const byId = new Map(rows.map((row) => [row.id, row]));

    return {
      ...page,
      payments: page.payments.map((payment: any) => {
        const row = byId.get(payment.id);
        const verifiedBy = row?.verifiedByAdminId ? adminById.get(row.verifiedByAdminId) : null;
        return {
          ...payment,
          currency: row?.currency || 'INR',
          recipientUpiId: row?.upiIdUsed || '',
          expectedPaymentNote: row?.orderId ? `RideBoss-${row.orderId}` : '',
          verifiedReference: row?.providerTransactionId || null,
          verifiedBy: verifiedBy
            ? {
                name: verifiedBy.name,
                role: verifiedBy.role,
                displayRole: roleLabel(verifiedBy.role),
                verifiedAt: row?.verifiedAt || null,
              }
            : null,
          manualVerificationRequired: payment.provider !== 'PHONEPE',
        };
      }),
    };
  }

  static async approvePayment(
    input: ManualPaymentApprovalInput,
    deps: ManualVerificationDependencies = defaultDependencies
  ) {
    let lastConcurrencyError: any = null;
    for (let attempt = 0; attempt < 4; attempt += 1) {
      try {
        return await deps.runSerializable(async (tx) => {
          const payment = await tx.payment.findUnique({
            where: { orderId: input.orderId },
            include: { user: true, plan: true },
          });

          if (!payment) {
            throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
          }
          if (payment.isMembershipApplied) {
            return {
              alreadyApplied: true,
              paymentId: payment.id,
              orderId: payment.orderId,
              status: payment.status,
            };
          }
          if (payment.provider === 'PHONEPE') {
            throw {
              code: ErrorCodes.VALIDATION_ERROR,
              message: 'PhonePe gateway orders must be verified by signed provider evidence, not manual approval.',
            };
          }
          if ([PaymentStatus.CANCELLED, PaymentStatus.EXPIRED, PaymentStatus.FAILED].includes(payment.status as PaymentStatus)) {
            throw {
              code: ErrorCodes.IDEMPOTENCY_CONFLICT,
              message: 'This payment order is no longer Pending and cannot be manually approved.',
            };
          }

          let verification;
          try {
            verification = validateManualVerificationAttestation(
              {
                orderId: payment.orderId,
                amountPaise: payment.amountPaise,
                currency: payment.currency,
                recipient: payment.upiIdUsed || '',
                claimedReference: payment.utr,
              },
              input
            );
          } catch (error: any) {
            throw {
              code: ErrorCodes.VALIDATION_ERROR,
              message: error?.message || 'Manual payment reconciliation failed.',
            };
          }

          const alreadyConsumed = await tx.payment.findFirst({
            where: {
              verifiedPaymentIdentity: verification.verifiedPaymentIdentity,
              isMembershipApplied: true,
              id: { not: payment.id },
            },
            select: { id: true },
          });
          if (alreadyConsumed) {
            throw {
              code: ErrorCodes.IDEMPOTENCY_CONFLICT,
              message: 'This verified incoming transaction has already been used for another membership payment.',
            };
          }

          const now = new Date();
          await tx.payment.update({
            where: { id: payment.id },
            data: {
              verifiedPaymentIdentity: verification.verifiedPaymentIdentity,
              providerTransactionId: verification.canonicalReference,
              status: PaymentStatus.PROCESSING,
              verifiedByAdminId: input.adminId,
              verifiedAt: now,
            },
          });

          const durationDays = payment.durationDaysSnapshot;
          let membership = await tx.membership.findUnique({ where: { userId: payment.userId } });
          let previousExpiry: Date | null = null;
          let newExpiry: Date;

          if (!membership) {
            newExpiry = new Date(now.getTime() + durationDays * 24 * 60 * 60 * 1000);
            membership = await tx.membership.create({
              data: {
                userId: payment.userId,
                status: MembershipStatus.ACTIVE,
                startDate: now,
                expiryDate: newExpiry,
              },
            });
          } else {
            previousExpiry = membership.expiryDate ? new Date(membership.expiryDate) : null;
            if (membership.status === MembershipStatus.ACTIVE && previousExpiry && previousExpiry > now) {
              newExpiry = new Date(previousExpiry.getTime() + durationDays * 24 * 60 * 60 * 1000);
            } else {
              newExpiry = new Date(now.getTime() + durationDays * 24 * 60 * 60 * 1000);
            }
            membership = await tx.membership.update({
              where: { id: membership.id },
              data: { status: MembershipStatus.ACTIVE, expiryDate: newExpiry },
            });
          }

          const grant = await tx.membershipGrant.create({
            data: {
              userId: payment.userId,
              membershipId: membership.id,
              paymentId: payment.id,
              source: GrantSource.PAYMENT,
              planId: payment.planId,
              planNameSnapshot: payment.planNameSnapshot,
              pricePaiseSnapshot: payment.pricePaiseSnapshot,
              durationDaysSnapshot: payment.durationDaysSnapshot,
              previousExpiry,
              newExpiry,
              adminId: input.adminId,
              reason: `Manual payment verification via ${verification.verificationSource}`,
            },
          });

          const updatedPayment = await tx.payment.update({
            where: { id: payment.id },
            data: {
              status: PaymentStatus.SUCCESS,
              isMembershipApplied: true,
              membershipAppliedAt: now,
              verifiedAt: now,
              verifiedByAdminId: input.adminId,
              rejectionReason: null,
            },
          });

          if (
            payment.user.accountStatus === AccountStatus.PENDING_PAYMENT ||
            payment.user.accountStatus === AccountStatus.EXPIRED
          ) {
            await tx.user.update({
              where: { id: payment.userId },
              data: { accountStatus: AccountStatus.ACTIVE },
            });
          }

          await tx.adminAuditLog.create({
            data: {
              adminId: input.adminId,
              action: 'ADMIN_APPROVE_PAYMENT_RECONCILED',
              targetType: 'Payment',
              targetId: payment.id,
              previousValue: JSON.stringify({ status: payment.status }),
              newValue: JSON.stringify({
                status: PaymentStatus.SUCCESS,
                orderId: payment.orderId,
                amountPaise: payment.amountPaise,
                currency: payment.currency,
                recipient: maskPaymentRecipient(payment.upiIdUsed || ''),
                referenceFingerprint: paymentReferenceFingerprint(verification.canonicalReference),
                verificationSource: verification.verificationSource,
                actorSurface: input.actorSurface || 'SERVER_ADMIN',
                grantId: grant.id,
              }),
              reason: 'Admin independently confirmed the receiving-side transaction record',
            },
          });

          return {
            alreadyApplied: false,
            payment: updatedPayment,
            membership,
            grant,
          };
        });
      } catch (error: any) {
        if (isRetryableConcurrencyError(error)) {
          lastConcurrencyError = error;
          const latest = await deps.getPaymentByOrderId(input.orderId);
          if (latest?.isMembershipApplied) {
            return {
              alreadyApplied: true,
              paymentId: latest.id,
              orderId: latest.orderId,
              status: latest.status,
            };
          }
          if (attempt < 3) continue;
          throw {
            code: ErrorCodes.IDEMPOTENCY_CONFLICT,
            message: 'A concurrent payment decision changed this order or consumed the verified transaction. Refresh before trying again.',
          };
        }
        throw error;
      }
    }
    throw lastConcurrencyError;
  }

  static async rejectPayment(
    input: ManualPaymentRejectionInput,
    deps: ManualVerificationDependencies = defaultDependencies
  ) {
    let reason: string;
    try {
      reason = resolveManualRejectionReason(input.reasonCode);
    } catch (error: any) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: error?.message || 'Choose a supported rejection reason.' };
    }

    for (let attempt = 0; attempt < 4; attempt += 1) {
      try {
        return await deps.runSerializable(async (tx) => {
          const payment = await tx.payment.findUnique({ where: { orderId: input.orderId } });
          if (!payment) throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
          if (payment.isMembershipApplied || payment.status === PaymentStatus.SUCCESS) {
            throw { code: ErrorCodes.IDEMPOTENCY_CONFLICT, message: 'An approved payment cannot be rejected.' };
          }
          if (payment.status === PaymentStatus.FAILED) {
            return { alreadyRejected: true, payment };
          }

          const now = new Date();
          const updated = await tx.payment.update({
            where: { id: payment.id },
            data: {
              status: PaymentStatus.FAILED,
              rejectionReason: reason,
              verifiedByAdminId: input.adminId,
              verifiedAt: now,
            },
          });
          await tx.adminAuditLog.create({
            data: {
              adminId: input.adminId,
              action: 'ADMIN_REJECT_PAYMENT_RECONCILED',
              targetType: 'Payment',
              targetId: payment.id,
              previousValue: JSON.stringify({ status: payment.status }),
              newValue: JSON.stringify({
                status: PaymentStatus.FAILED,
                rejectionReasonCode: input.reasonCode.toUpperCase(),
                actorSurface: input.actorSurface || 'SERVER_ADMIN',
              }),
              reason,
            },
          });
          return { alreadyRejected: false, payment: updated };
        });
      } catch (error: any) {
        if (error?.code === 'P2034' && attempt < 3) continue;
        if (error?.code === 'P2034') {
          throw { code: ErrorCodes.IDEMPOTENCY_CONFLICT, message: 'A concurrent payment decision changed this order. Refresh before trying again.' };
        }
        throw error;
      }
    }
    throw { code: ErrorCodes.IDEMPOTENCY_CONFLICT, message: 'A concurrent payment decision changed this order.' };
  }
}
