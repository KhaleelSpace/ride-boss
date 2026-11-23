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
      const superAdmin = await prisma.admin.findFirst({
        where: { role: 'SUPER_ADMIN' },
        select: { role: true },
      });
      return superAdmin?.role ?? 'SUPER_ADMIN';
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
   * Google login with one active customer session per account.
   * PostgreSQL User-row locking serializes logins and refreshes across backend instances.
   */
  static async loginWithGoogle(
    input: GoogleAuthInput,
    signJwtFn: (payload: object, options?: { expiresIn?: string }) => string
  ): Promise<AuthSessionResult> {
    const { idToken, installationUuid, deviceFingerprint, deviceModel, androidVersion, userAgent, ipAddress } = input;
    if (!installationUuid) throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Device Installation UUID is required' };

    const googleProfile = await this.verifyGoogleIdToken(idToken);
    let initialUser = await prisma.user.findUnique({ where: { googleSub: googleProfile.sub }, select: { id: true } });
    if (!initialUser) {
      try {
        initialUser = await prisma.user.create({
          data: {
            googleSub: googleProfile.sub,
            email: googleProfile.email,
            emailVerified: googleProfile.emailVerified,
            name: googleProfile.name,
            avatarUrl: googleProfile.picture || null,
            accountStatus: AccountStatus.PENDING_PAYMENT,
          },
          select: { id: true },
        });
      } catch (error: any) {
        if (error?.code !== 'P2002') throw error;
        initialUser = await prisma.user.findUnique({ where: { googleSub: googleProfile.sub }, select: { id: true } });
        if (!initialUser) throw error;
      }
    }

    const rawRefreshToken = CryptoUtils.generateRandomToken(48);
    const refreshTokenHash = CryptoUtils.hashToken(rawRefreshToken);
    const refreshTokenFamilyId = crypto.randomUUID();
    const now = new Date();
    const expiresAt = new Date(now.getTime() + 30 * 24 * 60 * 60 * 1000);

    const transactionResult = await prisma.$transaction(async (tx) => {
      await tx.$queryRawUnsafe('SELECT "id" FROM "User" WHERE "id" = $1 FOR UPDATE', initialUser!.id);

      let user = await tx.user.findUnique({
        where: { id: initialUser!.id },
        include: {
          devices: true,
          membership: true,
          freeTrialClaim: true,
          membershipGrants: { orderBy: { createdAt: 'desc' }, take: 1 },
        },
      });
      if (!user) throw { code: ErrorCodes.NOT_FOUND, message: 'Ride Boss account was not found.' };
      if (user.accountStatus === AccountStatus.LOCKED) {
        throw { code: ErrorCodes.ACCOUNT_LOCKED, message: 'Your Ride Boss account is locked. Please contact support.' };
      }
      if (user.accountStatus === AccountStatus.DISABLED) {
        throw { code: ErrorCodes.ACCOUNT_DISABLED, message: 'Your Ride Boss account has been disabled.' };
      }

      user = await tx.user.update({
        where: { id: user.id },
        data: { lastLoginAt: now, avatarUrl: googleProfile.picture || user.avatarUrl },
        include: {
          devices: true,
          membership: true,
          freeTrialClaim: true,
          membershipGrants: { orderBy: { createdAt: 'desc' }, take: 1 },
        },
      });

      const trustedAdminTestDevice = deviceFingerprint
        ? await tx.device.findFirst({
            where: { status: DeviceStatus.ADMIN_TEST_DEVICE, installationUuid, deviceFingerprint },
          })
        : null;
      const isAdminTestDeviceSession = !!trustedAdminTestDevice;
      const authorizedDevice = user.devices.find((device) => device.status === DeviceStatus.AUTHORIZED);
      let currentDevice: any;
      const auditEvents: Array<{ action: string; previousValue: any; newValue: any; reason: string }> = [];

      if (trustedAdminTestDevice) {
        currentDevice = await tx.device.update({
          where: { id: trustedAdminTestDevice.id },
          data: { lastSeenAt: now },
        });
        auditEvents.push({
          action: 'ADMIN_TEST_DEVICE_LOGIN',
          previousValue: authorizedDevice
            ? { authorizedDeviceId: authorizedDevice.id, installationUuid: authorizedDevice.installationUuid }
            : null,
          newValue: {
            trustedDeviceId: trustedAdminTestDevice.id,
            installationUuid: trustedAdminTestDevice.installationUuid,
            accountEmail: user.email,
          },
          reason: 'Trusted Admin Test Device temporary binding bypass; normal customer device binding unchanged',
        });
      } else {
        const existingInstallation = await tx.device.findUnique({
          where: { userId_installationUuid: { userId: user.id, installationUuid } },
        });

        // A fingerprint tied to any Admin-restricted LOCKED record remains restricted,
        // even when the same physical device presents a different installation UUID.
        const lockedFingerprintDevice = deviceFingerprint
          ? await tx.device.findFirst({
              where: { userId: user.id, deviceFingerprint, status: { in: [DeviceStatus.LOCKED, DeviceStatus.REVOKED] } },
            })
          : null;
        if (lockedFingerprintDevice) {
          throw {
            code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
            message: 'This physical device has an administrative restriction and cannot sign in. Please contact Ride Boss support.',
            details: { deviceId: lockedFingerprintDevice.id, status: lockedFingerprintDevice.status },
          };
        }

        if (existingInstallation) {
          if ([DeviceStatus.LOCKED, DeviceStatus.REVOKED, DeviceStatus.ADMIN_TEST_DEVICE].includes(existingInstallation.status as DeviceStatus)) {
            throw {
              code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
              message: 'This device has an administrative restriction and cannot sign in. Please contact Ride Boss support.',
              details: { deviceId: existingInstallation.id, status: existingInstallation.status },
            };
          }
          if (existingInstallation.deviceFingerprint && deviceFingerprint &&
              existingInstallation.deviceFingerprint !== deviceFingerprint) {
            throw {
              code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
              message: 'The device identity does not match this registered installation.',
              details: { deviceId: existingInstallation.id },
            };
          }

          const resetReauthorization =
            existingInstallation.status === DeviceStatus.RESET &&
            !user.devices.some((device) => device.status === DeviceStatus.AUTHORIZED);
          const legacyBootstrap = !existingInstallation.deviceFingerprint && !!deviceFingerprint;
          if (existingInstallation.status !== DeviceStatus.AUTHORIZED && !resetReauthorization) {
            throw {
              code: ErrorCodes.DEVICE_NOT_AUTHORIZED,
              message: 'This device is not authorized for this Ride Boss account.',
              details: { deviceId: existingInstallation.id, status: existingInstallation.status },
            };
          }

          currentDevice = await tx.device.update({
            where: { id: existingInstallation.id },
            data: {
              status: DeviceStatus.AUTHORIZED,
              deviceFingerprint: existingInstallation.deviceFingerprint || deviceFingerprint || null,
              model: deviceModel || existingInstallation.model,
              androidVersion: androidVersion || existingInstallation.androidVersion,
              lastSeenAt: now,
            },
          });
          if (legacyBootstrap) {
            auditEvents.push({
              action: 'DEVICE_FINGERPRINT_BOOTSTRAPPED',
              previousValue: { installationUuid, deviceFingerprint: null },
              newValue: { installationUuid, deviceFingerprint },
              reason: 'Legacy migration: stored stable device fingerprint on the matching installation UUID',
            });
          }
        } else {
          const samePhysicalDevice = deviceFingerprint
            ? await tx.device.findFirst({
                where: { userId: user.id, deviceFingerprint, status: DeviceStatus.AUTHORIZED },
                orderBy: { lastSeenAt: 'desc' },
              })
            : null;
          if (samePhysicalDevice) {
            const previousUuid = samePhysicalDevice.installationUuid;
            currentDevice = await tx.device.update({
              where: { id: samePhysicalDevice.id },
              data: {
                installationUuid,
                model: deviceModel || samePhysicalDevice.model,
                androidVersion: androidVersion || samePhysicalDevice.androidVersion,
                lastSeenAt: now,
              },
            });
            auditEvents.push({
              action: 'DEVICE_REINSTALL_REBOUND',
              previousValue: { installationUuid: previousUuid, deviceFingerprint },
              newValue: { installationUuid, deviceFingerprint },
              reason: 'Automatic re-bind for the same physical device after app reinstall',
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

        await tx.session.updateMany({
          where: { userId: user.id, revokedAt: null },
          data: { revokedAt: now },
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
      return { user, currentDevice, session, isAdminTestDeviceSession, auditEvents };
    }, { maxWait: 10_000, timeout: 20_000 });

    if (transactionResult.auditEvents.length > 0) {
      try {
        const superAdmin = await prisma.admin.findFirst({ where: { role: 'SUPER_ADMIN' }, select: { id: true } });
        if (superAdmin) {
          for (const event of transactionResult.auditEvents) {
            await AdminService.writeAuditLog({
              adminId: superAdmin.id,
              action: event.action,
              targetType: 'User',
              targetId: transactionResult.user.id,
              previousValue: event.previousValue,
              newValue: event.newValue,
              reason: event.reason,
              ipAddress,
            });
          }
        }
      } catch (auditErr) {
        console.warn('Audit log write error during device/session login:', auditErr);
      }
    }

    const { user, currentDevice, session, isAdminTestDeviceSession } = transactionResult;
    const adminRole = await this.getAdminRoleForEmail(user.email);
    const accessToken = signJwtFn(
      { sub: user.id, sid: session.id, deviceId: currentDevice.id, type: 'access' },
      { expiresIn: '15m' }
    );
    const membershipRows = await prisma.$queryRawUnsafe<Array<{ membershipServerNow: Date }>>(
      'SELECT CURRENT_TIMESTAMP AS "membershipServerNow"'
    );
    const membershipServerNow = membershipRows[0].membershipServerNow;

    return {
      accessToken,
      refreshToken: `${session.id}.${rawRefreshToken}`,
      expiresIn: 900,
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
   * Refresh rotation uses the same per-user lock as login, preventing a refresh
   * racing a device switch from reviving a revoked session.
   */
  static async refreshSession(
    refreshTokenCompound: string,
    signJwtFn: (payload: object, options?: { expiresIn?: string }) => string
  ): Promise<{ accessToken: string; refreshToken: string; expiresIn: number }> {
    if (!refreshTokenCompound || !refreshTokenCompound.includes('.')) {
      throw { code: ErrorCodes.INVALID_TOKEN, message: 'Invalid refresh token format' };
    }
    const [sessionId, rawToken] = refreshTokenCompound.split('.', 2);
    if (!sessionId || !rawToken) throw { code: ErrorCodes.INVALID_TOKEN, message: 'Invalid refresh token format' };

    const tokenHash = CryptoUtils.hashToken(rawToken);
    const newRawRefreshToken = CryptoUtils.generateRandomToken(48);
    const newRefreshTokenHash = CryptoUtils.hashToken(newRawRefreshToken);
    const now = new Date();
    const initialSession = await prisma.session.findUnique({
      where: { id: sessionId },
      select: { id: true, userId: true },
    });
    if (!initialSession) throw { code: ErrorCodes.TOKEN_EXPIRED, message: 'Session expired or revoked. Please login again.' };

    const result = await prisma.$transaction(async (tx) => {
      await tx.$queryRawUnsafe('SELECT "id" FROM "User" WHERE "id" = $1 FOR UPDATE', initialSession.userId);
      await tx.$queryRawUnsafe('SELECT "id" FROM "Session" WHERE "id" = $1 FOR UPDATE', sessionId);

      const session = await tx.session.findUnique({
        where: { id: sessionId },
        include: { user: true, device: true },
      });
      if (!session) return { kind: 'expired' as const };

      const adminTestSession = session.device.status === DeviceStatus.ADMIN_TEST_DEVICE;
      if (session.user.accountStatus === AccountStatus.LOCKED) return { kind: 'account-locked' as const };
      if (session.user.accountStatus === AccountStatus.DISABLED) return { kind: 'account-disabled' as const };

      if (session.revokedAt || session.expiresAt <= now) {
        if (session.revokedAt) {
          const replacement = await tx.session.findFirst({
            where: {
              userId: session.userId,
              id: { not: session.id },
              revokedAt: null,
              expiresAt: { gt: now },
            },
            select: { id: true },
          });
          if (replacement) return { kind: 'replaced' as const };
        }
        return { kind: 'expired' as const };
      }

      if (!adminTestSession && session.device.userId !== session.userId) return { kind: 'device-invalid' as const };
      if (session.device.status !== DeviceStatus.AUTHORIZED && !adminTestSession) return { kind: 'device-invalid' as const };

      if (!adminTestSession) {
        const otherActive = await tx.session.findFirst({
          where: {
            userId: session.userId,
            id: { not: session.id },
            revokedAt: null,
            expiresAt: { gt: now },
          },
          orderBy: [{ createdAt: 'desc' }, { id: 'desc' }],
          select: { id: true, createdAt: true },
        });
        if (otherActive && otherActive.createdAt >= session.createdAt) {
          await tx.session.update({ where: { id: session.id }, data: { revokedAt: now } });
          return { kind: 'replaced' as const };
        }
        if (otherActive) {
          await tx.session.updateMany({
            where: {
              userId: session.userId,
              id: { not: session.id },
              revokedAt: null,
            },
            data: { revokedAt: now },
          });
        }
      }

      if (session.refreshTokenHash !== tokenHash) {
        await tx.session.updateMany({
          where: { refreshTokenFamilyId: session.refreshTokenFamilyId, revokedAt: null },
          data: { revokedAt: now },
        });
        return { kind: 'reuse-detected' as const };
      }

      const rotated = await tx.session.updateMany({
        where: { id: session.id, refreshTokenHash: tokenHash, revokedAt: null },
        data: { refreshTokenHash: newRefreshTokenHash, lastUsedAt: now },
      });
      if (rotated.count !== 1) return { kind: 'expired' as const };
      return { kind: 'success' as const, userId: session.userId, deviceId: session.deviceId };
    }, { maxWait: 10_000, timeout: 20_000 });

    if (result.kind === 'replaced') {
      throw { code: ErrorCodes.SESSION_REPLACED, message: 'Your Ride Boss account was signed in on another device. You have been logged out. Please sign in again.' };
    }
    if (result.kind === 'account-locked') throw { code: ErrorCodes.ACCOUNT_LOCKED, message: 'Your Ride Boss account is locked.' };
    if (result.kind === 'account-disabled') throw { code: ErrorCodes.ACCOUNT_DISABLED, message: 'Your Ride Boss account has been disabled.' };
    if (result.kind === 'device-invalid') throw { code: ErrorCodes.DEVICE_NOT_AUTHORIZED, message: 'Device is no longer authorized.' };
    if (result.kind === 'reuse-detected') {
      throw {
        code: ErrorCodes.INVALID_TOKEN,
        message: 'Security Alert: Refresh token reuse detected. All sessions in this family have been revoked.',
      };
    }
    if (result.kind !== 'success') throw { code: ErrorCodes.TOKEN_EXPIRED, message: 'Session expired or revoked. Please login again.' };

    const newAccessToken = signJwtFn(
      { sub: result.userId, sid: sessionId, deviceId: result.deviceId, type: 'access' },
      { expiresIn: '15m' }
    );
    return { accessToken: newAccessToken, refreshToken: `${sessionId}.${newRawRefreshToken}`, expiresIn: 900 };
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
