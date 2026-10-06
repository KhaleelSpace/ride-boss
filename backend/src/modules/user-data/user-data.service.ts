import { prisma } from '../../db/prisma.js';

export const USER_DATA_SCHEMA_VERSION = 1;
export const MAX_USER_DATA_PAYLOAD_BYTES = 256 * 1024;

export class UserDataService {
  static async getBackup(userId: string) {
    return prisma.userDataBackup.findUnique({
      where: { userId },
    });
  }

  static async saveBackup(userId: string, schemaVersion: number, payload: unknown) {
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

  static serialize(backup: any) {
    if (!backup) return null;
    return {
      schemaVersion: backup.schemaVersion,
      payload: backup.payload,
      updatedAt: backup.updatedAt.toISOString(),
    };
  }
}
