import { FastifyReply, FastifyRequest } from 'fastify';
import { AdminService } from '../admin/admin.service.js';
import { ErrorCodes } from '../../types/index.js';
import { ManualPaymentVerificationService } from './manual-payment-verification.service.js';

function manualApprovalStatus(error: any): number {
  if (error?.code === ErrorCodes.NOT_FOUND) return 404;
  if (error?.code === ErrorCodes.IDEMPOTENCY_CONFLICT) return 409;
  return 400;
}

export class ManualPaymentVerificationController {
  static async getPayments(req: FastifyRequest, reply: FastifyReply) {
    const query = req.query as any;
    const page = await AdminService.getPayments({
      status: query.status,
      search: query.search,
      page: query.page ? parseInt(query.page) : 1,
      limit: query.limit ? parseInt(query.limit) : 20,
    });
    const enriched = await ManualPaymentVerificationService.enrichPaymentPage(page);
    return reply.send({ success: true, data: enriched });
  }

  static async getReconciliation(req: FastifyRequest, reply: FastifyReply) {
    const { orderId } = req.params as { orderId: string };
    try {
      const details = await ManualPaymentVerificationService.getReconciliation(orderId);
      return reply.send({ success: true, data: details });
    } catch (error: any) {
      return reply.status(manualApprovalStatus(error)).send({
        success: false,
        error: {
          code: error?.code || ErrorCodes.VALIDATION_ERROR,
          message: error?.message || 'Unable to load payment reconciliation details.',
        },
      });
    }
  }

  static async approvePayment(req: FastifyRequest, reply: FastifyReply) {
    const admin = (req as any).adminSession;
    const { orderId } = req.params as { orderId: string };
    const body = (req.body as any) || {};

    try {
      const result = await ManualPaymentVerificationService.approvePayment({
        adminId: admin.sub,
        orderId,
        verifiedReference: String(body.verifiedReference || '').trim(),
        verifiedAmountPaise: Number(body.verifiedAmountPaise),
        verifiedCurrency: String(body.verifiedCurrency || '').trim(),
        verifiedRecipient: String(body.verifiedRecipient || '').trim(),
        verifiedOrderId: String(body.verifiedOrderId || '').trim(),
        merchantRecordConfirmed: body.merchantRecordConfirmed === true,
        verificationSource: String(body.verificationSource || '').trim(),
        reason: typeof body.reason === 'string' ? body.reason.trim() : undefined,
      });
      return reply.send({ success: true, data: result });
    } catch (error: any) {
      return reply.status(manualApprovalStatus(error)).send({
        success: false,
        error: {
          code: error?.code || ErrorCodes.VALIDATION_ERROR,
          message:
            error?.message ||
            'Payment remains unverified. Independently reconcile the merchant/bank transaction before approval.',
        },
      });
    }
  }
}
