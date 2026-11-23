import { prisma } from '../../db/prisma.js';

export const USER_DATA_SCHEMA_VERSION = 1;
export const MAX_USER_DATA_PAYLOAD_BYTES = 256 * 1024;
const MAX_ACCOUNT_HISTORY_ROWS = 500;

export class UserDataBackupConflictError extends Error {
  readonly code = 'USER_DATA_SYNC_CONFLICT';

  constructor() {
    super('Ride Boss settings changed on another device. Refresh the cloud backup before uploading local changes.');
    this.name = 'UserDataBackupConflictError';
  }
}

/**
 * Preserve append-only account history across devices, even when an older or
 * daily-purged client uploads a payload containing only its current local rows.
 * A later clear-history tombstone removes all records at or before its timestamp.
 */
function mergeAccountPayload(existingPayload: unknown, incomingPayload: unknown): Record<string, any> {
  const existing = existingPayload && typeof existingPayload === 'object'
    ? existingPayload as Record<string, any>
    : {};
  const incoming = incomingPayload && typeof incomingPayload === 'object'
    ? incomingPayload as Record<string, any>
    : {};

  const existingClearAt = Number(existing.historyClearedAt ?? 0) || 0;
  const incomingClearAt = Number(incoming.historyClearedAt ?? 0) || 0;
  const historyClearedAt = Math.max(existingClearAt, incomingClearAt);
  const byId = new Map<string, any>();

  for (const row of [
    ...(Array.isArray(existing.rideHistory) ? existing.rideHistory : []),
    ...(Array.isArray(incoming.rideHistory) ? incoming.rideHistory : []),
  ]) {
    if (!row || typeof row.id !== 'string' || !row.id) continue;
    const timestamp = Number(row.timestamp);
    if (!Number.isFinite(timestamp) || timestamp <= historyClearedAt) continue;

    const previous = byId.get(row.id);
    if (!previous || Number(row.timestamp) >= Number(previous.timestamp)) {
      // Never store screenshot paths or local file references in the cloud payload.
      const { screenshotRef: _ignoredScreenshotRef, ...accountFields } = row;
      byId.set(row.id, accountFields);
    }
  }

  const rideHistory = Array.from(byId.values())
    .sort((a, b) => Number(b.timestamp) - Number(a.timestamp))
    .slice(0, MAX_ACCOUNT_HISTORY_ROWS);

  return {
    ...incoming,
    rideHistory,
    historyClearedAt: historyClearedAt > 0 ? historyClearedAt : null,
  };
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
    // Legacy APKs omit expectedUpdatedAt. Keep their existing upsert contract,
    // but merge append-only history so an older client cannot erase newer records.
    if (expectedUpdatedAt === undefined) {
      const existing = await prisma.userDataBackup.findUnique({ where: { userId } });
      const mergedPayload = mergeAccountPayload(existing?.payload, payload);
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
            payload: mergeAccountPayload(null, payload) as any,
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

    // The transaction and updatedAt compare-and-swap prevent two phones from
    // silently overwriting settings changed since their last cloud read.
    return prisma.$transaction(async (tx) => {
      const existing = await tx.userDataBackup.findUnique({ where: { userId } });
      if (!existing || existing.updatedAt.getTime() !== expectedDate.getTime()) {
        throw new UserDataBackupConflictError();
      }

      const mergedPayload = mergeAccountPayload(existing.payload, payload);
      const result = await tx.userDataBackup.updateMany({
        where: {
          userId,
          updatedAt: expectedDate,
        },
        data: {
          schemaVersion,
          payload: mergedPayload as any,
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
      payload: backup.payload,
      updatedAt: backup.updatedAt.toISOString(),
    };
  }
}
