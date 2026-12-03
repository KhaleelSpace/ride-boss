import { FastifyReply, FastifyRequest } from 'fastify';
import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import {
  WEB_SESSION_COOKIE,
  WEB_SESSION_COOKIE_PATH,
  WEB_SESSION_TTL_SECONDS,
  WebAuthError,
  WebAuthService,
} from './web-auth.service.js';
import { WebSessionAuthContext } from '../../middleware/web-auth.middleware.js';

type WebAuthRequest = FastifyRequest & { webAuth?: WebSessionAuthContext };

function sendError(req: FastifyRequest, reply: FastifyReply, error: unknown) {
  if (error instanceof WebAuthError) {
    return reply.status(error.statusCode).send({
      success: false,
      error: { code: error.code, message: error.message },
    });
  }
  req.log.error(
    { errorName: error instanceof Error ? error.name : 'UnknownError' },
    'Website authentication operation failed'
  );
  return reply.status(500).send({
    success: false,
    error: { code: 'WEB_AUTH_ERROR', message: 'Website authentication could not be completed' },
  });
}

export class WebAuthController {
  static async loginWithGoogle(req: FastifyRequest, reply: FastifyReply) {
    const body = req.body as { idToken?: unknown } | null;
    if (!body || typeof body.idToken !== 'string' || !body.idToken.trim()) {
      return reply.status(400).send({
        success: false,
        error: { code: 'VALIDATION_ERROR', message: 'Google ID token is required' },
      });
    }

    try {
      const identity = await WebAuthService.verifyGoogleIdentity(body.idToken.trim());
      const user = await WebAuthService.findOrLinkUser(identity);
      if (
        !user ||
        !user.emailVerified ||
        user.email.trim().toLowerCase() !== identity.email
      ) {
        return reply.status(403).send({
          success: false,
          error: { code: 'ACCOUNT_NOT_LINKED', message: 'This Google account is not linked to an eligible Ride Boss account' },
        });
      }

      if (WebAuthService.isBlockedAccount(user.accountStatus)) {
        return reply.status(403).send({
          success: false,
          error: {
            code: user.accountStatus === 'LOCKED' ? 'ACCOUNT_LOCKED' : 'ACCOUNT_DISABLED',
            message: 'This account is not permitted to access the website',
          },
        });
      }

      const admin = await WebAuthService.findAuthorizedAdmin(user.email);
      const configuredOwnerIdentity = WebAuthService.isConfiguredOwnerIdentity(user.email);
      if (configuredOwnerIdentity && !admin) {
        return reply.status(403).send({
          success: false,
          error: { code: 'WEB_ADMIN_REQUIRED', message: 'The configured owner website identity is not currently authorized' },
        });
      }
      if (!admin && !WebAuthService.isCustomerPortalAllowed(user.email)) {
        return reply.status(403).send({
          success: false,
          error: { code: 'PORTAL_INVITE_REQUIRED', message: 'Website access is currently limited to invited Ride Boss pilot accounts' },
        });
      }
      const authorization = {
        authorized: true,
        role: admin?.role ?? 'CUSTOMER',
      };

      const rawToken = WebAuthService.generateSessionToken();
      const now = new Date();
      const expiresAt = new Date(now.getTime() + WEB_SESSION_TTL_SECONDS * 1000);
      const userAgent = req.headers['user-agent'];
      await prisma.webSession.create({
        data: {
          userId: user.id,
          tokenHash: WebAuthService.hashSessionToken(rawToken),
          expiresAt,
          lastUsedAt: now,
          userAgent: typeof userAgent === 'string' ? userAgent.slice(0, 512) : null,
          ipHash: WebAuthService.hashIpAddress(req.ip),
        },
      });

      (reply as any).setCookie(WEB_SESSION_COOKIE, rawToken, {
        path: WEB_SESSION_COOKIE_PATH,
        httpOnly: true,
        secure: config.NODE_ENV === 'production',
        sameSite: 'lax',
        maxAge: WEB_SESSION_TTL_SECONDS,
      });

      return reply.status(200).send({
        success: true,
        data: {
          user: {
            id: user.id,
            email: user.email,
            name: user.name,
            avatarUrl: user.avatarUrl,
            accountStatus: user.accountStatus,
          },
          authorization,
        },
      });
    } catch (error) {
      return sendError(req, reply, error);
    }
  }

  static async getMe(req: FastifyRequest, reply: FastifyReply) {
    const auth = (req as WebAuthRequest).webAuth;
    if (!auth) {
      return reply.status(401).send({
        success: false,
        error: { code: 'AUTH_REQUIRED', message: 'Website authentication required' },
      });
    }
    return reply.send({
      success: true,
      data: {
        user: auth.user,
        authorization: auth.authorization,
      },
    });
  }

  static async logout(req: FastifyRequest, reply: FastifyReply) {
    const auth = (req as WebAuthRequest).webAuth;
    if (!auth) {
      return reply.status(401).send({
        success: false,
        error: { code: 'AUTH_REQUIRED', message: 'Website authentication required' },
      });
    }
    try {
      await prisma.webSession.updateMany({
        where: { id: auth.session.id, userId: auth.session.userId, revokedAt: null },
        data: { revokedAt: new Date() },
      });
      (reply as any).clearCookie(WEB_SESSION_COOKIE, { path: WEB_SESSION_COOKIE_PATH });
      return reply.send({ success: true, data: { message: 'Website session ended' } });
    } catch (error) {
      return sendError(req, reply, error);
    }
  }
}
