import { prisma } from '../../db/prisma.js';

export const USER_DATA_SCHEMA_VERSION = 1;
export const MAX_USER_DATA_PAYLOAD_BYTES = 256 * 1024;

/**
 * User-data backups are a deliberately narrow account-settings schema. Unknown
 * top-level fields and unknown settings/group fields are discarded. This is
 * stronger than a growing denylist: legacy clients cannot smuggle local History,
 * tombstones, screenshots, device identity, credentials, or runtime state under
 * an unrecognized JSON key.
 */
const TOP_LEVEL_KEYS = new Map<string, string>([
  ['settings', 'settings'],
  ['gotogroups', 'goToGroups'],
  ['nogogroups', 'noGoGroups'],
  ['gotoorder', 'goToOrder'],
  ['nogoorder', 'noGoOrder'],
]);

const SETTING_KEYS = new Map<string, string>(
  ('tutorialCompleted themeMode filterMode mainFilterEnabled minFareRupees maxFareRupees maxPickupDistanceKm maxDropDistanceKm ' +
   'filter2Enabled filter2MinFareRupees filter2MaxPickupDistanceKm filter2MaxDropDistanceKm ' +
   'filter3Enabled filter3MinFareRupees filter3MaxPickupDistanceKm filter3MaxDropDistanceKm ' +
   'filter4Enabled filter4MinFareRupees filter4MaxPickupDistanceKm filter4MaxDropDistanceKm ' +
   'filter5Enabled filter5MinFareRupees filter5MaxPickupDistanceKm filter5MaxDropDistanceKm ' +
   'filter6Enabled filter6MinFareRupees filter6MaxPickupDistanceKm filter6MaxDropDistanceKm ' +
   'fastestModeEnabled fastestModeMaxPickupDistanceKm autoRejectBadOrdersEnabled autoDeclineBadRidesEnabled ' +
   'bundleOrdersEnabled multiStopOrdersEnabled rapidoEnabled uberEnabled olaEnabled autoAcceptEnabled soundAlertsEnabled ' +
   'additionalNormalFilters extraAmountFilters multipleFiltersMasterEnabled extraFiltersMasterEnabled ' +
   'goToGroupsMasterEnabled noGoGroupsMasterEnabled pickupRejectGuardEnabled pickupRejectGuardMaxPickupKm ' +
   'adminFlexFilterEnabled adminFlexMinFareRupees adminFlexMaxPickupKm adminFlexMaxDropKm ' +
   'adminPickupRejectEnabled adminPickupBlockedLocations')
    .split(/\s+/)
    .map((key): [string, string] => [normalizePayloadKey(key), key])
);

const DYNAMIC_FILTER_KEYS = new Map<string, string>(
  ['id', 'enabled', 'minimumRupees', 'maxPickupKm', 'maxDropKm']
    .map((key): [string, string] => [normalizePayloadKey(key), key])
);

const GO_TO_GROUP_KEYS = new Map<string, string>(
  ['id', 'name', 'isEnabled', 'areas', 'minPickupDistanceKm', 'maxPickupDistanceKm',
   'minDropDistanceKm', 'maxDropDistanceKm', 'minFareRupees', 'maxFareRupees',
   'overrideMaxPickupDistance', 'overrideMaxDropDistance', 'overrideMinFare',
   'overrideMaxFare', 'createdAt']
    .map((key): [string, string] => [normalizePayloadKey(key), key])
);

const NO_GO_GROUP_KEYS = new Map<string, string>(
  ['id', 'name', 'isEnabled', 'areas', 'preferredAction', 'createdAt']
    .map((key): [string, string] => [normalizePayloadKey(key), key])
);

function normalizePayloadKey(key: string): string {
  return key.replace(/[^a-z0-9]/gi, '').toLowerCase();
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return !!value && typeof value === 'object' && !Array.isArray(value);
}

function copyStringArray(value: unknown): string[] | undefined {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === 'string') : undefined;
}

function copyDynamicRules(value: unknown): unknown {
  if (value === null) return null;
  if (!Array.isArray(value)) return undefined;
  return value.filter(isRecord).map((rule) => {
    const safe: Record<string, unknown> = {};
    for (const [rawKey, item] of Object.entries(rule)) {
      const canonical = DYNAMIC_FILTER_KEYS.get(normalizePayloadKey(rawKey));
      if (!canonical) continue;
      if (canonical === 'id' && typeof item === 'string') safe[canonical] = item;
      else if (canonical === 'enabled' && typeof item === 'boolean') safe[canonical] = item;
      else if (['minimumRupees', 'maxPickupKm', 'maxDropKm'].includes(canonical) &&
               (typeof item === 'number' || item === null)) safe[canonical] = item;
    }
    return safe;
  });
}

function copySettings(value: unknown): Record<string, unknown> | undefined {
  if (!isRecord(value)) return undefined;
  const safe: Record<string, unknown> = {};
  for (const [rawKey, item] of Object.entries(value)) {
    const canonical = SETTING_KEYS.get(normalizePayloadKey(rawKey));
    if (!canonical) continue;
    if (canonical === 'additionalNormalFilters' || canonical === 'extraAmountFilters') {
      const rules = copyDynamicRules(item);
      if (rules !== undefined) safe[canonical] = rules;
    } else if (canonical === 'adminPickupBlockedLocations') {
      const locations = copyStringArray(item);
      if (locations !== undefined) safe[canonical] = locations;
    } else if (item === null || ['string', 'number', 'boolean'].includes(typeof item)) {
      safe[canonical] = item;
    }
  }
  return safe;
}

function copyGroup(value: unknown, allowed: Map<string, string>, kind: 'goTo' | 'noGo'): unknown {
  if (!isRecord(value)) return undefined;
  const safe: Record<string, unknown> = {};
  for (const [rawKey, item] of Object.entries(value)) {
    const canonical = allowed.get(normalizePayloadKey(rawKey));
    if (!canonical) continue;
    if (canonical === 'areas') {
      const areas = copyStringArray(item);
      if (areas !== undefined) safe[canonical] = areas;
    } else if (['id', 'name', 'preferredAction'].includes(canonical)) {
      if (typeof item === 'string') safe[canonical] = item;
    } else if (['isEnabled', 'overrideMaxPickupDistance', 'overrideMaxDropDistance',
                'overrideMinFare', 'overrideMaxFare'].includes(canonical)) {
      if (typeof item === 'boolean') safe[canonical] = item;
    } else if (canonical === 'createdAt') {
      if (typeof item === 'number') safe[canonical] = item;
    } else if (kind === 'goTo' &&
               ['minPickupDistanceKm', 'maxPickupDistanceKm', 'minDropDistanceKm',
                'maxDropDistanceKm', 'minFareRupees', 'maxFareRupees'].includes(canonical)) {
      if (typeof item === 'number' || item === null) safe[canonical] = item;
    }
  }
  return safe;
}

function copyGroupArray(value: unknown, kind: 'goTo' | 'noGo'): unknown {
  if (!Array.isArray(value)) return undefined;
  const allowed = kind === 'goTo' ? GO_TO_GROUP_KEYS : NO_GO_GROUP_KEYS;
  return value.map((item) => copyGroup(item, allowed, kind)).filter((item) => item !== undefined);
}

function copyOrder(value: unknown): string[] | undefined {
  return copyStringArray(value);
}

/**
 * Returns only approved account settings and group/order fields. New settings
 * must be explicitly added to SETTING_KEYS before they can be synchronized.
 * History/tombstones are therefore rejected at every nesting depth, including
 * normalized aliases such as ride_history_tombstones and history-Tombstones.
 */
export function sanitizeAccountBackupPayload(value: unknown): unknown {
  if (!isRecord(value)) return {};
  const safe: Record<string, unknown> = {};
  for (const [rawKey, item] of Object.entries(value)) {
    const canonical = TOP_LEVEL_KEYS.get(normalizePayloadKey(rawKey));
    if (!canonical) continue;
    if (canonical === 'settings') {
      const settings = copySettings(item);
      if (settings !== undefined) safe.settings = settings;
    } else if (canonical === 'goToGroups' || canonical === 'noGoGroups') {
      const groups = copyGroupArray(item, canonical === 'goToGroups' ? 'goTo' : 'noGo');
      if (groups !== undefined) safe[canonical] = groups;
    } else {
      const order = copyOrder(item);
      if (order !== undefined) safe[canonical] = order;
    }
  }
  return safe;
}

/**
 * Preserve approved account fields unknown to an older APK. Explicit incoming
 * values (including false, null and empty arrays) still replace prior values.
 */
export function mergeAccountBackupPayload(existing: unknown, incoming: unknown): unknown {
  if (Array.isArray(incoming)) return incoming;
  if (isRecord(incoming) && isRecord(existing)) {
    const merged: Record<string, unknown> = { ...existing };
    for (const [key, value] of Object.entries(incoming)) {
      merged[key] = Object.prototype.hasOwnProperty.call(merged, key)
        ? mergeAccountBackupPayload(merged[key], value)
        : value;
    }
    return merged;
  }
  return incoming;
}

async function runSerializedBackupTransaction<T>(
  userId: string,
  operation: (tx: any) => Promise<T>
): Promise<T> {
  for (let attempt = 0; ; attempt += 1) {
    try {
      return await prisma.$transaction(async (tx) => {
        // Shared lock: both legacy merge writes and modern CAS writes acquire it.
        const advisoryKey = 'rideboss-user-data-backup:' + userId;
        await tx.$queryRawUnsafe(
          'SELECT pg_advisory_xact_lock(hashtextextended($1, 0))',
          advisoryKey
        );
        return operation(tx);
      });
    } catch (error: any) {
      const code = error?.code ?? error?.meta?.code;
      const retryable = code === 'P2034' || code === '40001' || code === '40P01';
      if (!retryable || attempt >= 2) throw error;
    }
  }
}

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
    const backup = await prisma.userDataBackup.findUnique({
      where: { userId },
    });
    return backup
      ? { ...backup, payload: sanitizeAccountBackupPayload(backup.payload) as any }
      : null;
  }

  static async saveBackup(
    userId: string,
    schemaVersion: number,
    payload: unknown,
    expectedUpdatedAt?: string
  ) {
    const safeIncoming = sanitizeAccountBackupPayload(payload);
    return runSerializedBackupTransaction(userId, async (tx) => {
      const existing = await tx.userDataBackup.findUnique({ where: { userId } });

      // Legacy APKs omit expectedUpdatedAt. They read/merge only after acquiring
      // the same account lock used by modern compare-and-swap writes.
      if (expectedUpdatedAt === undefined) {
        const safeExisting = sanitizeAccountBackupPayload(existing?.payload ?? {});
        const mergedPayload = mergeAccountBackupPayload(safeExisting, safeIncoming);
        if (existing) {
          return tx.userDataBackup.update({
            where: { userId },
            data: { schemaVersion, payload: mergedPayload as any },
          });
        }
        try {
          return await tx.userDataBackup.create({
            data: { userId, schemaVersion, payload: mergedPayload as any },
          });
        } catch (error: any) {
          if (error?.code === 'P2002') throw new UserDataBackupConflictError();
          throw error;
        }
      }

      if (expectedUpdatedAt === '') {
        if (existing) throw new UserDataBackupConflictError();
        try {
          return await tx.userDataBackup.create({
            data: { userId, schemaVersion, payload: safeIncoming as any },
          });
        } catch (error: any) {
          if (error?.code === 'P2002') throw new UserDataBackupConflictError();
          throw error;
        }
      }

      const expectedDate = new Date(expectedUpdatedAt);
      if (Number.isNaN(expectedDate.getTime()) || !existing ||
          existing.updatedAt.getTime() !== expectedDate.getTime()) {
        throw new UserDataBackupConflictError();
      }

      const safeExisting = sanitizeAccountBackupPayload(existing.payload);
      const mergedPayload = mergeAccountBackupPayload(safeExisting, safeIncoming);
      const nextUpdatedAt = new Date(Math.max(Date.now(), existing.updatedAt.getTime() + 1));
      const result = await tx.userDataBackup.updateMany({
        where: { userId, updatedAt: expectedDate },
        data: { schemaVersion, payload: mergedPayload as any, updatedAt: nextUpdatedAt },
      });
      if (result.count !== 1) throw new UserDataBackupConflictError();

      const updated = await tx.userDataBackup.findUnique({ where: { userId } });
      if (!updated) throw new UserDataBackupConflictError();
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
