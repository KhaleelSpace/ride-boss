import { FastifyRequest, FastifyReply } from 'fastify';
import { AuthService } from './auth.service.js';
import { prisma } from '../../db/prisma.js';
import { DeviceStatus, ErrorCodes } from '../../types/index.js';

export class AuthController {
  static async loginWithGoogle(req: FastifyRequest, reply: FastifyReply) {
    const body = req.body as any;
    if (!body || !body.idToken || !body.installationUuid) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'Missing required parameters: idToken and installationUuid are mandatory',
        },
      });
    }

    try {
      const result = await AuthService.loginWithGoogle(
        {
          idToken: body.idToken,
          installationUuid: body.installationUuid,
          deviceFingerprint: body.deviceFingerprint,
          deviceModel: body.deviceModel,
          androidVersion: body.androidVersion,
          userAgent: req.headers['user-agent'],
          ipAddress: req.ip,
        },
        (payload, opts) => (req.server as any).jwt.sign(payload, opts)
      );

      return reply.send({
        success: true,
        data: {
          ...result,
          tokens: {
            accessToken: result.accessToken,
            refreshToken: result.refreshToken,
            expiresIn: result.expiresIn,
          },
        },
      });
    } catch (err: any) {
      const status =
        err.code === ErrorCodes.DEVICE_NOT_AUTHORIZED ||
        err.code === ErrorCodes.DEVICE_MISMATCH ||
        err.code === ErrorCodes.ACCOUNT_LOCKED
          ? 403
          : 400;
      return reply.status(status).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Authentication failed',
          details: err.details,
        },
      });
    }
  }

  static async loginAsCustomerForAdminTest(req: FastifyRequest, reply: FastifyReply) {
    const body = (req.body as any) || {};
    const session = (req as any).userSession;
    const currentUser = (req as any).currentUser;
    const currentDevice = (req as any).currentDevice;

    if (!body.identifier || !session?.sub || !currentUser?.id || !currentDevice?.id) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'Customer email or mobile number is required.',
        },
      });
    }

    try {
      const result = await AuthService.loginAsCustomerFromAdminTestDevice(
        {
          actorUserId: currentUser.id,
          deviceId: currentDevice.id,
          identifier: body.identifier,
          userAgent: req.headers['user-agent'],
          ipAddress: req.ip,
        },
        (payload, opts) => (req.server as any).jwt.sign(payload, opts)
      );

      return reply.send({
        success: true,
        data: {
          ...result,
          tokens: {
            accessToken: result.accessToken,
            refreshToken: result.refreshToken,
            expiresIn: result.expiresIn,
          },
        },
      });
    } catch (err: any) {
      const status =
        err.code === ErrorCodes.FORBIDDEN ? 403 :
        err.code === ErrorCodes.NOT_FOUND ? 404 :
        err.code === ErrorCodes.ACCOUNT_LOCKED || err.code === ErrorCodes.ACCOUNT_DISABLED ? 403 :
        400;

      return reply.status(status).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INTERNAL_ERROR,
          message: err.message || 'Admin Customer Login failed',
        },
      });
    }
  }

  static async refreshSession(req: FastifyRequest, reply: FastifyReply) {
    const body = req.body as any;
    if (!body || !body.refreshToken) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'refreshToken is required',
        },
      });
    }

    try {
      const result = await AuthService.refreshSession(
        body.refreshToken,
        (payload, opts) => (req.server as any).jwt.sign(payload, opts)
      );

      return reply.send({
        success: true,
        data: {
          ...result,
          tokens: {
            accessToken: result.accessToken,
            refreshToken: result.refreshToken,
            expiresIn: result.expiresIn,
          },
        },
      });
    } catch (err: any) {
      return reply.status(401).send({
        success: false,
        error: {
          code: err.code || ErrorCodes.INVALID_TOKEN,
          message: err.message || 'Failed to refresh session',
        },
      });
    }
  }

  static async logout(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    if (session && session.sid) {
      await AuthService.logout(session.sid);
    }
    return reply.send({
      success: true,
      data: { message: 'Logged out successfully' },
    });
  }

  static async getMe(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const user = await prisma.user.findUnique({
      where: { id: session.sub },
      include: {
        devices: {
          where: { status: DeviceStatus.AUTHORIZED },
          take: 1,
        },
        membership: {
          include: {
            grants: {
              orderBy: { createdAt: 'desc' },
              take: 5,
            },
          },
        },
        freeTrialClaim: true,
      },
    });

    if (!user) {
      return reply.status(404).send({
        success: false,
        error: {
          code: ErrorCodes.NOT_FOUND,
          message: 'User profile not found',
        },
      });
    }

    const adminRole = await AuthService.getAdminRoleForEmail(user.email);
    const currentSessionDevice = (req as any).currentDevice;
    const isAdminTestDevice =
      currentSessionDevice?.status === DeviceStatus.ADMIN_TEST_DEVICE;
    const presentedDevice = isAdminTestDevice
      ? { ...currentSessionDevice, status: DeviceStatus.AUTHORIZED }
      : user.devices[0] || currentSessionDevice || null;

    const [{ membershipServerNow }] = await prisma.$queryRaw<Array<{ membershipServerNow: Date }>>`
      SELECT CURRENT_TIMESTAMP AS "membershipServerNow"
    `;

    return reply.send({
      success: true,
      data: {
        id: user.id,
        email: user.email,
        name: user.name,
        avatarUrl: user.avatarUrl,
        mobileNumber: (user as any).mobileNumber || null,
        vehicleType: (user as any).vehicleType || 'AUTO',
        state: (user as any).state || null,
        accountStatus: user.accountStatus,
        adminRole,
        isAdminTestDevice,
        createdAt: user.createdAt,
        // Keep "device" for backward compatibility and expose the canonical
        // "authorizedDevice" field expected by current Android clients.
        // Trusted test sessions are presented as authorized without binding the customer.
        authorizedDevice: presentedDevice,
        device: presentedDevice,
        membership: AuthService.formatMembershipResponse(
          user.membership,
          user.membership?.grants || (user as any).membershipGrants,
          user.freeTrialClaim,
          membershipServerNow
        ),
      },
    });
  }

  static async updateProfile(req: FastifyRequest, reply: FastifyReply) {
    const session = (req as any).userSession;
    const body = (req.body as any) || {};

    try {
      const updatedUser: any = await AuthService.updateProfile(session.sub, {
        name: body.name,
        mobileNumber: body.mobileNumber,
        vehicleType: body.vehicleType,
        state: body.state,
      });

      const adminRole = await AuthService.getAdminRoleForEmail(updatedUser.email);
      const [{ membershipServerNow }] = await prisma.$queryRaw<Array<{ membershipServerNow: Date }>>`
        SELECT CURRENT_TIMESTAMP AS "membershipServerNow"
      `;

      return reply.send({
        success: true,
        data: {
          id: updatedUser.id,
          email: updatedUser.email,
          name: updatedUser.name,
          avatarUrl: updatedUser.avatarUrl,
          mobileNumber: updatedUser.mobileNumber || null,
          vehicleType: updatedUser.vehicleType || 'AUTO',
          state: updatedUser.state || null,
          accountStatus: updatedUser.accountStatus,
          adminRole,
          createdAt: updatedUser.createdAt,
          authorizedDevice: updatedUser.devices[0] || null,
          device: updatedUser.devices[0] || null,
          membership: AuthService.formatMembershipResponse(
            updatedUser.membership,
            updatedUser.membership?.grants || (updatedUser as any).membershipGrants,
            updatedUser.freeTrialClaim,
            membershipServerNow
          ),
        },
      });
    } catch (err: any) {
      return reply.status(400).send({
        success: false,
        error: {
          code: ErrorCodes.VALIDATION_ERROR,
          message: err.message || 'Failed to update profile',
        },
      });
    }
  }
}
