import { prisma } from '../../db/prisma.js';
import { CryptoUtils } from '../../utils/crypto.js';
import { config } from '../../config/env.js';
import { buildCurrentMembershipPresentation } from '../../utils/membership-presentation.js';
import { extractShortOrderSuffix, formatDisplayOrderId } from '../../utils/order-id.js';
import { phonePeProvider } from '../payment/phonepe.provider.js';
import { PaymentService } from '../payment/payment.service.js';
import {
  AdminRole,
  AccountStatus,
  DeviceStatus,
  MembershipStatus,
  GrantSource,
  PaymentStatus,
  ErrorCodes,
} from '../../types/index.js';

export class AdminService {
  private static officialAdminEmail() {
    return (config.ADMIN_INITIAL_EMAIL || 'ridebossofficial@gmail.com').trim().toLowerCase();
  }

  private static adminDriverLoginEmail() {
    return (config.ADMIN_DRIVER_LOGIN_EMAIL || '').trim().toLowerCase();
  }

  private static isAdminDriverEmail(email?: string | null) {
    const normalized = (email || '').trim().toLowerCase();
    return !!normalized && normalized === this.adminDriverLoginEmail();
  }

  private static presentAdminDriverIdentity<T extends { name?: string | null; email?: string | null }>(user: T) {
    if (!this.isAdminDriverEmail(user?.email)) {
      return { ...user, adminRole: (user as any).adminRole ?? null };
    }

    return {
      ...user,
      name: (config.ADMIN_INITIAL_NAME || 'Ride Boss Admin').trim(),
      email: this.officialAdminEmail(),
      adminRole: AdminRole.SUPER_ADMIN,
    };
  }
  /**
   * Ensure Super Admin in Neon DB matches Render environment:
   * ADMIN_INITIAL_EMAIL and ADMIN_INITIAL_PASSWORD.
   * Safely updates / resets existing super-admin record without creating duplicates.
   */
  static async syncSuperAdminFromEnv() {
    try {
      const adminEmail = (config.ADMIN_INITIAL_EMAIL || 'ridebossofficial@gmail.com').toLowerCase().trim();
      const adminName = (config.ADMIN_INITIAL_NAME || 'Ride Boss Admin').trim();
      const adminPass = config.ADMIN_INITIAL_PASSWORD || 'ChangeMeImmediately123!';
      const passwordHash = await CryptoUtils.hashPassword(adminPass);

      // 1. Check if admin exists with this exact email
      const existingByEmail = await prisma.admin.findUnique({
        where: { email: adminEmail },
      });

      if (existingByEmail) {
        const updated = await prisma.admin.update({
          where: { id: existingByEmail.id },
          data: {
            name: adminName,
            passwordHash,
            role: AdminRole.SUPER_ADMIN,
          },
        });
        console.log(`✓ Synchronized Super Admin in DB: ${adminName} <${adminEmail}>`);
        return updated;
      }

      // 2. Check if another SUPER_ADMIN exists in DB (e.g. from previous default seed)
      const existingSuperAdmin = await prisma.admin.findFirst({
        where: { role: AdminRole.SUPER_ADMIN },
      });

      if (existingSuperAdmin) {
        const updated = await prisma.admin.update({
          where: { id: existingSuperAdmin.id },
          data: {
            email: adminEmail,
            name: adminName,
            passwordHash,
            role: AdminRole.SUPER_ADMIN,
          },
        });
        console.log(`✓ Updated existing Super Admin to Render env (${existingSuperAdmin.email} -> ${adminEmail})`);
        return updated;
      }

      // 3. Create initial super admin if none exists
      const created = await prisma.admin.create({
        data: {
          email: adminEmail,
          name: adminName,
          passwordHash,
          role: AdminRole.SUPER_ADMIN,
          mustChangePassword: false,
        },
      });

      await this.writeAuditLog({
        adminId: created.id,
        action: 'INITIAL_ADMIN_SEED',
        targetType: 'Admin',
        targetId: created.id,
        reason: 'Initial super admin initialized from environment',
      });

      console.log(`✓ Created Super Admin from Render env: ${adminEmail}`);
      return created;
    } catch (err: any) {
      console.warn('Super Admin env sync notice:', err.message || err);
    }
  }

  /**
   * Helper to write immutable Admin Audit Log
   */
  static async writeAuditLog(
    params: {
      adminId: string;
      action: string;
      targetType: string;
      targetId: string;
      previousValue?: any;
      newValue?: any;
      reason?: string;
      ipAddress?: string;
    },
    client: any = prisma
  ) {
    return client.adminAuditLog.create({
      data: {
        adminId: params.adminId,
        action: params.action,
        targetType: params.targetType,
        targetId: params.targetId,
        previousValue: params.previousValue ? JSON.stringify(params.previousValue) : null,
        newValue: params.newValue ? JSON.stringify(params.newValue) : null,
        reason: params.reason || null,
        ipHash: CryptoUtils.hashIpAddress(params.ipAddress),
      },
    });
  }

  /**
   * Admin Login
   */
  static async login(email: string, passwordPlain: string, ipAddress?: string) {
    const cleanEmail = email.toLowerCase().trim();
    let admin = await prisma.admin.findUnique({
      where: { email: cleanEmail },
    });

    const envAdminEmail = (config.ADMIN_INITIAL_EMAIL || 'ridebossofficial@gmail.com').toLowerCase().trim();
    if (!admin && cleanEmail === envAdminEmail && passwordPlain === config.ADMIN_INITIAL_PASSWORD) {
      const synced = await this.syncSuperAdminFromEnv();
      if (synced) {
        admin = await prisma.admin.findUnique({ where: { email: cleanEmail } });
      }
    }

    if (!admin) {
      throw { code: ErrorCodes.AUTH_REQUIRED, message: 'Invalid admin credentials' };
    }

    let isValid = await CryptoUtils.verifyPassword(passwordPlain, admin.passwordHash);
    if (!isValid && cleanEmail === envAdminEmail && passwordPlain === config.ADMIN_INITIAL_PASSWORD) {
      const newHash = await CryptoUtils.hashPassword(passwordPlain);
      await prisma.admin.update({
        where: { id: admin.id },
        data: { passwordHash: newHash },
      });
      isValid = true;
    }

    if (!isValid) {
      throw { code: ErrorCodes.AUTH_REQUIRED, message: 'Invalid admin credentials' };
    }

    await this.writeAuditLog({
      adminId: admin.id,
      action: 'ADMIN_LOGIN',
      targetType: 'Admin',
      targetId: admin.id,
      ipAddress,
    });

    return {
      id: admin.id,
      email: admin.email,
      name: admin.name,
      role: admin.role,
      mustChangePassword: admin.mustChangePassword,
    };
  }

  /**
   * Admin Password Change
   */
  static async changePassword(adminId: string, currentPassword: string, newPassword: string) {
    const admin = await prisma.admin.findUnique({ where: { id: adminId } });
    if (!admin) throw { code: ErrorCodes.NOT_FOUND, message: 'Admin not found' };

    const isValid = await CryptoUtils.verifyPassword(currentPassword, admin.passwordHash);
    if (!isValid) throw { code: ErrorCodes.AUTH_REQUIRED, message: 'Current password is incorrect' };

    if (newPassword.length < 8) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'New password must be at least 8 characters long' };
    }

    const newHash = await CryptoUtils.hashPassword(newPassword);

    await prisma.admin.update({
      where: { id: adminId },
      data: {
        passwordHash: newHash,
        mustChangePassword: false,
      },
    });

    await this.writeAuditLog({
      adminId,
      action: 'CHANGE_PASSWORD',
      targetType: 'Admin',
      targetId: adminId,
    });

    return { success: true, message: 'Password updated successfully' };
  }

  /**
   * Real Dashboard Metrics (Zero Mock Data)
   */
  static async getDashboardMetrics() {
    const now = new Date();
    const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate());

    const [
      totalUsers,
      activeUsers,
      pendingPaymentUsers,
      expiredUsers,
      lockedUsers,
      activeMemberships,
      activeDevices,
      totalPayments,
      successPayments,
      pendingPayments,
      failedPayments,
      todayPayments,
      appConfig,
    ] = await Promise.all([
      prisma.user.count(),
      prisma.user.count({
        where: {
          accountStatus: {
            notIn: [
              AccountStatus.LOCKED,
              AccountStatus.DISABLED,
              AccountStatus.PENDING_PAYMENT,
              AccountStatus.PAYMENT_PENDING,
            ],
          },
          membership: {
            is: {
              status: { in: [MembershipStatus.ACTIVE, MembershipStatus.LIFETIME_FREE] },
              expiryDate: { gt: now },
            },
          },
        },
      }),
      prisma.user.count({
        where: {
          accountStatus: { in: [AccountStatus.PENDING_PAYMENT, AccountStatus.PAYMENT_PENDING] },
        },
      }),
      prisma.user.count({
        where: {
          accountStatus: {
            notIn: [
              AccountStatus.LOCKED,
              AccountStatus.DISABLED,
              AccountStatus.PENDING_PAYMENT,
              AccountStatus.PAYMENT_PENDING,
            ],
          },
          OR: [
            { membership: { is: null } },
            { membership: { is: { status: { notIn: [MembershipStatus.ACTIVE, MembershipStatus.LIFETIME_FREE] } } } },
            { membership: { is: { expiryDate: { lte: now } } } },
          ],
        },
      }),
      prisma.user.count({ where: { accountStatus: AccountStatus.LOCKED } }),
      prisma.membership.count({
        where: {
          status: { in: [MembershipStatus.ACTIVE, MembershipStatus.LIFETIME_FREE] },
          expiryDate: { gt: now },
        },
      }),
      prisma.device.count({ where: { status: DeviceStatus.AUTHORIZED } }),
      prisma.payment.count(),
      prisma.payment.count({ where: { status: PaymentStatus.SUCCESS } }),
      prisma.payment.count({ where: { status: PaymentStatus.PENDING, isArchived: false } }),
      prisma.payment.count({ where: { status: PaymentStatus.FAILED, isArchived: false } }),
      prisma.payment.aggregate({
        where: { createdAt: { gte: startOfToday }, status: PaymentStatus.SUCCESS },
        _sum: { amountPaise: true },
        _count: true,
      }),
      prisma.appConfig.findUnique({ where: { id: 'singleton_config' } }),
    ]);

    return {
      users: {
        total: totalUsers,
        active: activeUsers,
        pendingPayment: pendingPaymentUsers,
        expired: expiredUsers,
        locked: lockedUsers,
      },
      memberships: {
        activeCount: activeMemberships,
      },
      devices: {
        activeCount: activeDevices,
      },
      payments: {
        totalCount: totalPayments,
        successCount: successPayments,
        pendingCount: pendingPayments,
        failedCount: failedPayments,
        todayRevenueRupees: (todayPayments._sum.amountPaise || 0) / 100,
        todaySuccessCount: todayPayments._count,
      },
      system: {
        maintenanceMode: appConfig?.maintenanceMode ?? false,
        minAppVersion: appConfig?.minAppVersion ?? 1,
        telegramHandle: appConfig?.telegramHandle ?? '@RideBossSupport',
        merchantDisplayRef: appConfig?.merchantDisplayRef ?? 'BHARATPE2U0J0T1J8G45363@unitype',
        upiId: (appConfig as any)?.upiId ?? appConfig?.merchantDisplayRef ?? 'BHARATPE2U0J0T1J8G45363@unitype',
        paymentMode: (appConfig as any)?.paymentMode ?? 'UPI_MANUAL',
      },
    };
  }

  /**
   * Users Management: Search & Pagination
   */
  static async getUsers(params: { search?: string; status?: string; page?: number; limit?: number }) {
    const { search, status, page = 1, limit = 20 } = params;
    const skip = (page - 1) * limit;
    const now = new Date();

    // Admin status filters use the driver's effective access state. A persisted
    // accountStatus can remain ACTIVE after a paid membership expires, so ACTIVE
    // and EXPIRED must also consider the authoritative membership expiry date.
    const where: any = {};
    if (status && Object.values(AccountStatus).includes(status as any)) {
      const protectedStatuses = [
        AccountStatus.LOCKED,
        AccountStatus.DISABLED,
        AccountStatus.PENDING_PAYMENT,
        AccountStatus.PAYMENT_PENDING,
      ];

      if (status === AccountStatus.LOCKED || status === AccountStatus.DISABLED) {
        where.accountStatus = status;
      } else if (status === AccountStatus.PENDING_PAYMENT || status === AccountStatus.PAYMENT_PENDING) {
        where.accountStatus = { in: [AccountStatus.PENDING_PAYMENT, AccountStatus.PAYMENT_PENDING] };
      } else if (status === AccountStatus.ACTIVE) {
        where.AND = [
          { accountStatus: { notIn: protectedStatuses } },
          {
            membership: {
              is: {
                status: { in: [MembershipStatus.ACTIVE, MembershipStatus.LIFETIME_FREE] },
                expiryDate: { gt: now },
              },
            },
          },
        ];
      } else if (status === AccountStatus.EXPIRED) {
        where.AND = [
          { accountStatus: { notIn: protectedStatuses } },
          {
            OR: [
              { membership: { is: null } },
              { membership: { is: { status: { notIn: [MembershipStatus.ACTIVE, MembershipStatus.LIFETIME_FREE] } } } },
              { membership: { is: { expiryDate: { lte: now } } } },
            ],
          },
        ];
      }
    }
    if (search) {
      where.OR = [
        { name: { contains: search, mode: 'insensitive' } },
        { email: { contains: search, mode: 'insensitive' } },
        { mobileNumber: { contains: search } },
        { state: { contains: search, mode: 'insensitive' } },
        { googleSub: { contains: search } },
      ];
    }

    const [total, users] = await Promise.all([
      prisma.user.count({ where }),
      prisma.user.findMany({
        where,
        skip,
        take: limit,
        orderBy: { createdAt: 'desc' },
        include: {
          devices: true,
          membership: true,
          freeTrialClaim: true,
          membershipGrants: {
            orderBy: { createdAt: 'desc' },
            take: 1,
          },
          payments: {
            where: {
              isMembershipApplied: false,
              isArchived: false,
              status: { notIn: [PaymentStatus.SUCCESS, PaymentStatus.FAILED, PaymentStatus.CANCELLED] },
            },
            orderBy: { createdAt: 'desc' },
            take: 5,
          },
          _count: {
            select: { payments: true, membershipGrants: true },
          },
        },
      }),
    ]);

    return {
      total,
      page,
      limit,
      totalPages: Math.ceil(total / limit),
      users: users.map((u: any) => {
        const latestGrant = u.membershipGrants?.[0] || null;
        const membershipExpiry = u.membership?.expiryDate ? new Date(u.membership.expiryDate) : null;
        const isLifetime = (u.membership?.status === MembershipStatus.ACTIVE || (u.membership?.status as any) === 'LIFETIME_FREE') &&
          (latestGrant?.source === 'ADMIN_LIFETIME_FREE' || (membershipExpiry !== null && membershipExpiry.getFullYear() >= 2099));
        const isMembershipActive = !!u.membership &&
          (u.membership.status === MembershipStatus.ACTIVE || (u.membership.status as any) === 'LIFETIME_FREE') &&
          membershipExpiry !== null &&
          membershipExpiry > now;
        const isPendingPayment =
          u.accountStatus === AccountStatus.PENDING_PAYMENT ||
          u.accountStatus === AccountStatus.PAYMENT_PENDING;
        const effectiveAccountStatus =
          u.accountStatus === AccountStatus.LOCKED || u.accountStatus === AccountStatus.DISABLED
            ? u.accountStatus
            : isPendingPayment
              ? AccountStatus.PENDING_PAYMENT
              : isMembershipActive
                ? AccountStatus.ACTIVE
                : AccountStatus.EXPIRED;

        const pendingPayment = u.payments?.find((p: any) =>
          !p.isMembershipApplied &&
          p.status !== PaymentStatus.SUCCESS &&
          p.status !== PaymentStatus.FAILED &&
          p.status !== PaymentStatus.CANCELLED &&
          p.utr && p.utr.trim().length > 0
        ) || null;

        return {
          id: u.id,
          name: this.isAdminDriverEmail(u.email) ? (config.ADMIN_INITIAL_NAME || 'Ride Boss Admin').trim() : u.name,
          email: this.isAdminDriverEmail(u.email) ? this.officialAdminEmail() : u.email,
          mobileNumber: u.mobileNumber || null,
          vehicleType: u.vehicleType || 'AUTO',
          state: u.state || null,
          googleSub: u.googleSub,
          accountStatus: effectiveAccountStatus,
          persistedAccountStatus: u.accountStatus,
          avatarUrl: u.avatarUrl,
          createdAt: u.createdAt,
          lastLoginAt: u.lastLoginAt,
          deviceCount: u.devices.length,
          authorizedDevice: u.devices.find((d: any) => d.status === DeviceStatus.AUTHORIZED) || null,
          isLifetimeFree: isLifetime,
          freeTrial: u.freeTrialClaim
            ? {
                claimed: true,
                active: u.freeTrialClaim.expiresAt > now,
                startedAt: u.freeTrialClaim.startedAt,
                expiresAt: u.freeTrialClaim.expiresAt,
              }
            : {
                claimed: false,
                active: false,
                startedAt: null,
                expiresAt: null,
              },
          pendingPayment: pendingPayment
            ? {
                id: pendingPayment.id,
                orderId: pendingPayment.orderId,
                displayOrderId: formatDisplayOrderId(pendingPayment.orderId),
                planName: pendingPayment.planNameSnapshot,
                amountRupees: pendingPayment.amountPaise / 100,
                amountPaise: pendingPayment.amountPaise,
                durationDays: pendingPayment.durationDaysSnapshot,
                utr: pendingPayment.utr,
                status: pendingPayment.status,
                createdAt: pendingPayment.createdAt,
                updatedAt: pendingPayment.updatedAt,
              }
            : null,
          membership: u.membership
            ? {
                status: isLifetime ? 'LIFETIME_FREE' : (isMembershipActive ? MembershipStatus.ACTIVE : MembershipStatus.EXPIRED),
                startDate: u.membership.startDate,
                expiryDate: isLifetime ? null : u.membership.expiryDate,
                isLifetime: isLifetime,
                isActive: isMembershipActive,
              }
            : null,
          paymentsCount: u._count.payments,
          grantsCount: u._count.membershipGrants,
          adminRole: this.isAdminDriverEmail(u.email) ? AdminRole.SUPER_ADMIN : null,
        };
      }),
    };
  }

  /**
   * User Details
   */
  static async getUserDetails(userId: string) {
    const user = await prisma.user.findUnique({
      where: { id: userId },
      include: {
        devices: { orderBy: { registeredAt: 'desc' } },
        membership: true,
        freeTrialClaim: true,
        membershipGrants: { orderBy: { createdAt: 'desc' } },
        payments: { orderBy: { createdAt: 'desc' }, take: 10 },
      },
    });

    if (!user) throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };

    const now = new Date();
    const latestGrant = user.membershipGrants?.[0] || null;
    const membershipExpiry = user.membership?.expiryDate ? new Date(user.membership.expiryDate) : null;
    const isLifetime = (user.membership?.status === MembershipStatus.ACTIVE || (user.membership?.status as any) === 'LIFETIME_FREE') &&
      (latestGrant?.source === 'ADMIN_LIFETIME_FREE' || (membershipExpiry !== null && membershipExpiry.getFullYear() >= 2099));
    const isMembershipActive = !!user.membership &&
      (user.membership.status === MembershipStatus.ACTIVE || (user.membership.status as any) === 'LIFETIME_FREE') &&
      membershipExpiry !== null &&
      membershipExpiry > now;
    const isPendingPayment =
      user.accountStatus === AccountStatus.PENDING_PAYMENT ||
      user.accountStatus === AccountStatus.PAYMENT_PENDING;
    const effectiveAccountStatus =
      user.accountStatus === AccountStatus.LOCKED || user.accountStatus === AccountStatus.DISABLED
        ? user.accountStatus
        : isPendingPayment
          ? AccountStatus.PENDING_PAYMENT
          : isMembershipActive
            ? AccountStatus.ACTIVE
            : AccountStatus.EXPIRED;

    const pendingPayment = user.payments?.find((p: any) =>
      !p.isMembershipApplied &&
      p.status !== PaymentStatus.SUCCESS &&
      p.status !== PaymentStatus.FAILED &&
      p.status !== PaymentStatus.CANCELLED &&
      p.utr && p.utr.trim().length > 0
    ) || null;

    const currentMembership = buildCurrentMembershipPresentation({
      membership: user.membership,
      grants: user.membershipGrants,
      freeTrialClaim: user.freeTrialClaim,
      now,
      isLifetime,
    });

    return {
      ...user,
      ...this.presentAdminDriverIdentity(user),
      accountStatus: effectiveAccountStatus,
      persistedAccountStatus: user.accountStatus,
      adminRole: this.isAdminDriverEmail(user.email) ? AdminRole.SUPER_ADMIN : null,
      isLifetimeFree: isLifetime,
      currentMembership,
      freeTrial: user.freeTrialClaim
        ? {
            claimed: true,
            active: user.freeTrialClaim.expiresAt > now,
            startedAt: user.freeTrialClaim.startedAt,
            expiresAt: user.freeTrialClaim.expiresAt,
          }
        : {
            claimed: false,
            active: false,
            startedAt: null,
            expiresAt: null,
          },
      pendingPayment: pendingPayment
        ? {
            id: pendingPayment.id,
            orderId: pendingPayment.orderId,
            displayOrderId: formatDisplayOrderId(pendingPayment.orderId),
            planName: pendingPayment.planNameSnapshot,
            amountRupees: pendingPayment.amountPaise / 100,
            amountPaise: pendingPayment.amountPaise,
            durationDays: pendingPayment.durationDaysSnapshot,
            utr: pendingPayment.utr,
            status: pendingPayment.status,
            createdAt: pendingPayment.createdAt,
            updatedAt: pendingPayment.updatedAt,
          }
        : null,
      membership: user.membership
        ? {
            ...user.membership,
            status: isLifetime ? 'LIFETIME_FREE' : (isMembershipActive ? MembershipStatus.ACTIVE : MembershipStatus.EXPIRED),
            expiryDate: isLifetime ? null : user.membership.expiryDate,
            isLifetime: isLifetime,
            isActive: isMembershipActive,
          }
        : null,
    };
  }

  /**
   * Update User Account Status (Lock, Unlock, Disable, Reactivate)
   */
  static async updateUserStatus(params: {
    adminId: string;
    userId: string;
    newStatus: AccountStatus;
    reason: string;
  }) {
    const { adminId, userId, newStatus, reason } = params;
    const user = await prisma.user.findUnique({ where: { id: userId } });
    if (!user) throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };

    const previousStatus = user.accountStatus;
    const updated = await prisma.user.update({
      where: { id: userId },
      data: { accountStatus: newStatus },
    });

    // If locked or disabled, revoke all active sessions
    if (newStatus === AccountStatus.LOCKED || newStatus === AccountStatus.DISABLED) {
      await prisma.session.updateMany({
        where: { userId, revokedAt: null },
        data: { revokedAt: new Date() },
      });
    }

    await this.writeAuditLog({
      adminId,
      action: `USER_STATUS_CHANGE_${newStatus}`,
      targetType: 'User',
      targetId: userId,
      previousValue: { accountStatus: previousStatus },
      newValue: { accountStatus: newStatus },
      reason,
    });

    return updated;
  }

  /**
   * Reset User Authorized Device (Admin Device Reset)
   */
  static async resetUserDevice(params: {
    adminId: string;
    userId: string;
    reason: string;
  }) {
    const { adminId, userId, reason } = params;
    const user = await prisma.user.findUnique({
      where: { id: userId },
      include: { devices: true },
    });
    if (!user) throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };

    // Set all user's devices to RESET
    await prisma.device.updateMany({
      where: { userId },
      data: { status: DeviceStatus.RESET },
    });

    // Revoke all active sessions so user must re-register
    await prisma.session.updateMany({
      where: { userId, revokedAt: null },
      data: { revokedAt: new Date() },
    });

    await this.writeAuditLog({
      adminId,
      action: 'ADMIN_DEVICE_RESET',
      targetType: 'User',
      targetId: userId,
      previousValue: { devicesCount: user.devices.length },
      newValue: { status: 'RESET' },
      reason,
    });

    return { success: true, message: 'User device bindings have been reset. Next login will bind new device.' };
  }

  /**
   * Marks an existing Super-Admin-owned device as a trusted multi-account test device.
   * Multiple trusted devices are allowed so the Ride Boss Super Admin can use their own phones.
   * Customer device bindings are never modified by this operation.
   */
  /**
   * Registers another trusted Admin test device using the identity of an
   * already-authorized source device. The source customer's device row is
   * never modified; a separate device row is created for the technical Admin.
   */
  static async registerAdminTestDevice(params: {
    adminId: string;
    sourceDeviceId: string;
    reason: string;
  }) {
    const { adminId, sourceDeviceId, reason } = params;
    if (!reason || reason.trim().length < 3) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'A reason of at least 3 characters is required.' };
    }

    const source = await prisma.device.findUnique({
      where: { id: sourceDeviceId },
      include: { user: true },
    });
    if (!source) throw { code: ErrorCodes.NOT_FOUND, message: 'Source device not found.' };
    if (source.status !== DeviceStatus.AUTHORIZED) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Only an AUTHORIZED source device can be registered as an Admin Test Device.' };
    }

    // Only devices already owned by a Ride Boss Admin account may be copied
    // into the technical Admin driver account. Never clone a customer device.
    const sourceEmail = (source.user.email || '').trim().toLowerCase();
    const sourceAdminRecord = await prisma.admin.findFirst({
      where: { email: { equals: sourceEmail, mode: 'insensitive' } },
      select: { role: true },
    });
    const sourceIsSuperAdminOwned =
      this.isAdminDriverEmail(sourceEmail) ||
      sourceEmail === this.officialAdminEmail() ||
      sourceAdminRecord?.role === AdminRole.SUPER_ADMIN;
    if (!sourceIsSuperAdminOwned) {
      throw {
        code: ErrorCodes.FORBIDDEN,
        message: 'Only a device already registered to the Ride Boss Super Admin account can be registered as an Admin Test Device.',
      };
    }
    if (!source.installationUuid || !source.deviceFingerprint) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Source device is missing its installation UUID or stable fingerprint.' };
    }

    const adminEmail = this.adminDriverLoginEmail();
    if (!adminEmail) throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Admin driver login email is not configured.' };

    const adminUser = await prisma.user.findFirst({
      where: { email: { equals: adminEmail, mode: 'insensitive' } },
    });
    if (!adminUser) throw { code: ErrorCodes.NOT_FOUND, message: 'Technical Admin driver account was not found.' };

    // The source must be a different Admin-owned account. If it already belongs
    // to the technical Admin target, the composite key below would resolve to
    // the source row itself and mutate it instead of creating a separate row.
    if (source.userId === adminUser.id) {
      throw {
        code: ErrorCodes.VALIDATION_ERROR,
        message: 'Choose a source device from the separate official Admin account; the technical Admin device cannot be copied onto itself.',
      };
    }

    const device = await prisma.$transaction(async (tx) => {
      const existing = await tx.device.findUnique({
        where: {
          userId_installationUuid: {
            userId: adminUser.id,
            installationUuid: source.installationUuid,
          },
        },
      });
      if (existing && existing.deviceFingerprint !== source.deviceFingerprint) {
        throw { code: ErrorCodes.VALIDATION_ERROR, message: 'An Admin device already uses this installation UUID with a different fingerprint.' };
      }

      const registered = existing
        ? await tx.device.update({
            where: { id: existing.id },
            data: {
              status: DeviceStatus.ADMIN_TEST_DEVICE,
              model: source.model,
              androidVersion: source.androidVersion,
              lastSeenAt: new Date(),
            },
          })
        : await tx.device.create({
            data: {
              userId: adminUser.id,
              installationUuid: source.installationUuid,
              deviceFingerprint: source.deviceFingerprint,
              model: source.model || 'Android Device',
              androidVersion: source.androidVersion || 'Unknown',
              status: DeviceStatus.ADMIN_TEST_DEVICE,
            },
          });

      // Keep the trusted-device change and its audit trail in the same transaction.
      await this.writeAuditLog({
        adminId,
        action: 'ADMIN_TEST_DEVICE_REGISTERED',
        targetType: 'Device',
        targetId: registered.id,
        previousValue: existing ? { status: existing.status } : null,
        newValue: {
          status: DeviceStatus.ADMIN_TEST_DEVICE,
          adminUserId: adminUser.id,
          sourceDeviceId: source.id,
          installationUuid: source.installationUuid,
        },
        reason,
      }, tx);

      return registered;
    });

    return {
      deviceId: device.id,
      sourceDeviceId: source.id,
      model: device.model,
      status: device.status,
    };
  }

  static async setAdminTestDevice(params: {
    adminId: string;
    deviceId: string;
    enabled: boolean;
    reason: string;
  }) {
    const { adminId, deviceId, enabled, reason } = params;

    if (!reason || reason.trim().length < 3) {
      throw {
        code: ErrorCodes.VALIDATION_ERROR,
        message: 'A reason is required when changing Admin Test Device trust.',
      };
    }

    const target = await prisma.device.findUnique({
      where: { id: deviceId },
      include: { user: true },
    });
    if (!target) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Device not found' };
    }

    const normalizedEmail = (target.user.email || '').trim().toLowerCase();
    const adminRecord = await prisma.admin.findFirst({
      where: {
        email: {
          equals: normalizedEmail,
          mode: 'insensitive',
        },
      },
      select: { id: true, role: true },
    });
    const isOfficialSuperAdminDevice =
      this.isAdminDriverEmail(normalizedEmail) ||
      normalizedEmail === this.officialAdminEmail() ||
      adminRecord?.role === AdminRole.SUPER_ADMIN;

    if (!isOfficialSuperAdminDevice) {
      throw {
        code: ErrorCodes.FORBIDDEN,
        message: 'Only a device registered to the Ride Boss Super Admin account can become an Admin Test Device.',
      };
    }

    if (enabled && (!target.installationUuid || !target.deviceFingerprint)) {
      throw {
        code: ErrorCodes.VALIDATION_ERROR,
        message: 'Admin Test Device requires both an installation UUID and stable device fingerprint.',
      };
    }

    const previousStatus = target.status;

    await prisma.$transaction(async (tx) => {
      if (enabled) {
        // Keep any other Super Admin trusted devices enabled. Trust is per-device,
        // and does not transfer or alter any customer-owned Device row.
        await tx.device.update({
          where: { id: target.id },
          data: {
            status: DeviceStatus.ADMIN_TEST_DEVICE,
            lastSeenAt: new Date(),
          },
        });
      } else {
        await tx.session.updateMany({
          where: {
            deviceId: target.id,
            revokedAt: null,
          },
          data: { revokedAt: new Date() },
        });
        await tx.device.update({
          where: { id: target.id },
          data: { status: DeviceStatus.AUTHORIZED },
        });
      }
    });

    await this.writeAuditLog({
      adminId,
      action: enabled ? 'ADMIN_TEST_DEVICE_ENABLED' : 'ADMIN_TEST_DEVICE_DISABLED',
      targetType: 'Device',
      targetId: target.id,
      previousValue: {
        status: previousStatus,
        userId: target.userId,
        installationUuid: target.installationUuid,
      },
      newValue: {
        status: enabled ? DeviceStatus.ADMIN_TEST_DEVICE : DeviceStatus.AUTHORIZED,
        userId: target.userId,
        installationUuid: target.installationUuid,
      },
      reason,
    });

    return {
      deviceId: target.id,
      installationUuid: target.installationUuid,
      enabled,
      status: enabled ? DeviceStatus.ADMIN_TEST_DEVICE : DeviceStatus.AUTHORIZED,
    };
  }

  /**
   * Manual / Complimentary Membership Grant
   */
  static async grantMembershipOverride(params: {
    adminId: string;
    userId: string;
    durationDays: number;
    reason: string;
    source: GrantSource;
  }) {
    const { adminId, userId, durationDays, reason, source } = params;
    if (!reason || reason.trim().length < 3) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'A valid reason is required for administrative membership grants' };
    }
    if (durationDays < 1 || durationDays > 365) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Duration must be between 1 and 365 days' };
    }

    return await prisma.$transaction(async (tx) => {
      const user = await tx.user.findUnique({
        where: { id: userId },
        include: { membership: true },
      });
      if (!user) throw new Error('User not found');

      const now = new Date();
      let previousExpiry: Date | null = null;
      let newExpiry: Date;
      let membership = user.membership;

      if (!membership) {
        newExpiry = new Date(now.getTime() + durationDays * 24 * 60 * 60 * 1000);
        membership = await tx.membership.create({
          data: {
            userId,
            status: MembershipStatus.ACTIVE,
            startDate: now,
            expiryDate: newExpiry,
          },
        });
      } else {
        previousExpiry = membership.expiryDate ? new Date(membership.expiryDate) : null;
        if (membership.status === MembershipStatus.ACTIVE && previousExpiry && previousExpiry > now) {
          newExpiry = new Date(previousExpiry.getTime() + durationDays * 24 * 60 * 60 * 1000);
        } else {
          newExpiry = new Date(now.getTime() + durationDays * 24 * 60 * 60 * 1000);
        }

        membership = await tx.membership.update({
          where: { id: membership.id },
          data: {
            status: MembershipStatus.ACTIVE,
            expiryDate: newExpiry,
          },
        });
      }

      // Create immutable MembershipGrant ledger entry
      const grant = await tx.membershipGrant.create({
        data: {
          userId,
          membershipId: membership.id,
          source: source || GrantSource.ADMIN,
          planNameSnapshot: `Admin Override (${durationDays} Days)`,
          pricePaiseSnapshot: 0,
          durationDaysSnapshot: durationDays,
          previousExpiry,
          newExpiry,
          adminId,
          reason,
        },
      });

      // Update user account status if expired/pending
      if (user.accountStatus === AccountStatus.EXPIRED || user.accountStatus === AccountStatus.PENDING_PAYMENT) {
        await tx.user.update({
          where: { id: userId },
          data: { accountStatus: AccountStatus.ACTIVE },
        });
      }

      await this.writeAuditLog(
        {
          adminId,
          action: 'ADMIN_MEMBERSHIP_GRANT',
          targetType: 'Membership',
          targetId: membership.id,
          previousValue: { previousExpiry },
          newValue: { newExpiry, durationDays, source },
          reason,
        },
        tx
      );

      return { membership, grant };
    });
  }

  /**
   * Grant Admin Lifetime Free Membership
   * Requirements:
   * - No payment required
   * - Membership becomes ACTIVE immediately
   * - No expiry date
   * - Create exactly one MembershipGrant with source ADMIN_LIFETIME_FREE
   * - Record admin ID, user Gmail, reason/notes, and timestamp in Audit Logs
   */
  static async grantLifetimeFree(params: {
    adminId: string;
    userId: string;
    reason: string;
  }) {
    const { adminId, userId, reason } = params;
    if (!reason || reason.trim().length < 2) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Reason / notes are required for Lifetime Free grant' };
    }

    return await prisma.$transaction(async (tx) => {
      const user = await tx.user.findUnique({
        where: { id: userId },
        include: { membership: true },
      });
      if (!user) throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };

      const now = new Date();
      const lifetimeExpiry = new Date('2099-12-31T23:59:59.999Z');
      let previousExpiry: Date | null = null;
      let membership = user.membership;

      if (!membership) {
        membership = await tx.membership.create({
          data: {
            userId,
            status: MembershipStatus.ACTIVE,
            startDate: now,
            expiryDate: lifetimeExpiry,
          },
        });
      } else {
        previousExpiry = membership.expiryDate ? new Date(membership.expiryDate) : null;
        membership = await tx.membership.update({
          where: { id: membership.id },
          data: {
            status: MembershipStatus.ACTIVE,
            startDate: membership.startDate || now,
            expiryDate: lifetimeExpiry,
          },
        });
      }

      // Create EXACTLY ONE MembershipGrant with source ADMIN_LIFETIME_FREE
      const grant = await tx.membershipGrant.create({
        data: {
          userId,
          membershipId: membership.id,
          source: 'ADMIN_LIFETIME_FREE',
          planNameSnapshot: 'Free User',
          pricePaiseSnapshot: 0,
          durationDaysSnapshot: 0,
          previousExpiry,
          newExpiry: lifetimeExpiry,
          adminId,
          reason: reason.trim(),
        },
      });

      // Update User accountStatus to ACTIVE immediately
      await tx.user.update({
        where: { id: userId },
        data: { accountStatus: AccountStatus.ACTIVE },
      });

      // Record in immutable Audit Logs
      await this.writeAuditLog(
        {
          adminId,
          action: 'ADMIN_GRANT_LIFETIME_FREE',
          targetType: 'User',
          targetId: userId,
          previousValue: {
            accountStatus: user.accountStatus,
            previousExpiry,
          },
          newValue: {
            accountStatus: AccountStatus.ACTIVE,
            membershipStatus: 'LIFETIME_FREE',
            grantId: grant.id,
            grantSource: 'ADMIN_LIFETIME_FREE',
            userEmail: user.email,
          },
          reason: reason.trim(),
        },
        tx
      );

      return { membership, grant, userEmail: user.email };
    });
  }

  /**
   * Revoke Lifetime Free Membership
   */
  static async revokeLifetimeFree(params: {
    adminId: string;
    userId: string;
    reason: string;
  }) {
    const { adminId, userId, reason } = params;
    if (!reason || reason.trim().length < 2) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Reason is required for membership revocation' };
    }

    return await prisma.$transaction(async (tx) => {
      const user = await tx.user.findUnique({
        where: { id: userId },
        include: { membership: true },
      });
      if (!user) throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };

      const now = new Date();
      const previousExpiry = user.membership?.expiryDate ? new Date(user.membership.expiryDate) : null;

      if (user.membership) {
        await tx.membership.update({
          where: { id: user.membership.id },
          data: {
            status: MembershipStatus.EXPIRED,
            expiryDate: now,
          },
        });
      }

      await tx.user.update({
        where: { id: userId },
        data: { accountStatus: AccountStatus.EXPIRED },
      });

      const grant = await tx.membershipGrant.create({
        data: {
          userId,
          membershipId: user.membership?.id || '',
          source: 'ADMIN_REVOKE',
          planNameSnapshot: 'Revoked Free User',
          pricePaiseSnapshot: 0,
          durationDaysSnapshot: 0,
          previousExpiry,
          newExpiry: now,
          adminId,
          reason: reason.trim(),
        },
      });

      await this.writeAuditLog(
        {
          adminId,
          action: 'ADMIN_REVOKE_LIFETIME_FREE',
          targetType: 'User',
          targetId: userId,
          previousValue: {
            accountStatus: user.accountStatus,
            previousExpiry,
          },
          newValue: {
            accountStatus: AccountStatus.EXPIRED,
            membershipStatus: MembershipStatus.EXPIRED,
            userEmail: user.email,
          },
          reason: reason.trim(),
        },
        tx
      );

      return { success: true, message: 'Free User status revoked', userEmail: user.email };
    });
  }

  /**
   * Plans Management (CRUD)
   */
  static async getPlansAdmin() {
    return prisma.plan.findMany({
      orderBy: { displayOrder: 'asc' },
    });
  }

  static async createPlan(params: {
    adminId: string;
    name: string;
    priceRupees: number;
    durationDays: number;
    displayOrder?: number;
    isEnabled?: boolean;
  }) {
    const { adminId, name, priceRupees, durationDays, displayOrder = 0, isEnabled = true } = params;
    const plan = await prisma.plan.create({
      data: {
        name,
        pricePaise: Math.round(priceRupees * 100),
        durationDays,
        displayOrder,
        isEnabled,
      },
    });

    await this.writeAuditLog({
      adminId,
      action: 'CREATE_PLAN',
      targetType: 'Plan',
      targetId: plan.id,
      newValue: plan,
    });

    return plan;
  }

  static async updatePlan(params: {
    adminId: string;
    planId: string;
    name?: string;
    priceRupees?: number;
    durationDays?: number;
    displayOrder?: number;
    isEnabled?: boolean;
    isArchived?: boolean;
  }) {
    const { adminId, planId, name, priceRupees, durationDays, displayOrder, isEnabled, isArchived } = params;
    const existing = await prisma.plan.findUnique({ where: { id: planId } });
    if (!existing) throw { code: ErrorCodes.NOT_FOUND, message: 'Plan not found' };

    const updateData: any = {};
    if (name !== undefined) updateData.name = name;
    if (priceRupees !== undefined) updateData.pricePaise = Math.round(priceRupees * 100);
    if (durationDays !== undefined) updateData.durationDays = durationDays;
    if (displayOrder !== undefined) updateData.displayOrder = displayOrder;
    if (isEnabled !== undefined) updateData.isEnabled = isEnabled;
    if (isArchived !== undefined) updateData.isArchived = isArchived;

    const updated = await prisma.plan.update({
      where: { id: planId },
      data: updateData,
    });

    await this.writeAuditLog({
      adminId,
      action: 'UPDATE_PLAN',
      targetType: 'Plan',
      targetId: planId,
      previousValue: existing,
      newValue: updated,
    });

    return updated;
  }

  /**
   * Payments Ledger Query
   */
  static async getPayments(params: {
    status?: PaymentStatus;
    search?: string;
    archived?: boolean;
    page?: number;
    limit?: number;
  }) {
    const { status, search, archived = false, page = 1, limit = 20 } = params;
    const skip = (page - 1) * limit;

    const where: any = { isArchived: archived };
    if (status) where.status = status;

    const cleanSearch = (search || '').trim();
    if (cleanSearch) {
      const normalizedSearch = cleanSearch.toLowerCase();
      const shortOrderSuffix = extractShortOrderSuffix(cleanSearch);
      let resolvedShortOrderId: string | null = null;

      if (shortOrderSuffix) {
        const shortMatches = await prisma.payment.findMany({
          where: {
            orderId: {
              endsWith: shortOrderSuffix,
              mode: 'insensitive',
            },
          },
          select: { orderId: true },
          take: 3,
        });

        const uniqueOrderIds = [...new Set(shortMatches.map((item) => item.orderId))];
        if (uniqueOrderIds.length > 1) {
          throw {
            code: ErrorCodes.VALIDATION_ERROR,
            message: `Short Order ID "${cleanSearch}" is ambiguous. Search using the full Ride Boss Order ID.`,
          };
        }
        resolvedShortOrderId = uniqueOrderIds[0] || null;
      }

      const searchOr: any[] = [
        ...(shortOrderSuffix
          ? resolvedShortOrderId
            ? [{ orderId: { equals: resolvedShortOrderId, mode: 'insensitive' } }]
            : []
          : [{ orderId: { contains: cleanSearch, mode: 'insensitive' } }]),
        { providerTransactionId: { contains: cleanSearch, mode: 'insensitive' } },
        { utr: { contains: cleanSearch, mode: 'insensitive' } },
        { planNameSnapshot: { contains: cleanSearch, mode: 'insensitive' } },
        { provider: { contains: cleanSearch, mode: 'insensitive' } },
        { rejectionReason: { contains: cleanSearch, mode: 'insensitive' } },
        { archiveReason: { contains: cleanSearch, mode: 'insensitive' } },
        { user: { name: { contains: cleanSearch, mode: 'insensitive' } } },
        { user: { email: { contains: cleanSearch, mode: 'insensitive' } } },
      ];

      // Amount search accepts values such as 79, 199, 349, or ₹199.
      const amountCandidate = normalizedSearch.replace(/[₹,\s]/g, '');
      if (/^\d+(\.\d{1,2})?$/.test(amountCandidate)) {
        const rupees = Number(amountCandidate);
        if (Number.isFinite(rupees)) {
          searchOr.push({ amountPaise: Math.round(rupees * 100) });
        }

        // Numeric searches can also match an exact plan duration in days.
        if (/^\d+$/.test(amountCandidate)) {
          searchOr.push({ durationDaysSnapshot: Number(amountCandidate) });
        }
      }

      // Membership is intentionally independent from the SUCCESS/PENDING/FAILED status filter.
      if (normalizedSearch === 'applied' || normalizedSearch === 'membership applied') {
        searchOr.push({ isMembershipApplied: true });
      }
      if (
        normalizedSearch === 'not applied' ||
        normalizedSearch === 'membership not applied' ||
        normalizedSearch === 'not-applied'
      ) {
        searchOr.push({ isMembershipApplied: false });
      }

      if (
        normalizedSearch === 'ride boss admin' ||
        normalizedSearch === this.officialAdminEmail()
      ) {
        searchOr.push({
          user: {
            email: {
              equals: this.adminDriverLoginEmail(),
              mode: 'insensitive',
            },
          },
        });
      }

      where.OR = searchOr;
    }

    const [total, payments] = await Promise.all([
      prisma.payment.count({ where }),
      prisma.payment.findMany({
        where,
        skip,
        take: limit,
        orderBy: { createdAt: 'desc' },
        include: {
          user: { select: { id: true, name: true, email: true } },
          plan: { select: { id: true, name: true } },
        },
      }),
    ]);

    return {
      total,
      page,
      limit,
      totalPages: Math.ceil(total / limit),
      payments: payments.map((p) => ({
        id: p.id,
        orderId: p.orderId,
        displayOrderId: formatDisplayOrderId(p.orderId),
        user: this.presentAdminDriverIdentity(p.user),
        planName: p.planNameSnapshot,
        amountRupees: p.amountPaise / 100,
        amountPaise: p.amountPaise,
        status: p.status,
        provider: p.provider,
        providerTransactionId: p.providerTransactionId,
        utr: p.utr,
        rejectionReason: p.rejectionReason,
        isArchived: p.isArchived,
        archivedAt: p.archivedAt,
        archivedByAdminId: p.archivedByAdminId,
        archiveReason: p.archiveReason,
        isMembershipApplied: p.isMembershipApplied,
        membershipAppliedAt: p.membershipAppliedAt,
        createdAt: p.createdAt,
        verifiedAt: p.verifiedAt,
      })),
    };
  }

  /**
   * Admin Manual Payment Approval (Atomic & Idempotent with Duplicate UTR Protection)
   */
  static async approvePayment(params: {
    adminId: string;
    orderId: string;
    utr?: string;
    reason?: string;
  }) {
    const { adminId, orderId, utr, reason = 'Admin approved UPI payment' } = params;

    return await prisma.$transaction(async (tx) => {
      const payment = await tx.payment.findUnique({
        where: { orderId },
        include: { user: true, plan: true },
      });

      if (!payment) {
        throw { code: ErrorCodes.NOT_FOUND, message: `Payment order not found: ${orderId}` };
      }

      if (payment.isMembershipApplied) {
        return {
          alreadyApplied: true,
          paymentId: payment.id,
          orderId: payment.orderId,
          status: payment.status,
        };
      }

      const cleanUtr = (utr || payment.utr || '').trim();

      if (!cleanUtr) {
        throw {
          code: ErrorCodes.VALIDATION_ERROR,
          message: 'Cannot approve payment without a valid UTR / Transaction Reference ID.',
        };
      }

      // Duplicate UTR protection
      if (cleanUtr) {
        const existingApprovedWithUtr = await tx.payment.findFirst({
          where: {
            utr: cleanUtr,
            isMembershipApplied: true,
            id: { not: payment.id },
          },
        });
        if (existingApprovedWithUtr) {
          throw {
            code: ErrorCodes.VALIDATION_ERROR,
            message: `Duplicate UTR detected: Transaction ID "${cleanUtr}" has already been approved for another payment.`,
          };
        }
      }

      const now = new Date();
      const durationDays = payment.durationDaysSnapshot;

      let membership = await tx.membership.findUnique({
        where: { userId: payment.userId },
      });

      let previousExpiry: Date | null = null;
      let newExpiry: Date;

      if (!membership) {
        newExpiry = new Date(now.getTime() + durationDays * 24 * 60 * 60 * 1000);
        membership = await tx.membership.create({
          data: {
            userId: payment.userId,
            status: MembershipStatus.ACTIVE,
            startDate: now,
            expiryDate: newExpiry,
          },
        });
      } else {
        previousExpiry = membership.expiryDate ? new Date(membership.expiryDate) : null;
        if (membership.status === MembershipStatus.ACTIVE && previousExpiry && previousExpiry > now) {
          newExpiry = new Date(previousExpiry.getTime() + durationDays * 24 * 60 * 60 * 1000);
        } else {
          newExpiry = new Date(now.getTime() + durationDays * 24 * 60 * 60 * 1000);
        }

        membership = await tx.membership.update({
          where: { id: membership.id },
          data: {
            status: MembershipStatus.ACTIVE,
            expiryDate: newExpiry,
          },
        });
      }

      // Create Exactly ONE MembershipGrant
      const grant = await tx.membershipGrant.create({
        data: {
          userId: payment.userId,
          membershipId: membership.id,
          paymentId: payment.id,
          source: GrantSource.PAYMENT,
          planId: payment.planId,
          planNameSnapshot: payment.planNameSnapshot,
          pricePaiseSnapshot: payment.pricePaiseSnapshot,
          durationDaysSnapshot: payment.durationDaysSnapshot,
          previousExpiry,
          newExpiry,
          adminId,
          reason,
        },
      });

      const updatedPayment = await tx.payment.update({
        where: { id: payment.id },
        data: {
          status: PaymentStatus.SUCCESS,
          utr: cleanUtr || payment.utr,
          providerTransactionId: cleanUtr || payment.providerTransactionId || `UPI_${orderId}`,
          isMembershipApplied: true,
          membershipAppliedAt: now,
          verifiedAt: now,
          verifiedByAdminId: adminId,
        },
      });

      if (payment.user.accountStatus === AccountStatus.PENDING_PAYMENT || payment.user.accountStatus === AccountStatus.EXPIRED) {
        await tx.user.update({
          where: { id: payment.userId },
          data: { accountStatus: AccountStatus.ACTIVE },
        });
      }

      await this.writeAuditLog(
        {
          adminId,
          action: 'ADMIN_APPROVE_PAYMENT',
          targetType: 'Payment',
          targetId: payment.id,
          previousValue: { status: payment.status },
          newValue: { status: PaymentStatus.SUCCESS, utr: cleanUtr, grantId: grant.id },
          reason,
        },
        tx
      );

      return { payment: updatedPayment, membership, grant };
    });
  }

  /**
   * Admin Payment Rejection
   */
  static async rejectPayment(params: {
    adminId: string;
    orderId: string;
    reason: string;
  }) {
    const { adminId, orderId, reason } = params;
    if (!reason || reason.trim().length < 3) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Rejection reason is required' };
    }

    const payment = await prisma.payment.findUnique({ where: { orderId } });
    if (!payment) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
    }

    if (payment.isMembershipApplied) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Cannot reject an already approved payment with active membership grant' };
    }

    const updated = await prisma.payment.update({
      where: { id: payment.id },
      data: {
        status: PaymentStatus.FAILED,
        rejectionReason: reason,
        verifiedByAdminId: adminId,
        verifiedAt: new Date(),
      },
    });

    await this.writeAuditLog({
      adminId,
      action: 'ADMIN_REJECT_PAYMENT',
      targetType: 'Payment',
      targetId: payment.id,
      previousValue: { status: payment.status },
      newValue: { status: PaymentStatus.FAILED, reason },
      reason,
    });

    return updated;
  }

  /**
   * Archive a non-applied Pending/Failed/Cancelled payment without deleting financial history.
   */
  static async archivePayment(params: {
    adminId: string;
    orderId: string;
    reason: string;
  }) {
    const { adminId, orderId, reason } = params;
    const cleanReason = (reason || '').trim();
    if (cleanReason.length < 3) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Archive reason is required' };
    }

    const payment = await prisma.payment.findUnique({ where: { orderId } });
    if (!payment) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
    }
    if (payment.isMembershipApplied || payment.status === PaymentStatus.SUCCESS) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Successful or membership-applied payments cannot be archived' };
    }
    if (![PaymentStatus.PENDING, PaymentStatus.FAILED, PaymentStatus.CANCELLED].includes(payment.status as PaymentStatus)) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Only PENDING, FAILED, or CANCELLED payments can be archived' };
    }
    if (payment.isArchived) {
      return payment;
    }

    const archivedAt = new Date();
    const updated = await prisma.payment.update({
      where: { id: payment.id },
      data: {
        isArchived: true,
        archivedAt,
        archivedByAdminId: adminId,
        archiveReason: cleanReason,
      },
    });

    await this.writeAuditLog({
      adminId,
      action: 'ADMIN_ARCHIVE_PAYMENT',
      targetType: 'Payment',
      targetId: payment.id,
      previousValue: { status: payment.status, isArchived: false },
      newValue: { status: payment.status, isArchived: true, archivedAt },
      reason: cleanReason,
    });

    return updated;
  }

  /**
   * Restore an archived Pending/Failed/Cancelled payment back to the normal ledger.
   */
  static async restoreArchivedPayment(params: {
    adminId: string;
    orderId: string;
    reason: string;
  }) {
    const { adminId, orderId, reason } = params;
    const cleanReason = (reason || '').trim();
    if (cleanReason.length < 3) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Restore reason is required' };
    }

    const payment = await prisma.payment.findUnique({ where: { orderId } });
    if (!payment) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'Payment order not found' };
    }
    if (!payment.isArchived) {
      return payment;
    }
    if (payment.isMembershipApplied || payment.status === PaymentStatus.SUCCESS) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Successful or membership-applied payments cannot be restored as archived Pending/Failed/Cancelled records' };
    }
    if (![PaymentStatus.PENDING, PaymentStatus.FAILED, PaymentStatus.CANCELLED].includes(payment.status as PaymentStatus)) {
      throw { code: ErrorCodes.VALIDATION_ERROR, message: 'Only archived PENDING, FAILED, or CANCELLED payments can be restored' };
    }

    const previousArchive = {
      isArchived: payment.isArchived,
      archivedAt: payment.archivedAt,
      archivedByAdminId: payment.archivedByAdminId,
      archiveReason: payment.archiveReason,
    };

    const updated = await prisma.payment.update({
      where: { id: payment.id },
      data: {
        isArchived: false,
        archivedAt: null,
        archivedByAdminId: null,
        archiveReason: null,
      },
    });

    await this.writeAuditLog({
      adminId,
      action: 'ADMIN_RESTORE_PAYMENT',
      targetType: 'Payment',
      targetId: payment.id,
      previousValue: previousArchive,
      newValue: { status: payment.status, isArchived: false },
      reason: cleanReason,
    });

    return updated;
  }

  /**
   * Admin Re-check Payment Status via PhonePe
   */
  static async recheckPayment(adminId: string, orderId: string) {
    const status = await PaymentService.getPaymentStatus(orderId);
    await this.writeAuditLog({
      adminId,
      action: 'ADMIN_RECHECK_PAYMENT',
      targetType: 'Payment',
      targetId: orderId,
      newValue: status,
    });
    return status;
  }

  /**
   * Update Remote App Configuration
   */
  static async updateAppConfig(params: {
    adminId: string;
    telegramHandle?: string;
    instagramHandle?: string;
    supportEmail?: string;
    supportMessage?: string;
    merchantDisplayRef?: string;
    upiId?: string;
    paymentMode?: string;
    paymentDisplayName?: string;
    paymentInstructions?: string;
    upiEnabled?: boolean;
    engineEnabled?: boolean;
    maintenanceMode?: boolean;
    maintenanceMessage?: string;
    minAppVersion?: number;
    forceUpdate?: boolean;
    updateMessage?: string;
  }) {
    const { adminId, ...updateFields } = params;
    // If upiId is updated, also update merchantDisplayRef for consistency
    if (updateFields.upiId && !updateFields.merchantDisplayRef) {
      updateFields.merchantDisplayRef = updateFields.upiId;
    }
    if (updateFields.merchantDisplayRef && !updateFields.upiId) {
      updateFields.upiId = updateFields.merchantDisplayRef;
    }

    const existing = await prisma.appConfig.findUnique({ where: { id: 'singleton_config' } });

    const updated = await prisma.appConfig.upsert({
      where: { id: 'singleton_config' },
      update: updateFields,
      create: {
        id: 'singleton_config',
        ...updateFields,
      },
    });

    await this.writeAuditLog({
      adminId,
      action: 'UPDATE_APP_CONFIG',
      targetType: 'AppConfig',
      targetId: 'singleton_config',
      previousValue: existing,
      newValue: updated,
    });

    return updated;
  }

  /**
   * Feature Flags Management
   */
  static async getFeatureFlags() {
    return prisma.featureFlag.findMany({ orderBy: { key: 'asc' } });
  }

  static async toggleFeatureFlag(adminId: string, key: string, isEnabled: boolean) {
    const existing = await prisma.featureFlag.findUnique({ where: { key } });
    const updated = await prisma.featureFlag.update({
      where: { key },
      data: { isEnabled },
    });

    await this.writeAuditLog({
      adminId,
      action: 'TOGGLE_FEATURE_FLAG',
      targetType: 'FeatureFlag',
      targetId: key,
      previousValue: existing,
      newValue: updated,
    });

    return updated;
  }

  /**
   * Announcements Management
   */
  static async getAnnouncements() {
    return prisma.announcement.findMany({ orderBy: { createdAt: 'desc' } });
  }

  static async createAnnouncement(params: {
    adminId: string;
    title: string;
    message: string;
    startDate: Date;
    endDate: Date;
    isEnabled?: boolean;
    actionText?: string;
    actionUrl?: string;
  }) {
    const { adminId, ...data } = params;
    const announcement = await prisma.announcement.create({ data });

    await this.writeAuditLog({
      adminId,
      action: 'CREATE_ANNOUNCEMENT',
      targetType: 'Announcement',
      targetId: announcement.id,
      newValue: announcement,
    });

    return announcement;
  }

  static async updateAnnouncement(params: {
    adminId: string;
    id: string;
    title?: string;
    message?: string;
    startDate?: Date;
    endDate?: Date;
    isEnabled?: boolean;
    actionText?: string;
    actionUrl?: string;
  }) {
    const { adminId, id, ...updateData } = params;
    const existing = await prisma.announcement.findUnique({ where: { id } });
    if (!existing) throw { code: ErrorCodes.NOT_FOUND, message: 'Announcement not found' };

    const updated = await prisma.announcement.update({
      where: { id },
      data: updateData,
    });

    await this.writeAuditLog({
      adminId,
      action: 'UPDATE_ANNOUNCEMENT',
      targetType: 'Announcement',
      targetId: id,
      previousValue: existing,
      newValue: updated,
    });

    return updated;
  }

  static async deleteAnnouncement(adminId: string, id: string) {
    const existing = await prisma.announcement.findUnique({ where: { id } });
    if (!existing) throw { code: ErrorCodes.NOT_FOUND, message: 'Announcement not found' };

    await prisma.announcement.delete({ where: { id } });

    await this.writeAuditLog({
      adminId,
      action: 'DELETE_ANNOUNCEMENT',
      targetType: 'Announcement',
      targetId: id,
      previousValue: existing,
    });

    return { success: true };
  }

  /**
   * Immutable Audit Logs
   */
  static async getAuditLogs(params: {
    page?: number;
    limit?: number;
    action?: string;
    targetType?: string;
  }) {
    const { page = 1, limit = 50, action, targetType } = params;
    const skip = (page - 1) * limit;

    const where: any = {};
    if (action) where.action = { contains: action };
    if (targetType) where.targetType = targetType;

    const [total, logs] = await Promise.all([
      prisma.adminAuditLog.count({ where }),
      prisma.adminAuditLog.findMany({
        where,
        skip,
        take: limit,
        orderBy: { timestamp: 'desc' },
        include: {
          admin: { select: { id: true, email: true, name: true, role: true } },
        },
      }),
    ]);

    return {
      total,
      page,
      limit,
      totalPages: Math.ceil(total / limit),
      logs,
    };
  }
}
