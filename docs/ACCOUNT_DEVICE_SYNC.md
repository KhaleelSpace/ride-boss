# Ride Boss account device access and settings synchronization

This document describes the implemented behavior for the dedicated
`feature/admin-two-device-account-sync` change. It is a best-effort,
launch/login/foreground-and-save synchronization flow, **not real-time sync**.

## Device access and sessions

- The configured owner identities `RideBossOfficial@gmail.com` and
  `khaleelspace@gmail.com` can keep any number of normal Android devices
  signed in concurrently, provided the existing server-side Admin lookup
  verifies the configured owner is `SUPER_ADMIN`.
- The configured `khaleelspace@gmail.com` login remains an alias for the
  official `RideBossOfficial@gmail.com` owner Admin: its effective login role
  is resolved from that exact official Admin row's existing `SUPER_ADMIN`
  role. It does not create a separate Admin/Co-Admin row or promote a second
  identity. Unlimited device sessions are an allowlisted device policy, not
  a role assignment; the server still verifies the official owner's role.
- Every physical installation has its own Device row, installation UUID,
  fingerprint and independent Session row.
- A normal customer may use any number of phones over time but may have only
  one active login session. A second phone receives the explicit
  “Your account is active on another device. Continue here and sign out the
  previous device?” confirmation. Cancel makes no server-side changes.
- Continue sends the exact active session IDs the server returned in the
  prompt. If that set has changed, stale consent is rejected and a fresh
  confirmation is required.
- Taking over a customer session revokes sessions only. It does not lock,
  reset, delete, or rewrite the previous Device row or its installation UUID
  and fingerprint. A previously used phone remains eligible to sign in again.
- `ADMIN_TEST_DEVICE` remains a device-binding exception only. It does not
  bypass customer session checks: customers still receive the same explicit
  takeover confirmation and only one session remains active after confirmation.
- The device/session decisions are serialized on the User row in a database
  transaction so simultaneous requests cannot race the account policy.

## Account data synchronized to the authenticated account backup

The authenticated user ID from the backend session owns the backup. Each
account has its own `UserDataBackup` row and cannot read or write another
account's backup through the user-data API.

### Settings snapshot (`UserSettingsBackupDto`)

- Tutorial completion and theme mode (`SYSTEM`, `LIGHT`, `DARK`).
- Filter mode, main filter on/off, minimum/maximum fare, maximum pickup and
  drop distances.
- Filters 2 through 6: enabled state, minimum fare, maximum pickup and drop.
- Fastest mode and its maximum pickup distance.
- Auto-reject bad orders, auto-decline bad rides, bundle orders and multi-stop
  orders.
- Platform switches (Rapido, Uber, Ola), Auto Accept and sound alerts.
- Dynamic normal filters and Extra Amount Filters.
- Multiple Filters, Extra Filters, GO TO and NO GO master switches.
- Pickup Reject Guard and its maximum pickup distance.
- Admin Flex Filter: enabled state, minimum fare, maximum pickup and maximum
  drop.
- Admin Pickup Reject: enabled state and blocked pickup-location list.

### GO TO and NO GO data

- GO TO groups: ID, name, enabled state, saved areas, per-area minimum pickup
  and drop values, maximum pickup and drop, minimum and maximum fare,
  override flags, and group creation time.
- NO GO groups: ID, name, enabled state, saved areas, preferred action
  (Reject/Skip/Ignore), and group creation time.
- Separate GO TO and NO GO group-order lists are synchronized.

The current payload is `UserDataPayloadDto`: settings, GO TO groups, NO GO
groups, GO TO order and NO GO order.

## Data that stays local to each installation

The following are deliberately **not** part of the account backup payload:

- Ride History records. History is stored in the local Room database,
  partitioned by signed-in account on that phone. It is never uploaded,
  downloaded, merged, or restored from the cloud.
- History screenshots, screenshot paths/references, and other local files.
- Google login credentials/tokens, access/refresh tokens, sessions and
  credential-manager state.
- Installation UUIDs, device fingerprints, device model and local device
  registration state.
- Android runtime permissions, Accessibility permission/settings and
  accessibility-service state.
- Ride Boss running/active state, foreground-service state, runtime health,
  overlay state, and other automation/runtime state.
- Temporary cache or app-private files.
- Payment records/history are not part of this settings payload.

When account history is shown on a device, it is filtered by the local account
partition. Clearing one account's history removes only that account's local
rows and their local screenshot files; it does not clear another account's
history. Older history rows that have no reliable account owner after the Room
migration remain in an unassigned local partition indefinitely. They are
hidden from every signed-in account rather than guessed or reassigned.

## Synchronization timing and conflict behavior

- The app fetches the authenticated account backup on app launch, after login,
  and when returning to the foreground.
- Settings/area changes also request a backup. A successful local save is not
  reported as a confirmed cloud backup until the server returns success.
- New clients send the last server `updatedAt` as an optimistic concurrency
  token. The backend only updates when that version still matches. A stale
  version receives a conflict response instead of overwriting another
  device's newer snapshot.
- A server timestamp is used to decide whether a clean local snapshot can
  accept a newer remote snapshot. If local changes are dirty, or the snapshot
  cannot be ordered safely, the local data is preserved and a visible warning
  is shown.
- When an account is switched on the same phone, pending offline edits are
  saved locally under an account-keyed pending snapshot before shared settings
  are cleared for the next account. Returning to the first account restores
  only that account's local pending snapshot. It is uploaded only if its saved
  cloud version still matches; otherwise it is shown as a conflict.
- An unassigned legacy local settings snapshot is kept separately on that
  device before a known account's cloud backup is restored. It is not copied
  into the newly signed-in account.
- A persistent Home warning explains when a backup has not been confirmed and
  offers a Retry Sync action.

This synchronization is **not real-time**. A change normally appears on
another phone after its next launch, login, foreground sync, or successful
settings-save/sync cycle.

## Initial Admin seed safety

- The seed never resets an existing Admin password, changes an existing Admin
  role, renames another Super Admin, or creates a separate Admin row for the
  driver-login alias.
- It creates the initial `SUPER_ADMIN` only when no configured Admin or other
  `SUPER_ADMIN` exists and `ADMIN_INITIAL_PASSWORD` is explicitly configured
  with at least 20 characters. There is no fallback password.
- If any other Admin identity exists but the configured official identity is
  absent, seed fails safely and requires a separately reviewed identity-mapping
  decision. Running seed does not promote `khaleelspace@gmail.com` or silently
  change account permissions.

## Clear Data, uninstall and reinstall

- A server-confirmed account backup remains on the backend after Android Clear
  Data or uninstall. After reinstalling and signing into the same account, the
  app fetches and restores the latest compatible backup.
- This works only for account data whose backup was successfully confirmed by
  the server before local app data was erased.
- Offline/local edits that had not reached the server before Clear Data or
  uninstall cannot be recovered. The app warns users not to clear app data or
  uninstall while a backup warning remains.
- Android permissions, Accessibility access and automation state must be
  re-established locally. Restoring account settings never starts automation.

## Backward compatibility

- Public app configuration is advisory: `minSupportedVersion` is always 1 and
  `forceUpdate` is always false, even if an older Admin config value requests
  forced updates.
- A newer app version is shown as a dismissible Home reminder with
  **UPDATE APP** (opens `https://t.me/RideBossOfficial`) and **LATER**.
- Older APK backup requests that omit `expectedUpdatedAt` remain accepted.
  Their payload is restricted to the approved account-settings schema and
  merged into the latest snapshot. New and legacy writes acquire the same
  PostgreSQL transaction-scoped advisory lock per user, preventing a legacy
  read/merge/write from racing a newer compare-and-swap update. Only approved
  additive setting fields survive; unknown top-level, setting, group and
  nested fields are discarded rather than stored or returned. This also
  excludes all History and tombstone key variants on save and GET serialization.

## Verification still required before production use

Automated regression tests are added for customer device switching and stale
confirmation, simultaneous three-device Admin sessions for each owner,
Admin/customer backup isolation and bidirectional backup reads/writes, backup
timestamp conflicts, offline local settings/account isolation, history locality,
and non-blocking update notices.

Real-device Clear Cache, Clear Data, uninstall/reinstall and multi-device
foreground tests are not performed by this source-change PR. They must be
completed on the Samsung/OPPO test devices before production rollout. No
production database, Render/Neon configuration, production device record,
deployment, APK signing or release action is part of this change.
