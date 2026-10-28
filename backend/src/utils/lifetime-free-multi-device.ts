import { AccountStatus, GrantSource, MembershipStatus } from '../types/index.js';

// "Free User" here means a real active server membership with lifetime expiry
// (2099), not a free trial, complimentary limited plan, or ordinary paid plan.
export interface LifetimeFreeMultiDeviceIdentity {
  userEmail: string;
  googleEmail: string;
  googleEmailVerified: boolean;
  isProductionMockToken: boolean;
  accountStatus: string;
  membershipStatus?: string | null;
  membershipExpiryDate?: Date | string | null;
  latestGrantSource?: string | null;
}

export function canUseLifetimeFreeMultiDevice(input: LifetimeFreeMultiDeviceIdentity): boolean {
  const normalize = (email: string) => email.trim().toLowerCase();
  if (!input.googleEmailVerified || input.isProductionMockToken ||
      !normalize(input.userEmail) || normalize(input.userEmail) !== normalize(input.googleEmail)) {
    return false;
  }
  if (input.accountStatus !== AccountStatus.ACTIVE ||
      (input.membershipStatus !== MembershipStatus.ACTIVE &&
       input.membershipStatus !== MembershipStatus.LIFETIME_FREE) ||
      input.latestGrantSource === GrantSource.ADMIN_REVOKE) {
    return false;
  }

  const expiry = input.membershipExpiryDate ? new Date(input.membershipExpiryDate) : null;
  if (!expiry || !Number.isFinite(expiry.getTime()) || expiry <= new Date()) {
    return false;
  }
  // Active 2099 memberships are also recognized as Lifetime Free in the
  // existing admin dashboard/membership service, including legacy records.
  return expiry.getUTCFullYear() >= 2099;
}
