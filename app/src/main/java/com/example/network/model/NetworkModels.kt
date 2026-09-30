package com.example.network.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ApiResponse<T>(
    @Json(name = "success") val success: Boolean,
    @Json(name = "data") val data: T? = null,
    @Json(name = "error") val error: ApiErrorDto? = null
)

@JsonClass(generateAdapter = true)
data class ApiErrorDto(
    @Json(name = "code") val code: String,
    @Json(name = "message") val message: String,
    @Json(name = "details") val details: Map<String, Any>? = null
)

// --- App Config & Remote Configuration ---
@JsonClass(generateAdapter = true)
data class AppConfigDto(
    @Json(name = "telegramHandle") val telegramHandle: String = "@RideBossSupport",
    @Json(name = "instagramHandle") val instagramHandle: String? = "@RideBossApp",
    @Json(name = "supportEmail") val supportEmail: String? = "support@rideboss.app",
    @Json(name = "supportMessage") val supportMessage: String? = null,
    @Json(name = "merchantDisplayRef") val merchantDisplayRef: String = "BHARATPE2U0J0T1J8G45363@unitype",
    @Json(name = "upiId") val upiId: String = "BHARATPE2U0J0T1J8G45363@unitype",
    @Json(name = "paymentMode") val paymentMode: String = "UPI_MANUAL",
    @Json(name = "paymentDisplayName") val paymentDisplayName: String = "Ride Boss Membership",
    @Json(name = "paymentInstructions") val paymentInstructions: String? = null,
    @Json(name = "upiEnabled") val upiEnabled: Boolean = true,
    @Json(name = "engineEnabled") val engineEnabled: Boolean = true,
    @Json(name = "maintenance") val maintenance: MaintenanceDto = MaintenanceDto(),
    @Json(name = "versionPolicy") val versionPolicy: VersionPolicyDto = VersionPolicyDto(),
    @Json(name = "featureFlags") val featureFlags: Map<String, Boolean> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class MaintenanceDto(
    @Json(name = "isMaintenanceMode") val isMaintenanceMode: Boolean = false,
    @Json(name = "message") val message: String? = null
)

@JsonClass(generateAdapter = true)
data class VersionPolicyDto(
    @Json(name = "minSupportedVersion") val minSupportedVersion: Int = 1,
    @Json(name = "forceUpdate") val forceUpdate: Boolean = false,
    @Json(name = "updateMessage") val updateMessage: String? = null
)

// --- Plans ---
@JsonClass(generateAdapter = true)
data class PlanDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "priceRupees") val priceRupees: Double,
    @Json(name = "pricePaise") val pricePaise: Long,
    @Json(name = "durationDays") val durationDays: Int,
    @Json(name = "displayOrder") val displayOrder: Int = 0
)

// --- Authentication & Device Binding ---
@JsonClass(generateAdapter = true)
data class GoogleLoginRequest(
    @Json(name = "idToken") val idToken: String,
    @Json(name = "installationUuid") val installationUuid: String,
    @Json(name = "deviceFingerprint") val deviceFingerprint: String? = null,
    @Json(name = "deviceModel") val deviceModel: String? = null,
    @Json(name = "androidVersion") val androidVersion: String? = null
)

@JsonClass(generateAdapter = true)
data class AdminCustomerLoginRequest(
    @Json(name = "identifier") val identifier: String
)

@JsonClass(generateAdapter = true)
data class RefreshTokenRequest(
    @Json(name = "refreshToken") val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class AuthResponseDto(
    @Json(name = "accessToken") val accessToken: String,
    @Json(name = "refreshToken") val refreshToken: String,
    @Json(name = "expiresIn") val expiresIn: Long,
    @Json(name = "user") val user: UserDto,
    @Json(name = "device") val device: DeviceDto,
    @Json(name = "isAdminTestDevice") val isAdminTestDevice: Boolean = false,
    @Json(name = "membership") val membership: MembershipDto? = null
)

@JsonClass(generateAdapter = true)
data class RefreshResponseDto(
    @Json(name = "accessToken") val accessToken: String,
    @Json(name = "refreshToken") val refreshToken: String,
    @Json(name = "expiresIn") val expiresIn: Long
)

@JsonClass(generateAdapter = true)
data class UserDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "email") val email: String,
    @Json(name = "avatarUrl") val avatarUrl: String? = null,
    @Json(name = "mobileNumber") val mobileNumber: String? = null,
    @Json(name = "vehicleType") val vehicleType: String? = null,
    @Json(name = "state") val state: String? = null,
    @Json(name = "accountStatus") val accountStatus: String,
    @Json(name = "adminRole") val adminRole: String? = null
)

@JsonClass(generateAdapter = true)
data class DeviceDto(
    @Json(name = "installationUuid") val installationUuid: String,
    @Json(name = "deviceFingerprint") val deviceFingerprint: String? = null,
    @Json(name = "deviceModel") val deviceModel: String? = null,
    @Json(name = "status") val status: String
)

@JsonClass(generateAdapter = true)
data class TrialMembershipDto(
    @Json(name = "claimed") val claimed: Boolean = false,
    @Json(name = "active") val active: Boolean = false,
    @Json(name = "startedAt") val startedAt: String? = null,
    @Json(name = "expiresAt") val expiresAt: String? = null,
    @Json(name = "remainingSeconds") val remainingSeconds: Long = 0L,
    @Json(name = "source") val source: String? = null
)

@JsonClass(generateAdapter = true)
data class MembershipDto(
    @Json(name = "status") val status: String? = null,
    @Json(name = "startDate") val startDate: String? = null,
    @Json(name = "expiryDate") val expiryDate: String? = null,
    @Json(name = "isActive") val isActive: Boolean = false,
    @Json(name = "daysRemaining") val daysRemaining: Int = 0,
    @Json(name = "isLifetime") val isLifetime: Boolean? = null,
    @Json(name = "source") val source: String? = null,
    @Json(name = "planName") val planName: String? = null,
    @Json(name = "serverNow") val serverNow: String? = null,
    @Json(name = "trial") val trial: TrialMembershipDto? = null
)

@JsonClass(generateAdapter = true)
data class LiveMembershipDto(
    @Json(name = "status") val status: String? = null,
    @Json(name = "isActive") val isActive: Boolean = false,
    @Json(name = "isLifetime") val isLifetime: Boolean = false,
    @Json(name = "startDate") val startDate: String? = null,
    @Json(name = "expiryDate") val expiryDate: String? = null,
    @Json(name = "remainingDays") val remainingDays: Int = 0,
    @Json(name = "remainingHours") val remainingHours: Int = 0,
    @Json(name = "source") val source: String? = null,
    @Json(name = "planName") val planName: String? = null,
    @Json(name = "serverNow") val serverNow: String? = null,
    @Json(name = "trial") val trial: TrialMembershipDto? = null,
    @Json(name = "accountStatus") val accountStatus: String? = null,
    @Json(name = "adminRole") val adminRole: String? = null,
    @Json(name = "isDeviceAuthorized") val isDeviceAuthorized: Boolean = false,
    @Json(name = "isAdminTestDevice") val isAdminTestDevice: Boolean = false
)

@JsonClass(generateAdapter = true)
data class FreeTrialStatusDto(
    @Json(name = "eligible") val eligible: Boolean = false,
    @Json(name = "claimed") val claimed: Boolean = false,
    @Json(name = "active") val active: Boolean = false,
    @Json(name = "started") val started: Boolean = false,
    @Json(name = "alreadyStarted") val alreadyStarted: Boolean = false,
    @Json(name = "startedAt") val startedAt: String? = null,
    @Json(name = "expiresAt") val expiresAt: String? = null,
    @Json(name = "serverNow") val serverNow: String? = null,
    @Json(name = "remainingSeconds") val remainingSeconds: Long = 0L,
    @Json(name = "source") val source: String = "FREE_TRIAL",
    @Json(name = "amountPaise") val amountPaise: Long = 0L,
    @Json(name = "paymentRequired") val paymentRequired: Boolean = false,
    @Json(name = "reasonCode") val reasonCode: String = "ELIGIBLE"
)

@JsonClass(generateAdapter = true)
data class UserProfileDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "email") val email: String,
    @Json(name = "avatarUrl") val avatarUrl: String? = null,
    @Json(name = "mobileNumber") val mobileNumber: String? = null,
    @Json(name = "vehicleType") val vehicleType: String? = null,
    @Json(name = "state") val state: String? = null,
    @Json(name = "accountStatus") val accountStatus: String,
    @Json(name = "adminRole") val adminRole: String? = null,
    @Json(name = "isAdminTestDevice") val isAdminTestDevice: Boolean = false,
    @Json(name = "authorizedDevice") val authorizedDevice: DeviceDto? = null,
    // Backward-compatible alias used by older/current backend /auth/me responses.
    // Prefer authorizedDevice when present, otherwise AuthRepository falls back to device.
    @Json(name = "device") val device: DeviceDto? = null,
    @Json(name = "membership") val membership: MembershipDto? = null
)

@JsonClass(generateAdapter = true)
data class UpdateProfileRequest(
    @Json(name = "name") val name: String? = null,
    @Json(name = "mobileNumber") val mobileNumber: String? = null,
    @Json(name = "vehicleType") val vehicleType: String? = null,
    @Json(name = "state") val state: String? = null
)

// --- Payments (UPI / PhonePe) ---
@JsonClass(generateAdapter = true)
data class CreateOrderRequest(
    @Json(name = "planId") val planId: String
)

@JsonClass(generateAdapter = true)
data class CreateOrderResponseDto(
    @Json(name = "orderId") val orderId: String,
    @Json(name = "displayOrderId") val displayOrderId: String? = null,
    @Json(name = "amountPaise") val amountPaise: Long,
    @Json(name = "amountRupees") val amountRupees: Double,
    @Json(name = "currency") val currency: String = "INR",
    @Json(name = "planName") val planName: String,
    @Json(name = "durationDays") val durationDays: Int,
    @Json(name = "provider") val provider: String = "UPI_MANUAL",
    @Json(name = "merchantDisplayRef") val merchantDisplayRef: String = "BHARATPE2U0J0T1J8G45363@unitype",
    @Json(name = "upiId") val upiId: String = "BHARATPE2U0J0T1J8G45363@unitype",
    @Json(name = "upiQrString") val upiQrString: String? = null,
    @Json(name = "instructions") val instructions: String? = null,
    @Json(name = "phonePeConfigured") val phonePeConfigured: Boolean = false,
    @Json(name = "sdkPayload") val sdkPayload: Map<String, Any>? = null
)

@JsonClass(generateAdapter = true)
data class SubmitUtrRequestDto(
    @Json(name = "utr") val utr: String
)

@JsonClass(generateAdapter = true)
data class PaymentStatusDto(
    @Json(name = "orderId") val orderId: String,
    @Json(name = "displayOrderId") val displayOrderId: String? = null,
    @Json(name = "status") val status: String,
    @Json(name = "amountRupees") val amountRupees: Double,
    @Json(name = "utr") val utr: String? = null,
    @Json(name = "rejectionReason") val rejectionReason: String? = null,
    @Json(name = "isMembershipApplied") val isMembershipApplied: Boolean,
    @Json(name = "membership") val membership: MembershipDto? = null
)

@JsonClass(generateAdapter = true)
data class PaymentHistoryItemDto(
    @Json(name = "orderId") val orderId: String,
    @Json(name = "displayOrderId") val displayOrderId: String? = null,
    @Json(name = "planId") val planId: String? = null,
    @Json(name = "planName") val planName: String,
    @Json(name = "durationDays") val durationDays: Int,
    @Json(name = "amountRupees") val amountRupees: Double,
    @Json(name = "status") val status: String,
    @Json(name = "provider") val provider: String = "UPI_MANUAL",
    @Json(name = "providerTransactionId") val providerTransactionId: String? = null,
    @Json(name = "utr") val utr: String? = null,
    @Json(name = "upiIdUsed") val upiIdUsed: String? = null,
    @Json(name = "rejectionReason") val rejectionReason: String? = null,
    @Json(name = "isMembershipApplied") val isMembershipApplied: Boolean = false,
    @Json(name = "createdAtEpochMs") val createdAtEpochMs: Long? = null
)

// --- Customer account-scoped Filters / Areas / Ride History sync ---
@JsonClass(generateAdapter = true)
data class CustomerFilterConfigDto(
    @Json(name = "filterMode") val filterMode: String = "BOTH",
    @Json(name = "minFareRupees") val minFareRupees: Float? = null,
    @Json(name = "maxFareRupees") val maxFareRupees: Float? = null,
    @Json(name = "maxPickupDistanceKm") val maxPickupDistanceKm: Float? = null,
    @Json(name = "maxDropDistanceKm") val maxDropDistanceKm: Float? = null,
    @Json(name = "isFastestModeEnabled") val isFastestModeEnabled: Boolean = false,
    @Json(name = "isBadRideAlertEnabled") val isBadRideAlertEnabled: Boolean = false,
    @Json(name = "isAutoRejectEnabled") val isAutoRejectEnabled: Boolean = false,
    @Json(name = "isBundleOrdersEnabled") val isBundleOrdersEnabled: Boolean = false,
    @Json(name = "rapidoEnabled") val rapidoEnabled: Boolean = true,
    @Json(name = "autoAcceptEnabled") val autoAcceptEnabled: Boolean = true,
    @Json(name = "hasSavedMaxPickupDistance") val hasSavedMaxPickupDistance: Boolean = false,
    @Json(name = "hasSavedMaxDropDistance") val hasSavedMaxDropDistance: Boolean = false
)

@JsonClass(generateAdapter = true)
data class CustomerGoToGroupDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "isEnabled") val isEnabled: Boolean = true,
    @Json(name = "areas") val areas: List<String> = emptyList(),
    @Json(name = "minPickupDistanceKm") val minPickupDistanceKm: Float = 0f,
    @Json(name = "maxPickupDistanceKm") val maxPickupDistanceKm: Float? = null,
    @Json(name = "minDropDistanceKm") val minDropDistanceKm: Float = 0f,
    @Json(name = "maxDropDistanceKm") val maxDropDistanceKm: Float? = null,
    @Json(name = "minFareRupees") val minFareRupees: Float? = null,
    @Json(name = "maxFareRupees") val maxFareRupees: Float? = null,
    @Json(name = "overrideMaxPickupDistance") val overrideMaxPickupDistance: Boolean = false,
    @Json(name = "overrideMaxDropDistance") val overrideMaxDropDistance: Boolean = false,
    @Json(name = "overrideMinFare") val overrideMinFare: Boolean = false,
    @Json(name = "overrideMaxFare") val overrideMaxFare: Boolean = false,
    @Json(name = "createdAt") val createdAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class CustomerNoGoGroupDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "isEnabled") val isEnabled: Boolean = true,
    @Json(name = "areas") val areas: List<String> = emptyList(),
    @Json(name = "preferredAction") val preferredAction: String = "REJECT",
    @Json(name = "createdAt") val createdAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class CustomerSyncStateDto(
    @Json(name = "filterConfig") val filterConfig: CustomerFilterConfigDto? = null,
    @Json(name = "goToGroups") val goToGroups: List<CustomerGoToGroupDto> = emptyList(),
    @Json(name = "noGoGroups") val noGoGroups: List<CustomerNoGoGroupDto> = emptyList(),
    @Json(name = "updatedAtEpochMs") val updatedAtEpochMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class CustomerSyncStateRequestDto(
    @Json(name = "filterConfig") val filterConfig: CustomerFilterConfigDto,
    @Json(name = "goToGroups") val goToGroups: List<CustomerGoToGroupDto>,
    @Json(name = "noGoGroups") val noGoGroups: List<CustomerNoGoGroupDto>
)

@JsonClass(generateAdapter = true)
data class CustomerRideHistoryDto(
    @Json(name = "clientRideId") val clientRideId: String,
    @Json(name = "platform") val platform: String,
    @Json(name = "dateString") val dateString: String,
    @Json(name = "timeString") val timeString: String,
    @Json(name = "fare") val fare: Float,
    @Json(name = "pickupDistance") val pickupDistance: Float,
    @Json(name = "pickupArea") val pickupArea: String,
    @Json(name = "dropDistance") val dropDistance: Float,
    @Json(name = "dropArea") val dropArea: String,
    @Json(name = "decision") val decision: String,
    @Json(name = "decisionReason") val decisionReason: String,
    @Json(name = "processingTimeMs") val processingTimeMs: Long,
    @Json(name = "timestampEpochMs") val timestampEpochMs: Long,
    @Json(name = "screenshotUrl") val screenshotUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class CustomerRideHistoryRequestDto(
    @Json(name = "entries") val entries: List<CustomerRideHistoryDto>
)

@JsonClass(generateAdapter = true)
data class CustomerRideHistorySyncResultDto(
    @Json(name = "syncedCount") val syncedCount: Int = 0
)

// --- Announcements ---
@JsonClass(generateAdapter = true)
data class AnnouncementDto(
    @Json(name = "id") val id: String,
    @Json(name = "title") val title: String,
    @Json(name = "message") val message: String,
    @Json(name = "actionText") val actionText: String? = null,
    @Json(name = "actionUrl") val actionUrl: String? = null
)
