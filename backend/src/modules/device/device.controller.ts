import { FastifyRequest, FastifyReply } from 'fastify';
import { DeviceService } from './device.service.js';
import { ErrorCodes } from '../../types/index.js';

export class DeviceController {
  static async registerDevice(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const body = req.body as any;

    if (!body || !body.installationUuid) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'installationUuid is required',
        },
      });
    }

    try {
      const device = await DeviceService.registerOrUpdateDevice({
        userId: session.sub,
        installationUuid: body.installationUuid,
        currentSessionId: session.sid,
        currentSessionDeviceId: session.deviceId,
        deviceFingerprint: body.deviceFingerprint,
        model: body.model,
        androidVersion: body.androidVersion,
        confirmSessionTakeover: body.confirmSessionTakeover === true,
        expectedActiveSessionIds: Array.isArray(body.expectedActiveSessionIds)
          ? body.expectedActiveSessionIds.filter((value: unknown): value is string => typeof value === 'string')
          : undefined,
        expectedActiveDeviceIds: Array.isArray(body.expectedActiveDeviceIds)
          ? body.expectedActiveDeviceIds.filter((value: unknown): value is string => typeof value === 'string')
          : undefined,
      });

      return reply.send({
        success: true,
        data: device,
      });
    } catch (err: any) {
      return reply.status(err.code === 'SESSION_TAKEOVER_REQUIRED' ? 409 : 403).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: err.message || 'Device registration failed',
          details: err.details,
        },
      });
    }
  }

  static async getDeviceStatus(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    try {
      const status = await DeviceService.getDeviceStatus(session.deviceId);
      return reply.send({
        success: true,
        data: status,
      });
    } catch (err: any) {
      return reply.status(404).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.DEVICE_NOT_FOUND,
          message: err.message || 'Device status inquiry failed',
        },
      });
    }
  }
}
