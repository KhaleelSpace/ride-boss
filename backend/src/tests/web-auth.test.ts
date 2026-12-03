import { after, afterEach, before, beforeEach, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { OAuth2Client } from 'google-auth-library';
import { buildApp } from '../app.js';
import { prisma } from '../db/prisma.js';
import { config } from '../config/env.js';
import { AdminService } from '../modules/admin/admin.service.js';
import {
  WEB_SESSION_COOKIE,
  WebAuthService,
} from '../modules/web-auth/web-auth.service.js';

const userFixture = {
  id: 'user-admin-1',
  googleSub: 'google-sub-admin-1',
  email: config.ADMIN_INITIAL_EMAIL,
  emailVerified: true,
  name: 'Pilot Admin',
  avatarUrl: null,
  accountStatus: 'ACTIVE',
};

const customerFixture = {
  id: 'user-customer-1',
  googleSub: 'google-sub-customer-1',
  email: 'webkaleem@gmail.com',
  emailVerified: true,
  name: 'Existing Customer',
  avatarUrl: null,
  accountStatus: 'PENDING_PAYMENT',
};

const adminFixture = {
  id: 'owner-super-admin-1',
  email: config.ADMIN_INITIAL_EMAIL,
  role: 'SUPER_ADMIN',
};

const origin = new URL(config.APP_BASE_URL).origin;
let app: Awaited<ReturnType<typeof buildApp>>;
let userRecord: typeof userFixture | null;
let adminRecord: typeof adminFixture | null;
let googlePayload: Record<string, unknown>;
let googleFailure: Error | null;
let googleCalls: Array<{ audience?: string | string[]; idToken: string }>;
let createdSession: any;
let lookedUpSession: any;
let webSessionUpdateCalls: any[];
let userCreateCalls: number;
let androidSessionUpdateCalls: number;
let androidSessionCreateCalls: number;
let deviceCreateCalls: number;
let userLookupWhere: any;
let userCreateArgs: any;
let userDataLookupWhere: any;
let userDataCreateArgs: any;
let googleVerifierOriginal: OAuth2Client['verifyIdToken'];
let adminLoginOriginal: typeof AdminService.login;
let originalEnv: {
  NODE_ENV: typeof config.NODE_ENV;
  WEB_AUTH_AUTO_LINK_OWNER: boolean;
  WEB_PORTAL_CUSTOMER_ALLOWLIST: string;
  GOOGLE_WEB_CLIENT_ID: string;
  GOOGLE_ANDROID_CLIENT_ID: string;
};

function installMock(target: object, key: string, implementation: any) {
  (target as any)[key] = implementation;
}

function setGooglePayload(overrides: Record<string, unknown> = {}) {
  googlePayload = {
    sub: userFixture.googleSub,
    email: userFixture.email,
    email_verified: true,
    name: userFixture.name,
    iss: 'https://accounts.google.com',
    aud: config.GOOGLE_WEB_CLIENT_ID,
    exp: Math.floor(Date.now() / 1000) + 3600,
    ...overrides,
  };
}

async function login(token = 'valid-google-id-token', requestOrigin = origin) {
  return app.inject({
    method: 'POST',
    url: '/api/v1/web/auth/google',
    headers: { origin: requestOrigin, 'user-agent': 'Web Auth Test' },
    payload: { idToken: token },
  });
}

async function loginAsCustomer(requestOrigin = origin) {
  userRecord = { ...customerFixture };
  setGooglePayload({
    sub: customerFixture.googleSub,
    email: customerFixture.email,
    name: customerFixture.name,
  });
  return login('valid-google-id-token', requestOrigin);
}

function cookieFrom(response: { headers: Record<string, unknown> }): string {
  const setCookie = String(response.headers['set-cookie'] || '');
  const match = setCookie.match(new RegExp(`${WEB_SESSION_COOKIE}=([^;]+)`));
  assert.ok(match, 'website session cookie should be set');
  return decodeURIComponent(match[1]);
}

function validSession() {
  return {
    id: 'web-session-1',
    userId: userRecord?.id ?? userFixture.id,
    tokenHash: WebAuthService.hashSessionToken('browser-session-token'),
    expiresAt: new Date(Date.now() + 60_000),
    revokedAt: null,
    user: userRecord,
  };
}

describe('independent website authentication', () => {
  before(async () => {
    app = await buildApp();
    await app.ready();
    originalEnv = {
      NODE_ENV: config.NODE_ENV,
      WEB_AUTH_AUTO_LINK_OWNER: config.WEB_AUTH_AUTO_LINK_OWNER,
      WEB_PORTAL_CUSTOMER_ALLOWLIST: config.WEB_PORTAL_CUSTOMER_ALLOWLIST,
      GOOGLE_WEB_CLIENT_ID: config.GOOGLE_WEB_CLIENT_ID,
      GOOGLE_ANDROID_CLIENT_ID: config.GOOGLE_ANDROID_CLIENT_ID,
    };
    googleVerifierOriginal = OAuth2Client.prototype.verifyIdToken;
    adminLoginOriginal = AdminService.login;
  });

  beforeEach(() => {
    config.GOOGLE_WEB_CLIENT_ID = 'web-client-id.apps.googleusercontent.com';
    config.GOOGLE_ANDROID_CLIENT_ID = 'android-client-id.apps.googleusercontent.com';
    config.NODE_ENV = 'test';
    config.WEB_AUTH_AUTO_LINK_OWNER = false;
    config.WEB_PORTAL_CUSTOMER_ALLOWLIST = 'webkaleem@gmail.com';

    userRecord = { ...userFixture };
    adminRecord = { ...adminFixture };
    googleFailure = null;
    googleCalls = [];
    createdSession = null;
    lookedUpSession = null;
    webSessionUpdateCalls = [];
    userCreateCalls = 0;
    androidSessionUpdateCalls = 0;
    androidSessionCreateCalls = 0;
    deviceCreateCalls = 0;
    userLookupWhere = null;
    userCreateArgs = null;
    userDataLookupWhere = null;
    userDataCreateArgs = null;
    setGooglePayload();

    installMock(OAuth2Client.prototype, 'verifyIdToken', async function (options: any) {
      googleCalls.push(options);
      if (googleFailure) throw googleFailure;
      if (googlePayload.aud !== options.audience) {
        throw new Error('Wrong audience');
      }
      return { getPayload: () => googlePayload } as any;
    } as any);

    installMock(prisma.user, 'findUnique', async (args: any) => {
      userLookupWhere = args.where;
      return userRecord?.googleSub === args.where.googleSub ? userRecord as any : null;
    });
    installMock(prisma.user, 'findFirst', async (args: any) => {
      const email = String(args.where.email?.equals || '').toLowerCase();
      return userRecord?.email.trim().toLowerCase() === email ? userRecord as any : null;
    });
    installMock(prisma.user, 'create', async ({ data }: any) => {
      userCreateCalls += 1;
      userCreateArgs = data;
      return {
        id: 'linked-local-user',
        accountStatus: 'PENDING_PAYMENT',
        ...data,
      } as any;
    });
    installMock(prisma.admin, 'findFirst', async (args: any) => {
      const ownerEmail = String(args.where.email?.equals || '').toLowerCase();
      if (
        ownerEmail !== config.ADMIN_INITIAL_EMAIL.trim().toLowerCase() ||
        args.where.role !== 'SUPER_ADMIN' ||
        adminRecord?.role !== 'SUPER_ADMIN' ||
        adminRecord.email.trim().toLowerCase() !== ownerEmail
      ) {
        return null;
      }
      return adminRecord as any;
    });
    installMock(prisma.webSession, 'create', async (args: any) => {
      createdSession = args.data;
      return { id: 'web-session-created', ...args.data } as any;
    });
    installMock(prisma.webSession, 'findUnique', async () => lookedUpSession as any);
    installMock(prisma.webSession, 'updateMany', async (args: any) => {
      webSessionUpdateCalls.push(args);
      return { count: 1 } as any;
    });
    installMock(prisma.session, 'updateMany', async () => {
      androidSessionUpdateCalls += 1;
      return { count: 1 } as any;
    });
    installMock(prisma.session, 'create', async () => {
      androidSessionCreateCalls += 1;
      return {} as any;
    });
    installMock(prisma.device, 'create', async () => {
      deviceCreateCalls += 1;
      return {} as any;
    });
    installMock(prisma.userDataBackup, 'findUnique', async (args: any) => {
      userDataLookupWhere = args.where;
      return null;
    });
    installMock(prisma.userDataBackup, 'create', async ({ data }: any) => {
      userDataCreateArgs = data;
      return {
        id: 'web-backup-1',
        revision: 1,
        versionedSyncEnabled: true,
        updatedAt: new Date(),
        ...data,
      } as any;
    });
    installMock(prisma.userDataBackup, 'updateMany', async () => ({ count: 0 } as any));
  });

  afterEach(() => {
    config.NODE_ENV = originalEnv.NODE_ENV;
    config.WEB_AUTH_AUTO_LINK_OWNER = originalEnv.WEB_AUTH_AUTO_LINK_OWNER;
    config.WEB_PORTAL_CUSTOMER_ALLOWLIST = originalEnv.WEB_PORTAL_CUSTOMER_ALLOWLIST;
    config.GOOGLE_WEB_CLIENT_ID = originalEnv.GOOGLE_WEB_CLIENT_ID;
    config.GOOGLE_ANDROID_CLIENT_ID = originalEnv.GOOGLE_ANDROID_CLIENT_ID;
  });

  after(async () => {
    installMock(OAuth2Client.prototype, 'verifyIdToken', googleVerifierOriginal as any);
    installMock(AdminService, 'login', adminLoginOriginal as any);
    await app.close();
  });

  it('accepts the designated configured owner Super Admin', async () => {
    const response = await login();
    assert.equal(response.statusCode, 200);
    assert.equal(response.json().data.authorization.role, 'SUPER_ADMIN');
    assert.equal(createdSession.userId, userFixture.id);
    assert.equal(googleCalls[0].audience, config.GOOGLE_WEB_CLIENT_ID);
  });

  it('allows an existing customer without an Admin record or active membership', async () => {
    adminRecord = null;
    const response = await loginAsCustomer();
    assert.equal(response.statusCode, 200);
    assert.equal(response.json().data.authorization.authorized, true);
    assert.equal(response.json().data.authorization.role, 'CUSTOMER');
    assert.equal(response.json().data.user.id, customerFixture.id);
    assert.equal(createdSession.userId, customerFixture.id);
    assert.equal(userCreateCalls, 0);
    assert.equal(deviceCreateCalls, 0);
    assert.equal(androidSessionCreateCalls, 0);
    assert.equal(androidSessionUpdateCalls, 0);
  });

  it('keeps the configured owner Super Admin as the only website Admin Settings identity', async () => {
    const response = await login();
    assert.equal(response.statusCode, 200);
    assert.equal(response.json().data.authorization.role, 'SUPER_ADMIN');
  });

  it('auto-links the verified Super Admin identity in explicitly enabled development mode', async () => {
    userRecord = null;
    config.NODE_ENV = 'development';
    config.WEB_AUTH_AUTO_LINK_OWNER = true;
    setGooglePayload({
      email: ` ${config.ADMIN_INITIAL_EMAIL.toUpperCase()} `,
      name: 'Verified Owner Name',
      picture: 'https://google.example/owner.jpg',
    });

    const response = await login();
    assert.equal(response.statusCode, 200);
    assert.equal(userCreateCalls, 1);
    assert.deepEqual(userCreateArgs, {
      googleSub: userFixture.googleSub,
      email: config.ADMIN_INITIAL_EMAIL.toLowerCase(),
      emailVerified: true,
      name: 'Verified Owner Name',
      avatarUrl: 'https://google.example/owner.jpg',
    });
    assert.equal(response.json().data.user.accountStatus, 'PENDING_PAYMENT');
    assert.equal(deviceCreateCalls, 0);
    assert.equal(androidSessionCreateCalls, 0);
  });

  it('auto-links the configured Admin Driver identity in explicitly enabled development mode', async () => {
    userRecord = null;
    config.NODE_ENV = 'development';
    config.WEB_AUTH_AUTO_LINK_OWNER = true;
    const driverEmail = config.ADMIN_DRIVER_LOGIN_EMAIL;
    setGooglePayload({ email: driverEmail, name: 'Verified Driver Name', picture: undefined });

    const response = await login();
    assert.equal(response.statusCode, 200);
    assert.equal(userCreateCalls, 1);
    assert.equal(userCreateArgs.googleSub, userFixture.googleSub);
    assert.equal(userCreateArgs.email, driverEmail.toLowerCase());
    assert.equal(userCreateArgs.name, 'Verified Driver Name');
    assert.equal(userCreateArgs.avatarUrl, null);
    assert.equal(response.json().data.authorization.role, 'SUPER_ADMIN');
    assert.equal(deviceCreateCalls, 0);
    assert.equal(androidSessionCreateCalls, 0);
  });

  it('does not auto-link when the flag is disabled', async () => {
    userRecord = null;
    config.NODE_ENV = 'development';
    config.WEB_AUTH_AUTO_LINK_OWNER = false;
    assert.equal((await login()).statusCode, 403);
    assert.equal(userCreateCalls, 0);
  });

  it('never auto-links an unrelated verified Google account', async () => {
    userRecord = null;
    config.NODE_ENV = 'development';
    config.WEB_AUTH_AUTO_LINK_OWNER = true;
    setGooglePayload({ email: 'unrelated@example.com' });
    assert.equal((await login()).statusCode, 403);
    assert.equal(userCreateCalls, 0);
  });

  it('rejects a configured email already linked to a different Google subject', async () => {
    userRecord = { ...userFixture, googleSub: 'another-google-subject' };
    config.NODE_ENV = 'development';
    config.WEB_AUTH_AUTO_LINK_OWNER = true;
    assert.equal((await login()).statusCode, 403);
    assert.equal(userCreateCalls, 0);
  });

  it('never auto-links in production even when the flag is true', async () => {
    userRecord = null;
    config.NODE_ENV = 'production';
    config.WEB_AUTH_AUTO_LINK_OWNER = true;
    assert.equal((await login()).statusCode, 403);
    assert.equal(userCreateCalls, 0);
  });

  it('handles a duplicate auto-link creation race by accepting the same verified identity', async () => {
    userRecord = null;
    config.NODE_ENV = 'development';
    config.WEB_AUTH_AUTO_LINK_OWNER = true;
    installMock(prisma.user, 'create', async ({ data }: any) => {
      userCreateCalls += 1;
      userRecord = {
        id: 'raced-local-user',
        accountStatus: 'PENDING_PAYMENT',
        ...data,
      };
      throw { code: 'P2002' };
    });

    const response = await login();
    assert.equal(response.statusCode, 200);
    assert.equal(userCreateCalls, 1);
    assert.equal(createdSession.userId, 'raced-local-user');
  });

  it('continues to sign in an already linked authorized user without creating a User', async () => {
    const response = await login();
    assert.equal(response.statusCode, 200);
    assert.equal(userCreateCalls, 0);
    assert.equal(createdSession.userId, userFixture.id);
  });

  it('rejects Admin role accounts during the owner-only pilot', async () => {
    adminRecord = { ...adminFixture, role: 'ADMIN' };
    assert.equal((await login()).statusCode, 403);
  });

  it('rejects Support role accounts during the owner-only pilot', async () => {
    adminRecord = { ...adminFixture, role: 'SUPPORT' };
    assert.equal((await login()).statusCode, 403);
  });

  it('accepts the configured driver-login alias linked to the designated owner', async () => {
    const driverEmail = config.ADMIN_DRIVER_LOGIN_EMAIL;
    userRecord = { ...userFixture, email: driverEmail };
    setGooglePayload({ email: driverEmail });
    const response = await login();
    assert.equal(response.statusCode, 200);
    assert.equal(response.json().data.authorization.role, 'SUPER_ADMIN');
  });

  it('rejects the configured driver alias when only an unrelated Super Admin exists', async () => {
    userRecord = { ...userFixture, email: config.ADMIN_DRIVER_LOGIN_EMAIL };
    adminRecord = { ...adminFixture, email: 'unrelated-super-admin@example.com' };
    setGooglePayload({ email: config.ADMIN_DRIVER_LOGIN_EMAIL });
    assert.equal((await login()).statusCode, 403);
  });

  it('rejects an unrelated existing account that is not on the customer pilot allowlist', async () => {
    userRecord = { ...userFixture, email: 'unrelated-super-admin@example.com' };
    adminRecord = { ...adminFixture, email: userRecord.email };
    setGooglePayload({ email: userRecord.email });
    const response = await login();
    assert.equal(response.statusCode, 403);
    assert.equal(response.json().error.code, 'PORTAL_INVITE_REQUIRED');
    assert.equal(createdSession, null);
  });

  it('rejects an existing customer account that is not on the customer pilot allowlist', async () => {
    adminRecord = null;
    userRecord = { ...customerFixture, email: 'not-invited@gmail.com' };
    setGooglePayload({
      sub: userRecord.googleSub,
      email: userRecord.email,
      name: userRecord.name,
    });
    const response = await login();
    assert.equal(response.statusCode, 403);
    assert.equal(response.json().error.code, 'PORTAL_INVITE_REQUIRED');
    assert.equal(createdSession, null);
  });

  it('looks up the existing User by Google subject rather than email', async () => {
    await login();
    assert.deepEqual(userLookupWhere, { googleSub: userFixture.googleSub });
  });

  it('rejects Google tokens whose email is not verified', async () => {
    setGooglePayload({ email_verified: false });
    assert.equal((await login()).statusCode, 401);
  });

  it('rejects an invalid Google signature', async () => {
    googleFailure = new Error('invalid signature');
    assert.equal((await login()).statusCode, 401);
  });

  it('rejects a token with the wrong audience', async () => {
    setGooglePayload({ aud: 'another-web-client.apps.googleusercontent.com' });
    assert.equal((await login()).statusCode, 401);
    assert.equal(googleCalls[0].audience, config.GOOGLE_WEB_CLIENT_ID);
  });

  it('rejects Android Client ID tokens even when that ID is configured', async () => {
    setGooglePayload({ aud: config.GOOGLE_ANDROID_CLIENT_ID });
    assert.equal((await login()).statusCode, 401);
    assert.equal(googleCalls[0].audience, config.GOOGLE_WEB_CLIENT_ID);
  });

  it('rejects expired Google ID tokens', async () => {
    setGooglePayload({ exp: Math.floor(Date.now() / 1000) - 1 });
    assert.equal((await login()).statusCode, 401);
  });

  it('rejects development mock tokens in production', async () => {
    config.NODE_ENV = 'production';
    const response = await login('dev_mock_token_admin@example.com');
    assert.equal(response.statusCode, 401);
    assert.equal(googleCalls.length, 0);
  });

  it('rejects an unknown Google subject', async () => {
    userRecord = null;
    assert.equal((await login()).statusCode, 403);
  });

  it('does not create a User when the Google subject is unknown', async () => {
    userRecord = null;
    await login();
    assert.equal(userCreateCalls, 0);
  });

  it('rejects locked accounts', async () => {
    userRecord = { ...userFixture, accountStatus: 'LOCKED' };
    assert.equal((await login()).statusCode, 403);
  });

  it('rejects disabled accounts', async () => {
    userRecord = { ...userFixture, accountStatus: 'DISABLED' };
    assert.equal((await login()).statusCode, 403);
  });

  it('rejects an unauthorized driver', async () => {
    adminRecord = null;
    assert.equal((await login()).statusCode, 403);
  });

  it('rejects an existing Google subject whose stored email no longer matches', async () => {
    userRecord = { ...userFixture, email: 'different@example.com' };
    assert.equal((await login()).statusCode, 403);
  });

  it('rejects a User record without a verified email', async () => {
    userRecord = { ...userFixture, emailVerified: false };
    assert.equal((await login()).statusCode, 403);
  });

  it('stores only a SHA-256 hash of the random website session token', async () => {
    const response = await login();
    const rawToken = cookieFrom(response);
    assert.notEqual(createdSession.tokenHash, rawToken);
    assert.equal(createdSession.tokenHash, WebAuthService.hashSessionToken(rawToken));
    assert.equal(createdSession.ipHash, WebAuthService.hashIpAddress('127.0.0.1'));
    assert.notEqual(createdSession.ipHash, '127.0.0.1');
  });

  it('never returns the raw website session token in JSON', async () => {
    const response = await login();
    const rawToken = cookieFrom(response);
    assert.equal(response.payload.includes(rawToken), false);
    assert.equal(response.payload.includes(createdSession.tokenHash), false);
  });

  it('sets an HttpOnly, production Secure, SameSite=Lax website cookie', async () => {
    config.NODE_ENV = 'production';
    const response = await login();
    const setCookie = String(response.headers['set-cookie']);
    assert.match(setCookie, /HttpOnly/i);
    assert.match(setCookie, /Secure/i);
    assert.match(setCookie, /SameSite=Lax/i);
    assert.match(setCookie, /Path=\/api\/v1\/web/i);
    assert.match(setCookie, /Max-Age=28800/i);
  });

  it('rejects a website session that has expired', async () => {
    lookedUpSession = { ...validSession(), expiresAt: new Date(Date.now() - 1) };
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        'sec-fetch-site': 'same-origin',
      },
    });
    assert.equal(response.statusCode, 401);
  });

  it('rejects a revoked website session', async () => {
    lookedUpSession = { ...validSession(), revokedAt: new Date() };
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        'sec-fetch-site': 'same-origin',
      },
    });
    assert.equal(response.statusCode, 401);
  });

  it('blocks an existing customer WebSession after the pilot invite is removed', async () => {
    adminRecord = null;
    userRecord = { ...customerFixture };
    lookedUpSession = validSession();
    config.WEB_PORTAL_CUSTOMER_ALLOWLIST = 'someone-else@gmail.com';
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
      },
    });
    assert.equal(response.statusCode, 403);
    assert.equal(response.json().error.code, 'PORTAL_INVITE_REQUIRED');
    assert.equal(webSessionUpdateCalls.length, 0);
  });

  it('keeps an existing customer WebSession valid and rechecks the customer account on each request', async () => {
    adminRecord = null;
    userRecord = { ...customerFixture };
    lookedUpSession = validSession();
    const first = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
      },
    });
    assert.equal(first.statusCode, 200);
    assert.equal(first.json().data.authorization.role, 'CUSTOMER');
    assert.equal(webSessionUpdateCalls.length, 1);

    userRecord = { ...customerFixture, accountStatus: 'LOCKED' };
    lookedUpSession = validSession();
    const second = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
      },
    });
    assert.equal(second.statusCode, 403);
    assert.equal(webSessionUpdateCalls.length, 1);
  });

  it('returns safe identity and authorization data from authenticated /me', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
      },
    });
    assert.equal(response.statusCode, 200);
    assert.equal(response.json().data.user.email, userFixture.email);
    assert.equal(response.json().data.authorization.role, 'SUPER_ADMIN');
    assert.equal(response.payload.includes('tokenHash'), false);
  });

  it('rejects a malicious Origin on /me even with a valid WebSession', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin: 'https://attacker.example',
        'sec-fetch-site': 'cross-site',
      },
    });
    assert.equal(response.statusCode, 403);
    assert.equal(webSessionUpdateCalls.length, 0);
  });

  it('allows a legitimate same-origin /me request', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
        'sec-fetch-site': 'same-origin',
      },
    });
    assert.equal(response.statusCode, 200);
  });

  it('safely allows a same-origin browser /me request without Origin when Fetch Metadata confirms it', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        'sec-fetch-site': 'same-origin',
      },
    });
    assert.equal(response.statusCode, 200);
  });

  it('rejects a /me request with no Origin or Fetch Metadata headers', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: { cookie: `${WEB_SESSION_COOKIE}=browser-session-token` },
    });
    assert.equal(response.statusCode, 403);
  });

  it('rejects a missing-Origin /me request marked cross-site by Fetch Metadata', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        'sec-fetch-site': 'cross-site',
      },
    });
    assert.equal(response.statusCode, 403);
  });

  it('rejects a previously authorized WebSession after owner authorization is revoked', async () => {
    lookedUpSession = validSession();
    adminRecord = null;
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/auth/me',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
      },
    });
    assert.equal(response.statusCode, 403);
    assert.equal(webSessionUpdateCalls.length, 0);
  });

  it('logout revokes the current WebSession and clears its cookie', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'POST',
      url: '/api/v1/web/auth/logout',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
      },
    });
    assert.equal(response.statusCode, 200);
    assert.ok(webSessionUpdateCalls.some((call) =>
      call.where.id === 'web-session-1' &&
      call.where.userId === userFixture.id &&
      call.data.revokedAt
    ));
    assert.match(String(response.headers['set-cookie']), /Max-Age=0/);
  });

  it('logout does not revoke Android sessions or create Android devices', async () => {
    lookedUpSession = validSession();
    await app.inject({
      method: 'POST',
      url: '/api/v1/web/auth/logout',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin,
      },
    });
    assert.equal(androidSessionUpdateCalls, 0);
    assert.equal(androidSessionCreateCalls, 0);
    assert.equal(deviceCreateCalls, 0);
  });

  it('website login creates no Android Device or Session records', async () => {
    await login();
    assert.equal(deviceCreateCalls, 0);
    assert.equal(androidSessionUpdateCalls, 0);
    assert.equal(androidSessionCreateCalls, 0);
  });

  it('uses the WebSession user for website data and remains Android-isolated', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/user-data',
      headers: {
        origin,
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
      },
    });
    assert.equal(response.statusCode, 200);
    assert.deepEqual(userDataLookupWhere, { userId: userFixture.id });
    assert.equal(response.headers['cache-control'], 'no-store');
    assert.equal(androidSessionCreateCalls, 0);
    assert.equal(androidSessionUpdateCalls, 0);
    assert.equal(deviceCreateCalls, 0);
  });

  it('writes website data only for its WebSession user with revision checks', async () => {
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'PUT',
      url: '/api/v1/web/user-data',
      headers: {
        origin,
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
      },
      payload: {
        userId: 'attacker-chosen-user',
        schemaVersion: 1,
        expectedRevision: 0,
        payload: {
          settings: { adminPickupRejectEnabled: true, adminPickupBlockedLocations: ['Example'] },
          goToGroups: [],
          noGoGroups: [],
          goToOrder: [],
          noGoOrder: [],
        },
      },
    });
    assert.equal(response.statusCode, 200);
    assert.equal(userDataCreateArgs.userId, userFixture.id);
    assert.equal(userDataCreateArgs.versionedSyncEnabled, true);
    assert.equal(response.json().data.revision, 1);
    assert.equal(response.headers['cache-control'], 'no-store');
    assert.equal(androidSessionCreateCalls, 0);
    assert.equal(androidSessionUpdateCalls, 0);
    assert.equal(deviceCreateCalls, 0);
  });

  it('scopes customer website data reads and revision-aware writes to the WebSession userId', async () => {
    adminRecord = null;
    userRecord = { ...customerFixture };
    lookedUpSession = validSession();

    const read = await app.inject({
      method: 'GET',
      url: '/api/v1/web/user-data',
      headers: {
        origin,
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
      },
    });
    assert.equal(read.statusCode, 200);
    assert.deepEqual(userDataLookupWhere, { userId: customerFixture.id });

    const write = await app.inject({
      method: 'PUT',
      url: '/api/v1/web/user-data',
      headers: {
        origin,
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
      },
      payload: {
        userId: 'another-customers-user-id',
        schemaVersion: 1,
        expectedRevision: 0,
        payload: {
          settings: {
            adminPickupRejectEnabled: true,
            adminPickupBlockedLocations: ['Customer-selected location'],
            mainFilterEnabled: true,
          },
          goToGroups: [],
          noGoGroups: [],
          goToOrder: [],
          noGoOrder: [],
        },
      },
    });
    assert.equal(write.statusCode, 200);
    assert.equal(userDataCreateArgs.userId, customerFixture.id);
    assert.equal(userDataCreateArgs.payload.settings.mainFilterEnabled, true);
    assert.equal(Object.hasOwn(userDataCreateArgs.payload.settings, 'adminPickupRejectEnabled'), false);
    assert.equal(Object.hasOwn(userDataCreateArgs.payload.settings, 'adminPickupBlockedLocations'), false);
    assert.equal(write.json().revision, 1);
    assert.equal(deviceCreateCalls, 0);
    assert.equal(androidSessionCreateCalls, 0);
    assert.equal(androidSessionUpdateCalls, 0);
  });

  it('rejects website data access without the independent WebSession', async () => {
    const response = await app.inject({
      method: 'GET',
      url: '/api/v1/web/user-data',
      headers: { origin },
    });
    assert.equal(response.statusCode, 401);
    assert.equal(userDataLookupWhere, null);
  });

  it('rejects cross-origin login and logout requests', async () => {
    assert.equal((await login('valid-google-id-token', 'https://attacker.example')).statusCode, 403);
    lookedUpSession = validSession();
    const response = await app.inject({
      method: 'POST',
      url: '/api/v1/web/auth/logout',
      headers: {
        cookie: `${WEB_SESSION_COOKIE}=browser-session-token`,
        origin: 'https://attacker.example',
      },
    });
    assert.equal(response.statusCode, 403);
    assert.equal(webSessionUpdateCalls.some((call) => call.data.revokedAt), false);
  });

  it('keeps the existing Admin password login route operational', async () => {
    installMock(AdminService, 'login', async () => adminFixture as any);
    const response = await app.inject({
      method: 'POST',
      url: '/api/v1/admin/auth/login',
      payload: { email: adminFixture.email, password: 'valid-test-password' },
    });
    assert.equal(response.statusCode, 200);
    assert.match(String(response.headers['set-cookie']), /rideboss_admin_token=/);
  });
});
