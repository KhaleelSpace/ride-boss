package com.example.model

enum class FilterMode(val displayName: String) {
    FARE("Fare"),
    DISTANCE("Distance"),
    BOTH("Both")
}

enum class OutOfRangeAction(val displayName: String, val description: String) {
    REJECT("Reject", "Automatically decline the ride request"),
    SKIP("Skip", "Pass on the ride request without penalizing response"),
    IGNORE("Ignore", "Do not take any automated action on the request")
}

enum class RuleScope(val displayName: String) {
    SAME_FOR_ALL("Use Same Rules for All Platforms"),
    PER_PLATFORM("Different Rules for Each Platform")
}

data class FareFilterConfig(
    val minFareRupees: Float? = null,
    val maxFareRupees: Float? = null
)

data class DistanceFilterConfig(
    val maxPickupDistanceKm: Float? = null,
    val maxDropDistanceKm: Float? = null
)

data class RideFilterConfig(
    val filterMode: FilterMode = FilterMode.BOTH,
    val fareFilterConfig: FareFilterConfig = FareFilterConfig(minFareRupees = 70f, maxFareRupees = 999f),
    val distanceFilterConfig: DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 3.0f, maxDropDistanceKm = 15.0f),
    val isFastestModeEnabled: Boolean = false,
    // Legacy storage/property name retained for compatibility: this powers the Bad Ride Alert toggle.
    val isAutoRejectBadOrdersEnabled: Boolean = false,
    // Separate action toggle: when enabled, Ride Boss may automatically reject a failing Rapido offer.
    val isAutoDeclineBadRidesEnabled: Boolean = false,
    // OFF preserves the current behavior: Rapido Bundle Orders are ignored.
    // ON sends Bundle Orders through the same Filters and Area Preferences pipeline.
    val isBundleOrdersEnabled: Boolean = false,
    val rapidoEnabled: Boolean = true,
    val uberEnabled: Boolean = true, // Live automation gated by UberAdapter.IS_EXPERIMENTAL_LIVE_ENABLED for MVP
    val olaEnabled: Boolean = true, // Live automation gated by OlaAdapter.IS_EXPERIMENTAL_LIVE_ENABLED for MVP
    val autoAcceptEnabled: Boolean = true,
    // Tracks whether distance values came from saved driver preferences.
    // This lets the Filters UI show new defaults without overwriting existing custom values.
    val hasSavedMaxPickupDistance: Boolean = false,
    val hasSavedMaxDropDistance: Boolean = false
)
