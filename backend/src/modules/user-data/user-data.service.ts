import { prisma } from '../../db/prisma.js';

export const USER_DATA_SCHEMA_VERSION = 1;
export const MAX_USER_DATA_PAYLOAD_BYTES = 256 * 1024;

export class UserDataBackupConflictError extends Error {
  readonly code = 'USER_DATA_SYNC_CONFLICT';

  constructor() {
    super('Ride Boss settings changed on another device. Refresh the cloud backup before uploading local changes.');
    this.name = 'UserDataBackupConflictError';
  }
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
    // Older supported APKs omit expectedUpdatedAt. Preserve their existing
    // upsert contract; their payload stays schema-compatible and never requires
    // a version-policy block or forced upgrade.
    if (expectedUpdatedAt === undefined) {
      return prisma.userDataBackup.upsert({
        where: { userId },
        create: {
          userId,
          schemaVersion,
          payload: payload as any,
        },
        update: {
          schemaVersion,
          payload: payload as any,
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
            payload: payload as any,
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

    // Compare-and-swap by the existing server updatedAt timestamp. New clients
    // cannot silently overwrite a snapshot changed since their last cloud read.
    return prisma.$transaction(async (tx) => {
      const existing = await tx.userDataBackup.findUnique({ where: { userId } });
      if (!existing || existing.updatedAt.getTime() !== expectedDate.getTime()) {
        throw new UserDataBackupConflictError();
      }

      const result = await tx.userDataBackup.updateMany({
        where: {
          userId,
          updatedAt: expectedDate,
        },
        data: {
          schemaVersion,
          payload: payload as any,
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
