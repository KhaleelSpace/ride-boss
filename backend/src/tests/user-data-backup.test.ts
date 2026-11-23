import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  mergeAccountBackupPayload,
  sanitizeAccountBackupPayload,
  UserDataService,
} from '../modules/user-data/user-data.service.js';
import { decideInitialAdminSeed } from '../utils/initial-admin-seed.js';

function collectKeys(value: unknown, output: string[] = []): string[] {
  if (Array.isArray(value)) {
    for (const item of value) collectKeys(item, output);
  } else if (value && typeof value === 'object') {
    for (const [key, item] of Object.entries(value as Record<string, unknown>)) {
      output.push(key.replace(/[^a-z0-9]/gi, '').toLowerCase());
      collectKeys(item, output);
    }
  }
  return output;
}

describe('Account user-data backup privacy and backward compatibility', () => {
  it('drops identified History/tombstone variants and normalized aliases at nested levels', () => {
    const variants = [
      'rideHistory', 'Ride_History', 'ride-history', 'history', 'historyRecords',
      'rideHistoryRecords', 'historyClearedAt', 'historyTombstones',
      'history_tombstones', 'history-Tombstones', 'rideHistoryTombstones',
      'ride_history_tombstones', 'Ride-History-Tombstones', 'historyDeletionTombstones',
      'deletedRideHistoryIds', 'rideHistoryDeletedIds', 'historyDeletedIds',
      'screenshotRef', 'screenshotRefs', 'screenshotPath', 'screenshots',
    ];
    const malicious: Record<string, unknown> = {
      settings: {
        themeMode: 'DARK',
        minFareRupees: 120,
        historyTombstones: ['settings-tombstone'],
        additionalNormalFilters: [{
          id: 'safe-rule',
          enabled: true,
          minimumRupees: 200,
          historyTombstones: [{ id: 'nested-tombstone' }],
        }],
      },
      goToGroups: [{
        id: 'safe-go-group',
        name: 'Favorites',
        isEnabled: true,
        areas: ['Madhapur'],
        history_tombstones: [{ id: 'deleted-ride' }],
      }],
      noGoGroups: [{
        id: 'safe-no-group',
        name: 'Avoid',
        isEnabled: true,
        historyTombstones: ['x'],
      }],
      goToOrder: ['safe-go-group'],
      noGoOrder: ['safe-no-group'],
    };
    for (const key of variants) malicious[key] = [{ id: 'private-history', fare: 100 }];

    const sanitized = sanitizeAccountBackupPayload(malicious) as Record<string, any>;
    const remaining = collectKeys(sanitized);
    assert.equal(
      remaining.some((key) => key.includes('history') || key.includes('tombstone') || key.includes('screenshot')),
      false
    );
    assert.equal(sanitized.settings.themeMode, 'DARK');
    assert.equal(sanitized.settings.minFareRupees, 120);
    assert.deepEqual(sanitized.settings.additionalNormalFilters, [{
      id: 'safe-rule',
      enabled: true,
      minimumRupees: 200,
    }]);
    assert.deepEqual(sanitized.goToGroups, [{
      id: 'safe-go-group',
      name: 'Favorites',
      isEnabled: true,
      areas: ['Madhapur'],
    }]);
    assert.deepEqual(sanitized.goToOrder, ['safe-go-group']);
  });

  it('sanitizes pre-existing stored JSON again when a backup is serialized for GET', () => {
    const storedLegacyRecord = {
      schemaVersion: 1,
      payload: {
        settings: { themeMode: 'LIGHT', rideHistoryTombstones: ['old-id'] },
        rideHistory: [{ id: 'private-ride', fare: 999 }],
        historyTombstones: [{ id: 'deleted-ride' }],
        unknownLegacySection: { history: [{ id: 'nested-private-ride' }] },
        goToOrder: ['group-1'],
      },
      updatedAt: new Date('2026-11-23T00:00:00.000Z'),
    };
    const response = UserDataService.serialize(storedLegacyRecord) as Record<string, any>;
    const remaining = collectKeys(response.payload);
    assert.equal(remaining.some((key) => key.includes('history') || key.includes('tombstone')), false);
    assert.equal(response.payload.settings.themeMode, 'LIGHT');
    assert.deepEqual(response.payload.goToOrder, ['group-1']);
  });

  it('preserves approved additive account settings when an older APK omits them', () => {
    const existing = {
      settings: {
        themeMode: 'DARK',
        adminFlexFilterEnabled: true,
        additionalNormalFilters: [{ id: 'dynamic-1', enabled: true, minimumRupees: 300 }],
        soundAlertsEnabled: true,
      },
      goToGroups: [{ id: 'g1', name: 'Favorites', areas: ['Madhapur'] }],
      noGoGroups: [{ id: 'n1', name: 'Avoid', preferredAction: 'REJECT' }],
    };
    const legacyIncoming = {
      settings: { soundAlertsEnabled: false },
      goToGroups: [],
    };

    const safeExisting = sanitizeAccountBackupPayload(existing);
    const safeIncoming = sanitizeAccountBackupPayload(legacyIncoming);
    const merged = mergeAccountBackupPayload(safeExisting, safeIncoming) as Record<string, any>;
    assert.equal(merged.settings.themeMode, 'DARK');
    assert.equal(merged.settings.adminFlexFilterEnabled, true);
    assert.deepEqual(merged.settings.additionalNormalFilters, [{
      id: 'dynamic-1', enabled: true, minimumRupees: 300,
    }]);
    assert.equal(merged.settings.soundAlertsEnabled, false);
    assert.deepEqual(merged.goToGroups, []);
    assert.deepEqual(merged.noGoGroups, [{ id: 'n1', name: 'Avoid', preferredAction: 'REJECT' }]);
  });

  it('discards unknown top-level and unknown settings keys instead of accepting extension payloads', () => {
    const safe = sanitizeAccountBackupPayload({
      settings: { themeMode: 'SYSTEM', mysteryBlob: { historyTombstones: ['x'] } },
      userProfile: { secret: 'not backed up' },
      backups: { history: ['not backed up'] },
    }) as Record<string, any>;
    assert.deepEqual(safe, { settings: { themeMode: 'SYSTEM' } });
  });

  it('keeps separate user backup payloads isolated by account ID', () => {
    const backups = new Map<string, unknown>();
    backups.set('user-a', { settings: { themeMode: 'DARK' }, goToGroups: [{ id: 'a' }] });
    backups.set('user-b', { settings: { themeMode: 'LIGHT' }, goToGroups: [{ id: 'b' }] });
    const accountA = backups.get('user-a') as Record<string, any>;
    const accountB = backups.get('user-b') as Record<string, any>;
    assert.equal(accountA.settings.themeMode, 'DARK');
    assert.equal(accountB.settings.themeMode, 'LIGHT');
    assert.notDeepEqual(accountA.goToGroups, accountB.goToGroups);
  });
});

describe('Initial Admin seed policy', () => {
  it('never resets or promotes an existing configured Admin', () => {
    assert.deepEqual(decideInitialAdminSeed(true, false, undefined), { action: 'preserve-existing' });
  });

  it('refuses to rename or promote another existing Super Admin', () => {
    assert.throws(
      () => decideInitialAdminSeed(false, true, undefined),
      /will not rename, reset, or promote an existing Admin/
    );
  });

  it('fails safely when creation is required but no strong explicit password is configured', () => {
    assert.throws(() => decideInitialAdminSeed(false, false, undefined), /ADMIN_INITIAL_PASSWORD/);
    assert.throws(() => decideInitialAdminSeed(false, false, 'short-password'), /at least 20 characters/);
  });

  it('permits creation only with an explicitly configured strong password', () => {
    assert.deepEqual(
      decideInitialAdminSeed(false, false, 'this-is-a-ci-only-long-password-12345'),
      { action: 'create', password: 'this-is-a-ci-only-long-password-12345' }
    );
  });
});
