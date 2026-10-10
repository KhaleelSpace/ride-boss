import '../config/env.js';
import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { buildApp } from '../app.js';
import { prisma } from '../db/prisma.js';
import { ReleaseService } from '../modules/release/release.service.js';

describe('Stage B: updater lifecycle (disposable test PostgreSQL)', () => {
  let app: any;
  before(async () => { app = await buildApp(); await app.ready(); });
  after(async () => { await app.close(); await prisma.$disconnect(); });

  it('does not make a version mandatory just because the release UI exists', async () => {
    const res = await app.inject({ method: 'GET', url: '/api/v1/app-config' });
    assert.equal(res.statusCode, 200);
    const policy = JSON.parse(res.payload).data.versionPolicy;
    assert.equal(typeof policy.latestVersionCode, 'number');
    assert.equal(typeof policy.minSupportedVersion, 'number');
    assert.equal(policy.minSupportedVersion, 1);
  });

  it('requires Super Admin authentication for publish and mandatory actions', async () => {
    for (const endpoint of ['/api/v1/admin/releases/prepare', '/api/v1/admin/releases/publish', '/api/v1/admin/releases/mandatory']) {
      const res = await app.inject({ method: 'POST', url: endpoint, payload: { versionCode: 2 } });
      assert.equal(res.statusCode, 401);
    }
  });

  it('rejects unprepared/unverified releases without changing current mandatory minimum', async () => {
    const login = await app.inject({
      method: 'POST', url: '/api/v1/admin/auth/login',
      payload: { email: 'admin@rideboss.app', password: 'ChangeMeImmediately123!' },
    });
    assert.equal(login.statusCode, 200, login.payload);
    const headers = { Authorization: `Bearer ${JSON.parse(login.payload).data.token}` };
    const before = await prisma.appConfig.findUnique({ where: { id: 'singleton_config' } });
    const publish = await app.inject({
      method: 'POST', url: '/api/v1/admin/releases/publish',
      headers, payload: { versionCode: 2 },
    });
    assert.equal(publish.statusCode, 400);
    const mandatory = await app.inject({
      method: 'POST', url: '/api/v1/admin/releases/mandatory',
      headers, payload: { versionCode: 2 },
    });
    assert.equal(mandatory.statusCode, 400);
    const afterConfig = await prisma.appConfig.findUnique({ where: { id: 'singleton_config' } });
    assert.equal(afterConfig?.minAppVersion, before?.minAppVersion);

    const overview = await app.inject({ method: 'GET', url: '/api/v1/admin/releases', headers });
    assert.equal(overview.statusCode, 200);
    assert.equal(JSON.parse(overview.payload).data.minimumSupportedVersionCode, 1);
  });

  it('requires pinned trusted certificate and allowed host for release verification', async () => {
    await assert.rejects(
      ReleaseService.prepare('unused', {
        versionCode: 2, versionName: '1.1', artifactUrl: 'https://example.com/unsigned.apk',
        apkSha256: 'a'.repeat(64), apkBytes: 8192, signingSha256: 'b'.repeat(64),
      })
    );
  });

  it('keeps permanent download and public release-info endpoints accessible', async () => {
    const info = await app.inject({ method: 'GET', url: '/release-info' });
    assert.equal(info.statusCode, 200);
    assert.equal(JSON.parse(info.payload).downloadUrl, '/download');
    const page = await app.inject({ method: 'GET', url: '/release' });
    assert.equal(page.statusCode, 200);
    assert.ok(page.payload.includes('/download'));
  });
});
