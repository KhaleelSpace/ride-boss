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
  });

  after(async () => {
    await prisma.appVersion.deleteMany();
    await app.close();
    await prisma.$disconnect();
  });

  it('does not advertise an update when no current AppVersion is configured', async () => {
    const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(response.statusCode, 200);
    const data = JSON.parse(response.payload).data;
    assert.equal(data.versionPolicy.latestVersionCode, 0);
    assert.equal(data.telegramHandle, '@RideBossSupport');
    assert.equal(data.versionPolicy.forceUpdate, false);
  });

  it('advertises only the explicitly current AppVersion without mandatory enforcement', async () => {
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

  it('does not publish a blocking version policy even when legacy config requests one', async () => {
    const original = await prisma.appConfig.findUnique({
      where: { id: 'singleton_config' },
    });

    await prisma.appConfig.upsert({
      where: { id: 'singleton_config' },
      create: {
        id: 'singleton_config',
        minAppVersion: 999,
        forceUpdate: true,
        updateMessage: 'Legacy blocking update request',
      },
      update: {
        minAppVersion: 999,
        forceUpdate: true,
        updateMessage: 'Legacy blocking update request',
      },
    });

    try {
      const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
      assert.equal(response.statusCode, 200);
      const data = JSON.parse(response.payload).data;
      assert.equal(data.versionPolicy.minSupportedVersion, 1);
      assert.equal(data.versionPolicy.forceUpdate, false);
      assert.equal(data.versionPolicy.latestVersionCode, 0);
    } finally {
      if (original) {
        await prisma.appConfig.update({
          where: { id: 'singleton_config' },
          data: {
            minAppVersion: original.minAppVersion,
            forceUpdate: original.forceUpdate,
            updateMessage: original.updateMessage,
          },
        });
      } else {
        await prisma.appConfig.deleteMany({
          where: { id: 'singleton_config' },
        });
      }
    }
  });
});
