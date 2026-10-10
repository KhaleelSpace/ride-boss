import { prisma } from '../../db/prisma.js';
import { DeviceStatus, ErrorCodes } from '../../types/index.js';
import { validateDeviceVersionReport } from './device-version.js';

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
   * Device telemetry is bound exclusively to the already-verified access session.
   * Never accept userId/deviceId from the request body. Trusted Admin Test Device
   * sessions can cross accounts: do not write their telemetry to customer records.
   */
  static async reportAppVersion(
    session: { sub: string; deviceId: string },
    device: { id: string; userId: string; status: string },
    body: unknown,
  ) {
    const { versionCode, versionName } = validateDeviceVersionReport(body);
    if (!session || !device || device.id !== session.deviceId) {
      throw { code: ErrorCodes.DEVICE_NOT_AUTHORIZED, message: 'Verified device session required' };
    }
    if (device.status === DeviceStatus.ADMIN_TEST_DEVICE) {
      return { recorded: false, reason: 'ADMIN_TEST_DEVICE_EXCLUDED' };
    }
    if (device.status !== DeviceStatus.AUTHORIZED || device.userId !== session.sub) {
      throw { code: ErrorCodes.DEVICE_NOT_AUTHORIZED, message: 'Device does not belong to this session' };
    }

    const now = new Date();
    const result = await prisma.device.updateMany({
      where: { id: session.deviceId, userId: session.sub, status: DeviceStatus.AUTHORIZED },
      data: {
        lastSeenVersionCode: versionCode,
        lastSeenVersionName: versionName,
        versionReportedAt: now,
        lastSeenAt: now,
      },
    });
    if (result.count !== 1) {
      throw { code: ErrorCodes.DEVICE_NOT_AUTHORIZED, message: 'Authorized device no longer available' };
    }
    return { recorded: true, versionCode, versionName, versionReportedAt: now };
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
