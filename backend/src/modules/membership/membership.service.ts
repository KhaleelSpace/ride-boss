import { prisma } from '../../db/prisma.js';
import { MembershipStatus, ErrorCodes } from '../../types/index.js';

export class MembershipService {
  /**
   * Retrieves authoritative membership status for a user
   */
  static async getUserMembership(userId: string) {
    const user = await prisma.user.findUnique({
      where: { id: userId },
      include: {
        membership: true,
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

    const now = new Date();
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

      const latestGrant = user.membershipGrants?.[0];
      const isLifetimeFree = (user.membership.status === MembershipStatus.ACTIVE || (user.membership.status as any) === 'LIFETIME_FREE') &&
        (latestGrant?.source === 'ADMIN_LIFETIME_FREE' || (expiryDate !== null && expiryDate.getFullYear() >= 2099));

      if (isLifetimeFree) {
        isCurrentlyActive = true;
        isLifetime = true;
        status = MembershipStatus.ACTIVE;
        remainingDays = 99999;
        remainingHours = 999999;
        expiryDate = null; // Lifetime has no expiry date
      } else if (user.membership.status === MembershipStatus.ACTIVE && expiryDate && expiryDate > now) {
        isCurrentlyActive = true;
        status = MembershipStatus.ACTIVE;
        const diffMs = expiryDate.getTime() - now.getTime();
        remainingDays = Math.ceil(diffMs / (1000 * 60 * 60 * 24));
        remainingHours = Math.ceil(diffMs / (1000 * 60 * 60));
      } else {
        // Expired
        status = MembershipStatus.EXPIRED;
        if (user.membership.status === MembershipStatus.ACTIVE) {
          // Auto-sync status in DB if expired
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

    return {
      status,
      isActive: isCurrentlyActive,
      isLifetime,
      startDate,
      expiryDate,
      remainingDays: isCurrentlyActive ? remainingDays : 0,
      remainingHours: isCurrentlyActive ? remainingHours : 0,
      accountStatus: user.accountStatus,
      adminRole: adminRole?.role ?? null,
      isDeviceAuthorized: user.devices.length > 0,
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
