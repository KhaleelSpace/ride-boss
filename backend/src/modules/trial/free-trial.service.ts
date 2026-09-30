import { Prisma } from '@prisma/client';
import { prisma } from '../../db/prisma.js';
import { config } from '../../config/env.js';
import {
  AccountStatus,
  DeviceStatus,
  ErrorCodes,
  GrantSource,
  MembershipStatus,
  PaymentStatus,
} from '../../types/index.js';

const TRIAL_DURATION_MS = 24 * 60 * 60 * 1000;

export type FreeTrialReasonCode =
  | 'ELIGIBLE'
  | 'ALREADY_USED'
  | 'DEVICE_ALREADY_USED'
  | 'DEVICE_NOT_AUTHORIZED'
  | 'DEVICE_IDENTITY_REQUIRED'
  | 'ADMIN_ACCOUNT'
  | 'LIFETIME_FREE'
  | 'ACTIVE_MEMBERSHIP'
  | 'PREVIOUS_PAID_CUSTOMER';

export interface FreeTrialStatusResult {
  eligible: boolean;
  claimed: boolean;
  active: boolean;
  started: boolean;
  alreadyStarted: boolean;
  startedAt: Date | null;
  expiresAt: Date | null;
  serverNow: Date;
  remainingSeconds: number;
  source: 'FREE_TRIAL';
  amountPaise: 0;
  paymentRequired: false;
  reasonCode: FreeTrialReasonCode;
}

export class FreeTrialService {
  private static async resolveEligibleSessionDevice(
    db: Prisma.TransactionClient | typeof prisma,
    userId: string,
    deviceId: string
  ) {
    const device = await db.device.findUnique({
      where: { id: deviceId },
      select: {
        id: true,
        userId: true,
        installationUuid: true,
        deviceFingerprint: true,
        status: true,
      },
    });

    if (!device) return null;

    if (device.status === DeviceStatus.ADMIN_TEST_DEVICE) {
      return device;
    }

    if (device.userId === userId && device.status === DeviceStatus.AUTHORIZED) {
      return device;
    }

    return null;
  }

  private static remainingSeconds(expiresAt: Date | null, now: Date) {
    if (!expiresAt) return 0;
    return Math.max(0, Math.ceil((expiresAt.getTime() - now.getTime()) / 1000));
  }

  private static formatClaim(
    claim: { startedAt: Date; expiresAt: Date },
    serverNow: Date,
    alreadyStarted = true
  ): FreeTrialStatusResult {
    const remainingSeconds = this.remainingSeconds(claim.expiresAt, serverNow);
    return {
      eligible: false,
      claimed: true,
      active: remainingSeconds > 0,
      started: true,
      alreadyStarted,
      startedAt: claim.startedAt,
      expiresAt: claim.expiresAt,
      serverNow,
      remainingSeconds,
      source: 'FREE_TRIAL',
      amountPaise: 0,
      paymentRequired: false,
      reasonCode: 'ALREADY_USED',
    };
  }

  private static ineligible(
    reasonCode: FreeTrialReasonCode,
    serverNow: Date
  ): FreeTrialStatusResult {
    return {
      eligible: false,
      claimed: false,
      active: false,
      started: false,
      alreadyStarted: false,
      startedAt: null,
      expiresAt: null,
      serverNow,
      remainingSeconds: 0,
      source: 'FREE_TRIAL',
      amountPaise: 0,
      paymentRequired: false,
      reasonCode,
    };
  }

  private static eligible(serverNow: Date): FreeTrialStatusResult {
    return {
      eligible: true,
      claimed: false,
      active: false,
      started: false,
      alreadyStarted: false,
      startedAt: null,
      expiresAt: null,
      serverNow,
      remainingSeconds: 0,
      source: 'FREE_TRIAL',
      amountPaise: 0,
      paymentRequired: false,
      reasonCode: 'ELIGIBLE',
    };
  }

  private static async isAdminEmail(db: Prisma.TransactionClient | typeof prisma, email: string) {
    const normalized = email.trim().toLowerCase();
    const configuredAdmin = (config.ADMIN_INITIAL_EMAIL || '').trim().toLowerCase();
    const driverAdmin = (config.ADMIN_DRIVER_LOGIN_EMAIL || '').trim().toLowerCase();

    if (normalized && (normalized === configuredAdmin || normalized === driverAdmin)) {
      return true;
    }

    const admin = await db.admin.findFirst({
      where: {
        email: {
          equals: normalized,
          mode: 'insensitive',
        },
      },
      select: { id: true },
    });
    return !!admin;
  }

  private static async hasPreviousPaidMembership(
    db: Prisma.TransactionClient | typeof prisma,
    userId: string
  ) {
    const [successfulPayment, paidGrant] = await Promise.all([
      db.payment.findFirst({
        where: {
          userId,
          status: PaymentStatus.SUCCESS,
          isMembershipApplied: true,
        },
        select: { id: true },
      }),
      db.membershipGrant.findFirst({
        where: {
          userId,
          OR: [
            { source: GrantSource.PAYMENT },
            {
              source: GrantSource.ADMIN,
              reason: {
                contains: 'Manual paid-plan recovery',
                mode: 'insensitive',
              },
            },
          ],
        },
        select: { id: true },
      }),
    ]);

    return !!successfulPayment || !!paidGrant;
  }

  private static isLifetimeMembership(
    membership: { status: string; expiryDate: Date } | null,
    latestGrant: { source: string } | null
  ) {
    if (!membership) return false;
    return (
      membership.status === MembershipStatus.LIFETIME_FREE ||
      latestGrant?.source === GrantSource.ADMIN_LIFETIME_FREE ||
      membership.expiryDate.getUTCFullYear() >= 2099
    );
  }

  private static isActiveMembership(
    membership: { status: string; expiryDate: Date } | null,
    serverNow: Date
  ) {
    if (!membership) return false;
    const activeStatus =
      membership.status === MembershipStatus.ACTIVE ||
      membership.status === MembershipStatus.COMPLIMENTARY ||
      membership.status === MembershipStatus.LIFETIME_FREE;
    return activeStatus && membership.expiryDate > serverNow;
  }

  static async getStatus(userId: string, deviceId: string): Promise<FreeTrialStatusResult> {
    const [{ serverNow }] = await prisma.$queryRaw<Array<{ serverNow: Date }>>`
      SELECT CURRENT_TIMESTAMP AS "serverNow"
    `;

    const user = await prisma.user.findUnique({
      where: { id: userId },
      include: {
        membership: true,
        freeTrialClaim: true,
        membershipGrants: {
          orderBy: { createdAt: 'desc' },
          take: 1,
        },
      },
    });

    if (!user) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };
    }

    const device = await this.resolveEligibleSessionDevice(prisma, userId, deviceId);

    if (!device) {
      return this.ineligible('DEVICE_NOT_AUTHORIZED', serverNow);
    }
    if (!device.deviceFingerprint) {
      return this.ineligible('DEVICE_IDENTITY_REQUIRED', serverNow);
    }

    if (user.freeTrialClaim) {
      return this.formatClaim(user.freeTrialClaim, serverNow);
    }

    const deviceClaim = await prisma.freeTrialClaim.findUnique({
      where: { deviceFingerprint: device.deviceFingerprint },
      select: { userId: true },
    });
    if (deviceClaim && deviceClaim.userId !== userId) {
      return this.ineligible('DEVICE_ALREADY_USED', serverNow);
    }

    if (await this.isAdminEmail(prisma, user.email)) {
      return this.ineligible('ADMIN_ACCOUNT', serverNow);
    }

    const latestGrant = user.membershipGrants[0] || null;
    if (this.isLifetimeMembership(user.membership, latestGrant)) {
      return this.ineligible('LIFETIME_FREE', serverNow);
    }

    if (this.isActiveMembership(user.membership, serverNow)) {
      return this.ineligible('ACTIVE_MEMBERSHIP', serverNow);
    }

    if (await this.hasPreviousPaidMembership(prisma, userId)) {
      return this.ineligible('PREVIOUS_PAID_CUSTOMER', serverNow);
    }

    return this.eligible(serverNow);
  }

  static async start(userId: string, deviceId: string): Promise<FreeTrialStatusResult> {
    const initialDevice = await this.resolveEligibleSessionDevice(prisma, userId, deviceId);

    if (!initialDevice) {
      const [{ serverNow }] = await prisma.$queryRaw<Array<{ serverNow: Date }>>`
        SELECT CURRENT_TIMESTAMP AS "serverNow"
      `;
      throw {
        code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
        message: 'Current device is not authorized for a free trial.',
        details: this.ineligible('DEVICE_NOT_AUTHORIZED', serverNow),
      };
    }

    if (!initialDevice.deviceFingerprint) {
      const [{ serverNow }] = await prisma.$queryRaw<Array<{ serverNow: Date }>>`
        SELECT CURRENT_TIMESTAMP AS "serverNow"
      `;
      throw {
        code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
        message: 'A stable device identity is required for the free trial.',
        details: this.ineligible('DEVICE_IDENTITY_REQUIRED', serverNow),
      };
    }

    const deviceFingerprint = initialDevice.deviceFingerprint;

    try {
      return await prisma.$transaction(async (tx) => {
        const [{ serverNow, expiresAt }] = await tx.$queryRaw<
          Array<{ serverNow: Date; expiresAt: Date }>
        >`
          SELECT
            CURRENT_TIMESTAMP AS "serverNow",
            CURRENT_TIMESTAMP + INTERVAL '24 hours' AS "expiresAt"
        `;

        const user = await tx.user.findUnique({
          where: { id: userId },
          include: {
            membership: true,
            freeTrialClaim: true,
            membershipGrants: {
              orderBy: { createdAt: 'desc' },
              take: 1,
            },
          },
        });
        if (!user) {
          throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };
        }

        const device = await this.resolveEligibleSessionDevice(tx, userId, deviceId);

        if (!device) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'Current device is not authorized for a free trial.',
            details: this.ineligible('DEVICE_NOT_AUTHORIZED', serverNow),
          };
        }
        if (!device.deviceFingerprint) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'A stable device identity is required for the free trial.',
            details: this.ineligible('DEVICE_IDENTITY_REQUIRED', serverNow),
          };
        }

        if (user.freeTrialClaim) {
          return this.formatClaim(user.freeTrialClaim, serverNow, true);
        }

        const existingDeviceClaim = await tx.freeTrialClaim.findUnique({
          where: { deviceFingerprint: device.deviceFingerprint },
          select: { userId: true },
        });
        if (existingDeviceClaim && existingDeviceClaim.userId !== userId) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'This device has already used the Ride Boss free trial.',
            details: this.ineligible('DEVICE_ALREADY_USED', serverNow),
          };
        }

        if (await this.isAdminEmail(tx, user.email)) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'Admin accounts do not use the customer free trial.',
            details: this.ineligible('ADMIN_ACCOUNT', serverNow),
          };
        }

        const latestGrant = user.membershipGrants[0] || null;
        if (this.isLifetimeMembership(user.membership, latestGrant)) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'Lifetime Free accounts do not need a free trial.',
            details: this.ineligible('LIFETIME_FREE', serverNow),
          };
        }

        if (this.isActiveMembership(user.membership, serverNow)) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'An active membership is already available on this account.',
            details: this.ineligible('ACTIVE_MEMBERSHIP', serverNow),
          };
        }

        if (await this.hasPreviousPaidMembership(tx, userId)) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'The free trial is available only to customers who have never had a successful paid membership.',
            details: this.ineligible('PREVIOUS_PAID_CUSTOMER', serverNow),
          };
        }

        const claim = await tx.freeTrialClaim.create({
          data: {
            userId,
            deviceFingerprint: device.deviceFingerprint,
            installationUuidSnapshot: device.installationUuid,
            startedAt: serverNow,
            expiresAt,
          },
        });

        const previousExpiry = user.membership?.expiryDate
          ? new Date(user.membership.expiryDate)
          : null;

        const membership = user.membership
          ? await tx.membership.update({
              where: { id: user.membership.id },
              data: {
                status: MembershipStatus.ACTIVE,
                startDate: serverNow,
                expiryDate: expiresAt,
              },
            })
          : await tx.membership.create({
              data: {
                userId,
                status: MembershipStatus.ACTIVE,
                startDate: serverNow,
                expiryDate: expiresAt,
              },
            });

        await tx.membershipGrant.create({
          data: {
            userId,
            membershipId: membership.id,
            paymentId: null,
            source: GrantSource.FREE_TRIAL,
            planId: null,
            planNameSnapshot: '1 Day Free Trial',
            pricePaiseSnapshot: 0,
            durationDaysSnapshot: 1,
            previousExpiry,
            newExpiry: expiresAt,
            reason: 'Customer activated one-time 1 Day Free Trial',
          },
        });

        if (
          user.accountStatus === AccountStatus.PENDING_PAYMENT ||
          user.accountStatus === AccountStatus.PAYMENT_PENDING ||
          user.accountStatus === AccountStatus.EXPIRED
        ) {
          await tx.user.update({
            where: { id: userId },
            data: { accountStatus: AccountStatus.ACTIVE },
          });
        }

        return {
          ...this.formatClaim(claim, serverNow, false),
          eligible: false,
          reasonCode: 'ALREADY_USED' as const,
        };
      });
    } catch (err: any) {
      if (err?.code === 'P2002') {
        const [{ serverNow }] = await prisma.$queryRaw<Array<{ serverNow: Date }>>`
          SELECT CURRENT_TIMESTAMP AS "serverNow"
        `;
        const ownClaim = await prisma.freeTrialClaim.findUnique({
          where: { userId },
        });
        if (ownClaim) {
          return this.formatClaim(ownClaim, serverNow, true);
        }

        const deviceClaim = await prisma.freeTrialClaim.findUnique({
          where: { deviceFingerprint },
          select: { userId: true },
        });
        if (deviceClaim && deviceClaim.userId !== userId) {
          throw {
            code: ErrorCodes.FREE_TRIAL_NOT_ELIGIBLE,
            message: 'This device has already used the Ride Boss free trial.',
            details: this.ineligible('DEVICE_ALREADY_USED', serverNow),
          };
        }
      }
      throw err;
    }
  }
}
