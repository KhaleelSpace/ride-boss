import { prisma } from '../../db/prisma.js';
import { DeviceStatus, MembershipStatus, ErrorCodes } from '../../types/index.js';

export class MembershipService {
  /**
   * Retrieves authoritative membership status for a user
   */
  static async getUserMembership(userId: string, currentDeviceId?: string) {
    const user = await prisma.user.findUnique({
      where: { id: userId },
      include: {
        membership: true,
        freeTrialClaim: true,
        devices: {
          where: { status: 'AUTHORIZED' },
          take: 1,
        },
        membershipGrants: {
          orderBy: { createdAt: 'desc' },
          take: 5,
        },
      },
    });

    if (!user) {
      throw { code: ErrorCodes.NOT_FOUND, message: 'User not found' };
    }

    const currentSessionDevice = currentDeviceId
      ? await prisma.device.findUnique({ where: { id: currentDeviceId } })
      : null;
    const isAdminTestDevice =
      currentSessionDevice?.status === DeviceStatus.ADMIN_TEST_DEVICE;

    const [{ serverNow }] = await prisma.$queryRaw<Array<{ serverNow: Date }>>`
      SELECT CURRENT_TIMESTAMP AS "serverNow"
    `;

    const latestGrant = user.membershipGrants?.[0] || null;
    let isCurrentlyActive = false;
    let isLifetime = false;
    let remainingDays = 0;
    let remainingHours = 0;
    let expiryDate: Date | null = null;
    let startDate: Date | null = null;
    let status: MembershipStatus = MembershipStatus.EXPIRED;

    if (user.membership) {
      startDate = user.membership.startDate ? new Date(user.membership.startDate) : null;
      expiryDate = user.membership.expiryDate ? new Date(user.membership.expiryDate) : null;

      const isLifetimeFree =
        (user.membership.status === MembershipStatus.ACTIVE ||
          (user.membership.status as any) === 'LIFETIME_FREE') &&
        (latestGrant?.source === 'ADMIN_LIFETIME_FREE' ||
          (expiryDate !== null && expiryDate.getUTCFullYear() >= 2099));

      if (isLifetimeFree) {
        isCurrentlyActive = true;
        isLifetime = true;
        status = MembershipStatus.ACTIVE;
        remainingDays = 99999;
        remainingHours = 999999;
        expiryDate = null;
      } else if (
        user.membership.status === MembershipStatus.ACTIVE &&
        expiryDate &&
        expiryDate > serverNow
      ) {
        isCurrentlyActive = true;
        status = MembershipStatus.ACTIVE;
        const diffMs = expiryDate.getTime() - serverNow.getTime();
        remainingDays = Math.ceil(diffMs / (1000 * 60 * 60 * 24));
        remainingHours = Math.ceil(diffMs / (1000 * 60 * 60));
      } else {
        status = MembershipStatus.EXPIRED;
        if (user.membership.status === MembershipStatus.ACTIVE) {
          await prisma.membership.update({
            where: { id: user.membership.id },
            data: { status: MembershipStatus.EXPIRED },
          });
        }
      }
    }

    const adminRole = await prisma.admin.findFirst({
      where: {
        email: {
          equals: user.email.trim(),
          mode: 'insensitive',
        },
      },
      select: { role: true },
    });

    const trialRemainingSeconds = user.freeTrialClaim
      ? Math.max(
          0,
          Math.ceil(
            (user.freeTrialClaim.expiresAt.getTime() - serverNow.getTime()) / 1000
          )
        )
      : 0;

    return {
      status,
      isActive: isCurrentlyActive,
      isLifetime,
      startDate,
      expiryDate,
      remainingDays: isCurrentlyActive ? remainingDays : 0,
      remainingHours: isCurrentlyActive ? remainingHours : 0,
      source: latestGrant?.source ?? null,
      planName: latestGrant?.planNameSnapshot ?? (isLifetime ? 'Free User' : null),
      serverNow,
      accountStatus: user.accountStatus,
      adminRole: adminRole?.role ?? null,
      isDeviceAuthorized: isAdminTestDevice || user.devices.length > 0,
      isAdminTestDevice,
      trial: user.freeTrialClaim
        ? {
            claimed: true,
            active: trialRemainingSeconds > 0,
            startedAt: user.freeTrialClaim.startedAt,
            expiresAt: user.freeTrialClaim.expiresAt,
            remainingSeconds: trialRemainingSeconds,
            source: 'FREE_TRIAL',
          }
        : {
            claimed: false,
            active: false,
            startedAt: null,
            expiresAt: null,
            remainingSeconds: 0,
            source: null,
          },
      recentGrants: user.membershipGrants.map((grant) => ({
        id: grant.id,
        source: grant.source,
        planName: grant.planNameSnapshot,
        durationDays: grant.durationDaysSnapshot,
        previousExpiry: grant.previousExpiry,
        newExpiry: grant.newExpiry,
        reason: grant.reason,
        createdAt: grant.createdAt,
      })),
    };
  }
}
