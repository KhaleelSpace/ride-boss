import { FastifyReply, FastifyRequest } from 'fastify';
import {
  MAX_USER_DATA_PAYLOAD_BYTES,
  USER_DATA_SCHEMA_VERSION,
  UserDataService,
} from './user-data.service.js';
import { ErrorCodes } from '../../types/index.js';

export class UserDataController {
  static async getBackup(req: FastifyRequest, reply: FastifyReply) {
    reply.header('Cache-Control', 'no-store');
    const session = (req as any).userSession;
    const backup = await UserDataService.getBackup(session.sub);

    return reply.send({
      success: true,
      data: UserDataService.serialize(backup),
      revision: backup?.revision ?? 0,
      versionedSyncEnabled: backup?.versionedSyncEnabled ?? false,
    });
  }

  static async saveBackup(req: FastifyRequest, reply: FastifyReply) {
    reply.header('Cache-Control', 'no-store');
    const session = (req as any).userSession;
    const body = (req.body as any) || {};
    const schemaVersion = Number(body.schemaVersion);
    const payload = body.payload;
    const expectedRevision = body.expectedRevision;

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
    if (
      expectedRevision !== undefined &&
      (!Number.isSafeInteger(expectedRevision) || expectedRevision < 0)
    ) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'expectedRevision must be a non-negative integer.',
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

    const result = await UserDataService.saveBackup(
      session.sub,
      schemaVersion,
      payload,
      expectedRevision
    );
    if (result.conflict) {
      const updateRequired = result.updateRequired === true;
      return reply.status(409).send({
        success: false,
        error: {
          code: updateRequired ? 'CLIENT_UPDATE_REQUIRED' : 'REVISION_CONFLICT',
          message: updateRequired
            ? 'This account now requires a revision-aware client. Update the Ride Boss app before syncing.'
            : 'The backup changed on another client. Fetch the latest snapshot before saving.',
        },
        data: UserDataService.serialize(result.backup),
        revision: result.backup?.revision ?? 0,
        versionedSyncEnabled: result.backup?.versionedSyncEnabled ?? false,
      });
    }
    return reply.send({
      success: true,
      data: UserDataService.serialize(result.backup),
      revision: result.backup?.revision ?? 0,
      versionedSyncEnabled: result.backup?.versionedSyncEnabled ?? false,
    });
  }
}
