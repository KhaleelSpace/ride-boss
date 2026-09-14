import { FastifyRequest, FastifyReply } from 'fastify';
import { PaymentService } from './payment.service.js';
import { ErrorCodes } from '../../types/index.js';

export class PaymentController {
  static async createOrder(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const body = req.body as any;

    if (!body || !body.planId || !body.idempotencyKey) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'planId and idempotencyKey are required',
        },
      });
    }

    try {
      const order = await PaymentService.createOrder({
        userId: session.sub,
        deviceId: session.deviceId,
        planId: body.planId,
        idempotencyKey: body.idempotencyKey,
        userPhone: body.userPhone,
        redirectUrl: body.redirectUrl,
      });

      return reply.send({
        success: true,
        data: order,
      });
    } catch (err: any) {
      const statusCode = err.code === ErrorCodes.IDEMPOTENCY_CONFLICT
        ? 409
        : err.code === ErrorCodes.INVALID_PLAN || err.code === ErrorCodes.VALIDATION_ERROR
          ? 400
          : 500;
      return reply.status(statusCode).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Failed to create payment order',
        },
      });
    }
  }

  static async getPaymentStatus(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const { orderId } = req.params as { orderId: string };

    if (!orderId) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'orderId is required',
        },
      });
    }

    try {
      const status = await PaymentService.getPaymentStatus(orderId, session.sub);
      return reply.send({
        success: true,
        data: status,
      });
    } catch (err: any) {
      return reply.status(err.code === ErrorCodes.NOT_FOUND ? 404 : 403).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Failed to retrieve payment status',
        },
      });
    }
  }

  static async getPaymentHistory(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const history = await PaymentService.getUserPaymentHistory(session.sub);
    return reply.send({
      success: true,
      data: history,
    });
  }

  static async submitUtr(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const { orderId } = req.params as { orderId: string };
    const body = (req.body as any) || {};

    if (!orderId || !body.utr) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'orderId and utr are required',
        },
      });
    }

    try {
      const status = await PaymentService.submitUtr({
        userId: session.sub,
        orderId,
        utr: body.utr,
      });
      return reply.send({
        success: true,
        data: status,
      });
    } catch (err: any) {
      return reply.status(err.code === ErrorCodes.NOT_FOUND ? 404 : 400).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Failed to submit payment UTR',
        },
      });
    }
  }

  static async handleWebhook(req: FastifyRequest, reply: FastifyReply) {
    const rawBody = typeof req.body === 'string' ? req.body : JSON.stringify(req.body);
    const xVerifyHeader = (req.headers['x-verify'] as string) || '';

    try {
      const result = await PaymentService.handlePhonePeWebhook(rawBody, xVerifyHeader);
      return reply.send(result);
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Webhook processing failed',
        },
      });
    }
  }
}
