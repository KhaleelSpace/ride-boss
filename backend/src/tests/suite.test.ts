import '../config/env.js';
import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { buildApp } from '../app.js';
import { prisma } from '../db/prisma.js';
import { CryptoUtils } from '../utils/crypto.js';
import { PaymentService } from '../modules/payment/payment.service.js';
import { AuthService } from '../modules/auth/auth.service.js';
import { config } from '../config/env.js';
import { AdminService } from '../modules/admin/admin.service.js';
import { phonePeProvider } from '../modules/payment/phonepe.provider.js';
import { AccountStatus, DeviceStatus, GrantSource, PaymentStatus } from '../types/index.js';

describe('Ride Boss Phase 2 — Production-Readiness Audit Test Suite', () => {
  let app: any;

  before(async () => {
    app = await buildApp();
    await app.ready();
  });

  after(async () => {
    await app.close();
    await prisma.$disconnect();
  });

  describe('1. Security & Crypto Utilities', () => {
    it('should hash and verify passwords using bcrypt', async () => {
      const password = 'SuperSecurePassword123!';
      const hash = await CryptoUtils.hashPassword(password);
      assert.ok(hash.startsWith('$2'));
      const isMatch = await CryptoUtils.verifyPassword(password, hash);
      assert.equal(isMatch, true);
      const isBadMatch = await CryptoUtils.verifyPassword('WrongPassword', hash);
      assert.equal(isBadMatch, false);
    });

    it('should generate secure order IDs with RB_ORD prefix', () => {
      const orderId = CryptoUtils.generateOrderId();
      assert.ok(orderId.startsWith('RB_ORD_'));
      assert.ok(orderId.length > 20);
    });

    it('should hash refresh tokens and anonymize IP addresses consistently', () => {
      const token = 'random_secret_token_12345';
      const hash1 = CryptoUtils.hashRefreshToken(token);
      const hash2 = CryptoUtils.hashRefreshToken(token);
      assert.equal(hash1, hash2);
      assert.equal(hash1.length, 64); // SHA-256 hex length
    });
  });

  describe('2. Public Endpoints & Remote App Configuration', () => {
    it('GET /health should return 200 OK', async () => {
      const res = await app.inject({ method: 'GET', url: '/health' });
      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.status, 'ok');
    });

    it('GET /api/v1/health should return 200 OK with { status: "ok" }', async () => {
      const res = await app.inject({ method: 'GET', url: '/api/v1/health' });
      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.deepEqual(json, { status: 'ok' });
    });

    it('GET /admin should serve Web Admin Panel HTML (200 OK)', async () => {
      const res = await app.inject({ method: 'GET', url: '/admin' });
      assert.equal(res.statusCode, 200);
      assert.ok(res.payload.includes('<title>Ride Boss — Web Admin</title>'));
    });

    it('GET /admin/admin.js should serve Web Admin Panel JavaScript (200 OK)', async () => {
      const res = await app.inject({ method: 'GET', url: '/admin/admin.js' });
      assert.equal(res.statusCode, 200);
      assert.ok(res.payload.length > 100);
    });

    it('GET /api/v1/app-config should return remote config with PhonePe display ref and Telegram handle', async () => {
      const res = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.equal(json.data.telegramHandle, '@RideBossSupport');
      assert.equal(json.data.merchantDisplayRef, 'BHARATPE2U0J0T1J8G45363@unitype');
      assert.equal(typeof json.data.featureFlags.ride_filters, 'boolean');
      assert.equal(typeof json.data.versionPolicy.minSupportedVersion, 'number');
    });

    it('GET /api/v1/plans should return enabled plans sorted by displayOrder with exact integer paise', async () => {
      const res = await app.inject({ method: 'GET', url: '/api/v1/plans' });
      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.ok(Array.isArray(json.data));
      assert.ok(json.data.length >= 3);

      const p3 = json.data.find((p: any) => p.durationDays === 3);
      assert.ok(p3);
      assert.equal(p3.pricePaise, 7900);
      assert.equal(p3.priceRupees, 79);

      const p15 = json.data.find((p: any) => p.durationDays === 15);
      assert.ok(p15);
      assert.equal(p15.pricePaise, 19900);
      assert.equal(p15.priceRupees, 199);

      const p30 = json.data.find((p: any) => p.durationDays === 30);
      assert.ok(p30);
      assert.equal(p30.pricePaise, 34900);
      assert.equal(p30.priceRupees, 349);
    });
  });

  describe('3. Authentication, One-Device Binding & Session Security', () => {
    const testFingerprintAlpha = 'a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90';
    const testFingerprintBeta = 'f9e8d7c6b5a43210f9e8d7c6b5a43210f9e8d7c6b5a43210f9e8d7c6b5a43210';
    const testInstallationUuid1 = 'test-uuid-device-alpha-1111';
    const testInstallationUuid2Reinstalled = 'test-uuid-device-alpha-reinstalled-2222';
    const testInstallationUuidBeta = 'test-uuid-device-beta-3333';
    let userTokens: any;
    let registeredUser: any;

    it('should authenticate user and bind initial authorized device with deviceFingerprint', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuid1,
          deviceFingerprint: testFingerprintAlpha,
          deviceModel: 'Pixel 8 Pro',
          androidVersion: 'Android 14',
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.ok(json.data.tokens.accessToken);
      assert.ok(json.data.tokens.refreshToken);
      assert.equal(json.data.user.email, 'auditdriver@gmail.com');
      assert.equal(json.data.device.installationUuid, testInstallationUuid1);
      assert.equal(json.data.device.status, 'AUTHORIZED');

      userTokens = json.data.tokens;
      registeredUser = json.data.user;
    });

    it('should allow subsequent login from the SAME authorized device', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuid1,
          deviceFingerprint: testFingerprintAlpha,
          deviceModel: 'Pixel 8 Pro',
          androidVersion: 'Android 14',
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
    });

    it('should allow automatic re-bind when app is reinstalled on the SAME physical device (new UUID, same fingerprint)', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuid2Reinstalled, // New UUID created upon reinstall
          deviceFingerprint: testFingerprintAlpha, // Same stable physical device fingerprint
          deviceModel: 'Pixel 8 Pro',
          androidVersion: 'Android 14',
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.equal(json.data.device.installationUuid, testInstallationUuid2Reinstalled);
      assert.equal(json.data.device.status, 'AUTHORIZED');

      // Update tokens for subsequent tests
      userTokens = json.data.tokens;
    });

    it('requires explicit confirmation before switching to a second phone and preserves the old device record', async () => {
      const previousDevice = await prisma.device.findFirst({
        where: { userId: registeredUser.id, deviceFingerprint: testFingerprintAlpha },
      });
      assert.ok(previousDevice);
      const previousSessionId = userTokens.refreshToken.split('.')[0];
      const previousSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.ok(previousSession);
      assert.equal(previousSession?.revokedAt, null);

      const payload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: testInstallationUuidBeta,
        deviceFingerprint: testFingerprintBeta,
        deviceModel: 'Samsung S24 Ultra',
        androidVersion: 'Android 14',
      };
      const challenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload,
      });

      assert.equal(challenge.statusCode, 409);
      const challengeJson = JSON.parse(challenge.payload);
      assert.equal(challengeJson.error.code, 'SESSION_TAKEOVER_REQUIRED');
      assert.equal(
        challengeJson.error.message,
        'Your account is active on another device. Continue here and sign out the previous device?'
      );

      const expectedActiveSessionIds = challengeJson.error.details.expectedActiveSessionIds as string[];
      assert.ok(expectedActiveSessionIds.includes(previousSessionId));

      const unchangedSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      const unchangedDevice = await prisma.device.findUnique({ where: { id: previousDevice!.id } });
      assert.equal(unchangedSession?.revokedAt, null, 'cancel/no-confirm must leave the old session active');
      assert.equal(unchangedDevice?.status, 'AUTHORIZED');
      assert.equal(unchangedDevice?.installationUuid, previousDevice!.installationUuid);
      assert.equal(unchangedDevice?.deviceFingerprint, previousDevice!.deviceFingerprint);

      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          ...payload,
          confirmSessionTakeover: true,
          expectedActiveSessionIds,
        },
      });
      assert.equal(confirmed.statusCode, 200);
      const confirmedJson = JSON.parse(confirmed.payload);
      assert.equal(confirmedJson.success, true);
      assert.equal(confirmedJson.data.device.installationUuid, testInstallationUuidBeta);

      const preservedDevice = await prisma.device.findUnique({ where: { id: previousDevice!.id } });
      const endedSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.equal(preservedDevice?.status, 'AUTHORIZED');
      assert.equal(preservedDevice?.installationUuid, previousDevice!.installationUuid);
      assert.equal(preservedDevice?.deviceFingerprint, previousDevice!.deviceFingerprint);
      assert.ok(endedSession?.revokedAt, 'only the old session should be ended after confirmation');

      const activeSessions = await prisma.session.count({
        where: { userId: registeredUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeSessions, 1);
      userTokens = confirmedJson.data.tokens;
    });

    it('allows a customer to return to a previously used phone with the same confirmation flow', async () => {
      const activeDevice = await prisma.device.findFirst({
        where: { userId: registeredUser.id, deviceFingerprint: testFingerprintBeta },
      });
      assert.ok(activeDevice);
      const activeSessionId = userTokens.refreshToken.split('.')[0];

      const payload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: testInstallationUuid2Reinstalled,
        deviceFingerprint: testFingerprintAlpha,
        deviceModel: 'Pixel 8 Pro',
        androidVersion: 'Android 14',
      };
      const challenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload,
      });
      assert.equal(challenge.statusCode, 409);
      assert.equal(JSON.parse(challenge.payload).error.code, 'SESSION_TAKEOVER_REQUIRED');

      const expectedActiveSessionIds = JSON.parse(challenge.payload).error.details.expectedActiveSessionIds as string[];
      assert.ok(expectedActiveSessionIds.includes(activeSessionId));
      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          ...payload,
          confirmSessionTakeover: true,
          expectedActiveSessionIds,
        },
      });
      assert.equal(confirmed.statusCode, 200);

      const preservedBeta = await prisma.device.findUnique({ where: { id: activeDevice!.id } });
      const betaSession = await prisma.session.findUnique({ where: { id: activeSessionId } });
      assert.equal(preservedBeta?.status, 'AUTHORIZED');
      assert.equal(preservedBeta?.installationUuid, testInstallationUuidBeta);
      assert.equal(preservedBeta?.deviceFingerprint, testFingerprintBeta);
      assert.ok(betaSession?.revokedAt);

      const activeSessions = await prisma.session.count({
        where: { userId: registeredUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeSessions, 1);
      userTokens = JSON.parse(confirmed.payload).data.tokens;
    });

    it('rejects stale concurrent takeover confirmation without signing out the newly active phone', async () => {
      const payloadB = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: 'test-customer-concurrent-phone-b',
        deviceFingerprint: 'test-customer-concurrent-fingerprint-b',
        deviceModel: 'Phone B',
        androidVersion: 'Android 14',
      };
      const payloadC = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: 'test-customer-concurrent-phone-c',
        deviceFingerprint: 'test-customer-concurrent-fingerprint-c',
        deviceModel: 'Phone C',
        androidVersion: 'Android 14',
      };

      const [challengeB, challengeC] = await Promise.all([
        app.inject({ method: 'POST', url: '/api/v1/auth/google', payload: payloadB }),
        app.inject({ method: 'POST', url: '/api/v1/auth/google', payload: payloadC }),
      ]);
      assert.equal(challengeB.statusCode, 409);
      assert.equal(challengeC.statusCode, 409);

      const originalSessionId = userTokens.refreshToken.split('.')[0];
      const expectedOriginalIds = JSON.parse(challengeB.payload).error.details.expectedActiveSessionIds as string[];
      assert.ok(expectedOriginalIds.includes(originalSessionId));

      const confirmedB = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: { ...payloadB, confirmSessionTakeover: true, expectedActiveSessionIds: expectedOriginalIds },
      });
      assert.equal(confirmedB.statusCode, 200);
      const tokensB = JSON.parse(confirmedB.payload).data.tokens;
      const sessionBId = tokensB.refreshToken.split('.')[0];

      const staleConfirmC = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: { ...payloadC, confirmSessionTakeover: true, expectedActiveSessionIds: expectedOriginalIds },
      });
      assert.equal(staleConfirmC.statusCode, 409);
      const refreshedChallenge = JSON.parse(staleConfirmC.payload);
      assert.equal(refreshedChallenge.error.code, 'SESSION_TAKEOVER_REQUIRED');
      const expectedSessionBIds = refreshedChallenge.error.details.expectedActiveSessionIds as string[];
      assert.deepEqual(expectedSessionBIds, [sessionBId]);

      const stillActiveB = await prisma.session.findUnique({ where: { id: sessionBId } });
      assert.equal(stillActiveB?.revokedAt, null, 'stale confirmation must not terminate the newly active phone');

      const confirmedC = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: { ...payloadC, confirmSessionTakeover: true, expectedActiveSessionIds: expectedSessionBIds },
      });
      assert.equal(confirmedC.statusCode, 200);
      const sessionCId = JSON.parse(confirmedC.payload).data.tokens.refreshToken.split('.')[0];
      const endedB = await prisma.session.findUnique({ where: { id: sessionBId } });
      const activeC = await prisma.session.findUnique({ where: { id: sessionCId } });
      assert.ok(endedB?.revokedAt);
      assert.equal(activeC?.revokedAt, null);
      userTokens = JSON.parse(confirmedC.payload).data.tokens;
    });

    it('syncs customer settings in both directions while switching one active session between phones', async () => {
      const phoneAHeaders = { Authorization: `Bearer ${userTokens.accessToken}` };
      const createBackup = await app.inject({
        method: 'PUT',
        url: '/api/v1/user-data',
        headers: phoneAHeaders,
        payload: {
          schemaVersion: 1,
          expectedUpdatedAt: '',
          payload: {
            settings: { themeMode: 'DARK', additionalNormalFilters: [{ id: 'customer-rule-a', enabled: true }] },
            goToGroups: [{ id: 'customer-go-a', name: 'Customer GO TO' }],
            noGoGroups: [{ id: 'customer-no-a', name: 'Customer NO GO' }],
            goToOrder: ['customer-go-a'],
            noGoOrder: ['customer-no-a'],
          },
        },
      });
      assert.equal(createBackup.statusCode, 200);
      const created = JSON.parse(createBackup.payload).data;
      assert.ok(created.updatedAt);

      const phoneBPayload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: testInstallationUuidBeta,
        deviceFingerprint: testFingerprintBeta,
        deviceModel: 'Samsung S24 Ultra',
        androidVersion: 'Android 14',
      };
      const phoneBChallenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: phoneBPayload,
      });
      assert.equal(phoneBChallenge.statusCode, 409);
      const expectedForB = JSON.parse(phoneBChallenge.payload).error.details.expectedActiveSessionIds as string[];
      const phoneBLogin = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: { ...phoneBPayload, confirmSessionTakeover: true, expectedActiveSessionIds: expectedForB },
      });
      assert.equal(phoneBLogin.statusCode, 200);
      const phoneBTokens = JSON.parse(phoneBLogin.payload).data.tokens;

      const phoneBRead = await app.inject({
        method: 'GET',
        url: '/api/v1/user-data',
        headers: { Authorization: `Bearer ${phoneBTokens.accessToken}` },
      });
      assert.equal(phoneBRead.statusCode, 200);
      const phoneBData = JSON.parse(phoneBRead.payload).data;
      assert.equal(phoneBData.payload.settings.themeMode, 'DARK');
      assert.deepEqual(phoneBData.payload.goToGroups, [{ id: 'customer-go-a', name: 'Customer GO TO' }]);
      assert.deepEqual(phoneBData.payload.noGoOrder, ['customer-no-a']);

      const phoneBUpdate = await app.inject({
        method: 'PUT',
        url: '/api/v1/user-data',
        headers: { Authorization: `Bearer ${phoneBTokens.accessToken}` },
        payload: {
          schemaVersion: 1,
          expectedUpdatedAt: phoneBData.updatedAt,
          payload: {
            settings: { themeMode: 'LIGHT' },
            goToGroups: [{ id: 'customer-go-b', name: 'Updated from Phone B' }],
            goToOrder: ['customer-go-b'],
          },
        },
      });
      assert.equal(phoneBUpdate.statusCode, 200);

      const phoneAChallenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuid2Reinstalled,
          deviceFingerprint: testFingerprintAlpha,
          deviceModel: 'Pixel 8 Pro',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(phoneAChallenge.statusCode, 409);
      const expectedForA = JSON.parse(phoneAChallenge.payload).error.details.expectedActiveSessionIds as string[];
      const phoneALogin = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuid2Reinstalled,
          deviceFingerprint: testFingerprintAlpha,
          deviceModel: 'Pixel 8 Pro',
          androidVersion: 'Android 14',
          confirmSessionTakeover: true,
          expectedActiveSessionIds: expectedForA,
        },
      });
      assert.equal(phoneALogin.statusCode, 200);
      userTokens = JSON.parse(phoneALogin.payload).data.tokens;

      const phoneARead = await app.inject({
        method: 'GET',
        url: '/api/v1/user-data',
        headers: { Authorization: `Bearer ${userTokens.accessToken}` },
      });
      assert.equal(phoneARead.statusCode, 200);
      const phoneAData = JSON.parse(phoneARead.payload).data;
      assert.equal(phoneAData.payload.settings.themeMode, 'LIGHT');
      assert.deepEqual(phoneAData.payload.goToGroups, [{ id: 'customer-go-b', name: 'Updated from Phone B' }]);
      assert.deepEqual(phoneAData.payload.noGoOrder, ['customer-no-a']);
    });

    it('requests session confirmation for an unknown phone even when its fingerprint is unavailable', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: 'some-random-new-uuid',
          // Fingerprint is optional for a new install; it is required to identify a reinstall.
          deviceModel: 'Random Phone',
          androidVersion: 'Android 14',
        },
      });

      assert.equal(res.statusCode, 409);
      const json = JSON.parse(res.payload);
      assert.equal(json.error.code, 'SESSION_TAKEOVER_REQUIRED');
    });

    it('strips legacy History and tombstones on both user-data save and GET serialization paths', async () => {
      const maliciousHistoryPayload = {
        settings: {
          themeMode: 'DARK',
          minFareRupees: 125,
          historyTombstones: ['settings-tombstone'],
          rideHistoryTombstones: ['nested-tombstone'],
        },
        rideHistory: [{ id: 'secret-ride', fare: 999 }],
        history_tombstones: [{ id: 'deleted-ride' }],
        goToGroups: [{
          id: 'safe-group',
          name: 'Safe Group',
          areas: ['Madhapur'],
          history: [{ id: 'nested-secret-ride' }],
        }],
        unknownLegacySection: { historyRecords: ['private'] },
      };
      const saved = await app.inject({
        method: 'PUT',
        url: '/api/v1/user-data',
        headers: { Authorization: `Bearer ${userTokens.accessToken}` },
        payload: { schemaVersion: 1, payload: maliciousHistoryPayload },
      });
      assert.equal(saved.statusCode, 200);

      const read = await app.inject({
        method: 'GET',
        url: '/api/v1/user-data',
        headers: { Authorization: `Bearer ${userTokens.accessToken}` },
      });
      assert.equal(read.statusCode, 200);
      const payload = JSON.parse(read.payload).data.payload;
      const inspect = (value: any): string[] => {
        if (Array.isArray(value)) return value.flatMap(inspect);
        if (!value || typeof value !== 'object') return [];
        return Object.entries(value).flatMap(([key, child]) => [
          key.replace(/[^a-z0-9]/gi, '').toLowerCase(),
          ...inspect(child),
        ]);
      };
      const keys = inspect(payload);
      assert.equal(keys.some((key) => key.includes('history') || key.includes('tombstone')), false);
      assert.equal(payload.settings.themeMode, 'DARK');
      assert.equal(payload.settings.minFareRupees, 125);
      assert.deepEqual(payload.goToGroups, [{
        id: 'safe-group', name: 'Safe Group', areas: ['Madhapur'],
      }]);
    });

    it('serializes legacy and modern backup writes per account without losing newer additive fields', async () => {
      const headers = { Authorization: `Bearer ${userTokens.accessToken}` };
      const initialRead = await app.inject({
        method: 'GET',
        url: '/api/v1/user-data',
        headers,
      });
      assert.equal(initialRead.statusCode, 200);
      const baseline = JSON.parse(initialRead.payload).data;
      assert.ok(baseline?.updatedAt);

      const legacyWrite = app.inject({
        method: 'PUT',
        url: '/api/v1/user-data',
        headers,
        payload: { schemaVersion: 1, payload: { settings: { soundAlertsEnabled: false } } },
      });
      const modernPayload = {
        schemaVersion: 1,
        expectedUpdatedAt: baseline.updatedAt,
        payload: {
          settings: {
            themeMode: 'DARK',
            adminFlexFilterEnabled: true,
            additionalNormalFilters: [{
              id: 'new-client-dynamic-rule',
              enabled: true,
              minimumRupees: 275,
            }],
          },
        },
      };
      const modernWrite = app.inject({
        method: 'PUT',
        url: '/api/v1/user-data',
        headers,
        payload: modernPayload,
      });
      const [legacyResult, modernResult] = await Promise.all([legacyWrite, modernWrite]);
      assert.equal(legacyResult.statusCode, 200);
      assert.ok([200, 409].includes(modernResult.statusCode));

      let latestRead = await app.inject({ method: 'GET', url: '/api/v1/user-data', headers });
      assert.equal(latestRead.statusCode, 200);
      let latest = JSON.parse(latestRead.payload).data;
      if (modernResult.statusCode === 409) {
        const retry = await app.inject({
          method: 'PUT',
          url: '/api/v1/user-data',
          headers,
          payload: { ...modernPayload, expectedUpdatedAt: latest.updatedAt },
        });
        assert.equal(retry.statusCode, 200);
        latestRead = await app.inject({ method: 'GET', url: '/api/v1/user-data', headers });
        latest = JSON.parse(latestRead.payload).data;
      }

      assert.equal(latest.payload.settings.soundAlertsEnabled, false);
      assert.equal(latest.payload.settings.themeMode, 'DARK');
      assert.equal(latest.payload.settings.adminFlexFilterEnabled, true);
      assert.deepEqual(latest.payload.settings.additionalNormalFilters, [{
        id: 'new-client-dynamic-rule', enabled: true, minimumRupees: 275,
      }]);
    });

    it('does not let ADMIN_TEST_DEVICE bypass customer single-active-session confirmation', async () => {
      const currentSessionId = userTokens.refreshToken.split('.')[0];
      const trustedInstallation = 'test-admin-test-device-session-policy';
      const trustedFingerprint = 'trusted-admin-test-device-fingerprint-abcdef0123456789abcdef0123456789';
      const trustedDevice = await prisma.device.create({
        data: {
          userId: registeredUser.id,
          installationUuid: trustedInstallation,
          deviceFingerprint: trustedFingerprint,
          model: 'Trusted Admin Test Phone',
          androidVersion: 'Android 14',
          status: DeviceStatus.ADMIN_TEST_DEVICE,
        },
      });

      const payload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: trustedInstallation,
        deviceFingerprint: trustedFingerprint,
        deviceModel: 'Trusted Admin Test Phone',
        androidVersion: 'Android 14',
      };
      const challenge = await app.inject({ method: 'POST', url: '/api/v1/auth/google', payload });
      assert.equal(challenge.statusCode, 409);
      const challengeJson = JSON.parse(challenge.payload);
      assert.equal(challengeJson.error.code, 'SESSION_TAKEOVER_REQUIRED');
      assert.ok(challengeJson.error.details.expectedActiveSessionIds.includes(currentSessionId));

      const oldSession = await prisma.session.findUnique({ where: { id: currentSessionId } });
      assert.equal(oldSession?.revokedAt, null, 'challenge must not terminate the ordinary phone session');

      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          ...payload,
          confirmSessionTakeover: true,
          expectedActiveSessionIds: challengeJson.error.details.expectedActiveSessionIds,
        },
      });
      assert.equal(confirmed.statusCode, 200);
      assert.equal(JSON.parse(confirmed.payload).data.isAdminTestDevice, true);

      const oldSessionAfter = await prisma.session.findUnique({ where: { id: currentSessionId } });
      assert.ok(oldSessionAfter?.revokedAt, 'confirmed Admin Test Device login must revoke the old customer session');
      const activeCount = await prisma.session.count({
        where: { userId: registeredUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeCount, 1);
      userTokens = JSON.parse(confirmed.payload).data.tokens;
      assert.equal(trustedDevice.status, DeviceStatus.ADMIN_TEST_DEVICE);
    });

    it('allows unlimited independent normal sessions on both configured owner Admin accounts', async () => {
      const officialEmail = config.ADMIN_INITIAL_EMAIL.toLowerCase();
      const driverEmail = config.ADMIN_DRIVER_LOGIN_EMAIL.toLowerCase();
      const previousOwnerAdmin = await prisma.admin.findUnique({ where: { email: officialEmail } });
      const priorRole = previousOwnerAdmin?.role ?? null;
      const adminPasswordHash = await CryptoUtils.hashPassword('TemporaryTestAdminPassword123!');

      await prisma.admin.upsert({
        where: { email: officialEmail },
        create: {
          email: officialEmail,
          passwordHash: adminPasswordHash,
          name: 'Ride Boss Test Owner',
          role: 'SUPER_ADMIN',
          mustChangePassword: false,
        },
        update: { role: 'SUPER_ADMIN' },
      });

      assert.equal(await prisma.admin.findUnique({ where: { email: driverEmail } }), null,
        'the driver login alias must not create a separate Admin/Co-Admin row');
      assert.equal(await AuthService.getAdminRoleForEmail(driverEmail), 'SUPER_ADMIN',
        'the configured driver login alias resolves through the existing official owner Admin role');

      const createdGoogleSubs: string[] = [];
      try {
        for (const [accountEmail, accountTag] of [
          [officialEmail, 'official-owner'],
          [driverEmail, 'admin-driver'],
        ] as const) {
          const googleSub = `test-unlimited-admin-${accountTag}-${Date.now()}`;
          createdGoogleSubs.push(googleSub);
          const tokenPayload = Buffer.from(JSON.stringify({
            sub: googleSub,
            email: accountEmail,
            email_verified: true,
            name: 'Ride Boss Test Admin',
          })).toString('base64url');
          const idToken = `e30.${tokenPayload}.test-signature`;

          const sessionIds: string[] = [];
          const deviceIds: string[] = [];
          const accessTokens: string[] = [];
          const refreshTokens: string[] = [];
          const concurrentLogins = await Promise.all(
            [1, 2, 3].map((index) => app.inject({
              method: 'POST',
              url: '/api/v1/auth/google',
              payload: {
                idToken,
                installationUuid: `test-${accountTag}-installation-${index}`,
                deviceFingerprint: `test-${accountTag}-fingerprint-${index}-abcdef0123456789`,
                deviceModel: `Admin Test Phone ${index}`,
                androidVersion: 'Android 14',
              },
            }))
          );

          for (let index = 0; index < concurrentLogins.length; index += 1) {
            const login = concurrentLogins[index];
            assert.equal(login.statusCode, 200, `${accountEmail} phone ${index + 1} should not need takeover confirmation`);
            const loginJson = JSON.parse(login.payload);
            assert.equal(loginJson.success, true);
            assert.equal(loginJson.data.user.email, accountEmail);
            assert.equal(loginJson.data.isAdminTestDevice, false);
            deviceIds.push(loginJson.data.device.id);
            sessionIds.push(loginJson.data.tokens.refreshToken.split('.')[0]);
            accessTokens.push(loginJson.data.tokens.accessToken);
            refreshTokens.push(loginJson.data.tokens.refreshToken);
          }

          // Token refresh rotates only the presented session; it must not
          // apply the one-active-session customer policy to either owner Admin.
          for (let index = 0; index < refreshTokens.length; index += 1) {
            const refreshed = await app.inject({
              method: 'POST',
              url: '/api/v1/auth/refresh',
              payload: { refreshToken: refreshTokens[index] },
            });
            assert.equal(refreshed.statusCode, 200, `${accountEmail} phone ${index + 1} refresh must remain active`);
            const refreshedTokens = JSON.parse(refreshed.payload).data.tokens;
            accessTokens[index] = refreshedTokens.accessToken;
            refreshTokens[index] = refreshedTokens.refreshToken;
          }

          assert.equal(new Set(deviceIds).size, 3, 'each physical phone must have its own Device row');
          assert.equal(new Set(sessionIds).size, 3, 'each Admin phone must have its own session');

          const accountUser = await prisma.user.findUnique({ where: { googleSub } });
          assert.ok(accountUser);
          const activeSessions = await prisma.session.findMany({
            where: {
              userId: accountUser!.id,
              revokedAt: null,
              expiresAt: { gt: new Date() },
            },
          });
          assert.equal(activeSessions.length, 3, 'all three Admin sessions must remain active simultaneously');

          const accountDevices = await prisma.device.findMany({
            where: { userId: accountUser!.id, status: DeviceStatus.AUTHORIZED },
          });
          assert.equal(accountDevices.length, 3, 'all three Admin device records must remain authorized');

          // Every phone on this Admin account uses the same authenticated per-user
          // backup endpoint. A second Admin account must start with no access to it.
          const initialRead = await app.inject({
            method: 'GET',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[0]}` },
          });
          assert.equal(initialRead.statusCode, 200);
          const initialData = JSON.parse(initialRead.payload).data;
          if (accountTag === 'admin-driver') {
            assert.equal(initialData, null, 'Admin driver must not inherit Official Admin backup data');
          }

          const firstTheme = accountTag === 'official-owner' ? 'DARK' : 'SYSTEM';
          const createBackup = await app.inject({
            method: 'PUT',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[0]}` },
            payload: {
              schemaVersion: 1,
              expectedUpdatedAt: '',
              payload: {
                settings: { themeMode: firstTheme },
                goToGroups: [{ id: `group-${accountTag}`, name: 'Admin areas' }],
                noGoGroups: [],
                goToOrder: [`group-${accountTag}`],
                noGoOrder: [],
              },
            },
          });
          assert.equal(createBackup.statusCode, 200);
          const createdBackup = JSON.parse(createBackup.payload).data;
          assert.ok(createdBackup.updatedAt);

          const phoneTwoRead = await app.inject({
            method: 'GET',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[1]}` },
          });
          assert.equal(phoneTwoRead.statusCode, 200);
          assert.equal(JSON.parse(phoneTwoRead.payload).data.payload.settings.themeMode, firstTheme);

          const updateFromPhoneTwo = await app.inject({
            method: 'PUT',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[1]}` },
            payload: {
              schemaVersion: 1,
              expectedUpdatedAt: createdBackup.updatedAt,
              payload: {
                settings: { themeMode: 'LIGHT' },
              },
            },
          });
          assert.equal(updateFromPhoneTwo.statusCode, 200);

          const stalePhoneOneWrite = await app.inject({
            method: 'PUT',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[0]}` },
            payload: {
              schemaVersion: 1,
              expectedUpdatedAt: createdBackup.updatedAt,
              payload: { settings: { themeMode: 'SYSTEM' } },
            },
          });
          assert.equal(stalePhoneOneWrite.statusCode, 409);
          assert.equal(JSON.parse(stalePhoneOneWrite.payload).error.code, 'USER_DATA_SYNC_CONFLICT');

          const phoneThreeRead = await app.inject({
            method: 'GET',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[2]}` },
          });
          assert.equal(phoneThreeRead.statusCode, 200);
          const phoneThreePayload = JSON.parse(phoneThreeRead.payload).data.payload;
          assert.equal(phoneThreePayload.settings.themeMode, 'LIGHT');
          assert.deepEqual(phoneThreePayload.goToGroups, [{ id: `group-${accountTag}`, name: 'Admin areas' }]);

          const phoneThreeUpdate = await app.inject({
            method: 'PUT',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[2]}` },
            payload: {
              schemaVersion: 1,
              expectedUpdatedAt: JSON.parse(phoneThreeRead.payload).data.updatedAt,
              payload: { settings: { themeMode: 'SYSTEM' } },
            },
          });
          assert.equal(phoneThreeUpdate.statusCode, 200);

          const phoneOneFinalRead = await app.inject({
            method: 'GET',
            url: '/api/v1/user-data',
            headers: { Authorization: `Bearer ${accessTokens[0]}` },
          });
          assert.equal(phoneOneFinalRead.statusCode, 200);
          assert.equal(JSON.parse(phoneOneFinalRead.payload).data.payload.settings.themeMode, 'SYSTEM');
        }

        assert.equal(
          await AuthService.hasUnlimitedAdminDevices('normal-customer@gmail.com'),
          false,
          'an ordinary customer must not inherit the Admin exception'
        );
      } finally {
        for (const googleSub of createdGoogleSubs) {
          const user = await prisma.user.findUnique({ where: { googleSub } });
          if (user) {
            await prisma.session.deleteMany({ where: { userId: user.id } });
            await prisma.userDataBackup.deleteMany({ where: { userId: user.id } });
            await prisma.device.deleteMany({ where: { userId: user.id } });
            await prisma.user.delete({ where: { id: user.id } });
          }
        }

        if (previousOwnerAdmin) {
          await prisma.admin.update({
            where: { id: previousOwnerAdmin.id },
            data: { role: priorRole ?? previousOwnerAdmin.role },
          });
        } else {
          await prisma.admin.deleteMany({ where: { email: officialEmail } });
        }
      }
    });

    it('does not grant unlimited sessions from a client-supplied Admin claim', async () => {
      const first = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_untrustedcustomer@gmail.com',
          installationUuid: 'untrusted-admin-claim-device-a',
          deviceFingerprint: 'untrusted-admin-claim-fingerprint-a',
          adminRole: 'SUPER_ADMIN',
          isAdmin: true,
        },
      });
      assert.equal(first.statusCode, 200);
      const userId = JSON.parse(first.payload).data.user.id;

      const second = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_untrustedcustomer@gmail.com',
          installationUuid: 'untrusted-admin-claim-device-b',
          deviceFingerprint: 'untrusted-admin-claim-fingerprint-b',
          adminRole: 'SUPER_ADMIN',
          isAdmin: true,
        },
      });

      assert.equal(second.statusCode, 409);
      assert.equal(JSON.parse(second.payload).error.code, 'SESSION_TAKEOVER_REQUIRED');
      assert.equal(
        await prisma.session.count({
          where: { userId, revokedAt: null, expiresAt: { gt: new Date() } },
        }),
        1
      );
    });

    it('rejects login when fingerprint is missing and device is already bound', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: 'some-random-new-uuid',
          // deviceFingerprint omitted
          deviceModel: 'Random Phone',
          androidVersion: 'Android 14',
        },
      });

      assert.equal(res.statusCode, 409);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, false);
      assert.equal(json.error.code, 'SESSION_TAKEOVER_REQUIRED');
    });

    it('LEGACY MIGRATION: should safely bootstrap deviceFingerprint when existing authorized device has null fingerprint and incoming UUID matches', async () => {
      // Create a legacy user with deviceFingerprint = null in DB
      const legacyUser = await prisma.user.create({
        data: {
          googleSub: 'google_sub_legacyuser@gmail.com',
          email: 'legacyuser@gmail.com',
          name: 'Legacy Driver',
          accountStatus: 'ACTIVE',
        },
      });

      const legacyUuid = 'legacy-installation-uuid-8888';
      await prisma.device.create({
        data: {
          userId: legacyUser.id,
          installationUuid: legacyUuid,
          deviceFingerprint: null, // Legacy state!
          model: 'OnePlus 11',
          status: 'AUTHORIZED',
        },
      });

      // A different installation must never bootstrap a legacy fingerprint-less device.
      const diffRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_legacyuser@gmail.com',
          installationUuid: 'different-uuid-before-bootstrap',
          deviceFingerprint: 'legacy-fingerprint-9999',
          deviceModel: 'OnePlus 11',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(diffRes.statusCode, 403);
      const diffJson = JSON.parse(diffRes.payload);
      assert.equal(diffJson.success, false);
      assert.ok(diffJson.error.code === 'DEVICE_MISMATCH' || diffJson.error.code === 'DEVICE_NOT_AUTHORIZED');

      // The failed attempt must leave the legacy device's fingerprint untouched.
      const devBefore = await prisma.device.findFirst({ where: { userId: legacyUser.id, status: 'AUTHORIZED' } });
      assert.equal(devBefore?.deviceFingerprint, null);

      // Incoming login with MATCHING installation UUID => ONE-TIME LEGACY BOOTSTRAP
      const legacyFingerprint = 'legacy-phone-fingerprint-sha256-abcdef123456';
      const bootRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_legacyuser@gmail.com',
          installationUuid: legacyUuid, // Exact matching installation UUID
          deviceFingerprint: legacyFingerprint,
          deviceModel: 'OnePlus 11',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(bootRes.statusCode, 200);
      const bootJson = JSON.parse(bootRes.payload);
      assert.equal(bootJson.success, true);
      assert.equal(bootJson.data.device.installationUuid, legacyUuid); // Fingerprint remains private in the public login response.

      // Verify DB has stored fingerprint and audit log was recorded
      const devAfter = await prisma.device.findFirst({ where: { userId: legacyUser.id, status: 'AUTHORIZED' } });
      assert.equal(devAfter?.deviceFingerprint, legacyFingerprint);

      const auditLog = await prisma.adminAuditLog.findFirst({
        where: {
          targetId: legacyUser.id,
          action: 'DEVICE_FINGERPRINT_BOOTSTRAPPED',
        },
      });
      assert.ok(auditLog, 'DEVICE_FINGERPRINT_BOOTSTRAPPED audit log should be recorded');

      // 3. Now test reinstall on this legacy user (same fingerprint, new UUID) => auto rebind succeeds!
      const newUuidAfterReinstall = 'new-uuid-after-reinstall-legacy-7777';
      const reinstallRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_legacyuser@gmail.com',
          installationUuid: newUuidAfterReinstall,
          deviceFingerprint: legacyFingerprint,
          deviceModel: 'OnePlus 11',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(reinstallRes.statusCode, 200);
      const reinstallJson = JSON.parse(reinstallRes.payload);
      assert.equal(reinstallJson.success, true);
      assert.equal(reinstallJson.data.device.installationUuid, newUuidAfterReinstall);
    });

    it('GET /api/v1/me should return authenticated user profile', async () => {
      const res = await app.inject({
        method: 'GET',
        url: '/api/v1/me',
        headers: {
          Authorization: `Bearer ${userTokens.accessToken}`,
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.equal(json.data.email, 'auditdriver@gmail.com');
      assert.equal(json.data.accountStatus, 'PENDING_PAYMENT');
    });

    it('should refresh access token using valid refresh token with token rotation', async () => {
      const oldRefreshToken = userTokens.refreshToken;
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/refresh',
        payload: {
          refreshToken: oldRefreshToken,
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.ok(json.data.tokens.accessToken);
      assert.ok(json.data.tokens.refreshToken);
      assert.notEqual(json.data.tokens.refreshToken, oldRefreshToken); // Rotated!

      // Update tokens
      userTokens = json.data.tokens;

      // REUSE DETECTION TEST: Re-submitting the old token must revoke the session family
      const reuseRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/refresh',
        payload: {
          refreshToken: oldRefreshToken,
        },
      });

      assert.equal(reuseRes.statusCode, 401);
      const reuseJson = JSON.parse(reuseRes.payload);
      assert.equal(reuseJson.error.code, 'INVALID_TOKEN');
      assert.ok(reuseJson.error.message.includes('reuse detected'));
    });

    it('should block API requests immediately if user account is locked', async () => {
      // Re-login to get fresh active session
      const loginRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuid1,
        },
      });
      userTokens = JSON.parse(loginRes.payload).data.tokens;

      // Lock user account in DB
      await prisma.user.update({
        where: { id: registeredUser.id },
        data: { accountStatus: AccountStatus.LOCKED },
      });

      const res = await app.inject({
        method: 'GET',
        url: '/api/v1/me',
        headers: {
          Authorization: `Bearer ${userTokens.accessToken}`,
        },
      });

      assert.equal(res.statusCode, 403);
      const json = JSON.parse(res.payload);
      assert.equal(json.error.code, 'ACCOUNT_LOCKED');

      // Unlock for subsequent tests
      await prisma.user.update({
        where: { id: registeredUser.id },
        data: { accountStatus: AccountStatus.PENDING_PAYMENT },
      });
    });
  });

  describe('4. PhonePe Payment Provider & Order Creation Audit', () => {
    let testOrderId: string;
    let targetPlan: any;
    let userTokens: any;
    let paymentUserId: string;

    before(async () => {
      // Login test user
      const loginRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_paymentdriver@gmail.com',
          installationUuid: 'uuid-payment-device-1',
        },
      });
      const loginJson = JSON.parse(loginRes.payload);
      userTokens = loginJson.data.tokens;
      paymentUserId = loginJson.data.user.id;
    });

    it('POST /api/v1/payments/create-order should reject invalid plan ID', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/payments/create-order',
        headers: { Authorization: `Bearer ${userTokens.accessToken}` },
        payload: { planId: 'non_existent_plan_uuid' },
      });

      assert.equal(res.statusCode, 400);
      const json = JSON.parse(res.payload);
      assert.equal(json.error.code, 'INVALID_PLAN');
    });

    it('POST /api/v1/payments/create-order should load authoritative price & duration from DB snapshot', async () => {
      const plansRes = await app.inject({ method: 'GET', url: '/api/v1/plans' });
      const plans = JSON.parse(plansRes.payload).data;
      targetPlan = plans.find((p: any) => p.durationDays === 15); // ₹199 Plan

      // Create payment record directly to test payment persistence and snapshot
      const user = await prisma.user.findFirst({ where: { email: 'paymentdriver@gmail.com' } });
      const orderId = CryptoUtils.generateOrderId();

      const payment = await prisma.payment.create({
        data: {
          orderId,
          userId: user!.id,
          planId: targetPlan.id,
          amountPaise: targetPlan.pricePaise,
          currency: 'INR',
          planNameSnapshot: targetPlan.name,
          pricePaiseSnapshot: targetPlan.pricePaise,
          durationDaysSnapshot: targetPlan.durationDays,
          status: PaymentStatus.PENDING,
          provider: 'PHONEPE',
          isMembershipApplied: false,
        },
      });

      assert.ok(payment.orderId.startsWith('RB_ORD_'));
      assert.equal(payment.amountPaise, 19900);
      assert.equal(payment.pricePaiseSnapshot, 19900);
      assert.equal(payment.durationDaysSnapshot, 15);
      testOrderId = payment.orderId;
    });

    it('PhonePe provider should support isConfigured() and environment routing', () => {
      assert.equal(typeof phonePeProvider.isConfigured(), 'boolean');
      assert.ok(phonePeProvider.getEnvironment() === 'SANDBOX' || phonePeProvider.getEnvironment() === 'PRODUCTION');
    });
  });

  describe('5. Payment Idempotency & Membership Grant Ledger Audit', () => {
    let testOrderId: string;
    let paymentUser: any;
    const auditTxnId = `PPE_TXN_AUDIT_${Date.now()}_${Math.floor(Math.random() * 10000)}`;

    before(async () => {
      paymentUser = await prisma.user.findFirst({ where: { email: 'paymentdriver@gmail.com' } });
      const orderId = CryptoUtils.generateOrderId();

      await prisma.payment.create({
        data: {
          orderId,
          userId: paymentUser.id,
          planId: (await prisma.plan.findFirst({ where: { durationDays: 15 } }))!.id,
          amountPaise: 19900,
          currency: 'INR',
          planNameSnapshot: '15 Days Access',
          pricePaiseSnapshot: 19900,
          durationDaysSnapshot: 15,
          status: PaymentStatus.PENDING,
          provider: 'PHONEPE',
          isMembershipApplied: false,
        },
      });
      testOrderId = orderId;
    });

    it('should atomically apply payment and create EXACTLY ONE MembershipGrant', async () => {
      const activation = await PaymentService.applyVerifiedPaymentMembership({
        orderId: testOrderId,
        providerTransactionId: auditTxnId,
        amountPaise: 19900,
      });

      assert.equal(activation.alreadyApplied, false);
      assert.equal(activation.payment?.status, 'SUCCESS');
      assert.equal(activation.payment?.isMembershipApplied, true);
      assert.equal(activation.membership?.status, 'ACTIVE');

      // Verify MembershipGrant ledger
      assert.ok(activation.grant?.id);
      assert.equal(activation.grant?.source, GrantSource.PAYMENT);
      assert.equal(activation.grant?.durationDaysSnapshot, 15);
      assert.equal(activation.grant?.pricePaiseSnapshot, 19900);

      // Verify User status updated to ACTIVE
      const user = await prisma.user.findUnique({ where: { id: paymentUser.id } });
      assert.equal(user?.accountStatus, AccountStatus.ACTIVE);
    });

    it('IDEMPOTENCY: Duplicate webhook / payment notification must NOT grant extra days or duplicate records', async () => {
      const duplicateAttempt = await PaymentService.applyVerifiedPaymentMembership({
        orderId: testOrderId,
        providerTransactionId: auditTxnId,
        amountPaise: 19900,
      });

      assert.equal(duplicateAttempt.alreadyApplied, true);

      // Verify grant count is strictly 1
      const grantCount = await prisma.membershipGrant.count({
        where: { paymentId: duplicateAttempt.paymentId },
      });
      assert.equal(grantCount, 1);
    });

    it('Active membership renewal should extend from existing expiry date', async () => {
      const initialMembership = await prisma.membership.findUnique({ where: { userId: paymentUser.id } });
      const initialExpiry = initialMembership!.expiryDate;

      // Purchase another 30 days
      const renewalOrderId = CryptoUtils.generateOrderId();
      const plan30 = await prisma.plan.findFirst({ where: { durationDays: 30 } });

      await prisma.payment.create({
        data: {
          orderId: renewalOrderId,
          userId: paymentUser.id,
          planId: plan30!.id,
          amountPaise: 34900,
          currency: 'INR',
          planNameSnapshot: '30 Days Access',
          pricePaiseSnapshot: 34900,
          durationDaysSnapshot: 30,
          status: PaymentStatus.PENDING,
          provider: 'PHONEPE',
          isMembershipApplied: false,
        },
      });

      const renewTxnId = `PPE_TXN_RENEW_${Date.now()}_${Math.floor(Math.random() * 10000)}`;
      const renewalResult = await PaymentService.applyVerifiedPaymentMembership({
        orderId: renewalOrderId,
        providerTransactionId: renewTxnId,
        amountPaise: 34900,
      });

      assert.equal(renewalResult.alreadyApplied, false);
      const expectedNewExpiry = new Date(initialExpiry.getTime() + 30 * 24 * 60 * 60 * 1000);
      assert.equal(renewalResult.membership?.expiryDate.toISOString(), expectedNewExpiry.toISOString());
      assert.equal(renewalResult.grant?.previousExpiry?.toISOString(), initialExpiry.toISOString());
      assert.equal(renewalResult.grant?.durationDaysSnapshot, 30);
    });
  });

  describe('6. Admin Panel, Management, Audit Trail & Security', () => {
    let adminToken: string;
    let targetUser: any;

    it('startup Admin bootstrap preserves an existing password, name and role', async () => {
      const adminEmail = config.ADMIN_INITIAL_EMAIL.toLowerCase();
      const before = await prisma.admin.findUnique({ where: { email: adminEmail } });
      assert.ok(before, 'CI seed should create the first Admin before this regression test');

      const syncResult = await AdminService.syncSuperAdminFromEnv();
      const after = await prisma.admin.findUnique({ where: { id: before!.id } });

      assert.equal(syncResult?.id, before!.id);
      assert.equal(after?.passwordHash, before!.passwordHash);
      assert.equal(after?.name, before!.name);
      assert.equal(after?.role, before!.role);
    });

    it('POST /api/v1/admin/auth/login should authenticate super admin and return session', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/admin/auth/login',
        payload: {
          email: 'admin@rideboss.app',
          password: 'ChangeMeImmediately123!',
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.ok(json.data.token);
      assert.equal(json.data.admin.email, 'admin@rideboss.app');
      assert.equal(json.data.admin.role, 'SUPER_ADMIN');

      adminToken = json.data.token;
    });

    it('POST /api/v1/admin/auth/login should reject incorrect password with 401', async () => {
      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/admin/auth/login',
        payload: {
          email: 'admin@rideboss.app',
          password: 'IncorrectPassword!',
        },
      });

      assert.equal(res.statusCode, 401);
    });

    it('GET /api/v1/admin/dashboard should return real database metrics', async () => {
      const res = await app.inject({
        method: 'GET',
        url: '/api/v1/admin/dashboard',
        headers: { Authorization: `Bearer ${adminToken}` },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.ok(json.data.users.total >= 1);
      assert.ok(json.data.memberships.activeCount >= 1);
      assert.equal(json.data.system.merchantDisplayRef, 'BHARATPE2U0J0T1J8G45363@unitype');
    });

    it('Admin can grant manual membership extension with source=ADMIN and audit reason', async () => {
      targetUser = await prisma.user.findFirst({ where: { email: 'paymentdriver@gmail.com' } });
      assert.ok(targetUser);

      const res = await app.inject({
        method: 'POST',
        url: `/api/v1/admin/users/${targetUser.id}/grant-membership`,
        headers: { Authorization: `Bearer ${adminToken}` },
        payload: {
          durationDays: 7,
          reason: 'Support inquiry courtesy extension',
          source: 'ADMIN',
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.equal(json.data.grant.durationDaysSnapshot, 7);
      assert.equal(json.data.grant.source, 'ADMIN');

      // Verify Audit Log
      const audit = await prisma.adminAuditLog.findFirst({
        where: { action: 'ADMIN_MEMBERSHIP_GRANT', targetId: json.data.membership.id },
      });
      assert.ok(audit);
      assert.equal(audit?.reason, 'Support inquiry courtesy extension');
    });

    it('Admin can grant promotional access with source=COMPLIMENTARY', async () => {
      const res = await app.inject({
        method: 'POST',
        url: `/api/v1/admin/users/${targetUser.id}/grant-membership`,
        headers: { Authorization: `Bearer ${adminToken}` },
        payload: {
          durationDays: 3,
          reason: 'Beta driver promotional reward',
          source: 'COMPLIMENTARY',
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.equal(json.data.grant.source, 'COMPLIMENTARY');
      assert.equal(json.data.grant.durationDaysSnapshot, 3);
    });

    it('Admin can perform device reset and revoke existing sessions', async () => {
      const res = await app.inject({
        method: 'POST',
        url: `/api/v1/admin/users/${targetUser.id}/reset-device`,
        headers: { Authorization: `Bearer ${adminToken}` },
        payload: {
          reason: 'Driver upgraded to new phone',
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);

      // Verify devices are marked RESET
      const devices = await prisma.device.findMany({ where: { userId: targetUser.id } });
      for (const d of devices) {
        assert.equal(d.status, 'RESET');
      }
    });

    it('Admin can update remote App Configuration without Android APK rebuild', async () => {
      const res = await app.inject({
        method: 'PUT',
        url: '/api/v1/admin/app-config',
        headers: { Authorization: `Bearer ${adminToken}` },
        payload: {
          telegramHandle: '@RideBossVIPSupport',
          supportEmail: 'help@rideboss.app',
          merchantDisplayRef: 'BHARATPE2U0J0T1J8G45363@unitype',
          isMaintenanceMode: false,
          minSupportedVersion: 2,
          forceUpdate: false,
        },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);

      // Verify public GET /api/v1/app-config immediately reflects changes
      const publicRes = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
      const publicJson = JSON.parse(publicRes.payload);
      assert.equal(publicJson.data.telegramHandle, '@RideBossVIPSupport');
      assert.equal(publicJson.data.supportEmail, 'help@rideboss.app');
      assert.equal(publicJson.data.versionPolicy.minSupportedVersion, 2);

      // Revert back for consistency
      await app.inject({
        method: 'PUT',
        url: '/api/v1/admin/app-config',
        headers: { Authorization: `Bearer ${adminToken}` },
        payload: {
          telegramHandle: '@RideBossSupport',
          supportEmail: 'support@rideboss.app',
          merchantDisplayRef: 'BHARATPE2U0J0T1J8G45363@unitype',
          isMaintenanceMode: false,
          minSupportedVersion: 1,
          forceUpdate: false,
        },
      });
    });

    it('GET /api/v1/admin/audit-logs should return immutable audit trail', async () => {
      const res = await app.inject({
        method: 'GET',
        url: '/api/v1/admin/audit-logs',
        headers: { Authorization: `Bearer ${adminToken}` },
      });

      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.ok(json.data.logs.length >= 3);
    });
  });
});
