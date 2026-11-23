import { FastifyReply, FastifyRequest } from 'fastify';
import {
  MAX_USER_DATA_PAYLOAD_BYTES,
  USER_DATA_SCHEMA_VERSION,
  UserDataBackupConflictError,
  UserDataService,
} from './user-data.service.js';
import { ErrorCodes } from '../../types/index.js';

export class UserDataController {
  static async getBackup(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const backup = await UserDataService.getBackup(session.sub);

    return reply.send({
      success: true,
      data: UserDataService.serialize(backup),
    });
  }

  static async saveBackup(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const body = (req.body as any) || {};
    const schemaVersion = Number(body.schemaVersion);
    const payload = body.payload;

    if (
      !Number.isInteger(schemaVersion) ||
      schemaVersion < 1 ||
      schemaVersion > USER_DATA_SCHEMA_VERSION ||
      payload == null ||
      typeof payload !== 'object' ||
      Array.isArray(payload)
    ) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'A supported schemaVersion and object payload are required.',
        },
      });
    }

    const payloadBytes = Buffer.byteLength(JSON.stringify(payload), 'utf8');
    if (payloadBytes > MAX_USER_DATA_PAYLOAD_BYTES) {
      return reply.status(413).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'Ride Boss settings backup is too large.',
        },
      });
    }

    try {
      const backup = await UserDataService.saveBackup(
        session.sub,
        schemaVersion,
        payload,
        typeof body.expectedUpdatedAt === 'string' ? body.expectedUpdatedAt : undefined
      );
      return reply.send({
        success: true,
        data: UserDataService.serialize(backup),
      });
    } catch (error: any) {
      if (error instanceof UserDataBackupConflictError || error?.code === 'USER_DATA_SYNC_CONFLICT') {
        return reply.status(409).send({
          success: false,
          error: {
            code: 'USER_DATA_SYNC_CONFLICT',
            message: error.message || 'Ride Boss settings changed on another device. Your local changes were not uploaded.',
          },
        });
      }
      throw error;
    }
  }
}
