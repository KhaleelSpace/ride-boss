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
        deviceFingerprint: body.deviceFingerprint,
        model: body.model,
        androidVersion: body.androidVersion,
      });

      return reply.send({
        success: true,
        data: device,
      });
    } catch (err: any) {
      return reply.status(403).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: err.message || 'Device registration failed',
          details: err.details,
        },
      });
    }
  }

  static async reportAppVersion(req: FastifyRequest, reply: FastifyReply) {
    try {
      const data = await DeviceService.reportAppVersion(
        (req as any).userSession,
        (req as any).currentDevice,
        req.body,
      );
      return reply.send({ success: true, data });
    } catch (err: any) {
      const unauthorized = err.code === ErrorCodes.DEVICE_NOT_AUTHORIZED;
      const validation = err instanceof Error && !(err as any).code;
      return reply.status(unauthorized ? 403 : validation ? 400 : 500).send({
        success: false,
        error: {
          code: unauthorized ? ErrorCodes.DEVICE_NOT_AUTHORIZED :
            validation ? ErrorCodes.VALIDATION_ERROR : ErrorCodes.INTERNAL_ERROR,
          message: unauthorized || validation ? err.message : 'Unable to save version report',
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
