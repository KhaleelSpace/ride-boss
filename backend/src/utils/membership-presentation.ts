export interface MembershipPresentationInput {
  membership: {
    status?: string | null;
    startDate?: Date | string | null;
    expiryDate?: Date | string | null;
  } | null;
  grants?: Array<{
    source?: string | null;
    planNameSnapshot?: string | null;
    durationDaysSnapshot?: number | null;
    createdAt?: Date | string | null;
    previousExpiry?: Date | string | null;
    newExpiry?: Date | string | null;
  }> | null;
  freeTrialClaim?: {
    startedAt?: Date | string | null;
    expiresAt?: Date | string | null;
  } | null;
  now?: Date;
  isLifetime?: boolean;
}

export interface CurrentMembershipPresentation {
  state: 'ACTIVE' | 'EXPIRED';
  planName: string;
  startDate: Date | null;
  expiryDate: Date | null;
  remainingSeconds: number | null;
  accessType: string;
  source: string | null;
  isLifetime: boolean;
}

function toValidDate(value: Date | string | null | undefined): Date | null {
  if (!value) return null;
  const date = value instanceof Date ? new Date(value.getTime()) : new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

function sourceAccessType(source: string | null): string {
  switch ((source || '').toUpperCase()) {
    case 'PAYMENT':
      return 'PAID';
    case 'FREE_TRIAL':
      return 'FREE TRIAL';
    case 'ADMIN_LIFETIME_FREE':
      return 'LIFETIME FREE';
    case 'COMPLIMENTARY':
      return 'COMPLIMENTARY';
    case 'ADMIN':
      return 'ADMIN GRANT';
    default:
      return source || 'MEMBERSHIP';
  }
}

export function buildCurrentMembershipPresentation(
  input: MembershipPresentationInput
): CurrentMembershipPresentation | null {
  const membership = input.membership;
  if (!membership) return null;

  const now = input.now ?? new Date();
  const expiryDate = toValidDate(membership.expiryDate);
  const grants = [...(input.grants || [])]
    .filter((grant) => (grant.source || '').toUpperCase() !== 'ADMIN_REVOKE')
    .sort((a, b) => {
      const aTime = toValidDate(a.createdAt)?.getTime() ?? 0;
      const bTime = toValidDate(b.createdAt)?.getTime() ?? 0;
      return bTime - aTime;
    });
  const latestGrant = grants[0] || null;
  const source = latestGrant?.source || null;

  const isLifetime =
    input.isLifetime === true ||
    source === 'ADMIN_LIFETIME_FREE' ||
    (!!expiryDate && expiryDate.getUTCFullYear() >= 2099);

  const active =
    isLifetime ||
    ((membership.status || '').toUpperCase() === 'ACTIVE' &&
      !!expiryDate &&
      expiryDate > now);

  const freeTrialStartedAt =
    source === 'FREE_TRIAL' ? toValidDate(input.freeTrialClaim?.startedAt) : null;
  const startDate =
    freeTrialStartedAt ||
    toValidDate(latestGrant?.createdAt) ||
    toValidDate(membership.startDate);

  const planName =
    latestGrant?.planNameSnapshot ||
    (source === 'FREE_TRIAL' ? '1 Day Free Trial' : null) ||
    (isLifetime ? 'Free User' : null) ||
    'Membership';

  const remainingSeconds =
    active && !isLifetime && expiryDate
      ? Math.max(0, Math.ceil((expiryDate.getTime() - now.getTime()) / 1000))
      : null;

  return {
    state: active ? 'ACTIVE' : 'EXPIRED',
    planName,
    startDate,
    expiryDate: isLifetime ? null : expiryDate,
    remainingSeconds,
    accessType: sourceAccessType(source),
    source,
    isLifetime,
  };
}
