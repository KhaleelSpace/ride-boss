package com.example.model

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
    val preferredPlatforms: Set<RidePlatform> = setOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA),
    val accountStatus: AccountStatus = AccountStatus.NO_MEMBERSHIP,
    val membershipStatus: MembershipStatus = MembershipStatus.NONE,
    val isLifetimeFree: Boolean = false,
    val currentPlanId: String? = null,
    val currentPlanName: String? = null,
    val activationDate: Long? = null,
    val expiryDate: Long? = null,
    val deviceId: String = "DEV-SM-A536E",
    val isDeviceAuthorized: Boolean = false,
    val isAuthenticated: Boolean = false
) {
    val remainingDays: Int
        get() {
            if (isLifetimeFree) return 99999
            if (membershipStatus != MembershipStatus.ACTIVE || expiryDate == null) return 0
            val diffMs = expiryDate - System.currentTimeMillis()
            return if (diffMs > 0) ((diffMs / (1000 * 60 * 60 * 24)) + 1).toInt() else 0
        }
}

