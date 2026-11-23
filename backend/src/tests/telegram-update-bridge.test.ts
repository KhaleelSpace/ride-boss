import '../config/env.js';
import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';
import { buildApp } from '../app.js';
import { CryptoUtils } from '../utils/crypto.js';

describe('Telegram Update Bridge — manual Super Admin release publishing', () => {
  let app: Awaited<ReturnType<typeof buildApp>>;
  let adminId = '';
  let adminToken = '';

  before(async () => {
    app = await buildApp();
    await app.ready();

    // This test runs ONLY against disposable CI PostgreSQL.
    await prisma.appVersion.deleteMany();

    const passwordHash = await CryptoUtils.hashPassword('ReleasePublisherTest#2026');
    const admin = await prisma.admin.create({
      data: {
        email: 'telegram-release-test@rideboss.test',
        name: 'Telegram Release Test',
        passwordHash,
        role: 'SUPER_ADMIN',
        mustChangePassword: false,
      },
    });
    adminId = admin.id;

    const login = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/auth/login',
      payload: {
        email: 'telegram-release-test@rideboss.test',
        password: 'ReleasePublisherTest#2026',
      },
    });
    assert.equal(login.statusCode, 200);
    adminToken = JSON.parse(login.payload).data.token;
    assert.ok(adminToken);
  });

  after(async () => {
    await prisma.appVersion.deleteMany();
    if (adminId) {
      await prisma.adminAuditLog.deleteMany({ where: { adminId } });
      await prisma.admin.deleteMany({ where: { id: adminId } });
    }
    await app.close();
    await prisma.$disconnect();
  });

  it('does not advertise an update when no current AppVersion is configured', async () => {
    const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(response.statusCode, 200);
    const data = JSON.parse(response.payload).data;
    assert.equal(data.versionPolicy.latestVersionCode, 0);
    assert.equal(data.versionPolicy.forceUpdate, false);
  });

  it('requires authenticated Super Admin access for the release controls', async () => {
    const getResponse = await app.inject({ method: 'GET', url: '/api/v1/admin/app-versions' });
    assert.equal(getResponse.statusCode, 401);

    const publishResponse = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/app-versions/publish',
      payload: { versionCode: 1001, versionName: 'test' },
    });
    assert.equal(publishResponse.statusCode, 401);
  });

  it('publishes one current release atomically without enabling mandatory updates', async () => {
    const beforeResponse = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    const beforePolicy = JSON.parse(beforeResponse.payload).data.versionPolicy;

    const firstPublish = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/app-versions/publish',
      headers: { Authorization: `Bearer ${adminToken}` },
      payload: {
        versionCode: 1001,
        versionName: '2026.11.23-test1',
        releaseNotes: 'Manual Telegram release test',
      },
    });

    assert.equal(firstPublish.statusCode, 201);
    const firstRelease = JSON.parse(firstPublish.payload).data;
    assert.equal(firstRelease.isCurrent, true);
    assert.equal(firstRelease.versionCode, 1001);

    const secondPublish = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/app-versions/publish',
      headers: { Authorization: `Bearer ${adminToken}` },
      payload: {
        versionCode: 1002,
        versionName: '2026.11.23-test2',
        releaseNotes: 'Second manual Telegram release test',
      },
    });

    assert.equal(secondPublish.statusCode, 201);

    const stored = await prisma.appVersion.findMany({ orderBy: { versionCode: 'asc' } });
    assert.equal(stored.length, 2);
    assert.equal(stored.find((release) => release.versionCode === 1001)?.isCurrent, false);
    assert.equal(stored.find((release) => release.versionCode === 1002)?.isCurrent, true);
    assert.equal(stored.filter((release) => release.isCurrent).length, 1);

    const publicResponse = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    const publicPolicy = JSON.parse(publicResponse.payload).data.versionPolicy;
    assert.equal(publicPolicy.latestVersionCode, 1002);
    assert.equal(publicPolicy.forceUpdate, beforePolicy.forceUpdate);
    assert.equal(publicPolicy.minSupportedVersion, beforePolicy.minSupportedVersion);

    const historyResponse = await app.inject({
      method: 'GET',
      url: '/api/v1/admin/app-versions',
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    assert.equal(historyResponse.statusCode, 200);
    const history = JSON.parse(historyResponse.payload).data;
    assert.equal(history.current.versionCode, 1002);
    assert.equal(history.releases.length, 2);

    const auditCount = await prisma.adminAuditLog.count({
      where: { adminId, action: 'PUBLISH_TELEGRAM_APK_UPDATE' },
    });
    assert.equal(auditCount, 2);
  });

  it('serializes concurrent publish attempts so only one release remains current', async () => {
    const headers = { Authorization: `Bearer ${adminToken}` };
    const publish = (versionCode: number) => app.inject({
      method: 'POST',
      url: '/api/v1/admin/app-versions/publish',
      headers,
      payload: { versionCode, versionName: `concurrent-${versionCode}` },
    });

    const results = await Promise.all([publish(1003), publish(1004)]);
    assert.ok(results.every((result) => result.statusCode === 201 || result.statusCode === 400));

    const current = await prisma.appVersion.findMany({ where: { isCurrent: true } });
    assert.equal(current.length, 1);
    assert.equal(current[0].versionCode, 1004);
  });

  it('rejects reused or non-increasing version codes and malformed metadata', async () => {
    const headers = { Authorization: `Bearer ${adminToken}` };

    const invalidPayload = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/app-versions/publish',
      headers,
      payload: { versionCode: '1003', versionName: 'invalid type' },
    });
    assert.equal(invalidPayload.statusCode, 400);

    const lowerVersion = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/app-versions/publish',
      headers,
      payload: { versionCode: 1001, versionName: 'old-version' },
    });
    assert.equal(lowerVersion.statusCode, 400);

    const zeroVersion = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/app-versions/publish',
      headers,
      payload: { versionCode: 0, versionName: 'zero' },
    });
    assert.equal(zeroVersion.statusCode, 400);
  });
});
