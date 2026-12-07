package com.example

import com.example.model.*
import com.example.rules.RideRuleEngine
import org.junit.Assert.*
import org.junit.Test

class GlobalFilterModeTest {
    private val engine = RideRuleEngine()

    private fun offer(
        fare: Float = 180f,
        pickup: Float? = 1f,
        drop: Float? = 6f,
        pickupArea: String = "Old City",
        destination: String = "Hitech City",
        extra: Float? = null
    ) = RideRuleInput(
        platform = RidePlatform.RAPIDO,
        fareInRupees = fare,
        pickupDistanceKm = pickup,
        pickupArea = pickupArea,
        dropDistanceKm = drop,
        dropArea = destination,
        extraAmountInRupees = extra
    )

    private fun mainConfig(mode: FilterMode) = RideFilterConfig(
        filterMode = mode,
        isMainFilterEnabled = true,
        fareFilterConfig = FareFilterConfig(minFareRupees = 100f),
        distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 8f),
        additionalNormalFilters = emptyList(),
        extraAmountFilters = emptyList()
    )

    @Test
    fun fareOnlyChecksFareAndDoesNotRequirePickupOrDropDistances() {
        val config = mainConfig(FilterMode.FARE)
        val ride = offer(fare = 150f, pickup = null, drop = null)

        assertFalse(RideRuleEngine.isLiveOfferIncomplete(ride, config))
        val result = engine.evaluateRide(ride, config)

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun distanceOnlyChecksPickupAndDropAndDoesNotRequireFare() {
        val config = mainConfig(FilterMode.DISTANCE)
        val ride = offer(fare = 0f, pickup = 1f, drop = 7f)

        assertFalse(RideRuleEngine.isLiveOfferIncomplete(ride, config))
        val result = engine.evaluateRide(ride, config)

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun bothRequiresFarePickupAndDropCriteria() {
        val config = mainConfig(FilterMode.BOTH)

        val lowFare = engine.evaluateRide(offer(fare = 90f), config)
        assertNotEquals(RuleDecision.ACCEPT, lowFare.decision)
        assertTrue(lowFare.reason.contains("below minimum"))

        val farPickup = engine.evaluateRide(offer(fare = 150f, pickup = 2.5f), config)
        assertNotEquals(RuleDecision.ACCEPT, farPickup.decision)
        assertTrue(farPickup.reason.contains("exceeds maximum"))
    }

    @Test
    fun selectedModeAppliesToAllEnabledMultipleFiltersWithoutChangingTheirValues() {
        val rules = (2..6).map { number ->
            DynamicFilterRule(
                id = "filter-$number",
                enabled = true,
                minimumRupees = 120f,
                maxPickupKm = 0.5f,
                maxDropKm = 3f
            )
        }
        val ride = offer(fare = 150f, pickup = 4f, drop = 6f)

        val fareOnly = RideRuleEngine().evaluateRide(
            ride,
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                isMainFilterEnabled = false,
                additionalNormalFilters = rules,
                extraAmountFilters = emptyList()
            )
        )
        assertEquals(RuleDecision.ACCEPT, fareOnly.decision)
        assertTrue(rules.all { it.minimumRupees == 120f && it.maxPickupKm == 0.5f && it.maxDropKm == 3f })

        val distanceOnly = RideRuleEngine().evaluateRide(
            offer(fare = 50f, pickup = 0.4f, drop = 2f),
            RideFilterConfig(
                filterMode = FilterMode.DISTANCE,
                isMainFilterEnabled = false,
                additionalNormalFilters = rules,
                extraAmountFilters = emptyList()
            )
        )
        assertEquals(RuleDecision.ACCEPT, distanceOnly.decision)
    }

    @Test
    fun extraAmountFiltersUseFareOnlyWhenFareCriteriaAreSelected() {
        val extra = listOf(DynamicFilterRule("extra-1", true, 30f, 0.5f, 2f))
        val config = RideFilterConfig(
            filterMode = FilterMode.FARE,
            isMainFilterEnabled = false,
            additionalNormalFilters = emptyList(),
            extraAmountFilters = extra
        )

        val noVerifiedHeader = engine.evaluateRide(offer(extra = null, pickup = 5f, drop = 8f), config)
        assertNotEquals(RuleDecision.ACCEPT, noVerifiedHeader.decision)

        val matchingHeader = engine.evaluateRide(offer(extra = 40f, pickup = 5f, drop = 8f), config)
        assertEquals(RuleDecision.ACCEPT, matchingHeader.decision)

        val distanceOnlyWithoutHeader = engine.evaluateRide(
            offer(extra = null, pickup = 0.4f, drop = 1.5f),
            config.copy(filterMode = FilterMode.DISTANCE)
        )
        assertNotEquals(RuleDecision.ACCEPT, distanceOnlyWithoutHeader.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", distanceOnlyWithoutHeader.appliedRule)
        assertTrue(distanceOnlyWithoutHeader.reason.contains("No verified +₹ extra"))

        // Distance Only ignores the minimum extra amount threshold but still requires
        // a verified +₹ header so an Extra Filter never qualifies an ordinary offer.
        val distanceOnlyWithHeader = engine.evaluateRide(
            offer(extra = 10f, pickup = 0.4f, drop = 1.5f),
            config.copy(filterMode = FilterMode.DISTANCE)
        )
        assertEquals(RuleDecision.ACCEPT, distanceOnlyWithHeader.decision)
    }

    @Test
    fun goToCustomOverridesFollowTheGlobalModeWhileNoGoRemainsAuthoritative() {
        val custom = GoToGroup(
            id = "custom", name = "Work", areas = listOf("Hitech City"),
            overrideMinFare = true, minFareRupees = 100f,
            overrideMaxPickupDistance = true, maxPickupDistanceKm = 0.5f
        )
        val ride = offer(fare = 150f, pickup = 1f, drop = 6f)

        val fareOnly = engine.evaluateRide(ride, mainConfig(FilterMode.FARE), goToGroups = listOf(custom))
        assertEquals(RuleDecision.ACCEPT, fareOnly.decision)
        assertEquals("GO_TO_CUSTOM_ACCEPT_RULE", fareOnly.appliedRule)

        val distanceOnly = engine.evaluateRide(ride, mainConfig(FilterMode.DISTANCE), goToGroups = listOf(custom))
        assertNotEquals(RuleDecision.ACCEPT, distanceOnly.decision)
        assertEquals("GO_TO_DISTANCE_MISMATCH_RULE", distanceOnly.appliedRule)

        val blocked = NoGoGroup("blocked", "Blocked", areas = listOf("Hitech City"))
        listOf(FilterMode.FARE, FilterMode.DISTANCE, FilterMode.BOTH).forEach { mode ->
            val result = engine.evaluateRide(ride, mainConfig(mode), noGoAreas = listOf(blocked))
            assertEquals("NO_GO_AREA_RULE", result.appliedRule)
            assertNotEquals(RuleDecision.ACCEPT, result.decision)
        }
    }

    @Test
    fun legacySmartDrivoModeValuesCannotOverrideGlobalFilterMode() {
        val oldModes = listOf(
            ExclusiveSmartFilterMode.FARE_MATCH,
            ExclusiveSmartFilterMode.DISTANCE_MATCH,
            ExclusiveSmartFilterMode.KM_EARNINGS,
            ExclusiveSmartFilterMode.MINIMUM_HOURLY
        )
        oldModes.forEach { oldMode ->
            val config = mainConfig(FilterMode.FARE).copy(
                exclusiveSmartFilterMode = oldMode,
                fareMatchMinFareRupees = 500f,
                distanceMatchMaxPickupKm = 0.1f,
                kmEarningsSets = listOf(KmEarningsSet("old", true, 0.1f, 0.2f, 999f)),
                minHourlyRupeesPerHour = 999f,
                minHourlyMaxPickupKm = 0.1f
            )
            val result = engine.evaluateRide(offer(fare = 150f, pickup = 5f, drop = 7f), config)
            assertEquals(oldMode.name, RuleDecision.ACCEPT, result.decision)
        }
    }

    @Test
    fun filtersWithOnlyIgnoredCriteriaCannotBecomePassAllRules() {
        val distanceOnlyRule = DynamicFilterRule("distance-only", true, null, 0.5f, 2f)
        val fareOnlyRule = DynamicFilterRule("fare-only", true, 120f, null, null)

        val fareMode = engine.evaluateRide(
            offer(fare = 150f, pickup = 4f, drop = 6f),
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                isMainFilterEnabled = false,
                isAutoDeclineBadRidesEnabled = true,
                additionalNormalFilters = listOf(distanceOnlyRule),
                extraAmountFilters = emptyList()
            )
        )
        assertEquals(RuleDecision.IGNORE, fareMode.decision)
        assertEquals("NO_ACTIVE_GLOBAL_FILTER_CRITERIA_RULE", fareMode.appliedRule)
        assertTrue(fareMode.reason.contains("offer left untouched"))

        val distanceMode = engine.evaluateRide(
            offer(fare = 150f, pickup = 0.4f, drop = 1.5f),
            RideFilterConfig(
                filterMode = FilterMode.DISTANCE,
                isMainFilterEnabled = false,
                isAutoDeclineBadRidesEnabled = true,
                additionalNormalFilters = listOf(fareOnlyRule),
                extraAmountFilters = emptyList()
            )
        )
        assertEquals(RuleDecision.IGNORE, distanceMode.decision)
        assertEquals("NO_ACTIVE_GLOBAL_FILTER_CRITERIA_RULE", distanceMode.appliedRule)
        assertTrue(distanceMode.reason.contains("offer left untouched"))
    }

    @Test
    fun mainMaximumFareIsAppliedOnlyWhenFareCriteriaAreSelected() {
        val fareBounded = mainConfig(FilterMode.FARE).copy(
            fareFilterConfig = FareFilterConfig(100f, 200f)
        )
        val tooExpensive = engine.evaluateRide(offer(fare = 220f), fareBounded)
        assertNotEquals(RuleDecision.ACCEPT, tooExpensive.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", tooExpensive.appliedRule)
        assertTrue(tooExpensive.reason.contains("exceeds maximum"))

        val distanceOnly = engine.evaluateRide(
            offer(fare = 220f),
            fareBounded.copy(filterMode = FilterMode.DISTANCE)
        )
        assertEquals(RuleDecision.ACCEPT, distanceOnly.decision)
    }

    @Test
    fun quickRandomKeepsItsDedicatedPickupLimitAndAreaPrecedence() {
        val config = mainConfig(FilterMode.FARE).copy(
            isFastestModeEnabled = true,
            fastestModeMaxPickupDistanceKm = 2f
        )
        val far = engine.evaluateRide(offer(fare = 20f, pickup = 3f, drop = null), config)
        assertEquals("FASTEST_MODE_MAX_PICKUP_RULE", far.appliedRule)
        assertNotEquals(RuleDecision.ACCEPT, far.decision)

        val blocked = NoGoGroup("blocked", "Blocked", areas = listOf("Hitech City"))
        val noGo = engine.evaluateRide(
            offer(fare = 20f, pickup = 1f, drop = 3f), config, noGoAreas = listOf(blocked)
        )
        assertEquals("NO_GO_AREA_RULE", noGo.appliedRule)
    }
}
