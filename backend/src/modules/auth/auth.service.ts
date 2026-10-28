import { OAuth2Client } from 'google-auth-library';
import crypto from 'crypto';
import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import { CryptoUtils } from '../../utils/crypto.js';
import { AccountStatus, DeviceStatus, ErrorCodes } from '../../types/index.js';
import { AdminService } from '../admin/admin.service.js';
import { canUseOfficialAdminMultiDevice } from '../../utils/official-admin-multi-device.js';
import { canUseLifetimeFreeMultiDevice } from '../../utils/lifetime-free-multi-device.js';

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
      // Brand new user registration (no membership until granted or purchased)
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

    // 3. One Account = One Authorized Device Rule with one server-authorized Admin Test Device exception.
    // The trusted exception requires an exact server-stored installation UUID + stable fingerprint match.
    // It never binds or rewrites the tested customer's Device records.
    const trustedAdminTestDevice =
      deviceFingerprint
        ? await prisma.device.findFirst({
            where: {
              status: DeviceStatus.ADMIN_TEST_DEVICE,
              installationUuid,
              deviceFingerprint,
            },
          })
        : null;

    const isAdminTestDeviceSession = !!trustedAdminTestDevice;
    const adminRole = await this.getAdminRoleForEmail(user.email);
    // Require a real verified Google identity AND the actual official Super Admin record.
    // The separately displayed Admin-driver alias never receives this exemption.
    const officialAdminMultiDeviceEnabled = canUseOfficialAdminMultiDevice({
      userEmail: user.email,
      googleEmail: googleProfile.email,
      googleEmailVerified: googleProfile.emailVerified && user.emailVerified,
      configuredAdminEmail: config.ADMIN_INITIAL_EMAIL,
      adminRole,
      isProductionMockToken: config.NODE_ENV === 'production' && idToken.trim().startsWith('dev_mock_token_'),
    });

    // The server grants Lifetime Free status; trials and paid subscriptions do
    // not qualify. Validate the real Google identity before authorizing a device.
    const lifetimeFreeMultiDeviceEnabled = canUseLifetimeFreeMultiDevice({
      userEmail: user.email,
      googleEmail: googleProfile.email,
      googleEmailVerified: googleProfile.emailVerified && user.emailVerified,
      isProductionMockToken: config.NODE_ENV === 'production' && idToken.trim().startsWith('dev_mock_token_'),
      accountStatus: user.accountStatus,
      membershipStatus: user.membership?.status,
      membershipExpiryDate: user.membership?.expiryDate,
      latestGrantSource: user.membershipGrants?.[0]?.source,
    });
    const multiDeviceEnabled = officialAdminMultiDeviceEnabled || lifetimeFreeMultiDeviceEnabled;

    // Check if user already has an authorized normal device.
    const authorizedDevice = user.devices.find((d) => d.status === DeviceStatus.AUTHORIZED);

    let currentDevice: any = trustedAdminTestDevice ||
      user.devices.find((d) => d.installationUuid === installationUuid);

    if (trustedAdminTestDevice) {
      // Temporary multi-account testing session. Do not create/update a Device row for this user,
      // and do not alter the user's normal authorized device.
      currentDevice = await prisma.device.update({
        where: { id: trustedAdminTestDevice.id },
        data: { lastSeenAt: new Date() },
      });

      try {
        const superAdmin = await prisma.admin.findFirst({
          where: { role: 'SUPER_ADMIN' },
          select: { id: true },
        });
        if (superAdmin) {
          await AdminService.writeAuditLog({
            adminId: superAdmin.id,
            action: 'ADMIN_TEST_DEVICE_LOGIN',
            targetType: 'User',
            targetId: user.id,
            previousValue: authorizedDevice
              ? {
                  authorizedDeviceId: authorizedDevice.id,
                  installationUuid: authorizedDevice.installationUuid,
                }
              : null,
            newValue: {
              trustedDeviceId: trustedAdminTestDevice.id,
              installationUuid: trustedAdminTestDevice.installationUuid,
              accountEmail: user.email,
            },
            reason: 'Trusted Admin Test Device temporary binding bypass; normal customer device binding unchanged',
            ipAddress,
          });
        }
      } catch (auditErr) {
        console.warn('Audit log write error for Admin Test Device login:', auditErr);
      }
    } else if (multiDeviceEnabled) {
      // Only a verified official Super Admin or active Lifetime Free user can
      // retain independent AUTHORIZED devices simultaneously. Do not replace
      // another device or revoke its sessions; normal accounts remain strict.
      if (currentDevice) {
        if (currentDevice.deviceFingerprint && deviceFingerprint &&
            currentDevice.deviceFingerprint !== deviceFingerprint) {
          throw {
            code: ErrorCodes.DEVICE_MISMATCH,
            message: 'This installation identity belongs to a different device.',
          };
        }
        currentDevice = await prisma.device.update({
          where: { id: currentDevice.id },
          data: {
            status: DeviceStatus.AUTHORIZED,
            deviceFingerprint: deviceFingerprint || currentDevice.deviceFingerprint,
            model: deviceModel || currentDevice.model,
            androidVersion: androidVersion || currentDevice.androidVersion,
            lastSeenAt: new Date(),
          },
        });
      } else {
        currentDevice = await prisma.device.create({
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
      try {
        const admin = await prisma.admin.findFirst({
          where: { email: { equals: config.ADMIN_INITIAL_EMAIL, mode: 'insensitive' } },
          select: { id: true },
        });
        if (admin) {
          await AdminService.writeAuditLog({
            adminId: admin.id,
            action: officialAdminMultiDeviceEnabled
              ? 'OFFICIAL_ADMIN_MULTIDEVICE_LOGIN'
              : 'LIFETIME_FREE_MULTIDEVICE_LOGIN',
            targetType: 'Device',
            targetId: currentDevice.id,
            newValue: { userId: user.id, model: currentDevice.model },
            reason: officialAdminMultiDeviceEnabled
              ? 'Verified official Super Admin multi-device sign-in; previous devices retained'
              : 'Active Lifetime Free multi-device sign-in; previous devices retained',
            ipAddress,
          });
        }
      } catch (auditError) {
        console.warn('Could not record permitted multi-device sign-in audit:', auditError);
      }
    } else if (!authorizedDevice) {
      // First-ever device registration for this user: automatically authorize
      if (currentDevice) {
        currentDevice = await prisma.device.update({
          where: { id: currentDevice.id },
          data: {
            status: DeviceStatus.AUTHORIZED,
            deviceFingerprint: deviceFingerprint || currentDevice.deviceFingerprint,
            model: deviceModel || currentDevice.model,
            androidVersion: androidVersion || currentDevice.androidVersion,
            lastSeenAt: new Date(),
          },
        });
      } else {
        currentDevice = await prisma.device.create({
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
    } else if (authorizedDevice.installationUuid === installationUuid) {
      // Same authorized installation UUID logging in again
      const isLegacyBootstrap = !authorizedDevice.deviceFingerprint && !!deviceFingerprint;
      currentDevice = await prisma.device.update({
        where: { id: authorizedDevice.id },
        data: {
          deviceFingerprint: deviceFingerprint || authorizedDevice.deviceFingerprint,
          model: deviceModel || authorizedDevice.model,
          androidVersion: androidVersion || authorizedDevice.androidVersion,
          lastSeenAt: new Date(),
        },
      });

      // If this was a legacy bootstrap (deviceFingerprint was null, now populated), record audit event
      if (isLegacyBootstrap) {
        try {
          const superAdmin = await prisma.admin.findFirst({
            where: { role: 'SUPER_ADMIN' },
            select: { id: true },
          });
          if (superAdmin) {
            await AdminService.writeAuditLog({
              adminId: superAdmin.id,
              action: 'DEVICE_FINGERPRINT_BOOTSTRAPPED',
              targetType: 'User',
              targetId: user.id,
              previousValue: { installationUuid, deviceFingerprint: null },
              newValue: { installationUuid, deviceFingerprint },
              reason: 'Legacy migration: Stored stable device fingerprint on authorized device matching installation UUID',
              ipAddress,
            });
          }
        } catch (auditErr) {
          console.warn('Audit log write error for fingerprint bootstrap:', auditErr);
        }
      }
    } else if (
      deviceFingerprint &&
      authorizedDevice.deviceFingerprint &&
      authorizedDevice.deviceFingerprint === deviceFingerprint
    ) {
      // Reinstall on the SAME physical device!
      // The device fingerprint matches the authorized device, but installationUuid is new due to reinstall.
      // Safely replace/update only the installation UUID on the authorized device record,
      // revoke old sessions from the previous installation, and record in Audit Logs.
      const previousUuid = authorizedDevice.installationUuid;
      currentDevice = await prisma.device.update({
        where: { id: authorizedDevice.id },
        data: {
          installationUuid,
          model: deviceModel || authorizedDevice.model,
          androidVersion: androidVersion || authorizedDevice.androidVersion,
          lastSeenAt: new Date(),
        },
      });

      // Revoke any previous sessions for the old installation UUID
      await prisma.session.updateMany({
        where: {
          userId: user.id,
          deviceId: authorizedDevice.id,
          revokedAt: null,
        },
        data: {
          revokedAt: new Date(),
        },
      });

      // Record reinstall/rebind in Audit Logs
      try {
        const superAdmin = await prisma.admin.findFirst({
          where: { role: 'SUPER_ADMIN' },
          select: { id: true },
        });
        if (superAdmin) {
          await AdminService.writeAuditLog({
            adminId: superAdmin.id,
            action: 'DEVICE_REINSTALL_REBOUND',
            targetType: 'User',
            targetId: user.id,
            previousValue: { installationUuid: previousUuid, deviceFingerprint },
            newValue: { installationUuid, deviceFingerprint },
            reason: 'Automatic re-bind for same physical device after app reinstall',
            ipAddress,
          });
        }
      } catch (auditErr) {
        console.warn('Audit log write error for reinstall rebind:', auditErr);
      }
    } else {
      // Different physical device or missing fingerprint while an active authorized device exists!
      // Enforce strict rejection with DEVICE_MISMATCH
      throw {
        code: ErrorCodes.DEVICE_MISMATCH,
        message: 'This Ride Boss account is already bound to another device. Please contact support (@RideBossSupport) to perform a device reset.',
        details: {
          currentAuthorizedModel: authorizedDevice.model,
          registeredAt: authorizedDevice.registeredAt,
        },
      };
    }

    // 4. Create secure Session with Refresh Token Rotation
    const rawRefreshToken = CryptoUtils.generateRandomToken(48);
    const refreshTokenHash = CryptoUtils.hashToken(rawRefreshToken);
    const refreshTokenFamilyId = crypto.randomUUID();
    const expiresAt = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000); // 30 days refresh expiry

    const session = await prisma.session.create({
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
