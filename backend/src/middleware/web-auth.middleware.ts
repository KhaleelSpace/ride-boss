import { FastifyReply, FastifyRequest } from 'fastify';
import { prisma } from '../db/prisma.js';
import { config } from '../config/env.js';
import { AccountStatus, AdminRole } from '../types/index.js';
import {
  WEB_SESSION_COOKIE,
  WebAuthService,
} from '../modules/web-auth/web-auth.service.js';

export interface WebSessionAuthContext {
  session: { id: string; userId: string; expiresAt: Date };
  user: {
    id: string;
    email: string;
    name: string;
    avatarUrl: string | null;
    accountStatus: string;
  };
  admin: { id: string; email: string; role: string } | null;
  authorization: { authorized: true; role: AdminRole | 'CUSTOMER' };
}

export function verifyWebSessionContext(req: FastifyRequest): WebSessionAuthContext {
  const auth = (req as FastifyRequest & { webAuth?: WebSessionAuthContext }).webAuth;
  if (!auth) throw new Error('Authenticated website session context is missing');
  return auth;
}

export async function verifyWebOrigin(req: FastifyRequest, reply: FastifyReply) {
  const origin = req.headers.origin;
  let allowed = false;
  if (origin) {
    try {
      allowed = new URL(origin).origin === new URL(config.APP_BASE_URL).origin;
    } catch {
      allowed = false;
    }
  }
  if (!allowed) {
    return reply.status(403).send({
      success: false,
      error: { code: 'ORIGIN_NOT_ALLOWED', message: 'Request origin is not allowed' },
    });
  }
}

export async function verifyWebReadOrigin(req: FastifyRequest, reply: FastifyReply) {
  const origin = req.headers.origin;
  const fetchSite = req.headers['sec-fetch-site'];
  let allowed = false;

  if (origin) {
    try {
      allowed = new URL(origin).origin === new URL(config.APP_BASE_URL).origin;
    } catch {
      allowed = false;
    }
  } else {
    allowed = fetchSite === 'same-origin' || fetchSite === 'none';
  }

  if (fetchSite === 'cross-site') {
    allowed = false;
  }

  if (!allowed) {
    return reply.status(403).send({
      success: false,
      error: { code: 'ORIGIN_NOT_ALLOWED', message: 'Request origin is not allowed' },
    });
  }
}

function getCookieValue(cookieHeader: string | undefined, cookieName: string): string | null {
  if (!cookieHeader) return null;
  for (const part of cookieHeader.split(';')) {
    const separator = part.indexOf('=');
    if (separator < 0 || part.slice(0, separator).trim() !== cookieName) continue;
    const value = part.slice(separator + 1).trim();
    return value || null;
  }
  return null;
}

export async function verifyWebSession(req: FastifyRequest, reply: FastifyReply) {
  try {
    const token = getCookieValue(req.headers.cookie, WEB_SESSION_COOKIE);
    if (!token) {
      return reply.status(401).send({
        success: false,
        error: { code: 'AUTH_REQUIRED', message: 'Website authentication required' },
      });
    }

    const session = await prisma.webSession.findUnique({
      where: { tokenHash: WebAuthService.hashSessionToken(token) },
      include: { user: true },
    });
    const now = new Date();
    if (!session || session.revokedAt || session.expiresAt <= now) {
      return reply.status(401).send({
        success: false,
        error: { code: 'WEB_SESSION_INVALID', message: 'Website session is invalid or expired' },
      });
    }

    if (!session.user.emailVerified) {
      return reply.status(403).send({
        success: false,
        error: { code: 'EMAIL_NOT_VERIFIED', message: 'The Ride Boss account email is not verified' },
      });
    }

    if (WebAuthService.isBlockedAccount(session.user.accountStatus)) {
      return reply.status(403).send({
        success: false,
        error: {
          code: session.user.accountStatus === AccountStatus.LOCKED ? 'ACCOUNT_LOCKED' : 'ACCOUNT_DISABLED',
          message: 'This account is not permitted to access the website',
        },
      });
    }

    const admin = await WebAuthService.findAuthorizedAdmin(session.user.email);
    const configuredOwnerIdentity = WebAuthService.isConfiguredOwnerIdentity(session.user.email);
    if (configuredOwnerIdentity && !admin) {
      return reply.status(403).send({
        success: false,
        error: { code: 'WEB_ADMIN_REQUIRED', message: 'The configured owner website identity is not currently authorized' },
      });
    }
    if (!admin && !WebAuthService.isCustomerPortalAllowed(session.user.email)) {
      return reply.status(403).send({
        success: false,
        error: { code: 'PORTAL_INVITE_REQUIRED', message: 'Website access is currently limited to invited Ride Boss pilot accounts' },
      });
    }
    const authorization = {
      authorized: true as const,
      role: admin?.role ?? 'CUSTOMER' as const,
    };

    const updated = await prisma.webSession.updateMany({
      where: { id: session.id, revokedAt: null, expiresAt: { gt: now } },
      data: { lastUsedAt: now },
    });
    if (updated.count !== 1) {
      return reply.status(401).send({
        success: false,
        error: { code: 'WEB_SESSION_INVALID', message: 'Website session is invalid or expired' },
      });
    }

    const requestWithWebAuth = req as FastifyRequest & { webAuth?: WebSessionAuthContext };
    requestWithWebAuth.webAuth = {
      session: { id: session.id, userId: session.userId, expiresAt: session.expiresAt },
      user: {
        id: session.user.id,
        email: session.user.email,
        name: session.user.name,
        avatarUrl: session.user.avatarUrl,
        accountStatus: session.user.accountStatus,
      },
      admin: admin ?? null,
      authorization,
    };
  } catch (error) {
    req.log.error(
      { errorName: error instanceof Error ? error.name : 'UnknownError' },
      'Website session verification failed'
    );
    return reply.status(500).send({
      success: false,
      error: { code: 'WEB_AUTH_ERROR', message: 'Website authentication could not be verified' },
    });
  }
}
