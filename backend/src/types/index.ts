export enum AccountStatus {
  ACTIVE = 'ACTIVE',
  PENDING_PAYMENT = 'PENDING_PAYMENT',
  PAYMENT_PENDING = 'PAYMENT_PENDING',
  EXPIRED = 'EXPIRED',
  LOCKED = 'LOCKED',
  DISABLED = 'DISABLED',
}

export enum DeviceStatus {
  AUTHORIZED = 'AUTHORIZED',
  ADMIN_TEST_DEVICE = 'ADMIN_TEST_DEVICE',
  LOCKED = 'LOCKED',
  RESET = 'RESET',
  REVOKED = 'REVOKED',
}

export enum MembershipStatus {
  ACTIVE = 'ACTIVE',
  EXPIRED = 'EXPIRED',
  CANCELLED = 'CANCELLED',
  COMPLIMENTARY = 'COMPLIMENTARY',
  LIFETIME_FREE = 'LIFETIME_FREE',
}

export enum GrantSource {
  PAYMENT = 'PAYMENT',
  ADMIN = 'ADMIN',
  COMPLIMENTARY = 'COMPLIMENTARY',
  ADMIN_LIFETIME_FREE = 'ADMIN_LIFETIME_FREE',
  ADMIN_REVOKE = 'ADMIN_REVOKE',
  FREE_TRIAL = 'FREE_TRIAL',
}

export enum PaymentStatus {
  CREATED = 'CREATED',
  PENDING = 'PENDING',
  PROCESSING = 'PROCESSING',
  SUCCESS = 'SUCCESS',
  FAILED = 'FAILED',
  CANCELLED = 'CANCELLED',
  EXPIRED = 'EXPIRED',
  REFUNDED = 'REFUNDED',
}

export enum AdminRole {
  SUPER_ADMIN = 'SUPER_ADMIN',
  ADMIN = 'ADMIN',
  SUPPORT = 'SUPPORT',
}

export interface ApiResponse<T = any> {
  success: boolean;
  data?: T;
  revision?: number;
  versionedSyncEnabled?: boolean;
  error?: {
    code: string;
    message: string;
    details?: any;
  };
}

export interface JwtAccessPayload {
  sub: string; // User ID
  sid: string; // Session ID
  deviceId: string;
  type: 'access';
  role?: string;
  iat?: number;
  exp?: number;
}

export interface AdminJwtPayload {
  sub: string; // Admin ID
  email: string;
  role: AdminRole;
  type: 'admin_session';
  mustChangePassword: boolean;
  iat?: number;
  exp?: number;
}

export interface StandardErrorResponse {
  success: false;
  error: {
    code: string;
    message: string;
    details?: any;
  };
}

// Error Codes Enum for Consistency
export const ErrorCodes = {
  AUTH_REQUIRED: 'AUTH_REQUIRED',
  TOKEN_EXPIRED: 'TOKEN_EXPIRED',
  INVALID_TOKEN: 'INVALID_TOKEN',
  ACCOUNT_LOCKED: 'ACCOUNT_LOCKED',
  ACCOUNT_DISABLED: 'ACCOUNT_DISABLED',
  DEVICE_NOT_AUTHORIZED: 'DEVICE_NOT_AUTHORIZED',
  DEVICE_MISMATCH: 'DEVICE_MISMATCH',
  DEVICE_REVOKED: 'DEVICE_REVOKED',
  DEVICE_NOT_FOUND: 'DEVICE_NOT_FOUND',
  MEMBERSHIP_REQUIRED: 'MEMBERSHIP_REQUIRED',
  MEMBERSHIP_EXPIRED: 'MEMBERSHIP_EXPIRED',
  PAYMENT_PENDING: 'PAYMENT_PENDING',
  PAYMENT_FAILED: 'PAYMENT_FAILED',
  INVALID_PLAN: 'INVALID_PLAN',
  MAINTENANCE_MODE: 'MAINTENANCE_MODE',
  UPDATE_REQUIRED: 'UPDATE_REQUIRED',
  FORBIDDEN: 'FORBIDDEN',
  NOT_FOUND: 'NOT_FOUND',
  VALIDATION_ERROR: 'VALIDATION_ERROR',
  INTERNAL_ERROR: 'INTERNAL_ERROR',
  IDEMPOTENCY_CONFLICT: 'IDEMPOTENCY_CONFLICT',
  FREE_TRIAL_NOT_ELIGIBLE: 'FREE_TRIAL_NOT_ELIGIBLE',
} as const;
