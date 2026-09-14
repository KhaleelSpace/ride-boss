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
  validateManualVerificationAttestation,
} from './payment-verification.policy.js';

export interface ManualPaymentApprovalInput extends ManualVerificationAttestation {
  adminId: string;
  orderId: string;
  reason?: string;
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
      expectedPaymentNote: `RideBoss-${payment.orderId}`,
      planName: payment.planNameSnapshot,
      durationDays: payment.durationDaysSnapshot,
      provider: payment.provider,
      status: payment.status,
      isMembershipApplied: payment.isMembershipApplied,
      createdAt: payment.createdAt,
      user: payment.user,
      instructions: [
        'Treat the submitted reference as an unverified claim.',
        'Independently locate the incoming transaction in the merchant app or bank record.',
        'Match this exact order, amount, currency, recipient, and reference before approving.',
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
      },
    });
    const byId = new Map(rows.map((row) => [row.id, row]));

    return {
      ...page,
      payments: page.payments.map((payment: any) => {
        const row = byId.get(payment.id);
        return {
          ...payment,
          currency: row?.currency || 'INR',
          recipientUpiId: row?.upiIdUsed || '',
          expectedPaymentNote: row?.orderId ? `RideBoss-${row.orderId}` : '',
          manualVerificationRequired: payment.provider !== 'PHONEPE',
        };
      }),
    };
  }

  static async approvePayment(
    input: ManualPaymentApprovalInput,
    deps: ManualVerificationDependencies = defaultDependencies
  ) {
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
            message: 'PhonePe gateway orders must be verified by the signed provider webhook or server-to-server status check.',
          };
        }
        if ([PaymentStatus.CANCELLED, PaymentStatus.EXPIRED].includes(payment.status as PaymentStatus)) {
          throw {
            code: ErrorCodes.VALIDATION_ERROR,
            message: 'This payment order is not eligible for manual approval.',
          };
        }

        const expected = {
          orderId: payment.orderId,
          amountPaise: payment.amountPaise,
          currency: payment.currency,
          recipient: payment.upiIdUsed || '',
          claimedReference: payment.utr,
        };

        let verification;
        try {
          verification = validateManualVerificationAttestation(expected, input);
        } catch (error: any) {
          throw {
            code: ErrorCodes.VALIDATION_ERROR,
            message: error?.message || 'Manual payment reconciliation failed.',
          };
        }

        const alreadyConsumed = await tx.payment.findFirst({
          where: {
            providerTransactionId: verification.reference,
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

        // Claim the verified provider reference inside the same serializable transaction.
        // providerTransactionId is UNIQUE in Prisma, so concurrent approvals cannot consume
        // the same verified incoming payment across different orders/accounts.
        await tx.payment.update({
          where: { id: payment.id },
          data: {
            providerTransactionId: verification.reference,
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

        // MembershipGrant.paymentId is UNIQUE, providing a second exactly-once guard.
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
            reason: input.reason || `Manual payment verification via ${verification.verificationSource}`,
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
              referenceFingerprint: paymentReferenceFingerprint(verification.reference),
              verificationSource: verification.verificationSource,
              grantId: grant.id,
            }),
            reason: input.reason || 'Admin independently reconciled merchant/bank transaction record',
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
      if (error?.code === 'P2002' || error?.code === 'P2034') {
        const latest = await deps.getPaymentByOrderId(input.orderId);
        if (latest?.isMembershipApplied) {
          return {
            alreadyApplied: true,
            paymentId: latest.id,
            orderId: latest.orderId,
            status: latest.status,
          };
        }
        throw {
          code: ErrorCodes.IDEMPOTENCY_CONFLICT,
          message: 'Another approval already consumed this verified incoming transaction. Refresh and reconcile again.',
        };
      }
      throw error;
    }
  }
}
