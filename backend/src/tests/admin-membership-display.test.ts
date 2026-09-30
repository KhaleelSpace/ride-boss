import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';
import { buildCurrentMembershipPresentation } from '../utils/membership-presentation.js';

function loadAdminTimeHelpers() {
  const source = readFileSync(
    new URL('../../public/admin-time.js', import.meta.url),
    'utf8'
  );
  const context: Record<string, any> = {};
  vm.runInNewContext(source, context, { filename: 'admin-time.js' });
  return context.RideBossAdminTime as {
    formatAdminDate(value: unknown): string;
    formatAdminDateTime(value: unknown): string;
    formatRemainingMembership(seconds: unknown): string;
  };
}

const adminTime = loadAdminTimeHelpers();

test('Admin UTC timestamp formats in explicit India time', () => {
  assert.equal(
    adminTime.formatAdminDateTime('2026-09-30T02:29:03Z'),
    '30 Sep 2026, 7:59 AM IST'
  );
  assert.equal(
    adminTime.formatAdminDate('2026-10-03T02:29:03Z'),
    '03 Oct 2026'
  );
});

test('Admin India-time formatting handles date, month, and year rollover', () => {
  assert.equal(
    adminTime.formatAdminDateTime('2026-09-30T20:00:00Z'),
    '01 Oct 2026, 1:30 AM IST'
  );
  assert.equal(
    adminTime.formatAdminDateTime('2026-10-31T20:00:00Z'),
    '01 Nov 2026, 1:30 AM IST'
  );
  assert.equal(
    adminTime.formatAdminDateTime('2026-12-31T20:00:00Z'),
    '01 Jan 2027, 1:30 AM IST'
  );
});

test('Admin India-time formatting is safe for null and malformed timestamps', () => {
  assert.equal(adminTime.formatAdminDateTime(null), '—');
  assert.equal(adminTime.formatAdminDateTime('not-a-date'), '—');
  assert.equal(adminTime.formatAdminDate(null), '—');
  assert.equal(adminTime.formatAdminDate('not-a-date'), '—');
});

test('Membership Grants Ledger timestamps use the same IST formatter', () => {
  assert.equal(
    adminTime.formatAdminDateTime('2026-09-30T02:29:03.000Z'),
    '30 Sep 2026, 7:59 AM IST'
  );
});

test('Current Membership remaining time renders clean day and hour ranges', () => {
  assert.equal(adminTime.formatRemainingMembership((2 * 86400) + (18 * 3600)), '2 Days 18 Hours');
  assert.equal(adminTime.formatRemainingMembership((14 * 3600) + (32 * 60)), '14 Hours 32 Minutes');
  assert.equal(adminTime.formatRemainingMembership(0), 'Expired');
});

function paidGrant(planName: string, days: number, createdAt: string, expiry: string) {
  return {
    source: 'PAYMENT',
    planNameSnapshot: planName,
    durationDaysSnapshot: days,
    createdAt,
    previousExpiry: null,
    newExpiry: expiry,
  };
}

test('Current Membership presents active 3 Day paid plan', () => {
  const now = new Date('2026-09-30T02:29:03Z');
  const expiry = '2026-10-03T02:29:03Z';
  const result = buildCurrentMembershipPresentation({
    membership: { status: 'ACTIVE', startDate: now, expiryDate: expiry },
    grants: [paidGrant('3 Days Access', 3, now.toISOString(), expiry)],
    now,
  });

  assert.equal(result?.state, 'ACTIVE');
  assert.equal(result?.planName, '3 Days Access');
  assert.equal(result?.accessType, 'PAID');
  assert.equal(result?.source, 'PAYMENT');
  assert.equal(result?.remainingSeconds, 3 * 24 * 60 * 60);
});

test('Current Membership presents active 15 Day paid plan', () => {
  const now = new Date('2026-09-30T02:29:03Z');
  const expiry = '2026-10-15T02:29:03Z';
  const result = buildCurrentMembershipPresentation({
    membership: { status: 'ACTIVE', startDate: now, expiryDate: expiry },
    grants: [paidGrant('15 Days Access', 15, now.toISOString(), expiry)],
    now,
  });

  assert.equal(result?.planName, '15 Days Access');
  assert.equal(result?.state, 'ACTIVE');
  assert.equal(result?.accessType, 'PAID');
});

test('Current Membership presents active 30 Day paid plan', () => {
  const now = new Date('2026-09-30T02:29:03Z');
  const expiry = '2026-10-30T02:29:03Z';
  const result = buildCurrentMembershipPresentation({
    membership: { status: 'ACTIVE', startDate: now, expiryDate: expiry },
    grants: [paidGrant('30 Days Access', 30, now.toISOString(), expiry)],
    now,
  });

  assert.equal(result?.planName, '30 Days Access');
  assert.equal(result?.state, 'ACTIVE');
  assert.equal(result?.accessType, 'PAID');
});

test('Current Membership presents active Free Trial from authoritative claim/grant data', () => {
  const now = new Date('2026-09-30T02:29:03Z');
  const expiry = new Date(now.getTime() + 24 * 60 * 60 * 1000);
  const result = buildCurrentMembershipPresentation({
    membership: { status: 'ACTIVE', startDate: now, expiryDate: expiry },
    grants: [{
      source: 'FREE_TRIAL',
      planNameSnapshot: '1 Day Free Trial',
      durationDaysSnapshot: 1,
      createdAt: now,
      previousExpiry: null,
      newExpiry: expiry,
    }],
    freeTrialClaim: { startedAt: now, expiresAt: expiry },
    now,
  });

  assert.equal(result?.planName, '1 Day Free Trial');
  assert.equal(result?.state, 'ACTIVE');
  assert.equal(result?.source, 'FREE_TRIAL');
  assert.equal(result?.accessType, 'FREE TRIAL');
  assert.equal(result?.remainingSeconds, 24 * 60 * 60);
});

test('Ended Free Trial remains history while active paid plan is Current Membership', () => {
  const now = new Date('2026-09-30T02:29:03Z');
  const paidExpiry = '2026-10-03T02:29:03Z';
  const trialStart = '2026-09-28T02:29:03Z';
  const trialExpiry = '2026-09-29T02:29:03Z';
  const result = buildCurrentMembershipPresentation({
    membership: { status: 'ACTIVE', startDate: trialStart, expiryDate: paidExpiry },
    grants: [
      paidGrant('3 Days Access', 3, now.toISOString(), paidExpiry),
      {
        source: 'FREE_TRIAL',
        planNameSnapshot: '1 Day Free Trial',
        durationDaysSnapshot: 1,
        createdAt: trialStart,
        previousExpiry: null,
        newExpiry: trialExpiry,
      },
    ],
    freeTrialClaim: { startedAt: trialStart, expiresAt: trialExpiry },
    now,
  });

  assert.equal(result?.planName, '3 Days Access');
  assert.equal(result?.state, 'ACTIVE');
  assert.equal(result?.source, 'PAYMENT');
  assert.equal(result?.startDate?.toISOString(), now.toISOString());
});

test('Current Membership presents Lifetime Free with no expiry', () => {
  const now = new Date('2026-09-30T02:29:03Z');
  const grantTime = '2026-09-20T02:29:03Z';
  const result = buildCurrentMembershipPresentation({
    membership: {
      status: 'ACTIVE',
      startDate: grantTime,
      expiryDate: '2099-12-31T23:59:59.999Z',
    },
    grants: [{
      source: 'ADMIN_LIFETIME_FREE',
      planNameSnapshot: 'Free User',
      durationDaysSnapshot: 0,
      createdAt: grantTime,
      previousExpiry: null,
      newExpiry: '2099-12-31T23:59:59.999Z',
    }],
    now,
    isLifetime: true,
  });

  assert.equal(result?.state, 'ACTIVE');
  assert.equal(result?.planName, 'Free User');
  assert.equal(result?.isLifetime, true);
  assert.equal(result?.expiryDate, null);
  assert.equal(result?.remainingSeconds, null);
});

test('Current Membership presents expired paid membership without remaining time', () => {
  const now = new Date('2026-10-04T02:29:03Z');
  const expiry = '2026-10-03T02:29:03Z';
  const result = buildCurrentMembershipPresentation({
    membership: {
      status: 'EXPIRED',
      startDate: '2026-09-30T02:29:03Z',
      expiryDate: expiry,
    },
    grants: [paidGrant('3 Days Access', 3, '2026-09-30T02:29:03Z', expiry)],
    now,
  });

  assert.equal(result?.state, 'EXPIRED');
  assert.equal(result?.planName, '3 Days Access');
  assert.equal(result?.source, 'PAYMENT');
  assert.equal(result?.remainingSeconds, null);
});
