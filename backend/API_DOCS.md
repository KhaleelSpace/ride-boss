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

#### Manual Telegram APK release publishing (Super Admin only)

The APK binary is uploaded manually by the owner to the official channel at `https://t.me/RideBossOfficial`. Publishing release metadata does not upload files, change the minimum supported version, enable force-update, or block older clients.

- `GET /api/v1/admin/app-versions` — returns the current release and the 10 most recent release records. Requires a Super Admin session.
- `POST /api/v1/admin/app-versions/publish` — marks a newly uploaded APK version as current. Requires a Super Admin session.

**Request body**:

```json
{
  "versionCode": 261110002,
  "versionName": "2026.11.24",
  "releaseNotes": "Optional release notes"
}
```

The version code must be a positive whole number, greater than the currently published version, and never used before. The operation serializes concurrent publish requests, switches the current release in one database transaction, and writes an Admin audit record. Android clients compare the current version code with their installed version and show the existing optional Telegram notice when an update is available.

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
