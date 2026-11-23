# Ride Boss device and session policy

## Customer accounts

- A customer may have multiple AUTHORIZED Device records.
- Only one normal customer session per account may remain active.
- A successful normal Google login serializes on the PostgreSQL User row, revokes all existing active customer sessions, and inserts the new session in the same transaction.
- Login, refresh, device registration, Admin Reset, and account status changes use the same User-row lock where they mutate session/device/account state.
- Protected API calls read the session row. A revoked session is rejected; a newer active session identifies the old session as SESSION_REPLACED.
- Refresh token rotation locks the User row and Session row and cannot restore a revoked session.
- Reinstall detection continues to use the stable device fingerprint and matching installation UUID logic.

## Trusted Admin Test Device exception

The trusted Admin Test Device is a separate existing exception. Login requires an exact server-stored installation UUID and fingerprint match. It does not create or rewrite the customer's normal Device record and writes the existing ADMIN_TEST_DEVICE_LOGIN audit event. Using the trusted test device does not revoke a customer's normal active session. A later normal customer login still applies normal session replacement to all active sessions owned by that customer account, including any test session previously created for that account. The exception remains globally scoped to the single Admin-designated test Device and is not applied to ordinary customer devices.

## Legacy LOCKED Device records

The old DeviceService assigned LOCKED automatically to a second device when another AUTHORIZED device already existed. The persisted schema does not record the reason for a LOCKED status, and the repository has no separate device-lock audit action that can reliably distinguish an old automatic lock from a genuine manual security restriction. Timestamps and current sibling-device status are not reliable authorization evidence.

Therefore:

- Customer login never unlocks a LOCKED record and never bulk-unlocks records.
- A different, previously unregistered device can still register as AUTHORIZED and become the active device without an Admin Reset.
- A specific ambiguous LOCKED record can be considered only through Admin-reviewed recovery: POST /api/v1/admin/devices/:deviceId/recover-legacy-locked.
- That endpoint requires an Admin or Super Admin, a reason, a single device ID, the owning User-row lock, and writes an ADMIN_REVIEWED_LEGACY_DEVICE_UNLOCK audit entry with the previous device identity.
- This recovery route does not reset the account, and it does not change any sibling Device record.
- If evidence is insufficient to distinguish an old automatic lock from a genuine security restriction, leave that device LOCKED and let the customer use another device. No automated status inference is performed.

No production database query, SQL update, or migration is part of this feature branch.

## Server-confirmed session lease and offline behavior

While Ride Boss automation is running, Android calls the protected GET /api/v1/me endpoint every 30 seconds. A successful response confirms the current session row and renews a 90-second local lease. The foreground service and the live offer action coordinator require a valid lease before automatic accept/reject actions.

A transient network failure does not clear access credentials, cached profile data, filters, areas, ride history, membership/payment/trial records, or Accessibility permission. Automatic actions are paused when the last successful lease expires. The service continues low-frequency validation; when connectivity returns, successful server validation renews the lease and automation can resume. A replaced session is authoritative: SESSION_REPLACED clears only active authentication credentials, stops the automation service, and requires a fresh Google sign-in. The expected replacement detection interval is normally within one renewal interval plus request/processing time; a network outage can delay detection, but the 90-second lease prevents indefinite offline auto-acceptance.

## Admin Reset and account controls

Admin Reset changes device states and revokes sessions in one transaction under the same User-row lock used by login and refresh. Account LOCKED/DISABLED status changes and session revocation are also atomic under that lock. Concurrent operations therefore serialize; a login after a completed Admin Reset may intentionally re-register an authorized device, while an Admin Reset or account lock that commits after login revokes the session created before it.