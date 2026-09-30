import { prisma } from '../../db/prisma.js';
import { ErrorCodes } from '../../types/index.js';

type SyncStateInput = {
  filterConfig?: unknown;
  goToGroups?: unknown;
  noGoGroups?: unknown;
};

type HistoryEntryInput = {
  clientRideId?: unknown;
  platform?: unknown;
  dateString?: unknown;
  timeString?: unknown;
  fare?: unknown;
  pickupDistance?: unknown;
  pickupArea?: unknown;
  dropDistance?: unknown;
  dropArea?: unknown;
  decision?: unknown;
  decisionReason?: unknown;
  processingTimeMs?: unknown;
  timestampEpochMs?: unknown;
};

function fail(message: string): never {
  throw { code: ErrorCodes.VALIDATION_ERROR, message };
}

function safeString(value: unknown, maxLength: number, field: string): string {
  if (typeof value !== 'string') fail(`${field} must be a string`);
  const trimmed = value.trim();
  if (trimmed.length > maxLength) fail(`${field} is too long`);
  return trimmed;
}

function safeFiniteNumber(value: unknown, field: string): number {
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    fail(`${field} must be a finite number`);
  }
  return value;
}

function assertJsonSize(value: unknown, field: string, maxBytes: number) {
  const bytes = Buffer.byteLength(JSON.stringify(value ?? null), 'utf8');
  if (bytes > maxBytes) {
    fail(`${field} is too large`);
  }
}

export class CustomerSyncService {
  static async getState(userId: string) {
    const row = await prisma.customerDataSync.findUnique({
      where: { userId },
    });

    return {
      filterConfig: row?.filterConfig ?? null,
      goToGroups: row?.goToGroups ?? [],
      noGoGroups: row?.noGoGroups ?? [],
      updatedAtEpochMs: row?.updatedAt?.getTime() ?? null,
    };
  }

  static async putState(userId: string, deviceId: string, input: SyncStateInput) {
    const filterConfig = input.filterConfig ?? null;
    const goToGroups = input.goToGroups ?? [];
    const noGoGroups = input.noGoGroups ?? [];

    if (filterConfig !== null && (typeof filterConfig !== 'object' || Array.isArray(filterConfig))) {
      fail('filterConfig must be an object');
    }
    if (!Array.isArray(goToGroups)) fail('goToGroups must be an array');
    if (!Array.isArray(noGoGroups)) fail('noGoGroups must be an array');
    if (goToGroups.length > 100) fail('Too many GO TO groups');
    if (noGoGroups.length > 100) fail('Too many NO GO groups');

    assertJsonSize(filterConfig, 'filterConfig', 24 * 1024);
    assertJsonSize(goToGroups, 'goToGroups', 96 * 1024);
    assertJsonSize(noGoGroups, 'noGoGroups', 96 * 1024);

    const row = await prisma.customerDataSync.upsert({
      where: { userId },
      create: {
        userId,
        filterConfig: filterConfig as any,
        goToGroups: goToGroups as any,
        noGoGroups: noGoGroups as any,
        sourceDeviceId: deviceId,
      },
      update: {
        filterConfig: filterConfig as any,
        goToGroups: goToGroups as any,
        noGoGroups: noGoGroups as any,
        sourceDeviceId: deviceId,
      },
    });

    return {
      filterConfig: row.filterConfig ?? null,
      goToGroups: row.goToGroups ?? [],
      noGoGroups: row.noGoGroups ?? [],
      updatedAtEpochMs: row.updatedAt.getTime(),
    };
  }

  static async upsertHistory(userId: string, entriesInput: unknown) {
    if (!Array.isArray(entriesInput)) fail('entries must be an array');
    if (entriesInput.length > 500) fail('A maximum of 500 ride records can be synced at once');

    const now = Date.now();
    const minTimestamp = Date.UTC(2020, 0, 1);
    const maxTimestamp = now + 24 * 60 * 60 * 1000;

    const entries = entriesInput.map((raw, index) => {
      if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
        fail(`entries[${index}] must be an object`);
      }
      const item = raw as HistoryEntryInput;

      const clientRideId = safeString(item.clientRideId, 160, `entries[${index}].clientRideId`);
      if (!clientRideId) fail(`entries[${index}].clientRideId is required`);

      const timestampEpochMs = Math.trunc(safeFiniteNumber(item.timestampEpochMs, `entries[${index}].timestampEpochMs`));
      if (timestampEpochMs < minTimestamp || timestampEpochMs > maxTimestamp) {
        fail(`entries[${index}].timestampEpochMs is outside the allowed range`);
      }

      const processingTimeMs = Math.max(
        0,
        Math.min(
          2_000_000_000,
          Math.trunc(safeFiniteNumber(item.processingTimeMs ?? 0, `entries[${index}].processingTimeMs`))
        )
      );

      return {
        clientRideId,
        platform: safeString(item.platform ?? '', 40, `entries[${index}].platform`),
        dateString: safeString(item.dateString ?? '', 40, `entries[${index}].dateString`),
        timeString: safeString(item.timeString ?? '', 40, `entries[${index}].timeString`),
        fare: safeFiniteNumber(item.fare ?? 0, `entries[${index}].fare`),
        pickupDistance: safeFiniteNumber(item.pickupDistance ?? 0, `entries[${index}].pickupDistance`),
        pickupArea: safeString(item.pickupArea ?? '', 1000, `entries[${index}].pickupArea`),
        dropDistance: safeFiniteNumber(item.dropDistance ?? 0, `entries[${index}].dropDistance`),
        dropArea: safeString(item.dropArea ?? '', 1000, `entries[${index}].dropArea`),
        decision: safeString(item.decision ?? '', 80, `entries[${index}].decision`),
        decisionReason: safeString(item.decisionReason ?? '', 2000, `entries[${index}].decisionReason`),
        processingTimeMs,
        occurredAt: new Date(timestampEpochMs),
      };
    });

    if (entries.length === 0) {
      return { syncedCount: 0 };
    }

    await prisma.$transaction(
      entries.map((entry) =>
        prisma.rideHistorySync.upsert({
          where: {
            userId_clientRideId: {
              userId,
              clientRideId: entry.clientRideId,
            },
          },
          create: {
            userId,
            ...entry,
          },
          update: {
            platform: entry.platform,
            dateString: entry.dateString,
            timeString: entry.timeString,
            fare: entry.fare,
            pickupDistance: entry.pickupDistance,
            pickupArea: entry.pickupArea,
            dropDistance: entry.dropDistance,
            dropArea: entry.dropArea,
            decision: entry.decision,
            decisionReason: entry.decisionReason,
            processingTimeMs: entry.processingTimeMs,
            occurredAt: entry.occurredAt,
          },
        })
      )
    );

    return { syncedCount: entries.length };
  }

  static async getHistory(userId: string, requestedLimit?: number) {
    const limit = Math.max(1, Math.min(500, Number.isFinite(requestedLimit) ? Math.trunc(requestedLimit as number) : 500));

    const rows = await prisma.rideHistorySync.findMany({
      where: { userId },
      orderBy: { occurredAt: 'desc' },
      take: limit,
    });

    return rows.map((row) => ({
      clientRideId: row.clientRideId,
      platform: row.platform,
      dateString: row.dateString,
      timeString: row.timeString,
      fare: row.fare,
      pickupDistance: row.pickupDistance,
      pickupArea: row.pickupArea,
      dropDistance: row.dropDistance,
      dropArea: row.dropArea,
      decision: row.decision,
      decisionReason: row.decisionReason,
      processingTimeMs: row.processingTimeMs,
      timestampEpochMs: row.occurredAt.getTime(),
      screenshotUrl: row.screenshotUrl,
    }));
  }
}
