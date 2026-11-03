import { AdminRole } from '../types/index.js';

// Only the actual, verified Google account for the configured official Super
// Admin receives multi-device access. A customer, a different admin, and the
// display-only Admin-driver alias must retain their existing binding policies.
const OFFICIAL_ADMIN_GOOGLE_EMAIL = 'ridebossofficial@gmail.com';

export interface OfficialAdminMultiDeviceIdentity {
  userEmail: string;
  googleEmail: string;
  googleEmailVerified: boolean;
  configuredAdminEmail: string;
  adminRole: string | null;
  isProductionMockToken: boolean;
}

export function canUseOfficialAdminMultiDevice(identity: OfficialAdminMultiDeviceIdentity): boolean {
  const clean = (value: string) => value.trim().toLowerCase();

  return identity.googleEmailVerified &&
    !identity.isProductionMockToken &&
    clean(identity.userEmail) === OFFICIAL_ADMIN_GOOGLE_EMAIL &&
    clean(identity.googleEmail) === OFFICIAL_ADMIN_GOOGLE_EMAIL &&
    clean(identity.configuredAdminEmail) === OFFICIAL_ADMIN_GOOGLE_EMAIL &&
    identity.adminRole === AdminRole.SUPER_ADMIN;
}
