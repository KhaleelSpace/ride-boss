import { FastifyReply, FastifyRequest } from 'fastify';
import { CustomerSyncService } from './customer-sync.service.js';
import { DeviceStatus, ErrorCodes } from '../../types/index.js';

function sendError(reply: FastifyReply, err: any) {
  const status = err?.code === ErrorCodes.VALIDATION_ERROR
    ? 400
    : err?.code === ErrorCodes.FORBIDDEN
    ? 403
    : 500;

  return reply.status(status).send({
    success: false,
    error: {
      code: err?.code || ErrorCodes.INTERNAL_ERROR,
      message: err?.message || 'Customer data sync failed',
    },
  });
}

export class CustomerSyncController {
  static async getState(req: FastifyRequest, reply: FastifyReply) {
    try {
      const session = (req as any).userSession;
      const data = await CustomerSyncService.getState(session.sub);
      return reply.send({ success: true, data });
    } catch (err: any) {
      return sendError(reply, err);
    }
  }

  static async putState(req: FastifyRequest, reply: FastifyReply) {
    try {
      const session = (req as any).userSession;
      const currentDevice = (req as any).currentDevice;
      const data = await CustomerSyncService.putState(
        session.sub,
        currentDevice?.id || session.deviceId,
        (req.body as any) || {}
      );
      return reply.send({ success: true, data });
    } catch (err: any) {
      return sendError(reply, err);
    }
  }

  static async getHistory(req: FastifyRequest, reply: FastifyReply) {
    try {
      const session = (req as any).userSession;
      const query = (req.query as any) || {};
      const limit = query.limit === undefined ? undefined : Number(query.limit);
      const data = await CustomerSyncService.getHistory(session.sub, limit);
      return reply.send({ success: true, data });
    } catch (err: any) {
      return sendError(reply, err);
    }
  }

  static async putHistory(req: FastifyRequest, reply: FastifyReply) {
    try {
      const session = (req as any).userSession;
      const currentDevice = (req as any).currentDevice;

      // Ride history is evidence produced by the customer's actual authorized device.
      // A trusted Admin Test Device may read it, but must never upload/forge it.
      if (currentDevice?.status === DeviceStatus.ADMIN_TEST_DEVICE) {
        return reply.status(403).send({
          success: false,
          error: {
            code: ErrorCodes.FORBIDDEN,
            message: 'Admin Test Device sessions cannot upload customer ride history.',
          },
        });
      }

      const body = (req.body as any) || {};
      const data = await CustomerSyncService.upsertHistory(session.sub, body.entries);
      return reply.send({ success: true, data });
    } catch (err: any) {
      return sendError(reply, err);
    }
  }
}
