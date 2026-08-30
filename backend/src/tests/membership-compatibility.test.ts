import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { AuthService } from '../modules/auth/auth.service.js';

describe('Ride Boss — Membership JSON Compatibility Tests', () => {

  it('Case 1: New user with no membership returns membership: null', () => {
    const result = AuthService.formatMembershipResponse(null);
    assert.equal(result, null);
  });

  it('Case 2: Normal active paid membership returns valid startDate, expiryDate, isActive, and daysRemaining', () => {
    const now = new Date();
    const startDate = new Date(now.getTime() - 5 * 24 * 60 * 60 * 1000); // 5 days ago
    const expiryDate = new Date(now.getTime() + 25 * 24 * 60 * 60 * 1000); // 25 days in future

    const mockMembership = {
      status: 'ACTIVE',
      startDate: startDate,
      expiryDate: expiryDate,
    };

    const result = AuthService.formatMembershipResponse(mockMembership);

    assert.ok(result !== null);
    assert.equal(result.status, 'ACTIVE');
    assert.equal(result.isActive, true);
    assert.equal(result.isLifetime, false);
    assert.equal(typeof result.startDate, 'string');
    assert.equal(result.startDate, startDate.toISOString());
    assert.equal(typeof result.expiryDate, 'string');
    assert.equal(result.expiryDate, expiryDate.toISOString());
    assert.equal(result.daysRemaining, 25);
  });

  it('Case 3: Lifetime Free membership uses grant/activation date as startDate and keeps expiryDate null', () => {
    const grantDate = new Date('2026-08-01T10:00:00.000Z');
    const mockLifetimeMembership = {
      status: 'ACTIVE',
      startDate: null,
      expiryDate: new Date('2099-12-31T23:59:59.999Z'),
      createdAt: grantDate,
    };

    const mockGrants = [
      {
        source: 'ADMIN_LIFETIME_FREE',
        createdAt: grantDate,
      },
    ];

    const result = AuthService.formatMembershipResponse(mockLifetimeMembership, mockGrants);

    assert.ok(result !== null);
    assert.equal(result.status, 'ACTIVE');
    assert.equal(result.isActive, true);
    assert.equal(result.isLifetime, true);
    assert.equal(typeof result.startDate, 'string');
    assert.equal(result.startDate, grantDate.toISOString());
    assert.equal(result.expiryDate, null, 'Lifetime Free must have expiryDate: null');
    assert.equal(result.daysRemaining, 99999);
  });

  it('Case 4: Legacy membership missing startDate safely defaults to valid ISO date', () => {
    const now = new Date();
    const expiry = new Date(now.getTime() + 10 * 24 * 60 * 60 * 1000);
    const mockLegacyMembership = {
      status: 'ACTIVE',
      startDate: null,
      expiryDate: expiry,
      createdAt: new Date('2026-08-15T00:00:00.000Z'),
    };

    const result = AuthService.formatMembershipResponse(mockLegacyMembership);

    assert.ok(result !== null);
    assert.equal(typeof result.startDate, 'string');
    assert.ok(result.startDate.length > 0);
    assert.equal(result.startDate, '2026-08-15T00:00:00.000Z');
    assert.equal(result.isActive, true);
  });
});
