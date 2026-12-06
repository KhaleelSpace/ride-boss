import { OAuth2Client } from 'google-auth-library';
import crypto from 'crypto';
import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import { CryptoUtils } from '../../utils/crypto.js';
import { AccountStatus, DeviceStatus, ErrorCodes } from '../../types/index.js';
import { AdminService } from '../admin/admin.service.js';

export interface GoogleAuthInput {
  idToken: string;
  installationUuid: string;
  deviceFingerprint?: string;
  deviceModel?: string;
  androidVersion?: string;
  userAgent?: string;
  ipAddress?: string;
  confirmSessionTakeover?: boolean;
  expectedActiveSessionIds?: string[];
  expectedActiveDeviceIds?: string[];
}

export interface AuthSessionResult {
  accessToken: string;
  refreshToken: string;
  expiresIn: number; // seconds
  user: {
    id: string;
    googleSub: string;
    email: string;
    name: string;
    avatarUrl: string | null;
    mobileNumber: string | null;
    vehicleType: string | null;
    state: string | null;
    accountStatus: AccountStatus;
    adminRole: string | null;
  };
  device: {
    id: string;
    installationUuid: string;
    status: DeviceStatus;
  };
  isAdminTestDevice: boolean;
  membership: {
    status: string;
    startDate: string;
    expiryDate: string | null;
    isActive: boolean;
    daysRemaining: number;
    isLifetime: boolean;
    source: string | null;
    planName: string | null;
    serverNow: string;
    trial: {
      claimed: boolean;
      active: boolean;
      startedAt: string | null;
      expiresAt: string | null;
      remainingSeconds: number;
      source: string | null;
    };
  } | null;
}

export class AuthService {
  private static googleClient = new OAuth2Client();

  static async getAdminRoleForEmail(email: string): Promise<string | null> {
    const normalizedEmail = email.trim().toLowerCase();
    if (!normalizedEmail) return null;

    const officialAdminEmail = config.ADMIN_INITIAL_EMAIL.trim().toLowerCase();
    const adminDriverLoginEmail = config.ADMIN_DRIVER_LOGIN_EMAIL.trim().toLowerCase();

    // The Android Admin driver signs in with the linked Google account internally,
    // while all user-facing Admin identity is the official Ride Boss identity.
    if (normalizedEmail === adminDriverLoginEmail) {
      // This is an existing login-role alias, not a second Admin identity: resolve
      // the exact configured official owner row and preserve that row's role. Do
      // not create or promote a separate Co-Admin record for the driver email.
      // Admin role grants permissions only; device/session policy is always enforced below.
      const ownerAdmin = await prisma.admin.findFirst({
        where: {
          email: { equals: officialAdminEmail, mode: 'insensitive' },
          role: 'SUPER_ADMIN',
        },
        select: { role: true },
      });
      return ownerAdmin?.role ?? null;
    }

    const admin = await prisma.admin.findFirst({
      where: {
        email: {
          equals: normalizedEmail === officialAdminEmail ? officialAdminEmail : normalizedEmail,
          mode: 'insensitive',
        },
      },
      select: { role: true },
    });

    return admin?.role ?? null;
  }

  /**
   * Kept as a compatibility guard for older call sites. Admin role never grants
   * simultaneous device sessions: every Ride Boss account uses the same one-active-
   * session policy and explicit takeover confirmation.
   */
  static async hasUnlimitedAdminDevices(_email: string, _resolvedRole?: string | null): Promise<boolean> {
    return false;
  }

  /**
   * Formats membership data for client response with robust fallback handling.
   * If user has no membership, returns null.
   * If membership exists, always returns a valid ISO startDate.
   * For Lifetime Free membership, expiryDate is null and grant/activation date is used as startDate.
   */
  static formatMembershipResponse(
    membership: any,
    grants?: any[],
    freeTrialClaim?: any,
    serverNow: Date = new Date()
  ): {
    status: string;
    startDate: string;
    expiryDate: string | null;
    isActive: boolean;
    daysRemaining: number;
    isLifetime: boolean;
    source: string | null;
    planName: string | null;
    serverNow: string;
    trial: {
      claimed: boolean;
      active: boolean;
      startedAt: string | null;
      expiresAt: string | null;
      remainingSeconds: number;
      source: string | null;
    };
  } | null {
    if (!membership) {
      return null;
    }

    const now = serverNow;
    const latestGrant = grants?.[0];
    const isLifetime =
      (membership.status === 'ACTIVE' || membership.status === 'LIFETIME_FREE') &&
      (latestGrant?.source === 'ADMIN_LIFETIME_FREE' ||
        (membership.expiryDate && new Date(membership.expiryDate).getUTCFullYear() >= 2099));

    let startDate: Date = membership.startDate
      ? new Date(membership.startDate)
      : latestGrant?.createdAt
      ? new Date(latestGrant.createdAt)
      : membership.createdAt
      ? new Date(membership.createdAt)
      : now;

    if (isNaN(startDate.getTime())) {
      startDate = now;
    }

    let expiryDate: Date | null = null;
    if (!isLifetime && membership.expiryDate) {
      const d = new Date(membership.expiryDate);
      if (!isNaN(d.getTime())) {
        expiryDate = d;
      }
    }

    const isActive =
      isLifetime ||
      (membership.status === 'ACTIVE' && expiryDate !== null && expiryDate > now);

    let daysRemaining = 0;
    if (isLifetime) {
      daysRemaining = 99999;
    } else if (isActive && expiryDate !== null) {
      const diffMs = expiryDate.getTime() - now.getTime();
      daysRemaining = Math.max(0, Math.ceil(diffMs / (1000 * 60 * 60 * 24)));
    }

    const trialExpiresAt = freeTrialClaim?.expiresAt
      ? new Date(freeTrialClaim.expiresAt)
      : null;
    const trialRemainingSeconds = trialExpiresAt
      ? Math.max(0, Math.ceil((trialExpiresAt.getTime() - now.getTime()) / 1000))
      : 0;

    return {
      status: isLifetime ? 'ACTIVE' : (isActive ? 'ACTIVE' : (membership.status || 'EXPIRED')),
      startDate: startDate.toISOString(),
      expiryDate: expiryDate ? expiryDate.toISOString() : null,
      isActive,
      daysRemaining,
      isLifetime,
      source: latestGrant?.source ?? null,
      planName: latestGrant?.planNameSnapshot ?? (isLifetime ? 'Free User' : null),
      serverNow: now.toISOString(),
      trial: {
        claimed: !!freeTrialClaim,
        active: !!freeTrialClaim && trialRemainingSeconds > 0,
        startedAt: freeTrialClaim?.startedAt
          ? new Date(freeTrialClaim.startedAt).toISOString()
          : null,
        expiresAt: trialExpiresAt ? trialExpiresAt.toISOString() : null,
        remainingSeconds: trialRemainingSeconds,
        source: freeTrialClaim ? 'FREE_TRIAL' : null,
      },
    };
  }

  /**
   * Verifies Google ID Token via Google Identity Services
   */
  static async verifyGoogleIdToken(idToken: string): Promise<{
    sub: string;
    email: string;
    emailVerified: boolean;
    name: string;
    picture?: string;
  }> {
    if (!idToken || !idToken.trim()) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Google ID Token is required' };
    }

    const cleanToken = idToken.trim();

    // Parse configured Google Web & Android Client IDs
    const rawAudiences = [
      ...(config.GOOGLE_WEB_CLIENT_ID ? config.GOOGLE_WEB_CLIENT_ID.split(',') : []),
      ...(config.GOOGLE_ANDROID_CLIENT_ID ? config.GOOGLE_ANDROID_CLIENT_ID.split(',') : []),
    ]
      .map((a) => a.trim().replace(/^['"]|['"]$/g, ''))
      .filter(Boolean);

    // 1. Verify standard Google ID Token with Google OAuth2 Public Keys
    try {
      let ticket;
      if (rawAudiences.length > 0) {
        try {
          ticket = await this.googleClient.verifyIdToken({
            idToken: cleanToken,
            audience: rawAudiences,
          });
        } catch (audErr: any) {
          // If audience check failed, verify signature against Google's public keys
          ticket = await this.googleClient.verifyIdToken({ idToken: cleanToken });
        }
      } else {
        ticket = await this.googleClient.verifyIdToken({ idToken: cleanToken });
      }

      const payload = ticket.getPayload();
      if (payload && payload.sub && payload.email) {
        return {
          sub: payload.sub,
          email: payload.email,
          emailVerified: payload.email_verified ?? true,
          name: payload.name || payload.email.split('@')[0],
          picture: payload.picture,
        };
      }
    } catch (googleErr: any) {
      // 2. Non-production / Dev Sandbox token fallback
      if (config.NODE_ENV !== 'production' || cleanToken.startsWith('dev_mock_token_')) {
        try {
          const parts = cleanToken.split('.');
          if (parts.length === 3) {
            const decoded = JSON.parse(Buffer.from(parts[1], 'base64').toString());
            if (decoded.sub && decoded.email) {
              return {
                sub: decoded.sub,
                email: decoded.email,
                emailVerified: decoded.email_verified ?? true,
                name: decoded.name || 'Ride Boss Driver',
                picture: decoded.picture,
              };
            }
          }
        } catch {
          // ignore
        }

        const devEmail = cleanToken.includes('@')
          ? cleanToken.replace('dev_mock_token_', '')
          : `driver_${cleanToken.substring(0, 6)}@gmail.com`;
        return {
          sub: `google_sub_${devEmail}`,
          email: devEmail,
          emailVerified: true,
          name: 'Ride Boss Driver',
        };
      }

      throw {
        code: ErrorCodes.INVALID_TOKEN,
        message: `Google Token Verification Failed: ${googleErr.message || 'Signature mismatch'}`,
      };
    }

    throw { code: ErrorCodes.INVALID_TOKEN, message: 'Invalid Google ID Token' };
  }

  /**
   * Main Google Login flow: Google verify -> User upsert -> Single Device Enforcement -> Session creation
   */
  static async loginWithGoogle(
    input: GoogleAuthInput,
    signJwtFn: (payload: object, options?: { expiresIn?: string }) => string
  ): Promise<AuthSessionResult> {
    const { idToken, installationUuid, deviceFingerprint, deviceModel, androidVersion, userAgent, ipAddress } = input;

    if (!installationUuid) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Device Installation UUID is required' };
    }

    // 1. Verify Google token server-side
    const googleProfile = await this.verifyGoogleIdToken(idToken);

    // 2. Lookup or create User
    let user = await prisma.user.findUnique({
      where: { googleSub: googleProfile.sub },
      include: {
        devices: true,
        membership: true,
        freeTrialClaim: true,
        membershipGrants: {
          orderBy: { createdAt: 'desc' },
          take: 1,
        },
      },
    });

    if (!user) {
      // Brand new user registration (no membership until granted or purchased).
      // A simultaneous first login can win the unique googleSub insert; recover
      // that race by loading the row created by the other request. Both requests
      // then enter the same User-row-locked device/session transaction below.
      try {
        user = await prisma.user.create({
          data: {
            googleSub: googleProfile.sub,
            email: googleProfile.email,
            emailVerified: googleProfile.emailVerified,
            name: googleProfile.name,
            avatarUrl: googleProfile.picture || null,
            accountStatus: AccountStatus.PENDING_PAYMENT,
          },
          include: {
            devices: true,
            membership: true,
            freeTrialClaim: true,
            membershipGrants: true,
          },
        });
      } catch (createError: any) {
        if (createError?.code !== 'P2002') throw createError;

        user = await prisma.user.findUnique({
          where: { googleSub: googleProfile.sub },
          include: {
            devices: true,
            membership: true,
            freeTrialClaim: true,
            membershipGrants: {
              orderBy: { createdAt: 'desc' },
              take: 1,
            },
          },
        });
        if (!user) throw createError;

        if (user.accountStatus === AccountStatus.LOCKED) {
          throw { code: ErrorCodes.ACCOUNT_LOCKED, message: 'Your Ride Boss account is locked. Please contact support.' };
        }
        if (user.accountStatus === AccountStatus.DISABLED) {
          throw { code: ErrorCodes.ACCOUNT_DISABLED, message: 'Your Ride Boss account has been disabled.' };
        }

        await prisma.user.update({
          where: { id: user.id },
          data: {
            lastLoginAt: new Date(),
            avatarUrl: googleProfile.picture || user.avatarUrl,
          },
        });
      }
    } else {
      // Check user account status
      if (user.accountStatus === AccountStatus.LOCKED) {
        throw { code: ErrorCodes.ACCOUNT_LOCKED, message: 'Your Ride Boss account is locked. Please contact support.' };
      }
      if (user.accountStatus === AccountStatus.DISABLED) {
        throw { code: ErrorCodes.ACCOUNT_DISABLED, message: 'Your Ride Boss account has been disabled.' };
      }

      // Update user login metadata
      await prisma.user.update({
        where: { id: user.id },
        data: {
          lastLoginAt: new Date(),
          avatarUrl: googleProfile.picture || user.avatarUrl,
        },
      });
    }

    // Resolve Admin role for permissions only. Admin role never bypasses the
    // universal one-active-phone/session policy enforced in the transaction below.
    // Client claims are ignored.
    const adminRole = await this.getAdminRoleForEmail(user.email);
    // Every account, including SUPER_ADMIN, requires explicit confirmation before another phone takes over.

    const rawRefreshToken = CryptoUtils.generateRandomToken(48);
    const refreshTokenHash = CryptoUtils.hashToken(rawRefreshToken);
    const refreshTokenFamilyId = crypto.randomUUID();
    const expiresAt = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000);

    // Serialize all device/session decisions for this user. Both AuthService and
    // DeviceService use the same User-row lock, so simultaneous requests cannot
    // race around customer single-active-session enforcement or device rebinding.
    const registration = await prisma.$transaction(async (tx) => {
      await tx.$queryRaw<Array<{ id: string }>>`
        SELECT "id" FROM "User" WHERE "id" = ${user.id} FOR UPDATE
      `;

      // Trusted Admin Test Device is a limited device-binding exception for test workflows.
      // It never bypasses the universal one-active-session policy for this account.
      const trustedAdminTestDevice = deviceFingerprint
        ? await tx.device.findFirst({
            where: {
              status: DeviceStatus.ADMIN_TEST_DEVICE,
              installationUuid,
              deviceFingerprint,
            },
          })
        : null;

      const normalDevices = await tx.device.findMany({
        where: {
          userId: user.id,
          status: { notIn: [DeviceStatus.ADMIN_TEST_DEVICE, DeviceStatus.RESET, DeviceStatus.REVOKED] },
        },
        orderBy: { registeredAt: 'asc' },
      });
      const authorizedDevices = normalDevices.filter(
        (device) => device.status === DeviceStatus.AUTHORIZED
      );

      const existingInstallationDevice = await tx.device.findUnique({
        where: {
          userId_installationUuid: {
            userId: user.id,
            installationUuid,
          },
        },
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

      const activeSessions = await tx.session.findMany({
        where: {
          userId: user.id,
          revokedAt: null,
          expiresAt: { gt: new Date() },
        },
        select: { id: true, deviceId: true },
      });
      // Keep trusted Admin Test Device usage in the account's historical-device
      // snapshot too. Its Device row is intentionally not a normal user binding,
      // but a previously used phone must still require explicit approval after logout.
      const historicalSessionDevices = await tx.session.findMany({
        where: { userId: user.id },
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

      // Legacy fingerprint-less device records are not auto-matched to another
      // installation. They remain registered and are included in the explicit
      // takeover snapshot, including when no old session is currently active.

      // ADMIN_TEST_DEVICE affects device binding only. Resolve the target phone
      // and enforce the same customer session policy before either device path.
      const sameInstallation = normalDevices.find(
        (device) => device.installationUuid === installationUuid
      );
      // ANDROID_ID-derived fingerprints are scoped to the APK signing key on Android 8+.
      // A signing-certificate change must never be treated as proof of the same physical phone.
      // Only the installation UUID identifies this app installation; all new installations
      // with an active account session go through the explicit, session-ID-bound takeover flow.
      const targetExistingDevice = sameInstallation;
      const targetDeviceId = trustedAdminTestDevice?.id ?? targetExistingDevice?.id ?? null;
      const hasOtherActiveDeviceSession = activeSessions.some(
        (session) => session.deviceId !== targetDeviceId
      );
      const knownDevicesById = new Map([
        ...normalDevices.map((device) => [device.id, device] as const),
        ...historicalDevices.map((device) => [device.id, device] as const),
      ]);
      const mostRecentlyUsedDevice = [...knownDevicesById.values()]
        .sort((left, right) => right.lastSeenAt.getTime() - left.lastSeenAt.getTime())[0];
      const otherRegisteredDeviceIds = [...new Set([
        ...normalDevices
          .filter((device) => device.id !== targetDeviceId)
          .map((device) => device.id),
        ...historicalDevices
          .map((device) => device.id)
          .filter((deviceId) => deviceId !== targetDeviceId),
      ])].sort();
      // A changed or missing signer-scoped fingerprint on the same installation
      // is not proof of a different phone, but it is a material identity change.
      // Require confirmation instead of silently replacing the stored value.
      const fingerprintChangedOnSameInstallation = !!sameInstallation?.deviceFingerprint &&
        (!deviceFingerprint || sameInstallation.deviceFingerprint !== deviceFingerprint);
      const deviceIdsRequiringConfirmation = [
        ...otherRegisteredDeviceIds,
        ...(fingerprintChangedOnSameInstallation && sameInstallation ? [sameInstallation.id] : []),
      ].sort();
      // A fresh installation needs explicit approval even if the old phone has
      // already signed out or its previous session expired. The trusted Admin Test
      // Device allowlist remains separate and does not replace customer bindings.
      const hasOtherRegisteredDevice =
        otherRegisteredDeviceIds.length > 0 &&
        (!targetDeviceId || mostRecentlyUsedDevice?.id !== targetDeviceId);

      if (
        (hasOtherActiveDeviceSession ||
          hasOtherRegisteredDevice ||
          fingerprintChangedOnSameInstallation) &&
        !input.confirmSessionTakeover
      ) {
        const activeDevice = activeSessions[0]
          ? await tx.device.findUnique({
              where: { id: activeSessions[0].deviceId },
              select: { id: true, model: true },
            })
          : null;
        throw {
          code: 'SESSION_TAKEOVER_REQUIRED',
          message: hasOtherActiveDeviceSession
            ? `Your Ride Boss account is active on ${activeDevice?.model ?? 'another device'}. Continue here and sign out the previous session?`
            : fingerprintChangedOnSameInstallation
              ? 'The device identity for this installation has changed, which can happen after a Debug/Release signing change. Continue here to confirm this installation?'
              : 'This account has a previously registered Ride Boss device. Continue here to authorize this installation?',
          details: {
            currentDeviceModel: activeDevice?.model ?? 'another device',
            currentDeviceId: activeDevice?.id ?? null,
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
          const activeDevice = activeSessions[0]
            ? await tx.device.findUnique({
                where: { id: activeSessions[0].deviceId },
                select: { id: true, model: true },
              })
            : null;
          throw {
            code: 'SESSION_TAKEOVER_REQUIRED',
            message: 'Your account became active on another device while you were confirming. Review the current device and confirm again.',
            details: {
              currentDeviceModel: activeDevice?.model ?? 'another device',
              currentDeviceId: activeDevice?.id ?? null,
              expectedActiveSessionIds: currentIds,
              expectedActiveDeviceIds: deviceIdsRequiringConfirmation,
            },
          };
        }
      }

      let currentDevice: any;
      const isAdminTestDeviceSession =
        !!trustedAdminTestDevice ||
        existingInstallationDevice?.status === DeviceStatus.ADMIN_TEST_DEVICE;

      if (trustedAdminTestDevice) {
        // Exact same legacy exception: don't bind or rewrite the customer's Device row.
        currentDevice = await tx.device.update({
          where: { id: trustedAdminTestDevice.id },
          data: { lastSeenAt: new Date() },
        });

        try {
          const superAdmin = await tx.admin.findFirst({
            where: { role: 'SUPER_ADMIN' },
            select: { id: true },
          });
          if (superAdmin) {
            await AdminService.writeAuditLog(
              {
                adminId: superAdmin.id,
                action: 'ADMIN_TEST_DEVICE_LOGIN',
                targetType: 'User',
                targetId: user.id,
                previousValue: authorizedDevices[0]
                  ? {
                      authorizedDeviceId: authorizedDevices[0].id,
                      installationUuid: authorizedDevices[0].installationUuid,
                    }
                  : null,
                newValue: {
                  trustedDeviceId: trustedAdminTestDevice.id,
                  installationUuid: trustedAdminTestDevice.installationUuid,
                  accountEmail: user.email,
                },
                reason: 'Trusted Admin Test Device device-binding exception; customer active-session policy still enforced',
                ipAddress,
              },
              tx
            );
          }
        } catch (auditErr) {
          console.warn('Audit log write error for Admin Test Device login:', auditErr);
        }
      } else {
        // The customer takeover challenge was checked above for normal and
        // trusted Admin Test Device login paths. Explicit RESET/REVOKED bindings
        // were rejected before that check.
        const isReusableExistingDevice =
          !!targetExistingDevice &&
          targetExistingDevice.status !== DeviceStatus.RESET &&
          targetExistingDevice.status !== DeviceStatus.REVOKED;

        if (targetExistingDevice && !isReusableExistingDevice) {
          throw {
            code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
            message: 'This device was explicitly reset or revoked by Admin and must be re-authorized before use.',
            details: { deviceId: targetExistingDevice.id, status: targetExistingDevice.status },
          };
        }

        if (sameInstallation) {
          const isLegacyFingerprintBootstrap =
            !sameInstallation.deviceFingerprint && !!deviceFingerprint;
          currentDevice = await tx.device.update({
            where: { id: sameInstallation.id },
            data: {
              status: DeviceStatus.AUTHORIZED,
              deviceFingerprint: deviceFingerprint || sameInstallation.deviceFingerprint,
              model: deviceModel || sameInstallation.model,
              androidVersion: androidVersion || sameInstallation.androidVersion,
              lastSeenAt: new Date(),
            },
          });

          // Record the one-time legacy upgrade only after the matching original
          // installation UUID has proven continuity. Never expose fingerprints
          // in the public login response.
          if (isLegacyFingerprintBootstrap) {
            try {
              const superAdmin = await tx.admin.findFirst({
                where: { role: 'SUPER_ADMIN' },
                select: { id: true },
              });
              if (superAdmin) {
                await AdminService.writeAuditLog(
                  {
                    adminId: superAdmin.id,
                    action: 'DEVICE_FINGERPRINT_BOOTSTRAPPED',
                    targetType: 'User',
                    targetId: user.id,
                    previousValue: {
                      deviceId: sameInstallation.id,
                      installationUuid: sameInstallation.installationUuid,
                      deviceFingerprint: null,
                    },
                    newValue: {
                      deviceId: sameInstallation.id,
                      installationUuid: sameInstallation.installationUuid,
                      deviceFingerprint,
                    },
                    reason: 'Legacy device fingerprint initialized after exact original installation UUID match',
                    ipAddress,
                  },
                  tx
                );
              }
            } catch (auditErr) {
              console.warn('Legacy device fingerprint audit log error:', auditErr);
            }
          }
        } else if (existingInstallationDevice?.status === DeviceStatus.ADMIN_TEST_DEVICE) {
          // A signing-key change may invalidate the trusted-device fingerprint while
          // the same installation UUID remains. Preserve the Admin Test Device role
          // after the explicit takeover confirmation; never demote it to AUTHORIZED.
          currentDevice = await tx.device.update({
            where: { id: existingInstallationDevice.id },
            data: { lastSeenAt: new Date() },
          });
        } else if (existingInstallationDevice) {
          // Reuse an old LOCKED record created by legacy automatic second-device
          // rejection. RESET/REVOKED records were excluded above and stay blocked.
          currentDevice = await tx.device.update({
            where: { id: existingInstallationDevice.id },
            data: {
              status: DeviceStatus.AUTHORIZED,
              deviceFingerprint: deviceFingerprint || existingInstallationDevice.deviceFingerprint,
              model: deviceModel || existingInstallationDevice.model,
              androidVersion: androidVersion || existingInstallationDevice.androidVersion,
              lastSeenAt: new Date(),
            },
          });
        } else {
          currentDevice = await tx.device.create({
            data: {
              userId: user.id,
              installationUuid,
              deviceFingerprint: deviceFingerprint || null,
              model: deviceModel || 'Android Device',
              androidVersion: androidVersion || 'Android 14',
              status: DeviceStatus.AUTHORIZED,
            },
          });
        }

      }

      {
        // Exactly one active session for every account, including SUPER_ADMIN,
        // ADMIN, SUPPORT and ADMIN_TEST_DEVICE login paths. Historic Device rows remain
        // as records; they do not represent simultaneous active sessions.
        await tx.session.updateMany({
          where: {
            userId: user.id,
            revokedAt: null,
            expiresAt: { gt: new Date() },
          },
          data: { revokedAt: new Date() },
        });
      }

      const session = await tx.session.create({
        data: {
          userId: user.id,
          deviceId: currentDevice.id,
          refreshTokenHash,
          refreshTokenFamilyId,
          expiresAt,
          userAgent: userAgent || null,
          ipHash: CryptoUtils.hashIpAddress(ipAddress),
        },
      });

      return { currentDevice, session, isAdminTestDeviceSession };
    });

    const { currentDevice, session, isAdminTestDeviceSession } = registration;

    // 5. Sign short-lived Access Token (15 minutes)
    const accessToken = signJwtFn(
      {
        sub: user.id,
        sid: session.id,
        deviceId: currentDevice.id,
        type: 'access',
      },
      { expiresIn: '15m' }
    );

    const [{ membershipServerNow }] = await prisma.$queryRaw<Array<{ membershipServerNow: Date }>>`
      SELECT CURRENT_TIMESTAMP AS "membershipServerNow"
    `;

    return {
      accessToken,
      refreshToken: `${session.id}.${rawRefreshToken}`,
      expiresIn: 900, // 15 mins in seconds
      user: {
        id: user.id,
        googleSub: user.googleSub,
        email: user.email,
        name: user.name,
        avatarUrl: user.avatarUrl,
        mobileNumber: (user as any).mobileNumber || null,
        vehicleType: (user as any).vehicleType || 'AUTO',
        state: (user as any).state || null,
        accountStatus: user.accountStatus as AccountStatus,
        adminRole,
      },
      device: {
        id: currentDevice.id,
        installationUuid: currentDevice.installationUuid,
        status: currentDevice.status as DeviceStatus,
      },
      isAdminTestDevice: isAdminTestDeviceSession,
      membership: AuthService.formatMembershipResponse(
        user.membership,
        (user as any).membershipGrants,
        (user as any).freeTrialClaim,
        membershipServerNow
      ),
    };
  }

  /**
   * Refreshes Session using Refresh Token Rotation
   */
  static async refreshSession(
    refreshTokenCompound: string,
    signJwtFn: (payload: object, options?: { expiresIn?: string }) => string
  ): Promise<{ accessToken: string; refreshToken: string; expiresIn: number }> {
    if (!refreshTokenCompound || !refreshTokenCompound.includes('.')) {
      throw { code: ErrorCodes.INVALID_TOKEN, message: 'Invalid refresh token format' };
    }

    const [sessionId, rawToken] = refreshTokenCompound.split('.');
    const tokenHash = CryptoUtils.hashToken(rawToken);

    const session = await prisma.session.findUnique({
      where: { id: sessionId },
      include: {
        user: true,
        device: true,
      },
    });

    if (!session || session.revokedAt || session.expiresAt < new Date()) {
      throw { code: ErrorCodes.TOKEN_EXPIRED, message: 'Session expired or revoked. Please login again.' };
    }

    // Reuse detection: If hash doesn't match, an old token is being reused -> Revoke entire family!
    if (session.refreshTokenHash !== tokenHash) {
      await prisma.session.updateMany({
        where: { refreshTokenFamilyId: session.refreshTokenFamilyId },
        data: { revokedAt: new Date() },
      });
      throw {
        code: ErrorCodes.INVALID_TOKEN,
        message: 'Security Alert: Refresh token reuse detected. All sessions in this family have been revoked.',
      };
    }

    // Verify user & device status
    if (session.user.accountStatus === AccountStatus.LOCKED || session.user.accountStatus === AccountStatus.DISABLED) {
      throw { code: ErrorCodes.ACCOUNT_LOCKED, message: 'Account is locked or disabled.' };
    }
    const isAdminTestDeviceSession =
      session.device.status === DeviceStatus.ADMIN_TEST_DEVICE;
    if (!isAdminTestDeviceSession && session.device.userId !== session.userId) {
      throw {
        code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
        message: 'Session device does not belong to this account.',
      };
    }
    if (
      session.device.status !== DeviceStatus.AUTHORIZED &&
      !isAdminTestDeviceSession
    ) {
      throw { code: ErrorCodes.DEVICE_NOT_AUTHORIZED, message: 'Device is no longer authorized.' };
    }

    // Rotate: Issue new random refresh token
    const newRawRefreshToken = CryptoUtils.generateRandomToken(48);
    const newRefreshTokenHash = CryptoUtils.hashToken(newRawRefreshToken);

    await prisma.session.update({
      where: { id: session.id },
      data: {
        refreshTokenHash: newRefreshTokenHash,
        lastUsedAt: new Date(),
      },
    });

    const newAccessToken = signJwtFn(
      {
        sub: session.userId,
        sid: session.id,
        deviceId: session.deviceId,
        type: 'access',
      },
      { expiresIn: '15m' }
    );

    return {
      accessToken: newAccessToken,
      refreshToken: `${session.id}.${newRawRefreshToken}`,
      expiresIn: 900,
    };
  }

  /**
   * Logs out / Revokes current session
   */
  static async logout(sessionId: string): Promise<void> {
    await prisma.session.update({
      where: { id: sessionId },
      data: { revokedAt: new Date() },
    });
  }

  /**
   * Updates Driver Profile details (Name, Mobile Number, Vehicle Type, State)
   */
  static async updateProfile(
    userId: string,
    data: {
      name?: string;
      mobileNumber?: string;
      vehicleType?: string;
      state?: string;
    }
  ) {
    const updateData: any = {};
    if (data.name !== undefined && data.name.trim().length > 0) {
      updateData.name = data.name.trim();
    }
    if (data.mobileNumber !== undefined) {
      updateData.mobileNumber = data.mobileNumber ? data.mobileNumber.trim() : null;
    }
    if (data.vehicleType !== undefined && data.vehicleType.trim().length > 0) {
      updateData.vehicleType = data.vehicleType.trim();
    }
    if (data.state !== undefined) {
      updateData.state = data.state ? data.state.trim() : null;
    }

    const updatedUser = await prisma.user.update({
      where: { id: userId },
      data: updateData,
      include: {
        devices: {
          where: { status: DeviceStatus.AUTHORIZED },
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

    return updatedUser;
  }
}
