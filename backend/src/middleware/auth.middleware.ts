import { FastifyRequest, FastifyReply } from 'fastify';
import { prisma } from '../db/prisma.js';
import { AccountStatus, DeviceStatus, ErrorCodes, JwtAccessPayload } from '../types/index.js';

export async function verifyUserAuth(req: FastifyRequest, reply: FastifyReply) {
  const authHeader = req.headers.authorization;
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    return reply.status(401).send({
      success: false,
      error: {
        code: ErrorCodes.AUTH_REQUIRED,
        message: 'Authorization header with Bearer token is required',
      },
    });
  }

  const token = authHeader.substring(7);

  try {
    const payload = (await (req.server as any).jwt.verify(token)) as JwtAccessPayload;

    if (!payload || payload.type !== 'access' || !payload.sub || !payload.sid) {
      return reply.status(401).send({
        success: false,
        error: {
          code: ErrorCodes.INVALID_TOKEN,
          message: 'Invalid access token payload',
        },
      });
    }

    // Verify current database state for account, session, and device
    const session = await prisma.session.findUnique({
      where: { id: payload.sid },
      include: {
        user: true,
        device: true,
      },
    });

    if (!session || session.revokedAt) {
      return reply.status(401).send({
        success: false,
        error: {
          code: ErrorCodes.TOKEN_EXPIRED,
          message: 'Session has been revoked or expired. Please login again.',
        },
      });
    }

    // User status verification
    if (session.user.accountStatus === AccountStatus.LOCKED) {
      return reply.status(403).send({
        success: false,
        error: {
          code: ErrorCodes.ACCOUNT_LOCKED,
          message: 'Account is locked. Please contact support (@RideBossSupport).',
        },
      });
    }

    if (session.user.accountStatus === AccountStatus.DISABLED) {
      return reply.status(403).send({
        success: false,
        error: {
          code: ErrorCodes.ACCOUNT_DISABLED,
          message: 'Account is disabled.',
        },
      });
    }

    // Device authorization verification.
    // Cross-user device sessions are forbidden except for the explicitly trusted Admin Test Device.
    const isAdminTestDeviceSession =
      session.device.status === DeviceStatus.ADMIN_TEST_DEVICE;
    if (!isAdminTestDeviceSession && session.device.userId !== session.userId) {
      return reply.status(403).send({
        success: false,
        error: {
          code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: 'Session device does not belong to this account.',
        },
      });
    }

    if (
      session.device.status !== DeviceStatus.AUTHORIZED &&
      !isAdminTestDeviceSession
    ) {
      return reply.status(403).send({
        success: false,
        error: {
          code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: 'This device is no longer authorized for this account.',
        },
      });
    }

    // Attach to request
    (req as any).userSession = payload;
    (req as any).currentUser = session.user;
    (req as any).currentDevice = session.device;
  } catch (err: any) {
    return reply.status(401).send({
      success: false,
      error: {
        code: ErrorCodes.TOKEN_EXPIRED,
        message: 'Access token expired or signature invalid',
      },
    });
  }
}
