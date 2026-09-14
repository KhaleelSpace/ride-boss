import { FastifyReply, FastifyRequest } from 'fastify';
import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import { AuthService } from '../auth/auth.service.js';
import { AdminRole, ErrorCodes } from '../../types/index.js';

function displayRole(role: string): string {
  return role === AdminRole.SUPER_ADMIN ? 'Owner/Admin' : 'Co-Admin';
}

export class PaymentAdminAuthController {
  static async googleConfig(_req: FastifyRequest, reply: FastifyReply) {
    const clientId = (config.GOOGLE_WEB_CLIENT_ID || '').split(',').map((v) => v.trim()).find(Boolean) || '';
    return reply.send({ success: true, data: { clientId } });
  }

  static async loginWithGoogle(req: FastifyRequest, reply: FastifyReply) {
    const body = (req.body as any) || {};
    if (!body.idToken) {
      return reply.status(400).send({
        success: false,
        error: { code: ErrorCodes.VALIDATION_ERROR, message: 'Google ID token is required' },
      });
    }

    try {
      const googleProfile = await AuthService.verifyGoogleIdToken(String(body.idToken));
      if (!googleProfile.emailVerified) {
        throw { code: ErrorCodes.FORBIDDEN, message: 'A verified Google account is required' };
      }

      const user = await prisma.user.findUnique({
        where: { googleSub: googleProfile.sub },
        select: { id: true, email: true, emailVerified: true, adminAccess: true },
      });
      if (!user?.emailVerified || !user.adminAccess || user.adminAccess.linkedUserId !== user.id) {
        throw { code: ErrorCodes.FORBIDDEN, message: 'This registered Ride Boss account does not have admin access' };
      }

      const admin = user.adminAccess;
      if (![AdminRole.SUPER_ADMIN, AdminRole.ADMIN].includes(admin.role as AdminRole)) {
        throw { code: ErrorCodes.FORBIDDEN, message: 'This account does not have payment approval permission' };
      }

      const token = (req.server as any).jwt.sign(
        {
          sub: admin.id,
          email: admin.email,
          role: admin.role,
          mustChangePassword: false,
          type: 'admin_session',
        },
        { expiresIn: '8h' }
      );

      (reply as any).setCookie('rideboss_admin_token', token, {
        path: '/',
        httpOnly: true,
        secure: process.env.NODE_ENV === 'production',
        sameSite: 'lax',
        maxAge: 8 * 60 * 60,
      });

      return reply.send({
        success: true,
        data: {
          admin: {
            id: admin.id,
            name: admin.name,
            email: admin.email,
            role: admin.role,
            displayRole: displayRole(admin.role),
          },
          token,
        },
      });
    } catch (error: any) {
      return reply.status(error?.code === ErrorCodes.FORBIDDEN ? 403 : 401).send({
        success: false,
        error: {
          code: error?.code || ErrorCodes.AUTH_REQUIRED,
          message: error?.message || 'Admin Google sign-in failed',
        },
      });
    }
  }

  static async getAccess(req: FastifyRequest, reply: FastifyReply) {
    const actor = (req as any).paymentAdminSession;
    return reply.send({
      success: true,
      data: {
        adminId: actor.adminId,
        name: actor.name,
        role: actor.role,
        displayRole: actor.displayRole,
        canReviewPayments: true,
        canApprovePayments: true,
        canRejectPayments: true,
        authSurface: actor.authSurface,
      },
    });
  }
}
