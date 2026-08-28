import { FastifyRequest, FastifyReply } from 'fastify';
import { prisma } from '../db/prisma.js';
import { AdminRole, ErrorCodes, AdminJwtPayload } from '../types/index.js';

export function verifyAdminAuth(allowedRoles: AdminRole[] = [AdminRole.SUPER_ADMIN, AdminRole.ADMIN, AdminRole.SUPPORT]) {
  return async (req: FastifyRequest, reply: FastifyReply) => {
    // 1. Check cookie first, fallback to Authorization Bearer header
    const cookieToken = (req as any).cookies?.rideboss_admin_token;
    const authHeader = req.headers.authorization;
    let token = cookieToken;

    if (!token && authHeader && authHeader.startsWith('Bearer ')) {
      token = authHeader.substring(7);
    }

    if (!token) {
      return reply.status(401).send({
        success: false,
        error: {
          code: ErrorCodes.AUTH_REQUIRED,
          message: 'Admin authentication required',
        },
      });
    }

    try {
      const payload = (await (req.server as any).jwt.verify(token)) as AdminJwtPayload;

      if (!payload || payload.type !== 'admin_session' || !payload.sub) {
        return reply.status(401).send({
          success: false,
          error: {
            code: ErrorCodes.INVALID_TOKEN,
            message: 'Invalid admin token',
          },
        });
      }

      // Verify Admin exists in DB
      const admin = await prisma.admin.findUnique({
        where: { id: payload.sub },
      });

      if (!admin) {
        return reply.status(401).send({
          success: false,
          error: {
            code: ErrorCodes.AUTH_REQUIRED,
            message: 'Admin account not found',
          },
        });
      }

      // Role check
      if (!allowedRoles.includes(admin.role as AdminRole)) {
        return reply.status(403).send({
          success: false,
          error: {
            code: ErrorCodes.FORBIDDEN,
            message: `Insufficient permissions. Required roles: ${allowedRoles.join(', ')}`,
          },
        });
      }

      (req as any).adminSession = payload;
      (req as any).currentAdmin = admin;
    } catch (err: any) {
      return reply.status(401).send({
        success: false,
        error: {
          code: ErrorCodes.TOKEN_EXPIRED,
          message: 'Admin session expired',
        },
      });
    }
  };
}
