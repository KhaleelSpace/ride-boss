import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import { CryptoUtils } from '../../utils/crypto.js';
import { formatDisplayOrderId } from '../../utils/order-id.js';
import { phonePeProvider } from './phonepe.provider.js';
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
  userPhone?: string;
  redirectUrl?: string;
}

export class PaymentService {
  /**
   * Creates a new Payment Order and initiates PhonePe checkout
   */
  static async createOrder(input: CreateOrderInput) {
    const { userId, planId, userPhone, redirectUrl } = input;

    // 1. Fetch Plan from Database (Price & Duration are authoritative from DB only)
    const plan = await prisma.plan.findUnique({
      where: { id: planId },
    });

    if (!plan || !plan.isEnabled || plan.isArchived) {
      throw {
        code: ErrorCodes.INVALID_PLAN,
        message: 'Selected membership plan is invalid or no longer active',
      };
    }

    // Keep checkout idempotent from the customer's perspective.
    // A QR view/scan alone is not a payment event, so reuse one live order for the
    // selected plan and expire abandoned unsubmitted orders instead of piling up
    // many PENDING records.
    const liveCutoff = new Date(Date.now() - 5 * 60 * 1000);
    const reusableOrder = await prisma.payment.findFirst({
      where: {
        userId,
        planId,
        isArchived: false,
        isMembershipApplied: false,
        status: { in: [PaymentStatus.CREATED, PaymentStatus.PENDING, PaymentStatus.PROCESSING] },
      },
      orderBy: { createdAt: 'desc' },
    });

    if (reusableOrder && reusableOrder.createdAt >= liveCutoff) {
      const reusableAmountRupees = reusableOrder.amountPaise / 100;
      const reusableUpiId = reusableOrder.upiIdUsed || config.PAYMENT_UPI_ID || 'BHARATPE2U0J0T1J8G45363@unitype';
      return {
        orderId: reusableOrder.orderId,
        displayOrderId: formatDisplayOrderId(reusableOrder.orderId),
        amountPaise: reusableOrder.amountPaise,
        amountRupees: reusableAmountRupees,
        currency: reusableOrder.currency,
        planName: reusableOrder.planNameSnapshot,
        durationDays: reusableOrder.durationDaysSnapshot,
        provider: reusableOrder.provider,
        merchantDisplayRef: reusableUpiId,
        upiId: reusableUpiId,
        upiQrString: `upi://pay?pa=${reusableUpiId}&pn=${encodeURIComponent('Ride Boss Membership')}&am=${reusableAmountRupees}&cu=INR&tn=${encodeURIComponent('RideBoss-' + reusableOrder.orderId)}`,
        phonePeConfigured: reusableOrder.provider === 'PHONEPE',
        instructions: 'Complete this existing payment request. A new order was not created.',
      };
    }

    // Any older/unsubmitted QR attempts are no longer actionable. Preserve them
    // for audit, but mark them EXPIRED so they do not stay PENDING forever.
    await prisma.payment.updateMany({
      where: {
        userId,
        isArchived: false,
        isMembershipApplied: false,
        utr: null,
        status: { in: [PaymentStatus.CREATED, PaymentStatus.PENDING, PaymentStatus.PROCESSING] },
      },
      data: { status: PaymentStatus.EXPIRED },
    });

    // 2. Generate Unique Ride Boss Order ID
    const orderId = CryptoUtils.generateOrderId();

    // 3. Fetch AppConfig for active UPI ID & Payment Mode
    const appConfig = await prisma.appConfig.findUnique({ where: { id: 'singleton_config' } });
    const upiId = (appConfig as any)?.upiId || appConfig?.merchantDisplayRef || config.PAYMENT_UPI_ID || 'BHARATPE2U0J0T1J8G45363@unitype';
    const paymentMode = (appConfig as any)?.paymentMode || config.PAYMENT_MODE || 'UPI_MANUAL';

    // 4. Save initial Payment in Database with immutable price & duration snapshots
    const payment = await prisma.payment.create({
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
        provider: paymentMode,
        upiIdUsed: upiId,
        isMembershipApplied: false,
      },
    });

    const amountRupees = plan.pricePaise / 100;
    const upiQrString = `upi://pay?pa=${upiId}&pn=${encodeURIComponent('Ride Boss Membership')}&am=${amountRupees}&cu=INR&tn=${encodeURIComponent('RideBoss-' + orderId)}`;

    // If PhonePe credentials are fully provided and paymentMode is PHONEPE, attempt PhonePe Gateway checkout
    if (paymentMode === 'PHONEPE' && config.PHONEPE_MERCHANT_ID && config.PHONEPE_SALT_KEY) {
      try {
        const ppeResult = await phonePeProvider.createOrder({
          orderId,
          amountPaise: plan.pricePaise,
          userId,
          userPhone,
          callbackUrl: config.PHONEPE_CALLBACK_URL,
          redirectUrl,
        });

        return {
          orderId: payment.orderId,
          displayOrderId: formatDisplayOrderId(payment.orderId),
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
      } catch (err: any) {
        // Fallback to UPI manual response gracefully
      }
    }

    // Default UPI Manual Checkout Response
    return {
      orderId: payment.orderId,
      displayOrderId: formatDisplayOrderId(payment.orderId),
      amountPaise: payment.amountPaise,
      amountRupees,
      currency: payment.currency,
      planName: payment.planNameSnapshot,
      durationDays: payment.durationDaysSnapshot,
      provider: 'UPI_MANUAL',
      merchantDisplayRef: upiId,
      upiId,
      upiQrString,
      phonePeConfigured: false,
      instructions: (appConfig as any)?.paymentInstructions || `Pay ₹${amountRupees} to ${upiId} using any UPI app (GPay, PhonePe, Paytm) and submit the UTR / Ref Number for activation.`,
    };
  }

  /**
   * Driver submits UPI UTR / Transaction Reference for Admin Verification
   */
  static async submitUtr(params: { userId: string; orderId: string; utr: string }) {
    const { userId, orderId, utr } = params;
    // Trim spaces
    const cleanUtr = (utr || '').trim();

    // Accept reasonable UPI transaction/reference ID (alphanumeric, between 4 and 40 characters)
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

    // Duplicate UTR protection during submission across other orders
    const duplicatePayment = await prisma.payment.findFirst({
      where: {
        utr: cleanUtr,
        id: { not: payment.id },
        status: { in: [PaymentStatus.SUCCESS, PaymentStatus.PENDING] },
      },
    });

    if (duplicatePayment) {
      if (duplicatePayment.isMembershipApplied || duplicatePayment.status === PaymentStatus.SUCCESS) {
        throw {
          code: ErrorCodes.VALIDATION_ERROR,
          message: `Duplicate UTR detected: Transaction ID "${cleanUtr}" has already been approved for another payment.`,
        };
      } else {
        throw {
          code: ErrorCodes.VALIDATION_ERROR,
          message: `Duplicate UTR detected: Transaction ID "${cleanUtr}" is already submitted for another pending order.`,
        };
      }
    }

    const updated = await prisma.payment.update({
      where: { id: payment.id },
      data: {
        utr: cleanUtr,
        status: PaymentStatus.PENDING,
      },
    });

    return this.formatPaymentResponse(updated);
  }

  /**
   * Webhook Handler: Authenticates webhook and triggers atomic activation
   */
  static async handlePhonePeWebhook(rawBody: string, xVerifyHeader: string) {
    // 1. Verify webhook signature
    const isValid = phonePeProvider.verifyWebhook(rawBody, xVerifyHeader);
    if (!isValid) {
      throw { code: ErrorCodes.FORBIDDEN, message: 'Invalid PhonePe webhook signature' };
    }

    // 2. Parse payload safely
    const parsed = phonePeProvider.parseWebhookPayload(rawBody);

    // 3. Log webhook event for audit (without storing sensitive secrets)
    await prisma.paymentWebhookEvent.create({
      data: {
        provider: 'PHONEPE',
        orderId: parsed.orderId,
        eventType: `PAYMENT_${parsed.paymentState}`,
        processingResult: 'PROCESSING',
        payloadSummary: JSON.stringify({
          orderId: parsed.orderId,
          providerTxnId: parsed.providerTransactionId,
          amountPaise: parsed.amountPaise,
          state: parsed.paymentState,
        }),
      },
    });

    if (!parsed.orderId) {
      return { success: false, message: 'No order ID in webhook' };
    }

    // 4. Process payment status
    if (parsed.paymentState === 'COMPLETED') {
      const result = await this.applyVerifiedPaymentMembership({
        orderId: parsed.orderId,
        providerTransactionId: parsed.providerTransactionId,
        amountPaise: parsed.amountPaise,
      });
      return { success: true, message: 'Payment verified and membership applied', data: result };
    } else if (parsed.paymentState === 'FAILED') {
      await prisma.payment.updateMany({
        where: { orderId: parsed.orderId, isMembershipApplied: false },
        data: { status: PaymentStatus.FAILED },
      });
      return { success: true, message: 'Payment marked failed' };
    }

    return { success: true, message: 'Payment state recorded' };
  }

  /**
   * ATOMIC IDEMPOTENT MEMBERSHIP ACTIVATION TRANSACTION
   * Ensures that even if duplicate webhooks or concurrent requests arrive,
   * a single verified payment will add membership days EXACTLY ONCE.
   */
  static async applyVerifiedPaymentMembership(params: {
    orderId: string;
    providerTransactionId: string;
    amountPaise?: number;
  }) {
    const { orderId, providerTransactionId, amountPaise } = params;

    return await prisma.$transaction(async (tx) => {
      // 1. Lock/Fetch Payment
      const payment = await tx.payment.findUnique({
        where: { orderId },
        include: { user: true, plan: true },
      });

      if (!payment) {
        throw new Error(`Payment order not found: ${orderId}`);
      }

      // 2. IDEMPOTENCY CHECK: If already applied, return immediately without duplicate grant
      if (payment.isMembershipApplied) {
        return {
          alreadyApplied: true,
          paymentId: payment.id,
          orderId: payment.orderId,
          status: payment.status,
        };
      }

      // 3. Validate Amount
      if (amountPaise && payment.amountPaise !== amountPaise) {
        await tx.payment.update({
          where: { id: payment.id },
          data: { status: PaymentStatus.FAILED },
        });
        throw new Error(`Payment amount mismatch: expected ${payment.amountPaise}, got ${amountPaise}`);
      }

      const now = new Date();
      const durationDays = payment.durationDaysSnapshot;

      // 4. Find or Create User's Membership Record
      let membership = await tx.membership.findUnique({
        where: { userId: payment.userId },
      });

      let previousExpiry: Date | null = null;
      let newExpiry: Date;

      if (!membership) {
        // Brand new membership
        previousExpiry = null;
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
        // Renewal / Extension rule
        previousExpiry = membership.expiryDate ? new Date(membership.expiryDate) : null;

        if (membership.status === MembershipStatus.ACTIVE && previousExpiry && previousExpiry > now) {
          // User is currently ACTIVE: Extend existing expiration date
          newExpiry = new Date(previousExpiry.getTime() + durationDays * 24 * 60 * 60 * 1000);
        } else {
          // User is EXPIRED or INACTIVE: Start duration from right now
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

      // 5. Create Exactly ONE Immutable MembershipGrant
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
          reason: `Automatic activation for verified PhonePe payment ${orderId}`,
        },
      });

      // 6. Update Payment to SUCCESS and mark Membership Applied
      const updatedPayment = await tx.payment.update({
        where: { id: payment.id },
        data: {
          status: PaymentStatus.SUCCESS,
          providerTransactionId,
          isMembershipApplied: true,
          membershipAppliedAt: now,
          verifiedAt: now,
        },
      });

      // 7. Update User Account Status to ACTIVE if it was PENDING_PAYMENT or EXPIRED
      if (payment.user.accountStatus === AccountStatus.PENDING_PAYMENT || payment.user.accountStatus === AccountStatus.EXPIRED) {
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
    });
  }

  /**
   * Retrieves Payment Status for an order (with server-to-server fallback check)
   */
  static async getPaymentStatus(orderId: string, userId?: string) {
    const payment = await prisma.payment.findUnique({
      where: { orderId },
      include: {
        membershipGrant: true,
      },
    });

    if (!payment) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
    }

    if (userId && payment.userId !== userId) {
      throw { code: ErrorCodes.FORBIDDEN, message: 'Access denied to this payment record' };
    }

    // If payment is pending and not yet verified, attempt S2S status check with PhonePe
    if (payment.status === PaymentStatus.PENDING && !payment.isMembershipApplied) {
      try {
        const s2sResult = await phonePeProvider.checkOrderStatus(payment.orderId);
        if (s2sResult.paymentState === 'COMPLETED') {
          await this.applyVerifiedPaymentMembership({
            orderId: payment.orderId,
            providerTransactionId: s2sResult.providerTransactionId || `PPE_S2S_${Date.now()}`,
            amountPaise: s2sResult.amountPaise || payment.amountPaise,
          });

          // Reload updated payment
          const refreshed = await prisma.payment.findUnique({
            where: { orderId },
            include: { membershipGrant: true },
          });
          return this.formatPaymentResponse(refreshed!);
        } else if (s2sResult.paymentState === 'FAILED') {
          await prisma.payment.update({
            where: { id: payment.id },
            data: { status: PaymentStatus.FAILED },
          });
          payment.status = PaymentStatus.FAILED;
        }
      } catch {
        // S2S check error (transient network or sandbox state)
      }
    }

    return this.formatPaymentResponse(payment);
  }

  /**
   * Retrieves user payment history
   */
  static async getUserPaymentHistory(userId: string) {
    const payments = await prisma.payment.findMany({
      where: {
        userId,
        isArchived: false,
        OR: [
          { isMembershipApplied: true },
          { utr: { not: null } },
          { providerTransactionId: { not: null } },
        ],
      },
      orderBy: { createdAt: 'desc' },
      take: 20,
    });

    return payments.map(this.formatPaymentResponse);
  }

  private static formatPaymentResponse(p: any) {
    return {
      orderId: p.orderId,
      displayOrderId: formatDisplayOrderId(p.orderId),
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
      createdAtEpochMs: p.createdAt ? new Date(p.createdAt).getTime() : null,
      verifiedAt: p.verifiedAt,
    };
  }
}
