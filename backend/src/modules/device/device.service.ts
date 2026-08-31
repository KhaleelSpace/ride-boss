import { prisma } from '../../db/prisma.js';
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
   * Registers or updates device record for the authenticated user
   */
  static async registerOrUpdateDevice(input: DeviceRegisterInput) {
    const { userId, installationUuid, deviceFingerprint, model, androidVersion } = input;

    // Check if an authorized device already exists for this user
    const existingAuthorized = await prisma.device.findFirst({
      where: {
        userId,
        status: DeviceStatus.AUTHORIZED,
      },
    });

    let device = await prisma.device.findUnique({
      where: {
        userId_installationUuid: {
          userId,
          installationUuid,
        },
      },
    });

    if (device) {
      // Device already exists in DB
      device = await prisma.device.update({
        where: { id: device.id },
        data: {
          deviceFingerprint: deviceFingerprint || device.deviceFingerprint,
          model: model || device.model,
          androidVersion: androidVersion || device.androidVersion,
          lastSeenAt: new Date(),
        },
      });
    } else if (
      existingAuthorized &&
      deviceFingerprint &&
      existingAuthorized.deviceFingerprint &&
      existingAuthorized.deviceFingerprint === deviceFingerprint
    ) {
      // Reinstall on the same physical device: update installationUuid
      device = await prisma.device.update({
        where: { id: existingAuthorized.id },
        data: {
          installationUuid,
          model: model || existingAuthorized.model,
          androidVersion: androidVersion || existingAuthorized.androidVersion,
          lastSeenAt: new Date(),
        },
      });
    } else {
      // New device record
      const status = existingAuthorized ? DeviceStatus.LOCKED : DeviceStatus.AUTHORIZED;
      device = await prisma.device.create({
        data: {
          userId,
          installationUuid,
          deviceFingerprint: deviceFingerprint || null,
          model: model || 'Android Device',
          androidVersion: androidVersion || 'Android 14',
          status,
        },
      });
    }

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
