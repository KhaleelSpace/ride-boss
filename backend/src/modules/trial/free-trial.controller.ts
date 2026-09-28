import { FastifyReply, FastifyRequest } from 'fastify';
import { ErrorCodes } from '../../types/index.js';
import { FreeTrialService } from './free-trial.service.js';

export class FreeTrialController {
  static async getStatus(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;

    try {
      const status = await FreeTrialService.getStatus(session.sub, session.deviceId);
      return reply.send({ success: true, data: status });
    } catch (err: any) {
      return reply.status(err.code === ErrorCodes.NOT_FOUND ? 404 : 400).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Failed to load free trial status',
          details: err.details,
        },
      });
    }
  }

  static async start(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;

    try {
      const result = await FreeTrialService.start(session.sub, session.deviceId);
      return reply.send({ success: true, data: result });
    } catch (err: any) {
      const statusCode =
        err.code === ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE
          ? 409
          : err.code === ErrorCodes.NOT_FOUND
          ? 404
          : 400;

      return reply.status(statusCode).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Failed to start free trial',
          details: err.details,
        },
      });
    }
  }
}
