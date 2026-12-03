# Ride Boss Phase 2 — API Specification & Architecture Guide

## Overview

Ride Boss Phase 2 provides the secure, authoritative server-side infrastructure for the Ride Boss ecosystem. It handles:
- **Google ID Token Authentication** (Server verification via Google OAuth2 libraries)
- **Ride Boss Session Management** (Hashed refresh tokens, token rotation, reuse detection)
- **One Account = One Authorized Device** (Permanent binding to `installationUuid` & Android telemetry)
- **Authoritative Membership Ledger** (Every renewal/extension creates an immutable `MembershipGrant` record)
- **PhonePe Payment Gateway Integration** (HMAC/SHA-256 signature verification, server-to-server status checks, and atomic idempotent fulfillment)
- **Web Admin Panel** (Full management of users, device resets, manual extensions, plans, remote config, feature flags, announcements, and immutable audit logs)

---

## Base URLs & Environments

- **Base URL**: `http://localhost:3000/api/v1` (or deployed production domain)
- **Admin Console**: `http://localhost:3000/` or `/admin`
- **Health Check**: `GET /health`

---

## Core Endpoints

### 1. Remote App Configuration (Public)

#### `GET /api/v1/app-config`
Returns global remote configuration, maintenance mode status, and feature flags.

**Response `200 OK`**:
```json
{
  "success": true,
  "data": {
    "telegramHandle": "@RideBossSupport",
    "instagramHandle": null,
    "supportEmail": "support@rideboss.app",
    "supportMessage": null,
    "merchantDisplayRef": "BHARATPE2U0J0T1J8G45363@unitype",
    "upiId": "BHARATPE2U0J0T1J8G45363@unitype",
    "paymentMode": "UPI_MANUAL",
    "paymentDisplayName": "Ride Boss Membership",
    "maintenance": {
      "isMaintenanceMode": false,
      "message": null
    },
    "versionPolicy": {
      "minSupportedVersion": 1,
      "forceUpdate": false,
      "updateMessage": null
    },
    "featureFlags": {
      "ride_filters": true,
      "fare_filter": true,
      "goto_areas": true,
      "nogo_areas": true,
      "ride_history": true,
      "weekly_stats": true,
      "rapido_support": true,
      "uber_support": true,
      "ola_support": true,
      "payments": true,
      "telegram_support": true
    }
  }
}
```

#### `GET /api/v1/plans`
Returns enabled, active membership plans with exact prices and durations.

**Response `200 OK`**:
```json
{
  "success": true,
  "data": [
    {
      "id": "plan_3days_uuid",
      "name": "3 Days Access",
      "pricePaise": 7900,
      "priceRupees": 79,
      "durationDays": 3,
      "displayOrder": 1,
      "formattedPrice": "₹79",
      "formattedDuration": "3 Days Access"
    },
    {
      "id": "plan_15days_uuid",
      "name": "15 Days Access",
      "pricePaise": 19900,
      "priceRupees": 199,
      "durationDays": 15,
      "displayOrder": 2,
      "formattedPrice": "₹199",
      "formattedDuration": "15 Days Access"
    },
    {
      "id": "plan_30days_uuid",
      "name": "30 Days Access",
      "pricePaise": 34900,
      "priceRupees": 349,
      "durationDays": 30,
      "displayOrder": 3,
      "formattedPrice": "₹349",
      "formattedDuration": "30 Days Access"
    }
  ]
}
```

---

### 2. Authentication

#### Website browser authentication (Driver Portal)

Website authentication is separate from the Android bearer-token and device-session flow. Login requires a verified Google ID token whose exact audience is `GOOGLE_WEB_CLIENT_ID`. The Google subject must match an existing `User.googleSub`, the token email must be verified, and the normalized verified email must match the stored User email with `User.emailVerified = true`. Unknown Google identities are rejected; customer Users are never created or auto-linked by website login. Existing customers can sign in without an Admin database record and without an active paid membership.

Normal existing customers receive the `CUSTOMER` website role and can use Dashboard, Home Page Settings, Filters, GO TO Areas, and NO GO Areas. Only the configured owner Super Admin receives `SUPER_ADMIN` website authorization and Admin Settings access. The owner Admin record must match `ADMIN_INITIAL_EMAIL` and have role `SUPER_ADMIN`. The configured `ADMIN_DRIVER_LOGIN_EMAIL` Google identity remains supported only when its existing User record matches that verified Google identity and it maps to the same configured owner Super Admin database record. Other Admin, Support, or unrelated Super Admin records never receive website Admin Settings permissions. Locked, disabled, unknown, email-mismatched, or unverified accounts are rejected. Account status and owner authorization are rechecked on every website session request. Membership status is not an additional website sign-in requirement.

| Method | Endpoint | Authentication |
|---|---|---|
| `POST` | `/api/v1/web/auth/google` | Same-origin `Origin` header; JSON `{ "idToken": "<Google_ID_Token_JWT>" }` |
| `GET` | `/api/v1/web/auth/me` | `rideboss_web_session` cookie; supplied Origin must match `APP_BASE_URL`, and cross-site Fetch Metadata is rejected |
| `POST` | `/api/v1/web/auth/logout` | `rideboss_web_session` cookie and same-origin `Origin` header |

Successful login sets an HttpOnly, SameSite=Lax cookie scoped to `/api/v1/web`; it is Secure in production. Its opaque value is not returned in JSON, and the database stores only its SHA-256 hash. Website sessions do not use or modify Android Devices or Sessions.

Before deployment, set `APP_BASE_URL` to the actual website origin, including the correct scheme, host, and non-default port if used. Website Origin checks compare against this origin; an incorrect value will block legitimate website authentication requests or weaken the intended origin boundary.

#### `POST /api/v1/auth/google`
Authenticates driver using Google Credential Manager ID Token and binds to the device installation UUID.

**Request Body**:
```json
{
  "idToken": "<Google_ID_Token_JWT>",
  "installationUuid": "550e8400-e29b-41d4-a716-446655440000",
  "deviceModel": "Pixel 8 Pro",
  "androidVersion": "Android 14"
}
```

**Success Response `200 OK`**:
```json
{
  "success": true,
  "data": {
    "user": {
      "id": "usr_uuid",
      "email": "driver@gmail.com",
      "name": "Driver Name",
      "avatarUrl": "https://lh3.googleusercontent.com/...",
      "accountStatus": "PENDING_PAYMENT"
    },
    "device": {
      "id": "dev_uuid",
      "installationUuid": "550e8400-e29b-41d4-a716-446655440000",
      "status": "AUTHORIZED"
    },
    "tokens": {
      "accessToken": "eyJhbGciOi...",
      "refreshToken": "7c8e9b0...",
      "expiresIn": 900
    }
  }
}
```

**Error Response `403 Forbidden` (Unauthorized Device Binding)**:
```json
{
  "success": false,
  "error": {
    "code": "DEVICE_NOT_AUTHORIZED",
    "message": "This Google account is already linked to another device. Ride Boss allows one active device per account. Contact @RideBossSupport for a reset."
  }
}
```

#### `POST /api/v1/auth/refresh`
Refreshes access token with rotating refresh token.

**Request Body**:
```json
{
  "refreshToken": "7c8e9b0..."
}
```

---

### 3. Membership & Device Status

#### `GET /api/v1/membership`
Headers: `Authorization: Bearer <accessToken>`

**Response `200 OK`**:
```json
{
  "success": true,
  "data": {
    "status": "ACTIVE",
    "isActive": true,
    "startDate": "2026-08-27T00:00:00.000Z",
    "expiryDate": "2026-09-11T00:00:00.000Z",
    "remainingDays": 15,
    "remainingHours": 360,
    "accountStatus": "ACTIVE",
    "isDeviceAuthorized": true,
    "recentGrants": [
      {
        "id": "grant_uuid",
        "source": "PAYMENT",
        "planName": "15 Days Access",
        "durationDays": 15,
        "previousExpiry": null,
        "newExpiry": "2026-09-11T00:00:00.000Z",
        "reason": "Automatic activation for verified PhonePe payment RB_ORD_...",
        "createdAt": "2026-08-27T00:00:00.000Z"
      }
    ]
  }
}
```

---

### 4. Payments (PhonePe)

#### `POST /api/v1/payments/create-order`
Headers: `Authorization: Bearer <accessToken>`

**Request Body**:
```json
{
  "planId": "plan_15days_uuid",
  "userPhone": "9876543210",
  "redirectUrl": "rideboss://payment-complete"
}
```

**Response `200 OK`**:
```json
{
  "success": true,
  "data": {
    "orderId": "RB_ORD_1724745600000_8F2A1C",
    "amountPaise": 19900,
    "amountRupees": 199,
    "currency": "INR",
    "planName": "15 Days Access",
    "durationDays": 15,
    "provider": "UPI_MANUAL",
    "merchantDisplayRef": "BHARATPE2U0J0T1J8G45363@unitype",
    "upiId": "BHARATPE2U0J0T1J8G45363@unitype"
  }
}
```

#### `POST /api/v1/webhooks/phonepe`
Headers: `X-VERIFY: <SHA256_Checksum###saltIndex>`
Processes PhonePe payment verification and triggers the atomic membership activation transaction.

---

### 5. Web Admin Panel APIs

- `POST /api/v1/admin/auth/login`: Admin authentication (session cookie + JWT)
- `POST /api/v1/admin/auth/change-password`: Update admin password
- `GET /api/v1/admin/dashboard`: Real-time system metrics
- `GET /api/v1/admin/users`: Search, filter & list users
- `GET /api/v1/admin/users/:userId`: Full profile, device history & grants ledger
- `PATCH /api/v1/admin/users/:userId/status`: Lock/unlock/disable user (with mandatory audit reason)
- `POST /api/v1/admin/users/:userId/reset-device`: Reset device binding (with mandatory audit reason)
- `POST /api/v1/admin/users/:userId/grant-membership`: Grant manual/complimentary extension (with mandatory audit reason)
- `GET /api/v1/admin/plans`: List plans
- `POST /api/v1/admin/plans`: Create new plan
- `PUT /api/v1/admin/plans/:planId`: Edit plan
- `GET /api/v1/admin/payments`: Transaction ledger
- `POST /api/v1/admin/payments/:orderId/recheck`: Direct PhonePe server-to-server status query
- `PUT /api/v1/admin/app-config`: Update Telegram handle, support email, maintenance mode, force update
- `GET /api/v1/admin/feature-flags`: List feature flags
- `POST /api/v1/admin/feature-flags/:key/toggle`: Toggle feature flag
- `GET /api/v1/admin/announcements`: List announcements
- `POST /api/v1/admin/announcements`: Create announcement
- `DELETE /api/v1/admin/announcements/:id`: Delete announcement
- `GET /api/v1/admin/audit-logs`: Query immutable audit trail

### Revision-aware user data synchronization

`UserDataBackup.revision` is independent of `schemaVersion`. Existing backups retain their JSON payload and start at revision `1`; accounts without a backup report revision `0`.

- Android: `GET /api/v1/user-data` and `PUT /api/v1/user-data` continue to use Android authentication.
- Website: `GET /api/v1/web/user-data` and `PUT /api/v1/web/user-data` use the independent website `WebSession`. Both select `UserDataBackup` only by the authenticated `WebSession.userId`; any client-supplied `userId` is ignored. GET requires the website read-origin guard; PUT requires an exact same-origin `Origin`. Both are `Cache-Control: no-store`. Customer writes cannot modify the owner-only `adminPickupRejectEnabled` or `adminPickupBlockedLocations` settings; existing server values are preserved.
- A successful write response contains `{ success: true, data: { schemaVersion, payload, payloadJson, updatedAt, revision, versionedSyncEnabled }, revision, versionedSyncEnabled }`. `payloadJson` is a lossless serialized payload for older Android clients to retain additive fields.
- A versioned PUT supplies `{ schemaVersion, payload, expectedRevision }`. The server atomically compares the expected revision, increments it, and permanently enables versioned sync for that account.
- A stale write returns HTTP `409` with `{ success: false, error: { code: "REVISION_CONFLICT", message }, data: <latest backup or null>, revision, versionedSyncEnabled }`.
- Android legacy PUT requests without `expectedRevision` remain accepted only while that account's `versionedSyncEnabled` is false. Once a versioned client writes, legacy PUT requests receive HTTP `409` with `CLIENT_UPDATE_REQUIRED`; GET remains available.
- The server preserves unknown/additive JSON object fields and fields on retained GO TO/NO GO group IDs when older clients submit snapshots. Explicitly supplied values replace the saved values; order arrays and area arrays remain snapshot values.

The website must submit the revision attached to the snapshot it edited. On `409`, retain the local draft and latest remote snapshot and let the user resolve the conflict; do not retry by silently replacing `expectedRevision`.

### Driver Portal

The independent settings portal is served at `/driver-portal`; it does not replace the existing `/admin` panel. Its Google Identity Services client ID is read at runtime from `GET /api/v1/web/auth/config` (the client ID is public OAuth configuration, not a secret). Browser login, identity, logout, and snapshot requests use the existing `/api/v1/web/auth/*` and `/api/v1/web/user-data` routes with the independent HttpOnly WebSession cookie. Existing customers receive customer-level authorization; the sidebar and Dashboard omit Admin Settings for customers, and direct hash navigation is redirected to Dashboard. Only the configured owner Super Admin receives the server-issued `SUPER_ADMIN` website role.

The portal edits the existing user-data snapshot in place. Standard filters map to `mainFilterEnabled`, `filter2Enabled` through `filter6Enabled`, `minFareRupees`, `filter2MinFareRupees` through `filter6MinFareRupees`, `maxPickupDistanceKm`, `filter2MaxPickupDistanceKm` through `filter6MaxPickupDistanceKm`, and corresponding `maxDropDistanceKm` keys. Android uses the ordered first five `additionalNormalFilters` rules as Filters 2–6 whenever that array is present; the portal keeps those rule fields synchronized with the legacy keys. The remainder of that list and `extraAmountFilters` are edited as complete DynamicFilterRule objects, retaining IDs, ordering, and additive properties.

Website writes submit the loaded `expectedRevision`. A `409` leaves the website draft intact and offers explicit **Use Latest Server Version** or **Keep Website Changes** actions. The portal does not merge conflicting snapshots automatically. Existing GO TO / NO GO groups, order arrays, Admin pickup settings, schema version, and unknown payload properties remain in the same revision-controlled snapshot.
