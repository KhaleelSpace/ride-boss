import assert from 'node:assert/strict';
import { after, before, describe, it } from 'node:test';
import { buildApp } from '../app.js';
import { config } from '../config/env.js';

describe('Driver Portal routes', () => {
  let app: Awaited<ReturnType<typeof buildApp>>;

  before(async () => {
    app = await buildApp();
  });

  after(async () => {
    await app.close();
  });

  it('serves the Driver Portal separately from the existing Admin Panel', async () => {
    const portal = await app.inject({ method: 'GET', url: '/driver-portal' });
    assert.equal(portal.statusCode, 200);
    assert.match(String(portal.headers['content-type'] || ''), /text\/html/);
    assert.match(portal.payload, /Ride Boss Driver Portal/);
    assert.match(portal.payload, /driver-portal\.js/);

    const admin = await app.inject({ method: 'GET', url: '/admin' });
    assert.equal(admin.statusCode, 200);
    assert.match(admin.payload, /admin\.js/);
  });

  it('serves the portal assets without changing the existing Admin routes', async () => {
    for (const asset of ['/driver-portal.js', '/driver-portal-data.js', '/driver-portal.css']) {
      const response = await app.inject({ method: 'GET', url: asset });
      assert.equal(response.statusCode, 200, `${asset} should be available`);
      assert.ok(response.payload.length > 100, `${asset} should not be empty`);
    }
  });

  it('renders Admin Settings navigation only for the owner Super Admin authorization', async () => {
    const script = await app.inject({ method: 'GET', url: '/driver-portal.js' });
    assert.equal(script.statusCode, 200);
    assert.match(script.payload, /function isOwnerAdmin\(\)/);
    assert.match(script.payload, /if \(isOwnerAdmin\(\)\) items\.push\(\['admin'/);
    assert.match(script.payload, /quickAccessPages\.push\(\['admin'/);
    assert.match(script.payload, /state\.page === 'admin' && !isOwnerAdmin\(\)/);
    assert.match(script.payload, /same Google account you use for Ride Boss on your Android app/);
    assert.match(script.payload, /state\.authorization = body\.data\.authorization/);
  });

  it('provides only the configured public Google web client ID at runtime', async () => {
    const response = await app.inject({ method: 'GET', url: '/api/v1/web/auth/config' });
    assert.equal(response.statusCode, 200);
    assert.equal(response.headers['cache-control'], 'no-store');
    assert.deepEqual(response.json(), {
      success: true,
      data: { googleClientId: config.GOOGLE_WEB_CLIENT_ID },
    });
  });
});
