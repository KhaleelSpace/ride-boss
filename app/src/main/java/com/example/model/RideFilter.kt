package com.example.model

enum class FilterMode(val displayName: String) {
    FARE("Fare"),
    DISTANCE("Distance"),
    BOTH("Both")
}

/** Selects exactly one live Rapido home-filter family. Pausing never changes saved rows. */
enum class RideFilterFamilyMode {
    STANDARD,
    TIME_BASED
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
    // Global mode selects fare, distance, or both across every enabled Main/Multiple/Extra filter.
    // It is persisted using the existing filter_mode_setting key and backup field.
    val filterMode: FilterMode = FilterMode.BOTH,
    // Filter 1 / Main Filter.
    val isMainFilterEnabled: Boolean = true,
    val fareFilterConfig: FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
    val distanceFilterConfig: DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.7f, maxDropDistanceKm = 6.0f),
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
    val hasSavedMaxDropDistance: Boolean = false,
    // Independent alternate filters. Kept at the end for constructor compatibility.
    val isFilter2Enabled: Boolean = false,
    val filter2FareFilterConfig: FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
    val filter2DistanceFilterConfig: DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.7f, maxDropDistanceKm = 6.0f),
    val isFilter3Enabled: Boolean = false,
    val filter3FareFilterConfig: FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
    val filter3DistanceFilterConfig: DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.7f, maxDropDistanceKm = 6.0f),
    val isFilter4Enabled: Boolean = false,
    val filter4FareFilterConfig: FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
    val filter4DistanceFilterConfig: DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.7f, maxDropDistanceKm = 6.0f),
    val isFilter5Enabled: Boolean = false,
    val filter5FareFilterConfig: FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
    val filter5DistanceFilterConfig: DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.7f, maxDropDistanceKm = 6.0f),
    val isFilter6Enabled: Boolean = false,
    val filter6FareFilterConfig: FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
    val filter6DistanceFilterConfig: DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.7f, maxDropDistanceKm = 6.0f),
    // Dedicated Fastest Mode pickup limit. Kept separate so Filters 1–6 remain independent.
    val fastestModeMaxPickupDistanceKm: Float? = 3.0f,
    // Independent, safe-by-default choice for 1 Stop / 2 Stops / higher-stop offers.
    val isMultiStopOrdersEnabled: Boolean = false,
    // null = legacy settings not yet migrated; an explicit empty list means no extra rules.
    val additionalNormalFilters: List<DynamicFilterRule>? = null,
    val extraAmountFilters: List<DynamicFilterRule> = emptyList(),
    // Independent group-wide effective gates. Defaults ON to preserve all existing drivers' rules.
    // Individual rule toggles, values, IDs and order are never modified by these flags.
    val multipleFiltersMasterEnabled: Boolean = true,
    val extraFiltersMasterEnabled: Boolean = true,
    // Area masters gate effective matching only; stored area groups are not modified.
    val goToGroupsMasterEnabled: Boolean = true,
    val noGoGroupsMasterEnabled: Boolean = true,
    // Independent manual choice mode. OFF preserves all established auto-accept rules.
    val pickupRejectGuardEnabled: Boolean = false,
    val pickupRejectGuardMaxPickupKm: Float = 0.6f,
    // Independent driver Flex Filter alternative. Defaults OFF and requires all three criteria.
    // Area groups, Main/Multiple/Extra and Quick Random are ignored only while enabled.
    val adminFlexFilterEnabled: Boolean = false,
    val adminFlexMinFareRupees: Float = 80f,
    val adminFlexMaxPickupKm: Float = 0.7f,
    val adminFlexMaxDropKm: Float = 6.0f,
    // Explicit driver-configured pickup exclusions. Disabled by default.
    val adminPickupRejectEnabled: Boolean = false,
    val adminPickupBlockedLocations: List<String> = emptyList(),
    // Retained only to decode and round-trip older backups; these modes are no longer exposed or evaluated.
    val exclusiveSmartFilterMode: ExclusiveSmartFilterMode = ExclusiveSmartFilterMode.STANDARD,
    val kmEarningsSets: List<KmEarningsSet> = emptyList(),
    val minHourlyRupeesPerHour: Float? = null,
    val minHourlyMaxPickupKm: Float? = null,
    val fareMatchMinFareRupees: Float? = null,
    val fareMatchMaxFareRupees: Float? = null,
    val distanceMatchMaxPickupKm: Float? = null,
    val distanceMatchMaxDropKm: Float? = null,
    // Rapido-only ETA thresholds. Null means that criterion is not configured.
    val isEtaFilterEnabled: Boolean = false,
    val maxPickupEtaMinutes: Int? = null,
    val maxDropEtaMinutes: Int? = null,
    val maxTotalRideEtaMinutes: Int? = null,
    // Independent Rapido offer-quality gate. Defaults OFF.
    val isSmartOrderAcceptEnabled: Boolean = false,
    // Up to ten Time-Based rules; their saved switches are independent of the active family pause.
    val timeBasedFiltersMasterEnabled: Boolean = false,
    val timeBasedFilters: List<TimeBasedOrderFilter> = emptyList(),
    // STANDARD is the backward-compatible default; a missing stored value may migrate from the old TBF master.
    val activeRideFilterFamilyMode: RideFilterFamilyMode = RideFilterFamilyMode.STANDARD
) {
    fun effectiveNormalFilters(): List<DynamicFilterRule> =
        additionalNormalFilters ?: DynamicFilterRules.fromLegacy(this)
}


