import '../config/env.js';
import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { buildApp } from '../app.js';

describe('Ride Boss published APK update policy', () => {
  let app: Awaited<ReturnType<typeof buildApp>>;

  before(async () => {
    app = await buildApp();
    await app.ready();
  });

  after(async () => {
    await app.close();
  });

  it('advertises the last published APK rather than an unpublished candidate', async () => {
    const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(response.statusCode, 200);
    const data = JSON.parse(response.payload).data;
    assert.ok(data.versionPolicy.latestVersionCode >= 261110001);
    assert.equal(data.telegramHandle, '@RideBossSupport');
    assert.equal(data.minAppVersion, 1);
    assert.equal(data.forceUpdate, false);
    assert.equal(data.versionPolicy.forceUpdate, false);
  });

  it('always returns the official Ride Boss Telegram channel as the update destination', async () => {
    const response = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(response.statusCode, 200);
    const data = JSON.parse(response.payload).data;
    assert.equal(data.versionPolicy.updateUrl, 'https://t.me/RideBossOfficial');
    assert.equal(typeof data.versionPolicy.updateMessage, 'string');
  });
});
