import { Prisma } from '@prisma/client';
import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import { CryptoUtils } from '../../utils/crypto.js';
import { phonePeProvider } from './phonepe.provider.js';
import {
  isAuthoritativeProviderCompletion,
  normalizePaymentReference,
  paymentReferenceFingerprint,
} from './payment-verification.policy.js';
import {
  PaymentStatus,
  MembershipStatus,
  GrantSource,
  AccountStatus,
  ErrorCodes,
} from '../../types/index.js';

export interface CreateOrderInput {
  userId: string;
  deviceId: string;
  planId: string;
  idempotencyKey: string;
  userPhone?: string;
  redirectUrl?: string;
}

const CREATE_ORDER_KEY_PATTERN = /^[A-Za-z0-9._:-]{16,128}$/;

function normalizeCreateOrderKey(value: string): string {
  const normalized = String(value || '').trim();
  if (!CREATE_ORDER_KEY_PATTERN.test(normalized)) {
    throw {
      code: ErrorCodes.VALIDATION_ERROR,
      message: 'A valid checkout idempotency key is required',
    };
  }
  return normalized;
}

function createIntentFingerprint(input: CreateOrderInput, normalizedPlanId: string): string {
  return CryptoUtils.hashToken(JSON.stringify({
    planId: normalizedPlanId,
    deviceId: String(input.deviceId || '').trim(),
    userPhone: String(input.userPhone || '').trim(),
    redirectUrl: String(input.redirectUrl || '').trim(),
  }));
}

function restoreCreateOrderResponse(payment: any, intentFingerprint: string) {
  if (payment.createIntentFingerprint !== intentFingerprint) {
    throw {
      code: ErrorCodes.IDEMPOTENCY_CONFLICT,
      message: 'This checkout idempotency key was already used for different request details.',
    };
  }
  if (!payment.createResponseJson) {
    throw {
      code: ErrorCodes.INTERNAL_ERROR,
      message: 'The existing checkout order is incomplete. Please retry shortly.',
    };
  }

  try {
    const response = JSON.parse(payment.createResponseJson);
    if (!response || response.orderId !== payment.orderId) throw new Error('order mismatch');
    return response;
  } catch {
    throw {
      code: ErrorCodes.INTERNAL_ERROR,
      message: 'The existing checkout response could not be restored safely.',
    };
  }
}

export class PaymentService {
  /**
   * Creates a new Payment Order. Price and membership duration always come
   * from the server-side Plan row, never from Android input. A user-scoped DB
   * uniqueness constraint makes the request idempotency key safe across
   * retries, concurrency and multiple backend instances.
   */
  static async createOrder(input: CreateOrderInput) {
    const userId = input.userId;
    const planId = String(input.planId || '').trim();
    const userPhone = input.userPhone?.trim();
    const redirectUrl = input.redirectUrl?.trim();
    const idempotencyKey = normalizeCreateOrderKey(input.idempotencyKey);
    const intentFingerprint = createIntentFingerprint(input, planId);

    const existing = await prisma.payment.findFirst({
      where: { userId, createIdempotencyKey: idempotencyKey },
    });
    if (existing) return restoreCreateOrderResponse(existing, intentFingerprint);

    try {
      return await prisma.$transaction(async (tx) => {
        const transactionExisting = await tx.payment.findFirst({
          where: { userId, createIdempotencyKey: idempotencyKey },
        });
        if (transactionExisting) {
          return restoreCreateOrderResponse(transactionExisting, intentFingerprint);
        }

        const plan = await tx.plan.findUnique({ where: { id: planId } });
        if (!plan || !plan.isEnabled || plan.isArchived) {
          throw {
            code: ErrorCodes.INVALID_PLAN,
            message: 'Selected membership plan is invalid or no longer active',
          };
        }

        const orderId = CryptoUtils.generateOrderId();
        const appConfig = await tx.appConfig.findUnique({ where: { id: 'singleton_config' } });
        const externalPaymentHandoffEnabled = config.PAYMENT_EXTERNAL_HANDOFF_ENABLED;
        const upiId = externalPaymentHandoffEnabled
          ? (
              (appConfig as any)?.upiId ||
              appConfig?.merchantDisplayRef ||
              config.PAYMENT_UPI_ID ||
              'BHARATPE2U0J0T1J8G45363@unitype'
            )
          : '';
        const configuredMode = (appConfig as any)?.paymentMode || config.PAYMENT_MODE || 'UPI_MANUAL';
        const usePhonePeGateway = externalPaymentHandoffEnabled && configuredMode === 'PHONEPE' && phonePeProvider.isConfigured();
        const initialProvider = usePhonePeGateway ? 'PHONEPE' : 'UPI_MANUAL';

        let payment = await tx.payment.create({
          data: {
            orderId,
            userId,
            planId: plan.id,
            amountPaise: plan.pricePaise,
            currency: 'INR',
            planNameSnapshot: plan.name,
            pricePaiseSnapshot: plan.pricePaise,
            durationDaysSnapshot: plan.durationDays,
            status: PaymentStatus.PENDING,
            provider: initialProvider,
            upiIdUsed: externalPaymentHandoffEnabled ? upiId : null,
            isMembershipApplied: false,
            createIdempotencyKey: idempotencyKey,
            createIntentFingerprint: intentFingerprint,
          },
        });

        const amountRupees = plan.pricePaise / 100;
        const upiQrString = externalPaymentHandoffEnabled
          ? `upi://pay?pa=${upiId}&pn=${encodeURIComponent('Ride Boss Membership')}&am=${amountRupees}&cu=INR&tn=${encodeURIComponent('RideBoss-' + orderId)}`
          : null;
        let response: any = null;

        if (usePhonePeGateway) {
          try {
            const ppeResult = await phonePeProvider.createOrder({
              orderId,
              amountPaise: plan.pricePaise,
              userId,
              userPhone,
              callbackUrl: config.PHONEPE_CALLBACK_URL,
              redirectUrl,
            });

            response = {
              orderId: payment.orderId,
              amountPaise: payment.amountPaise,
              amountRupees: payment.amountPaise / 100,
              currency: payment.currency,
              planName: payment.planNameSnapshot,
              durationDays: payment.durationDaysSnapshot,
              provider: 'PHONEPE',
              providerOrderId: ppeResult.providerOrderId,
              redirectUrl: ppeResult.redirectUrl,
              instrumentResponse: ppeResult.instrumentResponse,
              merchantDisplayRef: upiId,
              upiId,
              upiQrString,
              phonePeConfigured: true,
            };
          } catch {
            // Gateway initiation failed. Fall back to a manual UPI order, but keep
            // the DB provider truthful so it can never be auto-verified as PhonePe.
            payment = await tx.payment.update({
              where: { id: payment.id },
              data: { provider: 'UPI_MANUAL' },
            });
          }
        }

        if (!response) {
          response = {
            orderId: payment.orderId,
            amountPaise: payment.amountPaise,
            amountRupees,
            currency: payment.currency,
            planName: payment.planNameSnapshot,
            durationDays: payment.durationDaysSnapshot,
            provider: 'UPI_MANUAL',
            merchantDisplayRef: externalPaymentHandoffEnabled ? upiId : 'STAGING_PAYMENT_DISABLED',
            upiId: externalPaymentHandoffEnabled ? upiId : '',
            upiQrString,
            phonePeConfigured: false,
            instructions: externalPaymentHandoffEnabled
              ? (
                  (appConfig as any)?.paymentInstructions ||
                  `Pay ₹${amountRupees} to ${upiId} using any UPI app and submit the reference for independent admin verification.`
                )
              : 'External payment handoff is disabled in this environment. Use isolated synthetic payment records for admin-flow testing.',
          };
        }

        await tx.payment.update({
          where: { id: payment.id },
          data: { createResponseJson: JSON.stringify(response) },
        });
        return response;
      });
    } catch (error: any) {
      // Concurrent requests can both observe no row before one wins the unique
      // (userId, createIdempotencyKey) insert. The loser returns that committed
      // winner instead of creating another order.
      if (error?.code === 'P2002') {
        const winner = await prisma.payment.findFirst({
          where: { userId, createIdempotencyKey: idempotencyKey },
        });
        if (winner) return restoreCreateOrderResponse(winner, intentFingerprint);
      }
      throw error;
    }
  }

  /**
   * A submitted UTR/reference is only a claim. It never grants membership.
   * Multiple unverified orders may claim the same reference so a malicious
   * early claim cannot permanently reserve a legitimate payer's reference.
   */
  static async submitUtr(params: { userId: string; orderId: string; utr: string }) {
    const { userId, orderId, utr } = params;
    const cleanUtr = normalizePaymentReference(utr);

    if (!cleanUtr || cleanUtr.length < 4 || cleanUtr.length > 40) {
      throw {
        code: ErrorCodes.VALIDATION_ERROR,
        message: 'Please enter a valid UPI Reference / UTR / Transaction ID (4 to 40 characters)',
      };
    }

    const payment = await prisma.payment.findUnique({
      where: { orderId },
      include: { user: true, plan: true },
    });

    if (!payment) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
    }
    if (payment.userId !== userId) {
      throw { code: ErrorCodes.FORBIDDEN, message: 'Access denied to this payment order' };
    }
    if (payment.isMembershipApplied) {
      return this.formatPaymentResponse(payment);
    }

    const alreadyVerifiedElsewhere = await prisma.payment.findFirst({
      where: {
        providerTransactionId: cleanUtr,
        isMembershipApplied: true,
        id: { not: payment.id },
      },
      select: { id: true },
    });
    if (alreadyVerifiedElsewhere) {
      throw {
        code: ErrorCodes.VALIDATION_ERROR,
        message: 'That payment reference is already attached to a verified payment.',
      };
    }

    const updated = await prisma.payment.update({
      where: { id: payment.id },
      data: {
        utr: cleanUtr,
        status: PaymentStatus.PENDING,
      },
    });

    await prisma.paymentWebhookEvent.create({
      data: {
        provider: 'UPI_MANUAL',
        orderId: payment.orderId,
        paymentId: payment.id,
        eventType: 'UTR_CLAIM_SUBMITTED',
        processingResult: 'AWAITING_VERIFICATION',
        payloadSummary: JSON.stringify({
          orderId: payment.orderId,
          referenceFingerprint: paymentReferenceFingerprint(cleanUtr),
        }),
      },
    });

    return this.formatPaymentResponse(updated);
  }

  /**
   * Signed PhonePe gateway callback. A valid signature alone is not enough:
   * order, provider, exact amount and a real provider transaction ID must all
   * match before membership can be granted.
   */
  static async handlePhonePeWebhook(rawBody: string, xVerifyHeader: string) {
    if (!phonePeProvider.verifyWebhook(rawBody, xVerifyHeader)) {
      throw { code: ErrorCodes.FORBIDDEN, message: 'Invalid PhonePe webhook signature' };
    }

    const parsed = phonePeProvider.parseWebhookPayload(rawBody);
    const reference = normalizePaymentReference(parsed.providerTransactionId);
    const payment = parsed.orderId
      ? await prisma.payment.findUnique({ where: { orderId: parsed.orderId } })
      : null;

    const event = await prisma.paymentWebhookEvent.create({
      data: {
        provider: 'PHONEPE',
        orderId: parsed.orderId || null,
        paymentId: payment?.id || null,
        eventType: `PAYMENT_${parsed.paymentState}`,
        processingResult: 'RECEIVED',
        payloadSummary: JSON.stringify({
          orderId: parsed.orderId || null,
          amountPaise: parsed.amountPaise || null,
          state: parsed.paymentState,
          referenceFingerprint: reference ? paymentReferenceFingerprint(reference) : null,
        }),
      },
    });

    if (!payment || payment.provider !== 'PHONEPE') {
      await prisma.paymentWebhookEvent.update({
        where: { id: event.id },
        data: { processingResult: 'UNVERIFIED_ORDER' },
      });
      return {
        success: true,
        message: 'Webhook recorded; no eligible PhonePe order was verified.',
      };
    }

    if (parsed.paymentState === 'COMPLETED') {
      if (!isAuthoritativeProviderCompletion(parsed, payment.amountPaise)) {
        await prisma.paymentWebhookEvent.update({
          where: { id: event.id },
          data: { processingResult: 'UNVERIFIED_DETAILS' },
        });
        return {
          success: true,
          message: 'Webhook recorded but payment details were insufficient or mismatched; membership was not granted.',
        };
      }

      const result = await this.applyVerifiedPaymentMembership({
        orderId: payment.orderId,
        providerTransactionId: reference,
        amountPaise: parsed.amountPaise,
      });
      await prisma.paymentWebhookEvent.update({
        where: { id: event.id },
        data: { processingResult: result.alreadyApplied ? 'IDEMPOTENT_REPLAY' : 'MEMBERSHIP_APPLIED' },
      });
      return { success: true, message: 'Payment verified and membership applied', data: result };
    }

    if (parsed.paymentState === 'FAILED') {
      if (!payment.isMembershipApplied) {
        await prisma.payment.update({
          where: { id: payment.id },
          data: { status: PaymentStatus.FAILED },
        });
      }
      await prisma.paymentWebhookEvent.update({
        where: { id: event.id },
        data: { processingResult: 'FAILED_RECORDED' },
      });
      return { success: true, message: 'Provider failure recorded' };
    }

    await prisma.paymentWebhookEvent.update({
      where: { id: event.id },
      data: { processingResult: 'PENDING' },
    });
    return { success: true, message: 'Payment remains pending' };
  }

  /**
   * Gateway-only, atomic and idempotent activation. A client-submitted UTR can
   * never call this path. The provider reference and exact amount must come
   * from authoritative PhonePe evidence.
   */
  static async applyVerifiedPaymentMembership(params: {
    orderId: string;
    providerTransactionId: string;
    amountPaise: number;
  }) {
    const providerTransactionId = normalizePaymentReference(params.providerTransactionId);
    if (!providerTransactionId || !Number.isInteger(params.amountPaise)) {
      throw {
        code: ErrorCodes.VALIDATION_ERROR,
        message: 'Provider verification is incomplete; membership remains unverified.',
      };
    }

    try {
      return await prisma.$transaction(
        async (tx) => {
          const payment = await tx.payment.findUnique({
            where: { orderId: params.orderId },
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
          if (payment.provider !== 'PHONEPE') {
            throw {
              code: ErrorCodes.VALIDATION_ERROR,
              message: 'Manual UPI orders cannot be auto-approved by the PhonePe provider path.',
            };
          }
          if (payment.amountPaise !== params.amountPaise) {
            throw {
              code: ErrorCodes.VALIDATION_ERROR,
              message: 'Provider amount does not match the expected order amount; membership remains unverified.',
            };
          }

          const usedElsewhere = await tx.payment.findFirst({
            where: {
              providerTransactionId,
              id: { not: payment.id },
              isMembershipApplied: true,
            },
            select: { id: true },
          });
          if (usedElsewhere) {
            throw {
              code: ErrorCodes.IDEMPOTENCY_CONFLICT,
              message: 'This provider transaction has already been used for another membership payment.',
            };
          }

          const now = new Date();

          // Claim the provider transaction ID before changing membership. The
          // UNIQUE constraint on Payment.providerTransactionId protects across
          // accounts/orders even if approvals race concurrently.
          await tx.payment.update({
            where: { id: payment.id },
            data: {
              status: PaymentStatus.PROCESSING,
              providerTransactionId,
              verifiedAt: now,
            },
          });

          const durationDays = payment.durationDaysSnapshot;
          let membership = await tx.membership.findUnique({
            where: { userId: payment.userId },
          });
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
              data: {
                status: MembershipStatus.ACTIVE,
                expiryDate: newExpiry,
              },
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
              reason: `Automatic activation for verified PhonePe order ${payment.orderId}`,
            },
          });

          const updatedPayment = await tx.payment.update({
            where: { id: payment.id },
            data: {
              status: PaymentStatus.SUCCESS,
              isMembershipApplied: true,
              membershipAppliedAt: now,
              verifiedAt: now,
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

          return {
            alreadyApplied: false,
            payment: updatedPayment,
            membership,
            grant,
          };
        },
        { isolationLevel: Prisma.TransactionIsolationLevel.Serializable }
      );
    } catch (error: any) {
      if (error?.code === 'P2002' || error?.code === 'P2034') {
        const latest = await prisma.payment.findUnique({ where: { orderId: params.orderId } });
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
          message: 'A concurrent verification already consumed this provider transaction. Refresh payment status.',
        };
      }
      throw error;
    }
  }

  /**
   * Retrieves payment status. Manual UPI orders remain pending until an
   * authorised admin independently reconciles them. Only a configured PhonePe
   * gateway order can be automatically verified through S2S status evidence.
   */
  static async getPaymentStatus(orderId: string, userId?: string) {
    let payment = await prisma.payment.findUnique({
      where: { orderId },
      include: { membershipGrant: true },
    });

    if (!payment) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
    }
    if (userId && payment.userId !== userId) {
      throw { code: ErrorCodes.FORBIDDEN, message: 'Access denied to this payment record' };
    }

    if (
      payment.provider === 'PHONEPE' &&
      payment.status === PaymentStatus.PENDING &&
      !payment.isMembershipApplied
    ) {
      try {
        const s2sResult = await phonePeProvider.checkOrderStatus(payment.orderId);
        if (
          s2sResult.paymentState === 'COMPLETED' &&
          isAuthoritativeProviderCompletion(s2sResult, payment.amountPaise)
        ) {
          await this.applyVerifiedPaymentMembership({
            orderId: payment.orderId,
            providerTransactionId: normalizePaymentReference(s2sResult.providerTransactionId),
            amountPaise: Number(s2sResult.amountPaise),
          });
          payment = await prisma.payment.findUnique({
            where: { orderId },
            include: { membershipGrant: true },
          }) as any;
        } else if (s2sResult.paymentState === 'FAILED') {
          payment = await prisma.payment.update({
            where: { id: payment.id },
            data: { status: PaymentStatus.FAILED },
            include: { membershipGrant: true },
          }) as any;
        }
      } catch {
        // Provider unavailable/mismatched: leave the payment unverified/pending.
      }
    }

    return this.formatPaymentResponse(payment);
  }

  static async getUserPaymentHistory(userId: string) {
    const payments = await prisma.payment.findMany({
      where: { userId },
      orderBy: { createdAt: 'desc' },
      take: 20,
    });

    return payments.map(this.formatPaymentResponse);
  }

  private static formatPaymentResponse(p: any) {
    return {
      orderId: p.orderId,
      planId: p.planId,
      amountPaise: p.amountPaise,
      amountRupees: p.amountPaise / 100,
      currency: p.currency,
      planName: p.planNameSnapshot,
      durationDays: p.durationDaysSnapshot,
      status: p.status,
      provider: p.provider,
      providerTransactionId: p.providerTransactionId,
      utr: p.utr,
      upiIdUsed: p.upiIdUsed,
      rejectionReason: p.rejectionReason,
      isMembershipApplied: p.isMembershipApplied,
      membershipAppliedAt: p.membershipAppliedAt,
      createdAt: p.createdAt,
      verifiedAt: p.verifiedAt,
    };
  }
}
