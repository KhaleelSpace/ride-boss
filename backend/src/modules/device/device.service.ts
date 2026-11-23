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
   * Multiple AUTHORIZED records are allowed. Registration is serialized with
   * login/session replacement using the owning User row.
   */
  static async registerOrUpdateDevice(input: DeviceRegisterInput) {
    const { userId, installationUuid, deviceFingerprint, model, androidVersion } = input;
    return prisma.$transaction(async (tx) => {
      await tx.$queryRawUnsafe('SELECT "id" FROM "User" WHERE "id" = $1 FOR UPDATE', userId);

      // Do this check before the existing-installation branch as well: reinstalling
      // a LOCKED physical device must not bypass a sibling record's Admin restriction.
      const lockedFingerprintDevice = deviceFingerprint
        ? await tx.device.findFirst({ where: { userId, deviceFingerprint, status: { in: [DeviceStatus.LOCKED, DeviceStatus.REVOKED] } } })
        : null;
      if (lockedFingerprintDevice) {
        throw {
          code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: 'This physical device has an administrative restriction and cannot be registered.',
          details: { deviceId: lockedFingerprintDevice.id, status: lockedFingerprintDevice.status },
        };
      }

      const existing = await tx.device.findUnique({
        where: { userId_installationUuid: { userId, installationUuid } },
      });
      if (existing) {
        if (existing.status !== DeviceStatus.AUTHORIZED) {
          throw {
            code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
            message: 'This device is not authorized for this Ride Boss account.',
            details: { deviceId: existing.id, status: existing.status },
          };
        }
        if (existing.deviceFingerprint && deviceFingerprint && existing.deviceFingerprint !== deviceFingerprint) {
          throw {
            code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
            message: 'The device identity does not match this registered installation.',
            details: { deviceId: existing.id },
          };
        }
        return tx.device.update({
          where: { id: existing.id },
          data: {
            deviceFingerprint: existing.deviceFingerprint || deviceFingerprint || null,
            model: model || existing.model,
            androidVersion: androidVersion || existing.androidVersion,
            lastSeenAt: new Date(),
          },
        });
      }

      const samePhysicalDevice = deviceFingerprint
        ? await tx.device.findFirst({
            where: { userId, deviceFingerprint, status: DeviceStatus.AUTHORIZED },
            orderBy: { lastSeenAt: 'desc' },
          })
        : null;
      if (samePhysicalDevice) {
        const rebound = await tx.device.update({
          where: { id: samePhysicalDevice.id },
          data: {
            installationUuid,
            model: model || samePhysicalDevice.model,
            androidVersion: androidVersion || samePhysicalDevice.androidVersion,
            lastSeenAt: new Date(),
          },
        });
        await tx.session.updateMany({
          where: { deviceId: samePhysicalDevice.id, revokedAt: null },
          data: { revokedAt: new Date() },
        });
        return rebound;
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
    }, { maxWait: 10_000, timeout: 20_000 });
  }

  static async getDeviceStatus(deviceId: string) {
    const device = await prisma.device.findUnique({ where: { id: deviceId } });
    if (!device) throw { code: ErrorCodes.DEVICE_NOT_FOUND, message: 'Device not found' };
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
