import { prisma } from '../../db/prisma.js';
import { AuthService } from '../auth/auth.service.js';
import { DeviceStatus, ErrorCodes } from '../../types/index.js';

export interface DeviceRegisterInput {
  userId: string;
  installationUuid: string;
  deviceFingerprint?: string;
  model?: string;
  androidVersion?: string;
  confirmSessionTakeover?: boolean;
  expectedActiveSessionIds?: string[];
}

export class DeviceService {
  /**
   * Registers a normal device under the same account policy used by AuthService.
   * A customer can move their one active session between phones only after
   * explicit confirmation; existing Device rows and identity fields are retained.
   * The configured Admin driver account can keep unlimited normal phones active together.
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

      const isOwnerAdminDriver = await AuthService.hasUnlimitedAdminDevices(user.email);
      const normalDevices = await tx.device.findMany({
        where: {
          userId,
          status: { notIn: [DeviceStatus.ADMIN_TEST_DEVICE, DeviceStatus.RESET, DeviceStatus.REVOKED] },
        },
        orderBy: { registeredAt: 'asc' },
      });
      const existingInstallationDevice = await tx.device.findUnique({
        where: { userId_installationUuid: { userId, installationUuid } },
      });

      if (
        existingInstallationDevice &&
        (existingInstallationDevice.status === DeviceStatus.RESET ||
          existingInstallationDevice.status === DeviceStatus.REVOKED)
      ) {
        throw {
          code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: 'This device was explicitly reset or revoked by Admin and must be re-authorized before use.',
          details: { deviceId: existingInstallationDevice.id, status: existingInstallationDevice.status },
        };
      }

      const sameInstallation = normalDevices.find(
        (item) => item.installationUuid === installationUuid
      );
      const samePhysicalDevice = deviceFingerprint
        ? normalDevices.find(
            (item) => !!item.deviceFingerprint && item.deviceFingerprint === deviceFingerprint
          )
        : undefined;
      const target = sameInstallation || samePhysicalDevice;
      const activeSessions = await tx.session.findMany({
        where: { userId, revokedAt: null, expiresAt: { gt: new Date() } },
        select: { id: true, deviceId: true },
      });
      const hasOtherActiveSession = activeSessions.some(
        (session) => session.deviceId !== target?.id
      );

      if (!isOwnerAdminDriver && hasOtherActiveSession && !input.confirmSessionTakeover) {
        const activeDevice = normalDevices.find(
          (item) => item.id === activeSessions[0]?.deviceId
        );
        throw {
          code: 'SESSION_TAKEOVER_REQUIRED',
          message: 'Your account is active on another device. Continue here and sign out the previous device?',
          details: {
            currentDeviceModel: activeDevice?.model ?? 'another device',
            expectedActiveSessionIds: activeSessions.map((active) => active.id).sort(),
          },
        };
      }

      if (!isOwnerAdminDriver && input.confirmSessionTakeover) {
        const expectedIds = [...(input.expectedActiveSessionIds ?? [])].sort();
        const currentIds = activeSessions.map((active) => active.id).sort();
        if (expectedIds.length === 0 || expectedIds.join('|') !== currentIds.join('|')) {
          const activeDevice = normalDevices.find(
            (item) => item.id === activeSessions[0]?.deviceId
          );
          throw {
            code: 'SESSION_TAKEOVER_REQUIRED',
            message: 'Your account became active on another device while you were confirming. Review the current device and confirm again.',
            details: {
              currentDeviceModel: activeDevice?.model ?? 'another device',
              expectedActiveSessionIds: currentIds,
            },
          };
        }
      }


      let result;
      if (sameInstallation) {
        result = await tx.device.update({
          where: { id: sameInstallation.id },
          data: {
            status: DeviceStatus.AUTHORIZED,
            deviceFingerprint: deviceFingerprint || sameInstallation.deviceFingerprint,
            model: model || sameInstallation.model,
            androidVersion: androidVersion || sameInstallation.androidVersion,
            lastSeenAt: new Date(),
          },
        });
      } else if (samePhysicalDevice) {
        if (existingInstallationDevice && existingInstallationDevice.id !== samePhysicalDevice.id) {
          throw {
            code: ErrorCodes.DEVICE_MISMATCH,
            message: 'This installation is already associated with a different device record.',
          };
        }

        result = await tx.device.update({
          where: { id: samePhysicalDevice.id },
          data: {
            status: DeviceStatus.AUTHORIZED,
            installationUuid,
            model: model || samePhysicalDevice.model,
            androidVersion: androidVersion || samePhysicalDevice.androidVersion,
            lastSeenAt: new Date(),
          },
        });
        // Reinstall affects sessions of this physical phone only.
        await tx.session.updateMany({
          where: { userId, deviceId: samePhysicalDevice.id, revokedAt: null },
          data: { revokedAt: new Date() },
        });
      } else if (existingInstallationDevice) {
        // Recover only legacy LOCKED records from the former automatic
        // second-device rejection. Explicit RESET/REVOKED records were blocked above.
        result = await tx.device.update({
          where: { id: existingInstallationDevice.id },
          data: {
            status: DeviceStatus.AUTHORIZED,
            deviceFingerprint: deviceFingerprint || existingInstallationDevice.deviceFingerprint,
            model: model || existingInstallationDevice.model,
            androidVersion: androidVersion || existingInstallationDevice.androidVersion,
            lastSeenAt: new Date(),
          },
        });
      } else {
        result = await tx.device.create({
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

      if (!isOwnerAdminDriver) {
        // Maintain one active session per customer, including a re-login on the
        // same phone. Any other-device session could reach this point only after
        // explicit confirmation. Never change historical Device identity fields.
        await tx.session.updateMany({
          where: {
            userId,
            revokedAt: null,
            expiresAt: { gt: new Date() },
          },
          data: { revokedAt: new Date() },
        });
      }

      return result;
    });

    if (device.status !== DeviceStatus.AUTHORIZED) {
      throw {
        code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
        message: 'This device is not authorized for this Ride Boss account.',
        details: { deviceId: device.id, status: device.status },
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
