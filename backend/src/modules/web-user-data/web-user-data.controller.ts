import { FastifyReply, FastifyRequest } from 'fastify';
import { verifyWebSessionContext } from '../../middleware/web-auth.middleware.js';
import { ErrorCodes } from '../../types/index.js';
import {
  MAX_USER_DATA_PAYLOAD_BYTES,
  USER_DATA_SCHEMA_VERSION,
  UserDataService,
} from '../user-data/user-data.service.js';

export class WebUserDataController {
  static async getBackup(req: FastifyRequest, reply: FastifyReply) {
    reply.header('Cache-Control', 'no-store');
    const auth = verifyWebSessionContext(req);
    const backup = await UserDataService.getBackup(auth.session.userId);
    return reply.send({
      success: true,
      data: UserDataService.serialize(backup),
      revision: backup?.revision ?? 0,
      versionedSyncEnabled: backup?.versionedSyncEnabled ?? false,
    });
  }

  static async saveBackup(req: FastifyRequest, reply: FastifyReply) {
    reply.header('Cache-Control', 'no-store');
    const auth = verifyWebSessionContext(req);
    const body = (req.body as Record<string, unknown> | null) ?? {};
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
    if (!Number.isSafeInteger(expectedRevision) || (expectedRevision as number) < 0) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'A non-negative expectedRevision is required.',
        },
      });
    }
    if (Buffer.byteLength(JSON.stringify(payload), 'utf8') > MAX_USER_DATA_PAYLOAD_BYTES) {
      return reply.status(413).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'Ride Boss settings backup is too large.',
        },
      });
    }

    let safePayload = payload;
    if (auth.authorization.role !== 'SUPER_ADMIN') {
      const incomingPayload = payload as Record<string, unknown>;
      const incomingSettings = incomingPayload.settings;
      if (
        incomingSettings &&
        typeof incomingSettings === 'object' &&
        !Array.isArray(incomingSettings)
      ) {
        const currentBackup = await UserDataService.getBackup(auth.session.userId);
        const currentPayload = currentBackup?.payload;
        const currentSettings =
          currentPayload && typeof currentPayload === 'object' &&
          !Array.isArray(currentPayload) &&
          (currentPayload as Record<string, unknown>).settings &&
          typeof (currentPayload as Record<string, unknown>).settings === 'object' &&
          !Array.isArray((currentPayload as Record<string, unknown>).settings)
            ? (currentPayload as Record<string, any>).settings
            : {};
        const customerSettings = { ...(incomingSettings as Record<string, unknown>) };
        for (const key of ['adminPickupRejectEnabled', 'adminPickupBlockedLocations']) {
          if (Object.prototype.hasOwnProperty.call(currentSettings, key)) {
            customerSettings[key] = currentSettings[key];
          } else {
            delete customerSettings[key];
          }
        }
        safePayload = { ...incomingPayload, settings: customerSettings };
      }
    }

    const result = await UserDataService.saveBackup(
      auth.session.userId,
      schemaVersion,
      safePayload,
      expectedRevision as number
    );
    if (result.conflict) {
      return reply.status(409).send({
        success: false,
        error: {
          code: 'REVISION_CONFLICT',
          message: 'The backup changed on another client. Fetch the latest snapshot before saving.',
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
