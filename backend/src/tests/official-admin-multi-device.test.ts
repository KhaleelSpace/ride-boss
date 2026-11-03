import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AdminRole } from '../types/index.js';
import { canUseOfficialAdminMultiDevice, OfficialAdminMultiDeviceIdentity } from '../utils/official-admin-multi-device.js';

const official: OfficialAdminMultiDeviceIdentity = {
  userEmail: 'ridebossofficial@gmail.com',
  googleEmail: 'ridebossofficial@gmail.com',
  googleEmailVerified: true,
  configuredAdminEmail: 'ridebossofficial@gmail.com',
  adminRole: AdminRole.SUPER_ADMIN,
  isProductionMockToken: false,
};

test('verified official Super Admin can authorize independent Android devices', () => {
  assert.equal(canUseOfficialAdminMultiDevice(official), true);
  assert.equal(canUseOfficialAdminMultiDevice({
    ...official,
    userEmail: ' RideBossOfficial@Gmail.Com ',
    googleEmail: 'RIDEbOSSOFFICIAL@gmail.com',
  }), true);
});

test('display-only internal Admin-driver email does not receive multi-device access', () => {
  assert.equal(canUseOfficialAdminMultiDevice({
    ...official,
    userEmail: 'khaleelspace@gmail.com',
  }), false);
});

test('other admins and regular customers retain single-device binding', () => {
  assert.equal(canUseOfficialAdminMultiDevice({
    ...official, userEmail: 'otheradmin@example.com', googleEmail: 'otheradmin@example.com',
  }), false);
  assert.equal(canUseOfficialAdminMultiDevice({ ...official, adminRole: AdminRole.ADMIN }), false);
  assert.equal(canUseOfficialAdminMultiDevice({ ...official, adminRole: null }), false);
});

test('unverified or mismatched signed Google identity cannot enter exception', () => {
  assert.equal(canUseOfficialAdminMultiDevice({ ...official, googleEmailVerified: false }), false);
  assert.equal(canUseOfficialAdminMultiDevice({ ...official, googleEmail: 'other@gmail.com' }), false);
});

test('official exception cannot activate under wrong server config or production mock token', () => {
  assert.equal(canUseOfficialAdminMultiDevice({ ...official, configuredAdminEmail: 'another@example.com' }), false);
  assert.equal(canUseOfficialAdminMultiDevice({ ...official, isProductionMockToken: true }), false);
});
