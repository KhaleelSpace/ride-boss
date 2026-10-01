import crypto from 'crypto';
import { FastifyReply, FastifyRequest } from 'fastify';
import { prisma } from '../db/prisma.js';
import { config } from '../config/env.js';
import { AccountStatus, DeviceStatus, ErrorCodes } from '../types/index.js';
import { verifyUserAuth } from './auth.middleware.js';

function secureEquals(left: string, right: string): boolean {
  const a = Buffer.from(left);
  const b = Buffer.from(right);
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}

/**
 * Normal production path: identical JWT + device verification via verifyUserAuth.
 *
 * Isolated PR/test path: when CUSTOMER_SYNC_TEST_KEY is explicitly configured,
 * a dedicated customer test APK may authenticate ONLY these customer-sync routes
 * with a test key + its already-cached production user id. This never registers,
 * rebinds or updates a Device row and cannot authorize any other API surface.
 */
export async function verifyCustomerSyncAuth(req: FastifyRequest, reply: FastifyReply) {
  const configuredKey = config.CUSTOMER_SYNC_TEST_KEY.trim();
  const suppliedKey = String(req.headers['x-rideboss-customer-sync-test-key'] || '').trim();

  if (configuredKey && suppliedKey && secureEquals(configuredKey, suppliedKey)) {
    const userId = String(req.headers['x-rideboss-customer-sync-user-id'] || '').trim();
    if (!userId) {
      return reply.status(401).send({
        success: false,
        error: {
          code: ErrorCodes.AUTH_REQUIRED,
          message: 'Customer sync test user id is required.',
        },
      });
    }

    const user = await prisma.user.findUnique({
      where: { id: userId },
    });
    if (!user) {
      return reply.status(401).send({
        success: false,
        error: {
          code: ErrorCodes.INVALID_TOKEN,
          message: 'Customer sync test user was not found.',
        },
      });
    }

    if (user.email.toLowerCase() === config.ADMIN_INITIAL_EMAIL.toLowerCase()) {
      return reply.status(403).send({
        success: false,
        error: {
          code: ErrorCodes.FORBIDDEN,
          message: 'Admin account cannot use customer sync test authentication.',
        },
      });
    }

    if (user.accountStatus === AccountStatus.LOCKED || user.accountStatus === AccountStatus.DISABLED) {
      return reply.status(403).send({
        success: false,
        error: {
          code: user.accountStatus === AccountStatus.LOCKED
            ? ErrorCodes.ACCOUNT_LOCKED
            : ErrorCodes.ACCOUNT_DISABLED,
          message: 'Customer account is not available for sync testing.',
        },
      });
    }

    const device = await prisma.device.findFirst({
      where: {
        userId: user.id,
        status: DeviceStatus.AUTHORIZED,
      },
      orderBy: { lastSeenAt: 'desc' },
    });
    if (!device) {
      return reply.status(403).send({
        success: false,
        error: {
          code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: 'No authorized customer device exists in the isolated test database.',
        },
      });
    }

    (req as any).userSession = {
      sub: user.id,
      sid: 'customer-sync-isolated-test',
      deviceId: device.id,
      type: 'access',
    };
    (req as any).currentUser = user;
    (req as any).currentDevice = device;
    return;
  }

  return verifyUserAuth(req, reply);
}
