import { prisma } from '../../db/prisma.js';
import { Prisma, PrismaClient } from '@prisma/client';

export const USER_DATA_SCHEMA_VERSION = 1;
export const MAX_USER_DATA_PAYLOAD_BYTES = 256 * 1024;

export class UserDataService {
  static async getBackup(
    userId: string,
    db: Pick<PrismaClient, 'userDataBackup'> = prisma
  ) {
    return db.userDataBackup.findUnique({
      where: { userId },
    });
  }

  static async saveBackup(
    userId: string,
    schemaVersion: number,
    payload: unknown,
    expectedRevision?: number,
    db: Pick<PrismaClient, 'userDataBackup'> = prisma
  ): Promise<{ backup: any | null; conflict: boolean; updateRequired?: boolean }> {
    if (expectedRevision !== undefined) {
      if (expectedRevision === 0) {
        try {
          const created = await db.userDataBackup.create({
            data: {
              userId,
              schemaVersion,
              payload: this.toPrismaJson(payload),
              revision: 1,
              versionedSyncEnabled: true,
            },
          });
          return { backup: created, conflict: false };
        } catch (error) {
          if (!this.isUniqueConstraintError(error)) throw error;
        }
      }

      const current = await db.userDataBackup.findUnique({ where: { userId } });
      if (!current || current.revision !== expectedRevision) {
        return { backup: current, conflict: true };
      }
      const updated = await db.userDataBackup.updateMany({
        where: { userId, revision: expectedRevision },
        data: {
          schemaVersion,
          payload: this.toPrismaJson(this.preserveAdditivePayload(current.payload, payload)),
          revision: { increment: 1 },
          versionedSyncEnabled: true,
        },
      });
      if (updated.count === 1) {
        return {
          backup: await db.userDataBackup.findUnique({ where: { userId } }),
          conflict: false,
        };
      }
      return {
        backup: await db.userDataBackup.findUnique({ where: { userId } }),
        conflict: true,
      };
    }

    for (let attempt = 0; attempt < 4; attempt += 1) {
      const current = await db.userDataBackup.findUnique({ where: { userId } });
      if (!current) {
        try {
          const created = await db.userDataBackup.create({
            data: { userId, schemaVersion, payload: this.toPrismaJson(payload) },
          });
          return { backup: created, conflict: false };
        } catch (error) {
          if (!this.isUniqueConstraintError(error)) throw error;
          continue;
        }
      }
      if (current.versionedSyncEnabled) {
        return { backup: current, conflict: true, updateRequired: true };
      }
      const updated = await db.userDataBackup.updateMany({
        where: {
          userId,
          revision: current.revision,
          versionedSyncEnabled: false,
        },
        data: {
          schemaVersion,
          payload: this.toPrismaJson(this.preserveAdditivePayload(current.payload, payload)),
          revision: { increment: 1 },
        },
      });
      if (updated.count === 1) {
        return {
          backup: await db.userDataBackup.findUnique({ where: { userId } }),
          conflict: false,
        };
      }
    }
    const backup = await db.userDataBackup.findUnique({ where: { userId } });
    return {
      backup,
      conflict: true,
      updateRequired: backup?.versionedSyncEnabled === true,
    };
  }

  private static preserveAdditivePayload(existing: unknown, incoming: unknown): unknown {
    if (!this.isJsonObject(existing) || !this.isJsonObject(incoming)) return incoming;
    const merged: Record<string, unknown> = { ...existing };
    for (const [key, value] of Object.entries(incoming)) {
      const previous = existing[key];
      if (
        (key === 'goToGroups' || key === 'noGoGroups') &&
        Array.isArray(previous) &&
        Array.isArray(value)
      ) {
        const previousById = new Map(
          previous.filter(this.isJsonObject).map((item) => [item.id, item])
        );
        merged[key] = value.map((item) =>
          this.isJsonObject(item) && typeof item.id === 'string' && previousById.has(item.id)
            ? this.preserveAdditivePayload(previousById.get(item.id), item)
            : item
        );
      } else {
        merged[key] = this.preserveAdditivePayload(previous, value);
      }
    }
    return merged;
  }

  private static isJsonObject(value: unknown): value is Record<string, unknown> {
    return typeof value === 'object' && value !== null && !Array.isArray(value);
  }

  /**
   * User-data backups must never carry ride history or deletion tombstones.
   * Remove those keys recursively so legacy clients cannot reintroduce private
   * history through unknown/nested sections, and sanitize old rows on read too.
   */
  private static sanitizeUserDataPayload(value: unknown): unknown {
    if (Array.isArray(value)) {
      return value.map((item) => this.sanitizeUserDataPayload(item));
    }
    if (!this.isJsonObject(value)) return value;

    const sanitized: Record<string, unknown> = {};
    for (const [key, child] of Object.entries(value)) {
      const normalizedKey = key.replace(/[^a-z0-9]/gi, '').toLowerCase();
      if (normalizedKey.includes('history') || normalizedKey.includes('tombstone')) {
        continue;
      }
      sanitized[key] = this.sanitizeUserDataPayload(child);
    }
    return sanitized;
  }

  private static toPrismaJson(value: unknown): Prisma.InputJsonValue {
    return JSON.parse(JSON.stringify(this.sanitizeUserDataPayload(value))) as Prisma.InputJsonValue;
  }

  private static isUniqueConstraintError(error: unknown): boolean {
    return typeof error === 'object' && error !== null && 'code' in error &&
      (error as { code?: unknown }).code === 'P2002';
  }

  static serialize(backup: any) {
    if (!backup) return null;
    return {
      schemaVersion: backup.schemaVersion,
      payload: backup.payload,
      payloadJson: JSON.stringify(backup.payload),
      updatedAt: backup.updatedAt.toISOString(),
      revision: backup.revision,
      versionedSyncEnabled: backup.versionedSyncEnabled,
    };
  }
}
