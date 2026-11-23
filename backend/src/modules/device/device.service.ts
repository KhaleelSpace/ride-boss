import { prisma } from '../../db/prisma.js';
import { AuthService } from '../auth/auth.service.js';
import { DeviceStatus, ErrorCodes } from '../../types/index.js';

export interface DeviceRegisterInput {
  userId: string;
  installationUuid: string;
  deviceFingerprint?: string;
  model?: string;
  androidVersion?: string;
}

export class DeviceService {
  /**
   * Registers or updates a normal authorized device. This uses the same
   * configured-owner policy and User-row lock as AuthService so concurrent
   * login/device-registration requests cannot exceed the account's limit.
   */
  static async registerOrUpdateDevice(input: DeviceRegisterInput) {
    const { userId, installationUuid, deviceFingerprint, model, androidVersion } = input;

    const device = await prisma.$transaction(async (tx) => {
      await tx.$queryRaw<Array<{ id: string }>>`
        SELECT "id" FROM "User" WHERE "id" = ${userId} FOR UPDATE
      `;

      const user = await tx.user.findUnique({
        where: { id: userId },
        select: { id: true, email: true },
      });
      if (!user) {
        throw { code: ErrorCodes.NOT_FOUND, message: 'Ride Boss account not found.' };
      }

      const deviceLimit = await AuthService.getAuthorizedDeviceLimitForEmail(user.email);
      const authorizedDevices = await tx.device.findMany({
        where: { userId, status: DeviceStatus.AUTHORIZED },
        orderBy: { registeredAt: 'asc' },
      });
      const existingInstallationDevice = await tx.device.findUnique({
        where: { userId_installationUuid: { userId, installationUuid } },
      });

      const sameInstallation = authorizedDevices.find(
        (item) => item.installationUuid === installationUuid
      );
      if (sameInstallation) {
        return tx.device.update({
          where: { id: sameInstallation.id },
          data: {
            deviceFingerprint: deviceFingerprint || sameInstallation.deviceFingerprint,
            model: model || sameInstallation.model,
            androidVersion: androidVersion || sameInstallation.androidVersion,
            lastSeenAt: new Date(),
          },
        });
      }

      const samePhysicalDevice = deviceFingerprint
        ? authorizedDevices.find(
            (item) => !!item.deviceFingerprint && item.deviceFingerprint === deviceFingerprint
          )
        : undefined;

      if (samePhysicalDevice) {
        if (existingInstallationDevice && existingInstallationDevice.id !== samePhysicalDevice.id) {
          throw {
            code: ErrorCodes.DEVICE_MISMATCH,
            message: 'This installation is already associated with a different device record.',
          };
        }

        const rebound = await tx.device.update({
          where: { id: samePhysicalDevice.id },
          data: {
            installationUuid,
            model: model || samePhysicalDevice.model,
            androidVersion: androidVersion || samePhysicalDevice.androidVersion,
            lastSeenAt: new Date(),
          },
        });

        // Revoke only sessions owned by the physical device being re-bound.
        await tx.session.updateMany({
          where: { userId, deviceId: samePhysicalDevice.id, revokedAt: null },
          data: { revokedAt: new Date() },
        });

        return rebound;
      }

      if (authorizedDevices.length < deviceLimit) {
        if (existingInstallationDevice) {
          // Keep previously locked/reset records blocked when another normal
          // device is still authorized; do not silently reactivate them.
          return existingInstallationDevice;
        }

        return tx.device.create({
          data: {
            userId,
            installationUuid,
            deviceFingerprint: deviceFingerprint || null,
            model: model || 'Android Device',
            androidVersion: androidVersion || 'Android 14',
            status: DeviceStatus.AUTHORIZED,
          },
        });
      }

      // Preserve the existing audit behavior for rejected new installations.
      // Historic accounts already above the limit are not modified or disabled.
      if (existingInstallationDevice) {
        return existingInstallationDevice;
      }

      return tx.device.create({
        data: {
          userId,
          installationUuid,
          deviceFingerprint: deviceFingerprint || null,
          model: model || 'Android Device',
          androidVersion: androidVersion || 'Android 14',
          status: DeviceStatus.LOCKED,
        },
      });
    });

    if (device.status !== DeviceStatus.AUTHORIZED) {
      throw {
        code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
        message: 'This device is not authorized for this Ride Boss account. Please contact support (@RideBossSupport) to request an admin device reset.',
        details: {
          deviceId: device.id,
          status: device.status,
        },
      };
    }

    return device;
  }

  /**
   * Gets device authorization status
   */
  static async getDeviceStatus(deviceId: string) {
    const device = await prisma.device.findUnique({
      where: { id: deviceId },
    });

    if (!device) {
      throw { code: ErrorCodes.DEVICE_NOT_FOUND, message: 'Device not found' };
    }

    return {
      id: device.id,
      installationUuid: device.installationUuid,
      model: device.model,
      androidVersion: device.androidVersion,
      status: device.status,
      isAuthorized: device.status === DeviceStatus.AUTHORIZED,
      lastSeenAt: device.lastSeenAt,
    };
  }
}
