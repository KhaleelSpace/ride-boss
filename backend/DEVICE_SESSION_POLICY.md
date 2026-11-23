# Ride Boss device and session policy

## Customer accounts

- An account may have multiple \`AUTHORIZED\` Device records.
- Only one normal customer session is active per account at a time.
- Google login locks the owning PostgreSQL \`User\` row, revokes all active customer sessions, and creates the replacement session in the same transaction.
- Login and refresh use the same user-row lock. A refresh racing a device switch cannot rotate a revoked refresh token back into an active session.
- The authentication middleware reads the session row on every protected request. Revoked, expired, mismatched, or administratively restricted sessions are rejected.
- Reinstall detection continues to use the stable fingerprint and rebinds the matching authorized Device record to the new installation UUID.

## Trusted Admin Test Device

A trusted Admin Test Device still requires an exact server-stored installation UUID and fingerprint match. It does not create or rewrite a customer's normal Device record, retains the \`ADMIN_TEST_DEVICE_LOGIN\` audit event, and remains outside normal customer-session replacement so the established multi-account test workflow is preserved.

## Legacy LOCKED device records

The old one-device registration path could create \`LOCKED\` records automatically, but the database does not store a reliable reason distinguishing those records from a genuine administrative restriction. This feature therefore never bulk-unlocks or silently reauthorizes a \`LOCKED\` record. A different, previously unregistered device can register normally; a login/reinstall matching a \`LOCKED\` record remains blocked.

Use this read-only query in a separately approved, read-only database review to identify records for manual classification. It does not prove why a record was locked:

~~~sql
SELECT
  locked.id,
  locked."userId",
  locked."installationUuid",
  locked."deviceFingerprint",
  locked.model,
  locked."registeredAt",
  EXISTS (
    SELECT 1
    FROM "Device" AS authorized
    WHERE authorized."userId" = locked."userId"
      AND authorized.status = 'AUTHORIZED'
      AND authorized."registeredAt" < locked."registeredAt"
  ) AS may_be_legacy_one_device_lock
FROM "Device" AS locked
WHERE locked.status = 'LOCKED'
ORDER BY locked."registeredAt" ASC;
~~~

Do not use the heuristic column to automatically unlock rows. Review account/device history and any available administrative records before changing a status. No production database query or mutation is part of this feature branch.
