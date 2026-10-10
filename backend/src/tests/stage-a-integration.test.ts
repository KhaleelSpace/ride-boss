import '../config/env.js';
import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { buildApp } from '../app.js';
import { prisma } from '../db/prisma.js';
import { DeviceService } from '../modules/device/device.service.js';

describe('Stage A authenticated Device version reporting and Admin summaries (isolated CI DB)', () => {
  let app: any;
  let token = '';
  let customerId = '';
  const email = 'stagea-version-customer@gmail.com';

  before(async () => {
    app = await buildApp();
    await app.ready();
    const login = await app.inject({
      method: 'POST',
      url: '/api/v1/auth/google',
      payload: {
        idToken: `dev_mock_token_${email}`,
        installationUuid: 'stage-a-version-customer-device',
        deviceFingerprint: 'stage-a-version-customer-fingerprint',
        deviceModel: 'CI Test Phone',
        androidVersion: 'Android 14',
      },
    });
    assert.equal(login.statusCode, 200, login.payload);
    token = JSON.parse(login.payload).data.tokens.accessToken;
    const user = await prisma.user.findUnique({ where: { email } });
    assert.ok(user);
    customerId = user.id;
  });

  after(async () => {
    if (app) await app.close();
    await prisma.$disconnect();
  });

  it('requires an authenticated session; rejects invalid code', async () => {
    const unauthenticated = await app.inject({
      method: 'POST', url: '/api/v1/device/app-version',
      payload: { versionCode: 1, versionName: '1.0' },
    });
    assert.equal(unauthenticated.statusCode, 401);
    const invalid = await app.inject({
      method: 'POST', url: '/api/v1/device/app-version',
      headers: { Authorization: `Bearer ${token}` },
      payload: { versionCode: '2', versionName: '1.1' },
    });
    assert.equal(invalid.statusCode, 400);
  });

  it('stores the installed APK version only on the verified Device', async () => {
    const reported = await app.inject({
      method: 'POST', url: '/api/v1/device/app-version',
      headers: { Authorization: `Bearer ${token}` },
      payload: {
        versionCode: 1, versionName: '1.0',
        userId: 'spoofed', deviceId: 'spoofed',
      },
    });
    assert.equal(reported.statusCode, 200, reported.payload);
    assert.equal(JSON.parse(reported.payload).data.recorded, true);
    const authorized = await prisma.device.findFirst({
      where: { userId: customerId, status: 'AUTHORIZED' },
    });
    assert.ok(authorized);
    assert.equal(authorized.lastSeenVersionCode, 1);
    assert.equal(authorized.lastSeenVersionName, '1.0');
    assert.ok(authorized.versionReportedAt);
  });

  it('never mutates a customer authorized Device from a cross-account Admin/Test session', async () => {
    const normal = await prisma.device.findFirst({
      where: { userId: customerId, status: 'AUTHORIZED' },
    });
    assert.ok(normal);
    const trustedTester = await prisma.device.create({
      data: { userId: customerId, installationUuid: 'stagea-test-device', status: 'ADMIN_TEST_DEVICE' },
    });
    try {
      const result = await DeviceService.reportAppVersion(
        { sub: 'different-test-customer-id', deviceId: trustedTester.id },
        { id: trustedTester.id, userId: customerId, status: 'ADMIN_TEST_DEVICE' },
        { versionCode: 19, versionName: '9.9' },
      );
      assert.equal(result.recorded, false);
      const real = await prisma.device.findUnique({ where: { id: normal!.id } });
      const tester = await prisma.device.findUnique({ where: { id: trustedTester.id } });
      assert.equal(real?.lastSeenVersionCode, 1);
      assert.equal(tester?.lastSeenVersionCode, null);
    } finally {
      await prisma.device.delete({ where: { id: trustedTester.id } });
    }
  });

  it('Admin list uses latest published AppVersion, not minimum supported version', async () => {
    await prisma.appVersion.updateMany({ data: { isCurrent: false } });
    await prisma.appVersion.upsert({
      where: { versionCode: 2 },
      update: { isCurrent: true, versionName: '1.1' },
      create: { versionCode: 2, versionName: '1.1', isCurrent: true },
    });
    const noAdmin = await app.inject({
      method: 'GET', url: '/api/v1/admin/customer-app-versions',
      headers: { Authorization: `Bearer ${token}` },
    });
    assert.equal(noAdmin.statusCode, 401);

    const login = await app.inject({
      method: 'POST', url: '/api/v1/admin/auth/login',
      payload: { email: 'admin@rideboss.app', password: 'ChangeMeImmediately123!' },
    });
    assert.equal(login.statusCode, 200, login.payload);
    const adminToken = JSON.parse(login.payload).data.token;
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/admin/customer-app-versions?status=UPDATE_NEEDED&search=stagea-version-customer',
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    assert.equal(response.statusCode, 200, response.payload);
    const data = JSON.parse(response.payload).data;
    assert.equal(data.latestVersionCode, 2);
    assert.equal(data.latestVersionName, '1.1');
    assert.ok(data.summary.updateNeeded >= 1);
    const customer = data.users.find((u: any) => u.id === customerId);
    assert.ok(customer);
    assert.equal(customer.status, 'UPDATE_NEEDED');
    assert.equal(customer.installedVersionName, '1.0');
    assert.ok(!('installationUuid' in customer));
    assert.ok(!('deviceFingerprint' in customer));
  });
});
