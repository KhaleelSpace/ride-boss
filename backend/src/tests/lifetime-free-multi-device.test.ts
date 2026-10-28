import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AccountStatus, GrantSource, MembershipStatus } from '../types/index.js';
import { canUseLifetimeFreeMultiDevice, type LifetimeFreeMultiDeviceIdentity } from '../utils/lifetime-free-multi-device.js';

const free: LifetimeFreeMultiDeviceIdentity = {
  userEmail: 'free-user@example.com',
  googleEmail: 'free-user@example.com',
  googleEmailVerified: true,
  isProductionMockToken: false,
  accountStatus: AccountStatus.ACTIVE,
  membershipStatus: MembershipStatus.ACTIVE,
  membershipExpiryDate: '2099-12-31T23:59:59.999Z',
  latestGrantSource: GrantSource.ADMIN_LIFETIME_FREE,
};

test('active admin-granted Lifetime Free account may sign in on multiple devices', () => {
  assert.equal(canUseLifetimeFreeMultiDevice(free), true);
  assert.equal(canUseLifetimeFreeMultiDevice({
    ...free, membershipStatus: MembershipStatus.LIFETIME_FREE,
    userEmail: ' FREE-USER@EXAMPLE.COM ',
  }), true);
});

test('legacy Lifetime Free 2099 membership remains eligible', () => {
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, latestGrantSource: null }), true);
});

test('paid, complimentary, and Free Trial members stay on one device', () => {
  for (const grant of [GrantSource.PAYMENT, GrantSource.FREE_TRIAL, GrantSource.COMPLIMENTARY]) {
    assert.equal(canUseLifetimeFreeMultiDevice({
      ...free, latestGrantSource: grant, membershipExpiryDate: '2028-12-31T23:59:59Z',
    }), false);
  }
  assert.equal(canUseLifetimeFreeMultiDevice({
    ...free, membershipExpiryDate: null, latestGrantSource: GrantSource.FREE_TRIAL,
  }), false);
});

test('revoked, expired, pending, locked or disabled accounts cannot use Lifetime Free exception', () => {
  for (const status of [AccountStatus.EXPIRED, AccountStatus.PENDING_PAYMENT, AccountStatus.LOCKED, AccountStatus.DISABLED]) {
    assert.equal(canUseLifetimeFreeMultiDevice({ ...free, accountStatus: status }), false);
  }
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, membershipStatus: MembershipStatus.EXPIRED }), false);
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, latestGrantSource: GrantSource.ADMIN_REVOKE }), false);
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, membershipExpiryDate: '2020-01-01T00:00:00Z' }), false);
});

test('Google account must be verified and match the cloud account owner', () => {
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, googleEmailVerified: false }), false);
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, googleEmail: 'not-owner@example.com' }), false);
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, isProductionMockToken: true }), false);
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, userEmail: ' ' }), false);
  assert.equal(canUseLifetimeFreeMultiDevice({ ...free, membershipExpiryDate: 'invalid-date' }), false);
});
