package com.example.model

import android.os.SystemClock

enum class AccountStatus(val displayName: String) {
    PENDING("Pending Setup"),
    NO_MEMBERSHIP("No Membership"),
    PAYMENT_PENDING("Payment Pending"),
    ACTIVE("Active"),
    EXPIRED("Expired"),
    LOCKED("Locked by Admin"),
    DISABLED("Disabled")
}

enum class MembershipStatus(val displayName: String) {
    NONE("No Active Plan"),
    ACTIVE("Active"),
    EXPIRED("Expired"),
    PENDING_VERIFICATION("Verifying")
}

enum class VehicleType(val displayName: String, val iconName: String) {
    AUTO_RICKSHAW("Auto Rickshaw", "electric_rickshaw"),
    CAR("Car", "directions_car"),
    BIKE("Bike", "two_wheeler")
}

data class UserProfile(
    val userId: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null,
    val mobileNumber: String? = null,
    val vehicleType: VehicleType = VehicleType.AUTO_RICKSHAW,
    val state: String? = null,
    val adminRole: String? = null,
    val preferredPlatforms: Set<RidePlatform> = setOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA),
    val accountStatus: AccountStatus = AccountStatus.NO_MEMBERSHIP,
    val membershipStatus: MembershipStatus = MembershipStatus.NONE,
    val isLifetimeFree: Boolean = false,
    val currentPlanId: String? = null,
    val currentPlanName: String? = null,
    val activationDate: Long? = null,
    val expiryDate: Long? = null,
    val membershipSource: String? = null,
    val trialClaimed: Boolean = false,
    val trialStartedAt: Long? = null,
    val trialExpiresAt: Long? = null,
    val trialRemainingSecondsAtSync: Long? = null,
    val trialElapsedRealtimeAtSync: Long? = null,
    val deviceId: String = "DEV-SM-A536E",
    val isDeviceAuthorized: Boolean = false,
    val isAdminTestDevice: Boolean = false,
    val isAuthenticated: Boolean = false
) {
    val remainingDays: Int
        get() {
            if (isLifetimeFree) return 99999
            if (membershipSource.equals("FREE_TRIAL", ignoreCase = true)) {
                val remaining = trustedTrialRemainingSeconds() ?: return 0
                return if (remaining > 0) ((remaining + 86_399L) / 86_400L).toInt() else 0
            }
            if (membershipStatus != MembershipStatus.ACTIVE || expiryDate == null) return 0
            val diffMs = expiryDate - System.currentTimeMillis()
            return if (diffMs > 0) ((diffMs / (1000 * 60 * 60 * 24)) + 1).toInt() else 0
        }

    fun trustedTrialRemainingSeconds(nowElapsedRealtime: Long = SystemClock.elapsedRealtime()): Long? {
        if (!membershipSource.equals("FREE_TRIAL", ignoreCase = true)) return null
        val remainingAtSync = trialRemainingSecondsAtSync ?: return null
        val anchor = trialElapsedRealtimeAtSync ?: return null
        val elapsedMs = nowElapsedRealtime - anchor
        if (elapsedMs < 0L) return null
        return (remainingAtSync - (elapsedMs / 1000L)).coerceAtLeast(0L)
    }

    fun hasCompletedProfile(): Boolean {
        val nameOk = displayName.trim().isNotBlank()
        val mobileOk = !mobileNumber.isNullOrBlank() && isValidIndianMobile(mobileNumber)
        val stateOk = !state.isNullOrBlank()
        return nameOk && mobileOk && stateOk
    }

    /**
     * Only authoritative backend SUPER_ADMIN or ADMIN roles receive the
     * permanent Ride Boss Admin entitlement. SUPPORT and unknown roles
     * remain subject to normal customer access rules.
     */
    fun isAdminAccount(): Boolean =
        adminRole?.trim()?.uppercase() in setOf("SUPER_ADMIN", "ADMIN")

    /**
     * Permanent navigation rule: Admin must never be blocked by the
     * customer/driver profile-completion gate.
     */
    fun canEnterRideBossMain(): Boolean =
        hasCompletedProfile() || isAdminAccount()

    fun requiresDriverProfileCompletion(): Boolean = !canEnterRideBossMain()
}

fun normalizeIndianMobile(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    var cleaned = raw.trim().replace(" ", "").replace("-", "")
    if (cleaned.startsWith("+91")) {
        cleaned = cleaned.substring(3)
    } else if (cleaned.startsWith("91") && cleaned.length == 12) {
        cleaned = cleaned.substring(2)
    } else if (cleaned.startsWith("0") && cleaned.length == 11) {
        cleaned = cleaned.substring(1)
    }
    return cleaned
}

fun isValidIndianMobile(raw: String?): Boolean {
    val normalized = normalizeIndianMobile(raw)
    return normalized.length == 10 && normalized.all { it.isDigit() } && normalized[0] in '6'..'9'
}

