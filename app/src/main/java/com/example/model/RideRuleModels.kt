package com.example.model

enum class RuleDecision(val displayName: String) {
    ACCEPT("Accept"),
    REJECT("Reject"),
    SKIP("Skip"),
    IGNORE("Ignore")
}

enum class AcceptState {
    ACCEPT_ATTEMPTED,
    PENDING_CONFIRMATION,
    ACCEPT_CONFIRMED,
    ACCEPT_FAILED,
    TAKEN_BY_ANOTHER,
    DRIVER_REVIEW_REQUIRED,
    IGNORED
}

data class RideRuleInput(
    val platform: RidePlatform,
    val fareInRupees: Float,
    val pickupDistanceKm: Float? = null,
    val pickupArea: String = "",
    val dropDistanceKm: Float? = null,
    val dropArea: String = "",
    val bookingId: String? = null,
    val detectedTimestamp: Long = System.currentTimeMillis(),
    val baseFareInRupees: Float? = null,
    val tipFareInRupees: Float? = null,
    // ONLY the supplemental +₹ amount in the verified Rapido offer fare header.
    val extraAmountInRupees: Float? = null,
    val isBundleOrder: Boolean = false,
    val isMultiStopOrder: Boolean = false
)

data class RideRuleResult(
    val decision: RuleDecision,
    val reason: String,
    val appliedRule: String,
    val processingTimeMs: Long = 0L,
    val matchedArea: String? = null,
    val matchedWord: String? = null
)

data class RidePeriodStats(
    val ridesDetected: Int = 0,
    val accepted: Int = 0,
    val filtered: Int = 0,
    val notConfirmed: Int = 0,
    val skipped: Int = 0,
    // Legacy/internal counters kept for compatibility with diagnostics.
    val rejected: Int = 0,
    val ignored: Int = 0,
    val areaFiltered: Int = 0,
    val missed: Int = 0,
    val allOrders: Int = 0,
    val acceptanceRatePercent: Float = 0f,
    val totalAcceptedFareRupees: Float = 0f
) {
    val hasData: Boolean
        get() = ridesDetected > 0
}

data class WeeklySummaryData(
    val ridesDetected: Int = 0,
    val accepted: Int = 0,
    val filtered: Int = 0,
    val notConfirmed: Int = 0,
    val skipped: Int = 0,
    // Legacy/internal counters kept for compatibility with diagnostics.
    val rejected: Int = 0,
    val ignored: Int = 0,
    val areaFiltered: Int = 0,
    val missed: Int = 0,
    val acceptanceRatePercent: Float = 0f,
    val totalAcceptedFareRupees: Float = 0f
)

data class RideDashboardStats(
    val todayStats: RidePeriodStats = RidePeriodStats(),
    val weekStats: RidePeriodStats = RidePeriodStats(),
    val totalHistoryCount: Int = 0
)
