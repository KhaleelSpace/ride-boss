import { prisma } from '../../db/prisma.js';

export const USER_DATA_SCHEMA_VERSION = 1;
export const MAX_USER_DATA_PAYLOAD_BYTES = 256 * 1024;

const DEVICE_LOCAL_PAYLOAD_KEYS = new Set([
  'ridehistory',
  'history',
  'historyclearedat',
  'historyrecords',
  'ridehistoryrecords',
  'screenshotref',
  'screenshotrefs',
  'screenshotpath',
  'screenshotfile',
  'screenshoturl',
  'screenshotfilename',
  'screenshots',
  'installationuuid',
  'installationid',
  'devicefingerprint',
  'hardwarefingerprint',
  'fingerprint',
  'deviceid',
  'deviceuuid',
  'devicekey',
  'devicemodel',
  'devicename',
  'session',
  'sessions',
  'sessionid',
  'logintoken',
  'googleidtoken',
  'idtoken',
  'oauthstate',
  'credential',
  'credentials',
  'accessibility',
  'accessibilitypermissions',
  'accessibilitysettings',
  'accessibilityenabled',
  'accessibilityserviceenabled',
  'accessibilityservice',
  'overlaypermission',
  'notificationpermission',
  'locationpermission',
  'batteryoptimization',
  'androidpermissions',
  'runtimepermissions',
  'permissionstatus',
  'runtimeactive',
  'runtimehealth',
  'serviceactive',
  'automationstate',
  'automationstatus',
  'automationruntime',
  'foregroundservicestate',
  'overlaystate',
  'ridebossruntime',
  'ridebossrunning',
  'isridebossrunning',
  'isrunning',
  'activeautomation',
  'activeautomations',
  'accesstoken',
  'refreshtoken',
  'sessiontoken',
]);

export class UserDataBackupConflictError extends Error {
  readonly code = 'USER_DATA_SYNC_CONFLICT';

  constructor() {
    super('Ride Boss settings changed on another device. Refresh the cloud backup before uploading local changes.');
    this.name = 'UserDataBackupConflictError';
  }
}

/**
 * Remove device-local/private values recursively, even if a legacy client submits
 * fields that the current backup DTO intentionally does not contain.
 */
export function sanitizeAccountBackupPayload(value: unknown): unknown {
  if (Array.isArray(value)) {
    return value.map((item) => sanitizeAccountBackupPayload(item));
  }
  if (!value || typeof value !== 'object') return value;

  const result: Record<string, unknown> = {};
  for (const [key, item] of Object.entries(value as Record<string, unknown>)) {
    const normalizedKey = key.replace(/[^a-z0-9]/gi, '').toLowerCase();
    if (DEVICE_LOCAL_PAYLOAD_KEYS.has(normalizedKey)) continue;
    result[key] = sanitizeAccountBackupPayload(item);
  }
  return result;
}

/**
 * Preserve fields unknown to older APKs. Explicit incoming values (including
 * false, null and empty arrays) still replace their corresponding prior values.
 */
export function mergeAccountBackupPayload(existing: unknown, incoming: unknown): unknown {
  if (Array.isArray(incoming)) return incoming;
  if (incoming && typeof incoming === 'object' &&
      !Array.isArray(incoming) &&
      existing && typeof existing === 'object' &&
      !Array.isArray(existing)
  ) {
    const merged: Record<string, unknown> = { ...(existing as Record<string, unknown>) };
    for (const [key, value] of Object.entries(incoming as Record<string, unknown>)) {
      merged[key] = Object.prototype.hasOwnProperty.call(merged, key)
        ? mergeAccountBackupPayload(merged[key], value)
        : value;
    }
    return merged;
  }
  return incoming;
}

export class UserDataService {
  static async getBackup(userId: string) {
    return prisma.userDataBackup.findUnique({
      where: { userId },
    });
  }

  static async saveBackup(
    userId: string,
    schemaVersion: number,
    payload: unknown,
    expectedUpdatedAt?: string
  ) {
    const safeIncoming = sanitizeAccountBackupPayload(payload);

    // Older supported APKs omit expectedUpdatedAt. Keep their established endpoint
    // contract but preserve additive fields introduced by newer APKs.
    if (expectedUpdatedAt === undefined) {
      const existing = await prisma.userDataBackup.findUnique({ where: { userId } });
      const safeExisting = sanitizeAccountBackupPayload(existing?.payload ?? {});
      const mergedPayload = mergeAccountBackupPayload(safeExisting, safeIncoming);
      return prisma.userDataBackup.upsert({
        where: { userId },
        create: {
          userId,
          schemaVersion,
          payload: mergedPayload as any,
        },
        update: {
          schemaVersion,
          payload: mergedPayload as any,
        },
      });
    }

    if (expectedUpdatedAt === '') {
      // Empty string means the client observed no backup and may create one only.
      try {
        return await prisma.userDataBackup.create({
          data: {
            userId,
            schemaVersion,
            payload: safeIncoming as any,
          },
        });
      } catch (error: any) {
        if (error?.code === 'P2002') {
          throw new UserDataBackupConflictError();
        }
        throw error;
      }
    }

    const expectedDate = new Date(expectedUpdatedAt);
    if (Number.isNaN(expectedDate.getTime())) {
      throw new UserDataBackupConflictError();
    }

    // Compare-and-swap by the existing server updatedAt timestamp. The transaction
    // and updateMany predicate prevent simultaneous new-client writes overwriting
    // a snapshot changed after the client's last cloud read.
    return prisma.$transaction(async (tx) => {
      const existing = await tx.userDataBackup.findUnique({ where: { userId } });
      if (!existing || existing.updatedAt.getTime() !== expectedDate.getTime()) {
        throw new UserDataBackupConflictError();
      }

      const safeExisting = sanitizeAccountBackupPayload(existing.payload);
      const mergedPayload = mergeAccountBackupPayload(safeExisting, safeIncoming);
      // Prisma DateTime values are millisecond precision. Advance by at least
      // one millisecond even when two device updates happen in the same clock tick,
      // so updatedAt remains a usable compare-and-swap version marker.
      const nextUpdatedAt = new Date(Math.max(Date.now(), existing.updatedAt.getTime() + 1));
      const result = await tx.userDataBackup.updateMany({
        where: {
          userId,
          updatedAt: expectedDate,
        },
        data: {
          schemaVersion,
          payload: mergedPayload as any,
          updatedAt: nextUpdatedAt,
        },
      });

      if (result.count !== 1) {
        throw new UserDataBackupConflictError();
      }

      const updated = await tx.userDataBackup.findUnique({ where: { userId } });
      if (!updated) {
        throw new UserDataBackupConflictError();
      }
      return updated;
    });
  }

  static serialize(backup: any) {
    if (!backup) return null;
    return {
      schemaVersion: backup.schemaVersion,
      payload: sanitizeAccountBackupPayload(backup.payload),
      updatedAt: backup.updatedAt.toISOString(),
    };
  }
}
