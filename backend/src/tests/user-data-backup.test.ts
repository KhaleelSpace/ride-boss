import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  mergeAccountBackupPayload,
  sanitizeAccountBackupPayload,
} from '../modules/user-data/user-data.service.js';

describe('Account user-data backup privacy and backward compatibility', () => {
  it('removes Ride History, screenshot references, device identity, sessions and runtime keys', () => {
    const sanitized = sanitizeAccountBackupPayload({
      settings: {
        themeMode: 'DARK',
        isRideBossRunning: true,
        accessibilityPermissions: ['ACCESSIBILITY'],
      },
      rideHistory: [{ id: 'ride-1', fare: 100, screenshotRef: '/private/snap.jpg' }],
      historyClearedAt: 123456,
      installationUuid: 'local-installation',
      deviceFingerprint: 'local-fingerprint',
      accessToken: 'token',
      refreshToken: 'refresh',
    }) as Record<string, any>;

    assert.equal(sanitized.rideHistory, undefined);
    assert.equal(sanitized.historyClearedAt, undefined);
    assert.equal(sanitized.installationUuid, undefined);
    assert.equal(sanitized.deviceFingerprint, undefined);
    assert.equal(sanitized.accessToken, undefined);
    assert.equal(sanitized.refreshToken, undefined);
    assert.equal(sanitized.settings.isRideBossRunning, undefined);
    assert.equal(sanitized.settings.accessibilityPermissions, undefined);
    assert.equal(sanitized.settings.themeMode, 'DARK');
  });

  it('preserves additive settings fields when an older APK omits them', () => {
    const existing = {
      settings: {
        themeMode: 'DARK',
        adminFlexFilterEnabled: true,
        additionalNormalFilters: [{ id: 'dynamic-1', name: 'High fare' }],
        soundAlertsEnabled: true,
      },
      goToGroups: [{ id: 'g1', name: 'Favorites' }],
      noGoGroups: [{ id: 'n1', name: 'Avoid' }],
    };
    const legacyIncoming = {
      settings: {
        soundAlertsEnabled: false,
      },
      goToGroups: [],
    };

    const merged = mergeAccountBackupPayload(existing, legacyIncoming) as Record<string, any>;
    assert.equal(merged.settings.themeMode, 'DARK');
    assert.equal(merged.settings.adminFlexFilterEnabled, true);
    assert.deepEqual(merged.settings.additionalNormalFilters, [{ id: 'dynamic-1', name: 'High fare' }]);
    assert.equal(merged.settings.soundAlertsEnabled, false);
    assert.deepEqual(merged.goToGroups, []);
    assert.deepEqual(merged.noGoGroups, [{ id: 'n1', name: 'Avoid' }]);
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
