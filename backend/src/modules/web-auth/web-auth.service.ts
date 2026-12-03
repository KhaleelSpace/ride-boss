import { OAuth2Client } from 'google-auth-library';
import { createHash, createHmac, randomBytes } from 'node:crypto';
import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import { AccountStatus, AdminRole } from '../../types/index.js';

export const WEB_SESSION_COOKIE = 'rideboss_web_session';
export const WEB_SESSION_COOKIE_PATH = '/api/v1/web';
export const WEB_SESSION_TTL_SECONDS = 8 * 60 * 60;

export interface GoogleIdentity {
  sub: string;
  email: string;
  name: string;
  picture?: string;
}

export interface AuthorizedWebAdmin {
  id: string;
  email: string;
  role: AdminRole;
}

export class WebAuthError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly code: string,
    message: string
  ) {
    super(message);
    this.name = 'WebAuthError';
  }
}

const googleClient = new OAuth2Client();

export class WebAuthService {
  static async verifyGoogleIdentity(idToken: string): Promise<GoogleIdentity> {
    const audience = config.GOOGLE_WEB_CLIENT_ID.trim();
    if (!audience || audience.includes(',')) {
      throw new WebAuthError(503, 'WEB_AUTH_UNAVAILABLE', 'Website Google authentication is not configured');
    }

    if (config.NODE_ENV === 'production' && idToken.startsWith('dev_mock_token_')) {
      throw new WebAuthError(401, 'INVALID_GOOGLE_TOKEN', 'Google authentication failed');
    }

    let payload;
    try {
      const ticket = await googleClient.verifyIdToken({ idToken, audience });
      payload = ticket.getPayload();
    } catch {
      throw new WebAuthError(401, 'INVALID_GOOGLE_TOKEN', 'Google authentication failed');
    }

    const nowSeconds = Math.floor(Date.now() / 1000);
    const validIssuer =
      payload?.iss === 'accounts.google.com' ||
      payload?.iss === 'https://accounts.google.com';
    if (
      !payload ||
      typeof payload.sub !== 'string' ||
      !payload.sub.trim() ||
      !payload.email ||
      payload.email_verified !== true ||
      payload.aud !== audience ||
      !validIssuer ||
      typeof payload.exp !== 'number' ||
      payload.exp <= nowSeconds
    ) {
      throw new WebAuthError(401, 'INVALID_GOOGLE_TOKEN', 'Google authentication failed');
    }

    return {
      sub: payload.sub,
      email: payload.email.trim().toLowerCase(),
      name: payload.name || payload.email.split('@')[0],
      picture: payload.picture,
    };
  }

  static isConfiguredOwnerIdentity(email: string): boolean {
    const normalizedEmail = email.trim().toLowerCase();
    if (!normalizedEmail) return false;
    return normalizedEmail === config.ADMIN_INITIAL_EMAIL.trim().toLowerCase() ||
      normalizedEmail === config.ADMIN_DRIVER_LOGIN_EMAIL.trim().toLowerCase();
  }

  static isCustomerPortalAllowed(email: string): boolean {
    const normalizedEmail = email.trim().toLowerCase();
    if (!normalizedEmail) return false;
    return config.WEB_PORTAL_CUSTOMER_ALLOWLIST
      .split(',')
      .map((value) => value.trim().toLowerCase())
      .filter(Boolean)
      .includes(normalizedEmail);
  }

  static async findAuthorizedAdmin(email: string): Promise<AuthorizedWebAdmin | null> {
    const normalizedEmail = email.trim().toLowerCase();
    const ownerEmail = config.ADMIN_INITIAL_EMAIL.trim().toLowerCase();
    const configuredDriverEmail = config.ADMIN_DRIVER_LOGIN_EMAIL.trim().toLowerCase();
    if (
      !normalizedEmail ||
      (normalizedEmail !== ownerEmail && normalizedEmail !== configuredDriverEmail)
    ) {
      return null;
    }

    const ownerAdmin = await prisma.admin.findFirst({
      where: {
        email: { equals: ownerEmail, mode: 'insensitive' },
        role: AdminRole.SUPER_ADMIN,
      },
      select: { id: true, email: true, role: true },
    });

    if (
      !ownerAdmin ||
      ownerAdmin.role !== AdminRole.SUPER_ADMIN ||
      ownerAdmin.email.trim().toLowerCase() !== ownerEmail
    ) {
      return null;
    }

    return ownerAdmin as AuthorizedWebAdmin;
  }

  static async findOrLinkUser(identity: GoogleIdentity) {
    const user = await prisma.user.findUnique({ where: { googleSub: identity.sub } });
    if (user) return user;

    const permittedEmails = new Set([
      config.ADMIN_INITIAL_EMAIL.trim().toLowerCase(),
      config.ADMIN_DRIVER_LOGIN_EMAIL.trim().toLowerCase(),
    ]);
    const normalizedEmail = identity.email.trim().toLowerCase();
    if (
      config.NODE_ENV !== 'development' ||
      config.WEB_AUTH_AUTO_LINK_OWNER !== true ||
      !permittedEmails.has(normalizedEmail)
    ) {
      return null;
    }

    const existingEmail = await prisma.user.findFirst({
      where: { email: { equals: normalizedEmail, mode: 'insensitive' } },
    });
    if (existingEmail) {
      return existingEmail.googleSub === identity.sub &&
        existingEmail.email.trim().toLowerCase() === normalizedEmail
        ? existingEmail
        : null;
    }

    try {
      return await prisma.user.create({
        data: {
          googleSub: identity.sub,
          email: normalizedEmail,
          emailVerified: true,
          name: identity.name,
          avatarUrl: identity.picture ?? null,
        },
      });
    } catch (error) {
      if (!this.isUniqueConstraintError(error)) throw error;

      const racedUser = await prisma.user.findUnique({ where: { googleSub: identity.sub } });
      if (
        racedUser &&
        racedUser.emailVerified &&
        racedUser.email.trim().toLowerCase() === normalizedEmail
      ) {
        return racedUser;
      }

      const racedEmail = await prisma.user.findFirst({
        where: { email: { equals: normalizedEmail, mode: 'insensitive' } },
      });
      return racedEmail?.googleSub === identity.sub &&
        racedEmail.email.trim().toLowerCase() === normalizedEmail
        ? racedEmail
        : null;
    }
  }

  static generateSessionToken(): string {
    return randomBytes(32).toString('base64url');
  }

  static hashSessionToken(token: string): string {
    return createHash('sha256').update(token).digest('hex');
  }

  static hashIpAddress(ipAddress: string): string {
    return createHmac('sha256', config.ADMIN_SESSION_SECRET)
      .update(ipAddress)
      .digest('hex');
  }

  static isBlockedAccount(status: string): boolean {
    return status === AccountStatus.LOCKED || status === AccountStatus.DISABLED;
  }

  private static isUniqueConstraintError(error: unknown): boolean {
    return typeof error === 'object' && error !== null && 'code' in error &&
      (error as { code?: unknown }).code === 'P2002';
  }
}
