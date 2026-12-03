import { prisma } from '../../db/prisma.js';
import { DeviceStatus, ErrorCodes } from '../../types/index.js';

export interface DeviceRegisterInput {
  userId: string;
  installationUuid: string;
  currentSessionId?: string;
  currentSessionDeviceId?: string;
  deviceFingerprint?: string;
  model?: string;
  androidVersion?: string;
  confirmSessionTakeover?: boolean;
  expectedActiveSessionIds?: string[];
  expectedActiveDeviceIds?: string[];
}

export class DeviceService {
  /**
   * Registers a normal device under the same account policy used by AuthService.
   * A customer can move their one active session between phones only after
   * explicit confirmation; existing Device rows and identity fields are retained.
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
      // A trusted Admin Test Device is deliberately excluded from normalDevices.
      // Tie it to the authenticated JWT session so the same trusted phone is not
      // mistaken for a new device after a signing-key change.
      const authenticatedSession = input.currentSessionId && input.currentSessionDeviceId
        ? await tx.session.findFirst({
            where: {
              id: input.currentSessionId,
              userId,
              deviceId: input.currentSessionDeviceId,
              revokedAt: null,
              expiresAt: { gt: new Date() },
            },
            select: { id: true, deviceId: true },
          })
        : null;
      const sessionDevice = authenticatedSession
        ? await tx.device.findUnique({ where: { id: authenticatedSession.deviceId } })
        : null;
      const trustedCurrentDevice =
        sessionDevice?.status === DeviceStatus.ADMIN_TEST_DEVICE &&
        sessionDevice.installationUuid === installationUuid
          ? sessionDevice
          : null;
      const target = sameInstallation ?? trustedCurrentDevice;

      const activeSessions = await tx.session.findMany({
        where: { userId, revokedAt: null, expiresAt: { gt: new Date() } },
        select: { id: true, deviceId: true },
      });
      const historicalSessionDevices = await tx.session.findMany({
        where: { userId },
        select: { deviceId: true },
        distinct: ['deviceId'],
      });
      const historicalDeviceIds = historicalSessionDevices.map((row) => row.deviceId);
      const historicalDevices = historicalDeviceIds.length > 0
        ? await tx.device.findMany({
            where: {
              id: { in: historicalDeviceIds },
              status: { notIn: [DeviceStatus.RESET, DeviceStatus.REVOKED] },
            },
            select: { id: true, lastSeenAt: true },
          })
        : [];
      const knownDevicesById = new Map([
        ...normalDevices.map((item) => [item.id, item] as const),
        ...historicalDevices.map((item) => [item.id, item] as const),
      ]);
      const mostRecentlyUsedDevice = [...knownDevicesById.values()]
        .sort((left, right) => right.lastSeenAt.getTime() - left.lastSeenAt.getTime())[0];
      const otherRegisteredDeviceIds = [...new Set([
        ...normalDevices
          .filter((item) => item.id !== target?.id)
          .map((item) => item.id),
        ...historicalDevices
          .map((item) => item.id)
          .filter((deviceId) => deviceId !== target?.id),
      ])].sort();
      // AuthService has already prompted for a signer-scoped identity change before
      // issuing this current session. Do not prompt a second time for that same session.
      const fingerprintChangedOnSameInstallation = !trustedCurrentDevice &&
        !!sameInstallation?.deviceFingerprint &&
        (!deviceFingerprint || sameInstallation.deviceFingerprint !== deviceFingerprint);
      const deviceIdsRequiringConfirmation = [
        ...otherRegisteredDeviceIds,
        ...(fingerprintChangedOnSameInstallation && sameInstallation ? [sameInstallation.id] : []),
      ].sort();
      const hasOtherRegisteredDevice =
        otherRegisteredDeviceIds.length > 0 &&
        (!target || mostRecentlyUsedDevice?.id !== target.id);
      const hasOtherActiveSession = activeSessions.some(
        (session) => session.deviceId !== target?.id
      );

      if (
        (hasOtherActiveSession || hasOtherRegisteredDevice || fingerprintChangedOnSameInstallation) &&
        !input.confirmSessionTakeover
      ) {
        const activeDevice = normalDevices.find(
          (item) => item.id === activeSessions[0]?.deviceId
        );
        throw {
          code: 'SESSION_TAKEOVER_REQUIRED',
          message: hasOtherActiveSession
            ? `Your Ride Boss account is active on ${activeDevice?.model ?? 'another device'}. Continue here and sign out the previous session?`
            : fingerprintChangedOnSameInstallation
              ? 'The device identity for this installation has changed, which can happen after a Debug/Release signing change. Continue here to confirm this installation?'
              : 'This account has a previously registered Ride Boss device. Continue here to authorize this installation?',
          details: {
            currentDeviceModel: activeDevice?.model ?? 'another device',
            expectedActiveSessionIds: activeSessions.map((active) => active.id).sort(),
            expectedActiveDeviceIds: deviceIdsRequiringConfirmation,
          },
        };
      }

      if (input.confirmSessionTakeover) {
        const expectedIds = [...(input.expectedActiveSessionIds ?? [])].sort();
        const currentIds = activeSessions.map((active) => active.id).sort();
        const expectedDeviceIds = [...(input.expectedActiveDeviceIds ?? [])].sort();
        const noChallengeState = currentIds.length === 0 && deviceIdsRequiringConfirmation.length === 0;
        if (
          noChallengeState ||
          expectedIds.join('|') !== currentIds.join('|') ||
          expectedDeviceIds.join('|') !== deviceIdsRequiringConfirmation.join('|')
        ) {
          const activeDevice = normalDevices.find(
            (item) => item.id === activeSessions[0]?.deviceId
          );
          throw {
            code: 'SESSION_TAKEOVER_REQUIRED',
            message: 'Your account became active on another device while you were confirming. Review the current device and confirm again.',
            details: {
              currentDeviceModel: activeDevice?.model ?? 'another device',
              expectedActiveSessionIds: currentIds,
              expectedActiveDeviceIds: deviceIdsRequiringConfirmation,
            },
          };
        }
      }


      let result;
      if (trustedCurrentDevice) {
        // Preserve the shared test-device record and its server-managed status.
        result = await tx.device.update({
          where: { id: trustedCurrentDevice.id },
          data: { lastSeenAt: new Date() },
        });
      } else if (existingInstallationDevice?.status === DeviceStatus.ADMIN_TEST_DEVICE) {
        throw {
          code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
          message: 'This Admin Test Device must be the device bound to the authenticated session.',
          details: { deviceId: existingInstallationDevice.id },
        };
      } else if (sameInstallation) {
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

      {
        // DeviceService runs behind an authenticated session. A confirmed device
        // switch revokes other-device sessions for every account, including owner.
        await tx.session.updateMany({
          where: {
            userId,
            deviceId: { not: result.id },
            revokedAt: null,
            expiresAt: { gt: new Date() },
          },
          data: { revokedAt: new Date() },
        });
      }

      return result;
    });

    if (
      device.status !== DeviceStatus.AUTHORIZED &&
      device.status !== DeviceStatus.ADMIN_TEST_DEVICE
    ) {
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
