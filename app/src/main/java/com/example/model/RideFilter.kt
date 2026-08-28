package com.example.model

enum class OutOfRangeAction(val displayName: String, val description: String) {
    REJECT("Reject", "Automatically decline the ride request"),
    SKIP("Skip", "Pass on the ride request without penalizing response"),
    IGNORE("Ignore", "Do not take any automated action on the request")
}

enum class RuleScope(val displayName: String) {
    SAME_FOR_ALL("Use Same Rules for All Platforms"),
    PER_PLATFORM("Different Rules for Each Platform")
}

data class DistanceFilterConfig(
    val isEnabled: Boolean = true,
    val minPickupDistanceKm: Float = 0f,
    val maxPickupDistanceKm: Float = 5.0f,
    val minDropDistanceKm: Float = 1.0f,
    val maxDropDistanceKm: Float = 25.0f
)

data class FareFilterConfig(
    val isEnabled: Boolean = false,
    val minFareRupees: Float = 100f,
    val isMaxFareEnabled: Boolean = false,
    val maxFareRupees: Float = 1000f,
    val outOfRangeAction: OutOfRangeAction = OutOfRangeAction.REJECT
)

data class RideFilterConfig(
    val globalDistanceConfig: DistanceFilterConfig = DistanceFilterConfig(),
    val fareFilterConfig: FareFilterConfig = FareFilterConfig(),
    val outOfRangeAction: OutOfRangeAction = OutOfRangeAction.REJECT,
    val ruleScope: RuleScope = RuleScope.SAME_FOR_ALL,
    val rapidoEnabled: Boolean = true,
    val uberEnabled: Boolean = true,
    val olaEnabled: Boolean = true,
    val rapidoDistanceConfig: DistanceFilterConfig = DistanceFilterConfig(),
    val uberDistanceConfig: DistanceFilterConfig = DistanceFilterConfig(),
    val olaDistanceConfig: DistanceFilterConfig = DistanceFilterConfig()
)

