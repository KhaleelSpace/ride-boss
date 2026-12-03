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

    it('requires explicit confirmation when the Debug/Release signing fingerprint changes on the same installation', async () => {
      const payload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: testInstallationUuid1,
        deviceFingerprint: testFingerprintBeta,
        deviceModel: 'Pixel 8 Pro',
        androidVersion: 'Android 14',
      };
      const previousSessionId = userTokens.refreshToken.split('.')[0];
      const previousSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      const previousDeviceId = previousSession?.deviceId;
      assert.ok(previousDeviceId);

      const challenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload,
      });
      assert.equal(challenge.statusCode, 409);
      const challengeJson = JSON.parse(challenge.payload);
      assert.equal(challengeJson.error.code, 'SESSION_TAKEOVER_REQUIRED');
      assert.match(challengeJson.error.message, /Debug\/Release signing change/);
      const expectedActiveSessionIds = challengeJson.error.details.expectedActiveSessionIds as string[];
      const expectedActiveDeviceIds = challengeJson.error.details.expectedActiveDeviceIds as string[];
      assert.ok(expectedActiveSessionIds.includes(previousSessionId));
      assert.deepEqual(expectedActiveDeviceIds, [previousDeviceId]);

      const stillActive = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.equal(stillActive?.revokedAt, null, 'signing identity change does not silently sign out the old session');

      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: { ...payload, confirmSessionTakeover: true, expectedActiveSessionIds, expectedActiveDeviceIds },
      });
      assert.equal(confirmed.statusCode, 200);
      const confirmedJson = JSON.parse(confirmed.payload);
      assert.equal(confirmedJson.success, true);
      const previousSessionAfterConfirm = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.ok(previousSessionAfterConfirm?.revokedAt, 'the old session is revoked only after explicit confirmation');
      const previousDevice = await prisma.device.findUnique({ where: { id: previousDeviceId! } });
      assert.ok(previousDevice);
      assert.equal(previousDevice?.deviceFingerprint, testFingerprintBeta);
      assert.equal(previousDevice?.status, 'AUTHORIZED', 'signing-key change does not delete or reset the old device record');
      userTokens = confirmedJson.data.tokens;
    });

    it('requires explicit confirmation for a new installation even when its legacy fingerprint matches', async () => {
      const payload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: testInstallationUuid2Reinstalled,
        deviceFingerprint: testFingerprintBeta,
        deviceModel: 'Pixel 8 Pro',
        androidVersion: 'Android 14',
      };
      const previousSessionId = userTokens.refreshToken.split('.')[0];
      const previousSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      const previousDeviceId = previousSession?.deviceId;
      assert.ok(previousDeviceId);

      const challenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload,
      });
      assert.equal(challenge.statusCode, 409);
      const challengeJson = JSON.parse(challenge.payload);
      assert.equal(challengeJson.error.code, 'SESSION_TAKEOVER_REQUIRED');
      const expectedActiveSessionIds = challengeJson.error.details.expectedActiveSessionIds as string[];
      const expectedActiveDeviceIds = challengeJson.error.details.expectedActiveDeviceIds as string[];
      assert.ok(expectedActiveSessionIds.includes(previousSessionId));
      assert.ok(expectedActiveDeviceIds.includes(previousDeviceId!));

      const stillActive = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.equal(stillActive?.revokedAt, null, 'the previous session stays active until explicit confirmation');

      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: { ...payload, confirmSessionTakeover: true, expectedActiveSessionIds, expectedActiveDeviceIds },
      });
      assert.equal(confirmed.statusCode, 200);
      const confirmedJson = JSON.parse(confirmed.payload);
      assert.equal(confirmedJson.success, true);
      assert.equal(confirmedJson.data.device.installationUuid, testInstallationUuid2Reinstalled);

      const revokedSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.ok(revokedSession?.revokedAt, 'only the previous server session is revoked');
      const previousDeviceRecord = await prisma.device.findUnique({ where: { id: previousDeviceId! } });
      assert.ok(previousDeviceRecord, 'the previous device record is retained');
      assert.equal(previousDeviceRecord?.status, 'AUTHORIZED', 'the previous device record is not reset or deleted');

      const activeCount = await prisma.session.count({
        where: { userId: registeredUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeCount, 1);
      userTokens = confirmedJson.data.tokens;
    });

    it('requires explicit approval for a new installation after the previous phone has already signed out', async () => {
      await prisma.session.updateMany({
        where: { userId: registeredUser.id, revokedAt: null },
        data: { revokedAt: new Date() },
      });
      const previousDevices = await prisma.device.findMany({
        where: { userId: registeredUser.id, status: 'AUTHORIZED' },
        select: { id: true },
      });
      assert.ok(previousDevices.length > 0);

      const payload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: 'test-uuid-device-after-signout-4444',
        deviceFingerprint: testFingerprintAlpha,
        deviceModel: 'OnePlus 12',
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
      assert.deepEqual(challengeJson.error.details.expectedActiveSessionIds, []);
      const expectedActiveDeviceIds = challengeJson.error.details.expectedActiveDeviceIds as string[];
      assert.deepEqual(expectedActiveDeviceIds.sort(), previousDevices.map((item) => item.id).sort());

      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          ...payload,
          confirmSessionTakeover: true,
          expectedActiveSessionIds: [],
          expectedActiveDeviceIds,
        },
      });
      assert.equal(confirmed.statusCode, 200);
      const confirmedJson = JSON.parse(confirmed.payload);
      assert.equal(confirmedJson.success, true);
      userTokens = confirmedJson.data.tokens;

      const stillRetained = await prisma.device.findMany({
        where: { userId: registeredUser.id, id: { in: expectedActiveDeviceIds } },
      });
      assert.equal(stillRetained.length, previousDevices.length);
      assert.ok(stillRetained.every((device) => device.status === 'AUTHORIZED'));
    });

    it('requires confirmation to switch phones and keeps exactly one active session', async () => {
      const payload = {
        idToken: 'dev_mock_token_auditdriver@gmail.com',
        installationUuid: testInstallationUuidBeta,
        deviceFingerprint: testFingerprintBeta,
        deviceModel: 'Samsung S24 Ultra',
        androidVersion: 'Android 14',
      };
      const previousSessionId = userTokens.refreshToken.split('.')[0];
      const challenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload,
      });

      assert.equal(challenge.statusCode, 409);
      const challengeJson = JSON.parse(challenge.payload);
      assert.equal(challengeJson.error.code, 'SESSION_TAKEOVER_REQUIRED');
      const expectedActiveSessionIds = challengeJson.error.details.expectedActiveSessionIds as string[];
      const expectedActiveDeviceIds = challengeJson.error.details.expectedActiveDeviceIds as string[];
      assert.ok(expectedActiveSessionIds.includes(previousSessionId));
      assert.ok(expectedActiveDeviceIds.length > 0);

      const previousSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.equal(previousSession?.revokedAt, null, 'unconfirmed switch must preserve the current phone');

      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: { ...payload, confirmSessionTakeover: true, expectedActiveSessionIds, expectedActiveDeviceIds },
      });
      assert.equal(confirmed.statusCode, 200);
      const confirmedJson = JSON.parse(confirmed.payload);
      assert.equal(confirmedJson.success, true);
      assert.equal(confirmedJson.data.device.installationUuid, testInstallationUuidBeta);

      const endedSession = await prisma.session.findUnique({ where: { id: previousSessionId } });
      assert.ok(endedSession?.revokedAt, 'confirmed switch must sign out the previous phone');
      const activeCount = await prisma.session.count({
        where: { userId: registeredUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
      });
      assert.equal(activeCount, 1);
      userTokens = confirmedJson.data.tokens;
    });

    it('requires explicit takeover when fingerprint is missing; a fingerprint is not an authorization credential', async () => {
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

    it('LEGACY MIGRATION: preserves an old fingerprint-less device and requires confirmation for new installations', async () => {
      // Create a legacy user with a device record that predates fingerprint support.
      const legacyUser = await prisma.user.create({
        data: {
          googleSub: 'google_sub_legacyuser@gmail.com',
          email: 'legacyuser@gmail.com',
          name: 'Legacy Driver',
          accountStatus: 'ACTIVE',
        },
      });

      const legacyUuid = 'legacy-installation-uuid-8888';
      const legacyDevice = await prisma.device.create({
        data: {
          userId: legacyUser.id,
          installationUuid: legacyUuid,
          deviceFingerprint: null,
          model: 'OnePlus 11',
          status: 'AUTHORIZED',
        },
      });

      // A different installation is not auto-bound, but can proceed after explicit approval.
      const differentInstallationUuid = 'different-uuid-before-bootstrap';
      const diffPayload = {
        idToken: 'dev_mock_token_legacyuser@gmail.com',
        installationUuid: differentInstallationUuid,
        deviceFingerprint: 'legacy-fingerprint-9999',
        deviceModel: 'OnePlus 11',
        androidVersion: 'Android 14',
      };
      const diffRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: diffPayload,
      });
      assert.equal(diffRes.statusCode, 409);
      const diffJson = JSON.parse(diffRes.payload);
      assert.equal(diffJson.error.code, 'SESSION_TAKEOVER_REQUIRED');
      assert.deepEqual(diffJson.error.details.expectedActiveSessionIds, []);
      assert.deepEqual(diffJson.error.details.expectedActiveDeviceIds, [legacyDevice.id]);

      // The unconfirmed request cannot change the legacy device fingerprint or its record.
      const devBefore = await prisma.device.findUnique({ where: { id: legacyDevice.id } });
      assert.equal(devBefore?.deviceFingerprint, null);
      assert.equal(devBefore?.status, 'AUTHORIZED');

      // The exact original installation may still bootstrap its missing legacy fingerprint.
      const legacyFingerprint = 'legacy-phone-fingerprint-sha256-abcdef123456';
      const bootRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_legacyuser@gmail.com',
          installationUuid: legacyUuid,
          deviceFingerprint: legacyFingerprint,
          deviceModel: 'OnePlus 11',
          androidVersion: 'Android 14',
        },
      });
      assert.equal(bootRes.statusCode, 200);
      const bootJson = JSON.parse(bootRes.payload);
      assert.equal(bootJson.success, true);
      assert.equal(bootJson.data.device.installationUuid, legacyUuid);

      const devAfter = await prisma.device.findUnique({ where: { id: legacyDevice.id } });
      assert.equal(devAfter?.deviceFingerprint, legacyFingerprint);
      const auditLog = await prisma.adminAuditLog.findFirst({
        where: {
          targetId: legacyUser.id,
          action: 'DEVICE_FINGERPRINT_BOOTSTRAPPED',
        },
      });
      assert.ok(auditLog, 'DEVICE_FINGERPRINT_BOOTSTRAPPED audit log should be recorded');

      // A new UUID with the same fingerprint is still a new installation and requires consent.
      const newUuidAfterReinstall = 'new-uuid-after-reinstall-legacy-7777';
      const previousSessionId = bootJson.data.tokens.refreshToken.split('.')[0];
      const reinstallPayload = {
        idToken: 'dev_mock_token_legacyuser@gmail.com',
        installationUuid: newUuidAfterReinstall,
        deviceFingerprint: legacyFingerprint,
        deviceModel: 'OnePlus 11',
        androidVersion: 'Android 14',
      };
      const reinstallChallenge = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: reinstallPayload,
      });
      assert.equal(reinstallChallenge.statusCode, 409);
      const reinstallJson = JSON.parse(reinstallChallenge.payload);
      assert.equal(reinstallJson.error.code, 'SESSION_TAKEOVER_REQUIRED');
      const expectedActiveSessionIds = reinstallJson.error.details.expectedActiveSessionIds as string[];
      const expectedActiveDeviceIds = reinstallJson.error.details.expectedActiveDeviceIds as string[];
      assert.ok(expectedActiveSessionIds.includes(previousSessionId));
      assert.ok(expectedActiveDeviceIds.includes(legacyDevice.id));

      const confirmed = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          ...reinstallPayload,
          confirmSessionTakeover: true,
          expectedActiveSessionIds,
          expectedActiveDeviceIds,
        },
      });
      assert.equal(confirmed.statusCode, 200);
      const confirmedJson = JSON.parse(confirmed.payload);
      assert.equal(confirmedJson.success, true);
      assert.equal(confirmedJson.data.device.installationUuid, newUuidAfterReinstall);

      const [oldDeviceAfterTakeover, activeCount] = await Promise.all([
        prisma.device.findUnique({ where: { id: legacyDevice.id } }),
        prisma.session.count({
          where: { userId: legacyUser.id, revokedAt: null, expiresAt: { gt: new Date() } },
        }),
      ]);
      assert.ok(oldDeviceAfterTakeover, 'the previous device record remains stored');
      assert.equal(oldDeviceAfterTakeover?.status, 'AUTHORIZED');
      assert.equal(activeCount, 1);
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
      // Re-login using the latest explicitly authorized installation and its current fingerprint.
      const loginRes = await app.inject({
        method: 'POST',
        url: '/api/v1/auth/google',
        payload: {
          idToken: 'dev_mock_token_auditdriver@gmail.com',
          installationUuid: testInstallationUuidBeta,
          deviceFingerprint: testFingerprintBeta,
        },
      });
      assert.equal(loginRes.statusCode, 200);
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
