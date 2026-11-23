# Ride Boss Phase 2 — Native Android Integration Pack

This integration pack provides complete, copy-paste ready specifications, Kotlin DTO models, Retrofit service interfaces, and state-machine flows for connecting the frozen Ride Boss Android application to the Phase 2 backend.

---

## 1. Core Endpoints & API Topology

* **Base URL (Local / Dev)**: `http://10.0.2.2:3000/api/v1` (Android Emulator to localhost)
* **Base URL (Production)**: `https://api.rideboss.app/api/v1` (or your configured production domain)
* **All responses adhere to the standard envelope format**:
  ```json
  {
    "success": true,
    "data": { ... }
  }
  ```
  Or on failure:
  ```json
  {
    "success": false,
    "error": {
      "code": "ERROR_CODE_STRING",
      "message": "Human readable message for driver/UI",
      "details": { ... }
    }
  }
  ```

---

## 2. Authentication & Single Active Device Session

### Device and Session Architecture
Each legitimate physical device may have its own `AUTHORIZED` Device record for the same Ride Boss account. The account has only one active normal customer session at a time.

When the driver signs in via Google Credential Manager:
1. Android gets the Google `idToken`.
2. Android gathers device metadata: `installationUuid`, `deviceFingerprint`, `deviceModel`, and `androidVersion`.
3. Android posts to `POST /api/v1/auth/google`.
4. **Backend Rules**:
   - First login creates an `AUTHORIZED` device record and a session.
   - Login from another legitimate device is allowed without an Admin reset.
   - The backend serializes login and refresh by locking the account's PostgreSQL `User` row.
   - A successful normal login revokes all active sessions for the account and creates the replacement session in the same transaction.
   - The previous device is rejected by the session middleware and must sign in again; its revoked refresh token cannot restore access.
   - Repeated login on the same device remains supported. Reinstall handling continues to use the stable device fingerprint.
   - Account `LOCKED`/`DISABLED` controls remain unchanged. An ambiguous `LOCKED` Device record stays restricted until an Admin reviews that one device; a different new device may sign in without an account-wide reset.
   - Trusted Admin Test Device sessions retain their separately audited exception.

---

## 3. Kotlin Retrofit API Definition

```kotlin
package com.rideboss.core.network

import retrofit2.Response
import retrofit2.http.*

interface RideBossApiService {

    // --- 1. App Configuration & Remote Versioning ---
    @GET("app-config")
    async suspend fun getAppConfig(): Response<ApiResponse<AppConfigDto>>

    @GET("plans")
    async suspend fun getPlans(): Response<ApiResponse<List<PlanDto>>>

    @GET("announcements")
    async suspend fun getAnnouncements(): Response<ApiResponse<List<AnnouncementDto>>>

    // --- 2. Authentication & Sessions ---
    @POST("auth/google")
    async suspend fun loginWithGoogle(
        @Body request: GoogleLoginRequest
    ): Response<ApiResponse<AuthResponseDto>>

    @POST("auth/refresh")
    async suspend fun refreshToken(
        @Body request: RefreshTokenRequest
    ): Response<ApiResponse<RefreshResponseDto>>

    @POST("auth/logout")
    async suspend fun logout(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<Unit>>

    // --- 3. Profile & Entitlements ---
    @GET("me")
    async suspend fun getMyProfile(
        @Header("Authorization") bearerToken: String
    ): Response<ApiResponse<UserProfileDto>>

    // --- 4. PhonePe Payment Flow ---
    @POST("payments/create-order")
    async suspend fun createPaymentOrder(
        @Header("Authorization") bearerToken: String,
        @Body request: CreateOrderRequest
    ): Response<ApiResponse<CreateOrderResponseDto>>

    @GET("payments/{orderId}/status")
    async suspend fun getPaymentStatus(
        @Header("Authorization") bearerToken: String,
        @Path("orderId") orderId: String
    ): Response<ApiResponse<PaymentStatusDto>>
}
```

---

## 4. Kotlin Data Transfer Objects (DTOs)

```kotlin
package com.rideboss.core.network.model

import com.google.gson.annotations.SerializedName

data class ApiResponse<T>(
    @SerializedName("success") val success: Boolean,
    @SerializedName("data") val data: T?,
    @SerializedName("error") val error: ApiErrorDto?
)

data class ApiErrorDto(
    @SerializedName("code") val code: String,
    @SerializedName("message") val message: String,
    @SerializedName("details") val details: Map<String, Any>?
)

// --- App Config ---
data class AppConfigDto(
    @SerializedName("telegramHandle") val telegramHandle: String,
    @SerializedName("instagramHandle") val instagramHandle: String?,
    @SerializedName("supportEmail") val supportEmail: String?,
    @SerializedName("supportMessage") val supportMessage: String?,
    @SerializedName("merchantDisplayRef") val merchantDisplayRef: String,
    @SerializedName("maintenance") val maintenance: MaintenanceDto,
    @SerializedName("versionPolicy") val versionPolicy: VersionPolicyDto,
    @SerializedName("featureFlags") val featureFlags: Map<String, Boolean>
)

data class MaintenanceDto(
    @SerializedName("isMaintenanceMode") val isMaintenanceMode: Boolean,
    @SerializedName("message") val message: String?
)

data class VersionPolicyDto(
    @SerializedName("minSupportedVersion") val minSupportedVersion: Int,
    @SerializedName("forceUpdate") val forceUpdate: Boolean,
    @SerializedName("updateMessage") val updateMessage: String?
)

// --- Plans ---
data class PlanDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("priceRupees") val priceRupees: Double,
    @SerializedName("pricePaise") val pricePaise: Long,
    @SerializedName("durationDays") val durationDays: Int,
    @SerializedName("displayOrder") val displayOrder: Int
)

// --- Auth ---
data class GoogleLoginRequest(
    @SerializedName("idToken") val idToken: String,
    @SerializedName("installationUuid") val installationUuid: String,
    @SerializedName("deviceModel") val deviceModel: String?,
    @SerializedName("androidVersion") val androidVersion: String?
)

data class RefreshTokenRequest(
    @SerializedName("refreshToken") val refreshToken: String
)

data class AuthResponseDto(
    @SerializedName("accessToken") val accessToken: String,
    @SerializedName("refreshToken") val refreshToken: String,
    @SerializedName("expiresIn") val expiresIn: Long,
    @SerializedName("user") val user: UserDto,
    @SerializedName("device") val device: DeviceDto,
    @SerializedName("membership") val membership: MembershipDto?
)

data class RefreshResponseDto(
    @SerializedName("accessToken") val accessToken: String,
    @SerializedName("refreshToken") val refreshToken: String,
    @SerializedName("expiresIn") val expiresIn: Long
)

data class UserDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String?,
    @SerializedName("email") val email: String,
    @SerializedName("avatarUrl") val avatarUrl: String?,
    @SerializedName("accountStatus") val accountStatus: String
)

data class DeviceDto(
    @SerializedName("installationUuid") val installationUuid: String,
    @SerializedName("deviceModel") val deviceModel: String?,
    @SerializedName("status") val status: String
)

data class MembershipDto(
    @SerializedName("status") val status: String,
    @SerializedName("startDate") val startDate: String,
    @SerializedName("expiryDate") val expiryDate: String,
    @SerializedName("isActive") val isActive: Boolean,
    @SerializedName("daysRemaining") val daysRemaining: Int
)

data class UserProfileDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String?,
    @SerializedName("email") val email: String,
    @SerializedName("avatarUrl") val avatarUrl: String?,
    @SerializedName("accountStatus") val accountStatus: String,
    @SerializedName("authorizedDevice") val authorizedDevice: DeviceDto?,
    @SerializedName("membership") val membership: MembershipDto?
)

// --- Payments ---
data class CreateOrderRequest(
    @SerializedName("planId") val planId: String
)

data class CreateOrderResponseDto(
    @SerializedName("orderId") val orderId: String,
    @SerializedName("amountPaise") val amountPaise: Long,
    @SerializedName("amountRupees") val amountRupees: Double,
    @SerializedName("currency") val currency: String,
    @SerializedName("planName") val planName: String,
    @SerializedName("durationDays") val durationDays: Int,
    @SerializedName("phonePeConfigured") val phonePeConfigured: Boolean,
    @SerializedName("sdkPayload") val sdkPayload: Map<String, Any>?
)

data class PaymentStatusDto(
    @SerializedName("orderId") val orderId: String,
    @SerializedName("status") val status: String,
    @SerializedName("amountRupees") val amountRupees: Double,
    @SerializedName("isMembershipApplied") val isMembershipApplied: Boolean,
    @SerializedName("membership") val membership: MembershipDto?
)

// --- Announcements ---
data class AnnouncementDto(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("message") val message: String,
    @SerializedName("actionText") val actionText: String?,
    @SerializedName("actionUrl") val actionUrl: String?
)
```

---

## 5. OkHttp Authenticator & Token Refresh Interceptor

```kotlin
package com.rideboss.core.network

import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import kotlinx.coroutines.runBlocking

class RideBossTokenAuthenticator(
    private val sessionManager: SessionManager,
    private val apiServiceProvider: () -> RideBossApiService
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        // If we already tried refreshing once and failed, abort to avoid infinite loops
        if (responseCount(response) >= 2) return null

        val currentRefreshToken = sessionManager.getRefreshToken() ?: return null

        synchronized(this) {
            val freshToken = sessionManager.getAccessToken()
            // Check if another thread already refreshed it
            val headerToken = response.request.header("Authorization")?.removePrefix("Bearer ")
            if (freshToken != null && freshToken != headerToken) {
                return response.request.newBuilder()
                    .header("Authorization", "Bearer $freshToken")
                    .build()
            }

            // Perform synchronous refresh
            val refreshResponse = runBlocking {
                try {
                    apiServiceProvider().refreshToken(RefreshTokenRequest(currentRefreshToken))
                } catch (e: Exception) {
                    null
                }
            }

            if (refreshResponse != null && refreshResponse.isSuccessful && refreshResponse.body()?.success == true) {
                val newTokens = refreshResponse.body()!!.data!!
                sessionManager.saveTokens(newTokens.accessToken, newTokens.refreshToken)
                return response.request.newBuilder()
                    .header("Authorization", "Bearer ${newTokens.accessToken}")
                    .build()
            } else {
                // Session expired or reused — clear credentials and trigger re-login flow
                sessionManager.clearSession()
                return null
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
```

---

## 6. Standard Error Code Matrix

| Error Code | HTTP Status | Recommended Android Action |
|:---|:---:|:---|
| `DEVICE_NOT_AUTHORIZED` | 403 | Show a per-device restriction message and direct the user to support; this is not the normal second-device login path. |
| `ACCOUNT_LOCKED` | 403 | Show locked banner: *"Account is suspended. Please contact support."* |
| `ACCOUNT_DISABLED` | 403 | Keep the account blocked and direct the user to support. |
| `MAINTENANCE_MODE` | 503 | Show Maintenance screen with dynamic message from `app-config`. |
| `FORCE_UPDATE_REQUIRED` | 426 | Block app usage and display direct Play Store / APK update button. |
| `SESSION_REPLACED` | 401 | Clear only access/refresh credentials while preserving cached profile and local settings, stop Ride Boss, show: *"Your Ride Boss account was signed in on another device. You have been logged out. Please sign in again."* |
| `AUTH_REQUIRED` / `INVALID_TOKEN` | 401 | Interceptor will attempt refresh; if failed, transition user to Sign In screen. |
| `INVALID_PLAN` | 400 | Refresh plans list via `GET /api/v1/plans`. |
| `PAYMENT_FAILED` | 400 | Show payment failure snackbar with retry option. |


## Session lease

During automation, Android confirms the normal customer session through protected GET /api/v1/me every 30 seconds. Each successful server response renews a 90-second lease. Live offer processing checks the lease before automatic actions. A transient network failure preserves credentials and local customer data; automatic actions pause when the last confirmed lease expires. Successful validation after connectivity returns renews the lease. SESSION_REPLACED clears only authentication credentials, stops Ride Boss, and returns the app to sign-in; it does not clear saved filters, GO TO / NO GO areas, history, profile drafts, membership, payment, trial data, or Android Accessibility permission.
