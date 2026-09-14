import { FastifyReply, FastifyRequest } from 'fastify';
import { ErrorCodes } from '../types/index.js';
import { looksLikePaidRecoveryGrant } from '../modules/payment/payment-verification.policy.js';

export async function preventPaymentRecoveryGrant(req: FastifyRequest, reply: FastifyReply) {
  const body = (req.body as any) || {};
  if (looksLikePaidRecoveryGrant(body.source, body.reason)) {
    return reply.status(400).send({
      success: false,
      error: {
        code: ErrorCodes.VALIDATION_ERROR,
        message:
          'Administrative membership grants cannot be used as payment recovery. ' +
          'Use the payment order reconciliation and approval flow so the incoming payment can be verified exactly once.',
      },
    });
  }
}
