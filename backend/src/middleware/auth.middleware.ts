import { FastifyRequest, FastifyReply } from 'fastify';
import { prisma } from '../db/prisma.js';
import { AccountStatus, DeviceStatus, ErrorCodes, JwtAccessPayload } from '../types/index.js';

export async function verifyUserAuth(req: FastifyRequest, reply: FastifyReply) {
  const authHeader = req.headers.authorization;
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    return reply.status(401).send({
      success: false,
      error: { code: ErrorCodes.AUTH_REQUIRED, message: 'Authorization header with Bearer token is required' },
    });
  }

  const token = authHeader.substring(7);
  try {
    const payload = (await (req.server as any).jwt.verify(token)) as JwtAccessPayload;
    if (!payload || payload.type !== 'access' || !payload.sub || !payload.sid || !payload.deviceId) {
      return reply.status(401).send({
        success: false,
        error: { code: ErrorCodes.INVALID_TOKEN, message: 'Invalid access token payload' },
      });
    }

    const session = await prisma.session.findUnique({
      where: { id: payload.sid },
      include: { user: true, device: true },
    });
    const now = new Date();
    if (!session || session.userId !== payload.sub || session.deviceId !== payload.deviceId) {
      return reply.status(401).send({
        success: false,
        error: { code: ErrorCodes.INVALID_TOKEN, message: 'Access token does not match its server session.' },
      });
    }

    if (session.user.accountStatus === AccountStatus.LOCKED) {
      return reply.status(403).send({
        success: false,
        error: { code: ErrorCodes.ACCOUNT_LOCKED, message: 'Account is locked. Please contact support (@RideBossSupport).' },
      });
    }
    if (session.user.accountStatus === AccountStatus.DISABLED) {
      return reply.status(403).send({
        success: false,
        error: { code: ErrorCodes.ACCOUNT_DISABLED, message: 'Account is disabled.' },
      });
    }

    if (session.revokedAt) {
      const replacement = await prisma.session.findFirst({
        where: {
          userId: session.userId,
          id: { not: session.id },
          revokedAt: null,
          expiresAt: { gt: now },
          createdAt: { gt: session.createdAt },
        },
        select: { id: true },
      });
      return reply.status(401).send({
        success: false,
        error: replacement
          ? {
              code: ErrorCodes.SESSION_REPLACED,
              message: 'Your Ride Boss account was signed in on another device. You have been logged out. Please sign in again.',
            }
          : {
              code: ErrorCodes.TOKEN_EXPIRED,
              message: 'Session has been revoked. Please login again.',
            },
      });
    }

    if (session.expiresAt <= now) {
      return reply.status(401).send({
        success: false,
        error: { code: ErrorCodes.TOKEN_EXPIRED, message: 'Session has expired. Please login again.' },
      });
    }

    const adminTestSession = session.device.status === DeviceStatus.ADMIN_TEST_DEVICE;
    if (!adminTestSession && session.device.userId !== session.userId) {
      return reply.status(403).send({
        success: false,
        error: { code: ErrorCodes.DEVICE_NOT_AUTHORIZED, message: 'Session device does not belong to this account.' },
      });
    }
    if (session.device.status !== DeviceStatus.AUTHORIZED && !adminTestSession) {
      return reply.status(403).send({
        success: false,
        error: { code: ErrorCodes.DEVICE_NOT_AUTHORIZED, message: 'This device is no longer authorized for this account.' },
      });
    }

    (req as any).userSession = payload;
    (req as any).currentUser = session.user;
    (req as any).currentDevice = session.device;
  } catch (err: any) {
    if (reply.sent) return;
    return reply.status(401).send({
      success: false,
      error: { code: ErrorCodes.TOKEN_EXPIRED, message: 'Access token expired or signature invalid' },
    });
  }
}
