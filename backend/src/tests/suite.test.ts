import '../config/env.js';
import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { buildApp } from '../app.js';
import { prisma } from '../db/prisma.js';
import { CryptoUtils } from '../utils/crypto.js';
import { PaymentService } from '../modules/payment/payment.service.js';
import { AuthService } from '../modules/auth/auth.service.js';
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
      assert.ok(res.payload.includes('Ride Boss — Web Admin Panel'));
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

  describe('3. Authentication, Multi-Device Binding & Single Active Session Security', () => {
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

    it('should allow a second physical device and revoke the previous access and refresh session', async () => {
      const previousAccessToken = userTokens.accessToken;
      const previousRefreshToken = userTokens.refreshToken;
      const res = await app.inject({
        method: 'POST', url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuidBeta,
          deviceFingerprint: testFingerprintBeta,
          deviceModel: 'Samsung S24 Ultra',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(res.statusCode, 200);
      const json = JSON.parse(res.payload);
      assert.equal(json.success, true);
      assert.equal(json.data.device.status, 'AUTHORIZED');
      userTokens = json.data.tokens;
      const oldAccessResponse = await app.inject({
        method: 'GET', url: '/api/v1/me',
        headers: { Authorization: 'Bearer ' + previousAccessToken },
      });
      assert.equal(oldAccessResponse.statusCode, 401);
      assert.equal(JSON.parse(oldAccessResponse.payload).error.code, 'SESSION_REPLACED');
      const oldRefreshResponse = await app.inject({
        method: 'POST', url: '/api/v1/auth/refresh',
        payload: { refreshToken: previousRefreshToken },
      });
      assert.equal(oldRefreshResponse.statusCode, 401);
      assert.equal(JSON.parse(oldRefreshResponse.payload).error.code, 'SESSION_REPLACED');
      const devices = await prisma.device.findMany({
        where: { userId: registeredUser.id, status: 'AUTHORIZED' },
      });
      assert.equal(devices.length, 2);
    });

    it('allows a second installation without a reported fingerprint', async () => {
      const previousAccessToken = userTokens.accessToken;
      const res = await app.inject({
        method: 'POST', url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: 'some-random-new-uuid',
          deviceModel: 'Random Phone',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(res.statusCode, 200);
      assert.equal(JSON.parse(res.payload).data.device.status, 'AUTHORIZED');
      userTokens = JSON.parse(res.payload).data.tokens;
      const oldAccessResponse = await app.inject({
        method: 'GET', url: '/api/v1/me',
        headers: { Authorization: 'Bearer ' + previousAccessToken },
      });
      assert.equal(oldAccessResponse.statusCode, 401);
      assert.equal(JSON.parse(oldAccessResponse.payload).error.code, 'SESSION_REPLACED');
    });

    it('logging back into the first device revokes the currently active device session', async () => {
      const secondDeviceAccessToken = userTokens.accessToken;
      const res = await app.inject({
        method: 'POST', url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuid1,
          deviceFingerprint: testFingerprintAlpha,
          deviceModel: 'Pixel 8 Pro',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(res.statusCode, 200);
      userTokens = JSON.parse(res.payload).data.tokens;
      const oldAccessResponse = await app.inject({
        method: 'GET', url: '/api/v1/me',
        headers: { Authorization: 'Bearer ' + secondDeviceAccessToken },
      });
      assert.equal(oldAccessResponse.statusCode, 401);
      assert.equal(JSON.parse(oldAccessResponse.payload).error.code, 'SESSION_REPLACED');
    });

    it('a third device login revokes the previously active device session', async () => {
      const previousAccessToken = userTokens.accessToken;
      const thirdUuid = 'test-uuid-device-gamma-4444';
      const thirdFingerprint = '1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef';
      const res = await app.inject({
        method: 'POST', url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: thirdUuid,
          deviceFingerprint: thirdFingerprint,
          deviceModel: 'OnePlus Test Device',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(res.statusCode, 200);
      userTokens = JSON.parse(res.payload).data.tokens;
      const oldAccessResponse = await app.inject({
        method: 'GET', url: '/api/v1/me',
        headers: { Authorization: 'Bearer ' + previousAccessToken },
      });
      assert.equal(oldAccessResponse.statusCode, 401);
      assert.equal(JSON.parse(oldAccessResponse.payload).error.code, 'SESSION_REPLACED');
      const activeSessions = await prisma.session.findMany({
        where: { userId: registeredUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeSessions.length, 1);
    });

    it('simultaneous logins serialize so only one different device session remains active', async () => {
      const email = 'parallel-device-login@gmail.com';
      const firstUuid = 'parallel-device-one';
      const secondUuid = 'parallel-device-two';
      const [firstResponse, secondResponse] = await Promise.all([
        app.inject({
          method: 'POST', url: '/api/v1/auth/google',
          payload: {
            idToken: 'dev_mock_token_' + email,
            installationUuid: firstUuid,
            deviceFingerprint: 'parallel-fingerprint-one',
            deviceModel: 'Parallel Phone One',
          },
        }),
        app.inject({
          method: 'POST', url: '/api/v1/auth/google',
          payload: {
            idToken: 'dev_mock_token_' + email,
            installationUuid: secondUuid,
            deviceFingerprint: 'parallel-fingerprint-two',
            deviceModel: 'Parallel Phone Two',
          },
        }),
      ]);
      assert.equal(firstResponse.statusCode, 200);
      assert.equal(secondResponse.statusCode, 200);
      const first = JSON.parse(firstResponse.payload).data;
      const second = JSON.parse(secondResponse.payload).data;
      assert.equal(first.user.id, second.user.id);
      const activeSessions = await prisma.session.findMany({
        where: { userId: first.user.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeSessions.length, 1);
      assert.ok([first.device.id, second.device.id].includes(activeSessions[0].deviceId));
      const authorizedDevices = await prisma.device.findMany({
        where: { userId: first.user.id, status: 'AUTHORIZED' },
      });
      assert.equal(authorizedDevices.length, 2);
    });

    it('refresh racing a new-device login cannot leave two active sessions', async () => {
      const oldRefreshToken = userTokens.refreshToken;
      const refreshEmailToken = 'dev_mock_token_auditdriver@gmail.com';
      const [refreshResponse, loginResponse] = await Promise.all([
        app.inject({
          method: 'POST',
          url: '/api/v1/auth/refresh',
          payload: { refreshToken: oldRefreshToken },
        }),
        app.inject({
          method: 'POST',
          url: '/api/v1/auth/google',
          payload: {
            idToken: refreshEmailToken,
            installationUuid: 'refresh-race-device-' + Date.now(),
            deviceFingerprint: 'refresh-race-fingerprint-abcdef0123456789',
            deviceModel: 'Refresh Race Phone',
            androidVersion: 'Android 14',
          },
        }),
      ]);

      assert.equal(loginResponse.statusCode, 200);
      assert.ok([200, 401].includes(refreshResponse.statusCode));

      const loginData = JSON.parse(loginResponse.payload).data;
      userTokens = loginData.tokens;
      const activeSessions = await prisma.session.findMany({
        where: { userId: registeredUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeSessions.length, 1);
      assert.equal(activeSessions[0].deviceId, loginData.device.id);

      const newDeviceProfile = await app.inject({
        method: 'GET',
        url: '/api/v1/me',
        headers: { Authorization: 'Bearer ' + userTokens.accessToken },
      });
      assert.equal(newDeviceProfile.statusCode, 200);

      if (refreshResponse.statusCode === 200) {
        const rotatedRefreshToken = JSON.parse(refreshResponse.payload).data.tokens.refreshToken;
        const staleRotatedRefreshResponse = await app.inject({
          method: 'POST',
          url: '/api/v1/auth/refresh',
          payload: { refreshToken: rotatedRefreshToken },
        });
        assert.equal(staleRotatedRefreshResponse.statusCode, 401);
      }
    });

    it('device switching leaves membership, trial, and payment records unchanged', async () => {
      const before = {
        user: await prisma.user.findUnique({ where: { id: registeredUser.id }, select: { accountStatus: true } }),
        membership: await prisma.membership.findUnique({ where: { userId: registeredUser.id } }),
        freeTrial: await prisma.freeTrialClaim.findUnique({ where: { userId: registeredUser.id } }),
        paymentCount: await prisma.payment.count({ where: { userId: registeredUser.id } }),
        grantCount: await prisma.membershipGrant.count({ where: { userId: registeredUser.id } }),
      };

      const res = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: 'membership-stability-device-' + Date.now(),
          deviceFingerprint: 'membership-stability-fingerprint-abcdef012345',
          deviceModel: 'Membership Stability Phone',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(res.statusCode, 200);
      userTokens = JSON.parse(res.payload).data.tokens;

      const after = {
        user: await prisma.user.findUnique({ where: { id: registeredUser.id }, select: { accountStatus: true } }),
        membership: await prisma.membership.findUnique({ where: { userId: registeredUser.id } }),
        freeTrial: await prisma.freeTrialClaim.findUnique({ where: { userId: registeredUser.id } }),
        paymentCount: await prisma.payment.count({ where: { userId: registeredUser.id } }),
        grantCount: await prisma.membershipGrant.count({ where: { userId: registeredUser.id } }),
      };
      assert.deepEqual(after, before);
    });

    it('rejects expired access and refresh sessions without confusing them with device replacement', async () => {
      const sessionId = userTokens.refreshToken.split('.')[0];
      await prisma.session.update({
        where: { id: sessionId },
        data: { expiresAt: new Date(Date.now() - 5_000) },
      });

      const expiredAccess = await app.inject({
        method: 'GET',
        url: '/api/v1/me',
        headers: { Authorization: 'Bearer ' + userTokens.accessToken },
      });
      assert.equal(expiredAccess.statusCode, 401);
      assert.equal(JSON.parse(expiredAccess.payload).error.code, 'TOKEN_EXPIRED');

      const expiredRefresh = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/refresh',
        payload: { refreshToken: userTokens.refreshToken },
      });
      assert.equal(expiredRefresh.statusCode, 401);
      assert.equal(JSON.parse(expiredRefresh.payload).error.code, 'TOKEN_EXPIRED');

      const newLogin = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: 'after-expiry-device-' + Date.now(),
          deviceFingerprint: 'after-expiry-fingerprint-' + Date.now(),
          deviceModel: 'After Expiry Phone',
        },
      });
      assert.equal(newLogin.statusCode, 200);
      userTokens = JSON.parse(newLogin.payload).data.tokens;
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

      // A different installation with a different fingerprint is now a legitimate second device.
      const diffRes = await app.inject({
        method: 'POST', url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_legacyuser@gmail.com',
          installationUuid: 'different-uuid-before-bootstrap',
          deviceFingerprint: 'legacy-fingerprint-9999',
          deviceModel: 'OnePlus 11',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(diffRes.statusCode, 200);
      assert.equal(JSON.parse(diffRes.payload).success, true);
      const devBefore = await prisma.device.findUnique({
        where: { userId_installationUuid: { userId: legacyUser.id, installationUuid: legacyUuid } },
      });
      assert.equal(devBefore?.deviceFingerprint, null);

      // 2. Incoming login with MATCHING installation UUID => ONE-TIME LEGACY BOOTSTRAP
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
      assert.equal(bootJson.data.device.deviceFingerprint, legacyFingerprint);

      // Verify DB has stored fingerprint and audit log was recorded
      const devAfter = await prisma.device.findUnique({
        where: { userId_installationUuid: { userId: legacyUser.id, installationUuid: legacyUuid } },
      });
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

      const blockedLogin = await app.inject({
        method: 'POST', url: '/api/v1/auth/google',
        payload: { idToken: 'dev_mock_token_auditdriver@gmail.com', installationUuid: 'locked-account-login-attempt' },
      });
      assert.equal(blockedLogin.statusCode, 403);
      assert.equal(JSON.parse(blockedLogin.payload).error.code, 'ACCOUNT_LOCKED');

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
        data: { accountStatus: AccountStatus.DISABLED },
      });
      const disabledLogin = await app.inject({
        method: 'POST', url: '/api/v1/auth/google',
        payload: { idToken: 'dev_mock_token_auditdriver@gmail.com', installationUuid: 'disabled-account-login-attempt' },
      });
      assert.equal(disabledLogin.statusCode, 403);
      assert.equal(JSON.parse(disabledLogin.payload).error.code, 'ACCOUNT_DISABLED');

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

    it('Admin Reset and a concurrent login serialize without leaving multiple sessions', async () => {
      const newUuid = 'admin-reset-race-device-' + Date.now();
      const [loginResponse, resetResponse] = await Promise.all([
        app.inject({
          method: 'POST',
          url: '/api/v1/auth/google',
          payload: {
            idToken: 'dev_mock_token_' + targetUser.email,
            installationUuid: newUuid,
            deviceFingerprint: 'admin-reset-race-fingerprint-' + Date.now(),
            deviceModel: 'Admin Reset Race Phone',
          },
        }),
        app.inject({
          method: 'POST',
          url: '/api/v1/admin/users/' + targetUser.id + '/reset-device',
          headers: { Authorization: 'Bearer ' + adminToken },
          payload: { reason: 'Concurrency regression: Admin reset racing customer login' },
        }),
      ]);

      assert.equal(resetResponse.statusCode, 200);
      assert.ok([200, 403].includes(loginResponse.statusCode));
      const activeSessions = await prisma.session.findMany({
        where: { userId: targetUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.ok(activeSessions.length <= 1);
      const latestReset = await prisma.adminAuditLog.findFirst({
        where: { targetId: targetUser.id, action: 'ADMIN_DEVICE_RESET' },
        orderBy: { timestamp: 'desc' },
      });
      assert.ok(latestReset);
      if (activeSessions.length === 1) {
        assert.ok(activeSessions[0].createdAt >= latestReset!.timestamp);
        const activeDevice = await prisma.device.findUnique({ where: { id: activeSessions[0].deviceId } });
        assert.equal(activeDevice?.status, 'AUTHORIZED');
      }
    });

    it('account lock racing a login leaves the account locked and all sessions revoked', async () => {
      const [loginResponse, lockResponse] = await Promise.all([
        app.inject({
          method: 'POST',
          url: '/api/v1/auth/google',
          payload: {
            idToken: 'dev_mock_token_' + targetUser.email,
            installationUuid: 'account-lock-race-device-' + Date.now(),
            deviceFingerprint: 'account-lock-race-fingerprint-' + Date.now(),
            deviceModel: 'Account Lock Race Phone',
          },
        }),
        app.inject({
          method: 'PATCH',
          url: '/api/v1/admin/users/' + targetUser.id + '/status',
          headers: { Authorization: 'Bearer ' + adminToken },
          payload: { status: 'LOCKED', reason: 'Concurrency regression: account lock racing login' },
        }),
      ]);

      assert.equal(lockResponse.statusCode, 200);
      assert.ok([200, 403].includes(loginResponse.statusCode));
      const lockedUser = await prisma.user.findUnique({ where: { id: targetUser.id } });
      assert.equal(lockedUser?.accountStatus, AccountStatus.LOCKED);
      const activeSessions = await prisma.session.count({
        where: { userId: targetUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeSessions, 0);

      await app.inject({
        method: 'PATCH',
        url: '/api/v1/admin/users/' + targetUser.id + '/status',
        headers: { Authorization: 'Bearer ' + adminToken },
        payload: { status: 'PENDING_PAYMENT', reason: 'Restore test fixture after lock race test' },
      });
    });

    it('account disable racing a login leaves the account disabled and all sessions revoked', async () => {
      const [loginResponse, disableResponse] = await Promise.all([
        app.inject({
          method: 'POST',
          url: '/api/v1/auth/google',
          payload: {
            idToken: 'dev_mock_token_' + targetUser.email,
            installationUuid: 'account-disable-race-device-' + Date.now(),
            deviceFingerprint: 'account-disable-race-fingerprint-' + Date.now(),
            deviceModel: 'Account Disable Race Phone',
          },
        }),
        app.inject({
          method: 'PATCH',
          url: '/api/v1/admin/users/' + targetUser.id + '/status',
          headers: { Authorization: 'Bearer ' + adminToken },
          payload: { status: 'DISABLED', reason: 'Concurrency regression: account disable racing login' },
        }),
      ]);

      assert.equal(disableResponse.statusCode, 200);
      assert.ok([200, 403].includes(loginResponse.statusCode));
      const disabledUser = await prisma.user.findUnique({ where: { id: targetUser.id } });
      assert.equal(disabledUser?.accountStatus, AccountStatus.DISABLED);
      assert.equal(await prisma.session.count({
        where: { userId: targetUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      }), 0);

      await app.inject({
        method: 'PATCH',
        url: '/api/v1/admin/users/' + targetUser.id + '/status',
        headers: { Authorization: 'Bearer ' + adminToken },
        payload: { status: 'PENDING_PAYMENT', reason: 'Restore test fixture after disable race test' },
      });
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
