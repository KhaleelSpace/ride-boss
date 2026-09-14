import { FastifyReply, FastifyRequest } from 'fastify';
import { prisma } from '../db/prisma.js';
import { AdminRole, ErrorCodes } from '../types/index.js';

export interface PaymentAdminSession {
  adminId: string;
  linkedUserId: string | null;
  email: string;
  name: string;
  role: AdminRole;
  displayRole: 'Owner/Admin' | 'Co-Admin';
  authSurface: 'ANDROID_USER_SESSION' | 'WEB_ADMIN_SESSION';
}

function paymentRoleLabel(role: AdminRole): 'Owner/Admin' | 'Co-Admin' {
  return role === AdminRole.SUPER_ADMIN ? 'Owner/Admin' : 'Co-Admin';
}

export function verifyPaymentAdminAuth(
  allowedRoles: AdminRole[] = [AdminRole.SUPER_ADMIN, AdminRole.ADMIN]
) {
  return async (req: FastifyRequest, reply: FastifyReply) => {
    const cookieToken = (req as any).cookies?.rideboss_admin_token;
    const authHeader = req.headers.authorization;
    let token = cookieToken;
    if (!token && authHeader?.startsWith('Bearer ')) token = authHeader.substring(7);

    if (!token) {
      return reply.status(401).send({
        success: false,
        error: { code: ErrorCodes.AUTH_REQUIRED, message: 'Payment admin authentication required' },
      });
    }

    try {
      const payload = await (req.server as any).jwt.verify(token) as any;
      let admin: any = null;
      let authSurface: PaymentAdminSession['authSurface'];

      if (payload?.type === 'admin_session' && payload?.sub) {
        admin = await prisma.admin.findUnique({ where: { id: payload.sub } });
        authSurface = 'WEB_ADMIN_SESSION';
      } else if (payload?.type === 'access' && payload?.sub) {
        const user = await prisma.user.findUnique({
          where: { id: payload.sub },
          select: { id: true, emailVerified: true, adminAccess: true },
        });
        if (!user?.emailVerified || !user.adminAccess || user.adminAccess.linkedUserId !== user.id) {
          return reply.status(403).send({
            success: false,
            error: { code: ErrorCodes.FORBIDDEN, message: 'This account does not have payment administration access' },
          });
        }
        admin = user.adminAccess;
        authSurface = 'ANDROID_USER_SESSION';
      } else {
        return reply.status(401).send({
          success: false,
          error: { code: ErrorCodes.INVALID_TOKEN, message: 'Invalid payment admin session' },
        });
      }

      if (!admin || !allowedRoles.includes(admin.role as AdminRole)) {
        return reply.status(403).send({
          success: false,
          error: { code: ErrorCodes.FORBIDDEN, message: 'Owner/Admin or Co-Admin payment permission is required' },
        });
      }

      (req as any).paymentAdminSession = {
        adminId: admin.id,
        linkedUserId: admin.linkedUserId || null,
        email: admin.email,
        name: admin.name,
        role: admin.role as AdminRole,
        displayRole: paymentRoleLabel(admin.role as AdminRole),
        authSurface,
      } satisfies PaymentAdminSession;
    } catch {
      return reply.status(401).send({
        success: false,
        error: { code: ErrorCodes.TOKEN_EXPIRED, message: 'Payment admin session expired' },
      });
    }
  };
}
