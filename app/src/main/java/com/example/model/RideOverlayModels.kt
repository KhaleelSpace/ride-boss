package com.example.model

/**
 * Data structure representing an active ride popup card overlay.
 * Conforms to Material 3 UI specifications:
 * - Displays Fare, Pickup Distance, Drop Distance, Pickup & Drop Area
 * - ROI (Fare/Km) metric
 * - Rule decision & reason
 * - Auto-dismiss countdown (default 5 minutes)
 * - Safe close 'X' / action dismissal
 */
data class RidePopupData(
    val bookingId: String,
    val platform: RidePlatform,
    val fareInRupees: Float,
    val pickupDistanceKm: Float,
    val dropDistanceKm: Float,
    val pickupArea: String,
    val dropArea: String,
    val decision: RuleDecision,
    val decisionReason: String,
    val appliedRule: String,
    val matchedArea: String? = null,
    val createdTimestamp: Long = System.currentTimeMillis(),
    val autoDismissSeconds: Int = 300,
    val baseFareInRupees: Float? = null,
    val tipFareInRupees: Float? = null,
    val isMockSimulation: Boolean = false,
    val requiresDriverConfirmation: Boolean = false,
    val automationReminder: String? = null
) {
    val totalDistanceKm: Float
        get() = (pickupDistanceKm + dropDistanceKm).coerceAtLeast(0.1f)

    val dropTimeMinutes: Int?
        get() = if (
            platform == RidePlatform.RAPIDO &&
            dropDistanceKm.isFinite() &&
            dropDistanceKm > 0f
        ) TimeBasedDropTimeEstimator.estimateMinutes(dropDistanceKm) else null

    val farePerKm: Float
        get() = if (totalDistanceKm > 0f) fareInRupees / totalDistanceKm else 0f

    val expiresAtTimestamp: Long
        get() = createdTimestamp + (autoDismissSeconds * 1000L)

    fun getRemainingSeconds(currentTimeMs: Long = System.currentTimeMillis()): Int {
        val remainingMs = expiresAtTimestamp - currentTimeMs
        return ((remainingMs + 999) / 1000).toInt().coerceAtLeast(0)
    }

    val isExpired: Boolean
        get() = System.currentTimeMillis() >= expiresAtTimestamp
}

sealed class OverlayAction {
    data class Accept(val bookingId: String) : OverlayAction()
    data class Reject(val bookingId: String) : OverlayAction()
    data class Dismiss(val bookingId: String) : OverlayAction()
}
