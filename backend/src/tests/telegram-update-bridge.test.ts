import '../config/env.js';
import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { prisma } from '../db/prisma.js';
import { buildApp } from '../app.js';

describe('Telegram Update Bridge — existing AppVersion/config only', () => {
  let app: Awaited<ReturnType<typeof buildApp>>;

  before(async () => {
    app = await buildApp();
    await app.ready();
    // This test runs ONLY on disposable CI PostgreSQL.
    await prisma.appVersion.deleteMany();
    await prisma.appConfig.update({
      where: { id: 'singleton_config' },
      data: { minAppVersion: 1, forceUpdate: false },
    });
  });

  after(async () => {
    await prisma.appVersion.deleteMany();
    await app.close();
    await prisma.$disconnect();
  });

  it('falls back to the minimum supported version when no current AppVersion is configured', async () => {
    const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(response.statusCode, 200);
    const data = JSON.parse(response.payload).data;
    assert.equal(data.versionPolicy.latestVersionCode, 1);
    assert.equal(data.versionPolicy.minSupportedVersion, 1);
    assert.equal(data.telegramHandle, '@RideBossSupport');
    assert.equal(data.versionPolicy.forceUpdate, false);
  });

  it('advertises the minimum supported version when mandatory enforcement is configured', async () => {
    await prisma.appConfig.update({
      where: { id: 'singleton_config' },
      data: { minAppVersion: 4, forceUpdate: true },
    });
    const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(response.statusCode, 200);
    const data = JSON.parse(response.payload).data;
    assert.equal(data.versionPolicy.latestVersionCode, 4);
    assert.equal(data.versionPolicy.minSupportedVersion, 4);
    assert.equal(data.versionPolicy.forceUpdate, true);
  });

  it('advertises only the explicitly current AppVersion without mandatory enforcement', async () => {
    await prisma.appConfig.update({
      where: { id: 'singleton_config' },
      data: { minAppVersion: 1, forceUpdate: false },
    });
    await prisma.appVersion.create({
      data: { versionCode: 2, versionName: '1.1', isCurrent: false },
    });
    await prisma.appVersion.create({
      data: { versionCode: 3, versionName: '1.2', isCurrent: true },
    });
    const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(response.statusCode, 200);
    const data = JSON.parse(response.payload).data;
    assert.equal(data.versionPolicy.latestVersionCode, 3);
    assert.equal(data.versionPolicy.minSupportedVersion, 1);
    assert.equal(data.versionPolicy.forceUpdate, false);
    assert.equal(data.telegramHandle, '@RideBossSupport');
  });
});
