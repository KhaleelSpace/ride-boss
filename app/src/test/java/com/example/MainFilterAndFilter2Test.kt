package com.example

import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.rules.RideRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MainFilterAndFilter2Test {

    private val engine = RideRuleEngine()

    @Test
    fun mainFilter_accepts_whenFilter2IsOff() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 100f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1f, maxDropDistanceKm = 6f),
            isFilter2Enabled = false
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 0.5f, drop = 5f),
            filterConfig = config
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Main Filter"))
    }

    @Test
    fun filter2_accepts_immediately_whenMainFilterFails() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 100f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.5f, maxDropDistanceKm = 5f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.5f, maxDropDistanceKm = 10f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 1f, drop = 8f),
            filterConfig = config
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_2_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Filter 2"))
    }

    @Test
    fun neitherFilterMatching_remainsFilteredWithoutExtraAcceptPath() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 100f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.5f, maxDropDistanceKm = 5f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 150f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.7f, maxDropDistanceKm = 6f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 90f, pickup = 1f, drop = 8f),
            filterConfig = config
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("MAIN_OR_FILTER2_NO_MATCH_RULE", result.appliedRule)
    }

    @Test
    fun noGoStillBlocks_evenWhenFilter2WouldMatch() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 200f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.5f, maxDropDistanceKm = 3f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Blocked Road"),
            filterConfig = config,
            noGoAreas = listOf(
                NoGoGroup(
                    id = "ng-1",
                    name = "Danger",
                    isEnabled = true,
                    areas = listOf("Blocked Road")
                )
            )
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
    }

    @Test
    fun goToMismatchStillBlocks_beforeEitherFilter() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 200f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.5f, maxDropDistanceKm = 3f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Other Place"),
            filterConfig = config,
            goToGroups = listOf(
                GoToGroup(
                    id = "g-1",
                    name = "Home",
                    isEnabled = true,
                    areas = listOf("Home Land")
                )
            )
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("GO_TO_AREA_MISMATCH_RULE", result.appliedRule)
    }

    @Test
    fun sharedGlobalMode_appliesToBothFilters() {
        val config = RideFilterConfig(
            filterMode = FilterMode.FARE,
            fareFilterConfig = FareFilterConfig(minFareRupees = 100f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.2f, maxDropDistanceKm = 1f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.2f, maxDropDistanceKm = 1f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 90f, pickup = 9f, drop = 30f),
            filterConfig = config
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_2_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun fastestMode_keepsExistingPickupOnlyPriority() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1f, maxDropDistanceKm = 1f),
            isFilter2Enabled = true,
            isFastestModeEnabled = true
        )

        val result = engine.evaluateRide(
            input = ride(fare = 10f, pickup = 0.5f, drop = 50f, dropArea = "Blocked Road"),
            filterConfig = config,
            noGoAreas = listOf(
                NoGoGroup(id = "ng-1", name = "Danger", areas = listOf("Blocked Road"))
            )
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FASTEST_MODE_RULE", result.appliedRule)
    }


    @Test
    fun noGoDisabled_matchDoesNotBlockRide() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Blocked Road"),
            filterConfig = config,
            noGoAreas = listOf(
                NoGoGroup(
                    id = "ng-off",
                    name = "Danger",
                    isEnabled = false,
                    areas = listOf("Blocked Road")
                )
            )
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun noGoOverridesGoToHomeAndFilter2() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 500f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.2f, maxDropDistanceKm = 1f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Central Zone"),
            filterConfig = config,
            noGoAreas = listOf(
                NoGoGroup(
                    id = "ng-1",
                    name = "Danger",
                    isEnabled = true,
                    areas = listOf("Central Zone")
                )
            ),
            goToGroups = listOf(
                GoToGroup(
                    id = "g-home",
                    name = "Home Group",
                    isEnabled = true,
                    areas = listOf("Central Zone")
                )
            )
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
    }

    @Test
    fun goToDisabled_isIgnored() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Other Place"),
            filterConfig = config,
            goToGroups = listOf(
                GoToGroup(
                    id = "g-off",
                    name = "Disabled GO TO",
                    isEnabled = false,
                    areas = listOf("Different Place")
                )
            )
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun goToHomeSettings_mainFilterMatch_accepts() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 100f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1f, maxDropDistanceKm = 6f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 200f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.3f, maxDropDistanceKm = 2f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 0.5f, drop = 5f, dropArea = "Home Land"),
            filterConfig = config,
            goToGroups = listOf(
                GoToGroup(
                    id = "g-home",
                    name = "Home",
                    isEnabled = true,
                    areas = listOf("Home Land")
                )
            )
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Home Settings"))
        assertTrue(result.reason.contains("Main Filter"))
    }

    @Test
    fun goToHomeSettings_filter2Match_accepts() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 200f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.3f, maxDropDistanceKm = 2f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f)
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Home Land"),
            filterConfig = config,
            goToGroups = listOf(
                GoToGroup(
                    id = "g-home",
                    name = "Home",
                    isEnabled = true,
                    areas = listOf("Home Land")
                )
            )
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_FILTER_2_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Home Settings"))
        assertTrue(result.reason.contains("Filter 2"))
    }

    @Test
    fun goToCustomSettings_passesUsingGlobalMode() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 500f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.2f, maxDropDistanceKm = 1f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 400f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.3f, maxDropDistanceKm = 2f)
        )

        val custom = GoToGroup(
            id = "g-custom",
            name = "Custom",
            isEnabled = true,
            areas = listOf("Custom Land"),
            minFareRupees = 100f,
            maxFareRupees = 200f,
            maxPickupDistanceKm = 1.5f,
            maxDropDistanceKm = 8f,
            overrideMinFare = true,
            overrideMaxFare = true,
            overrideMaxPickupDistance = true,
            overrideMaxDropDistance = true
        )

        val result = engine.evaluateRide(
            input = ride(fare = 150f, pickup = 1f, drop = 6f, dropArea = "Custom Land"),
            filterConfig = config,
            goToGroups = listOf(custom)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_CUSTOM_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Custom Area Settings"))
    }

    @Test
    fun goToCustomSettings_failureCannotBeRescuedByFilter2() {
        val config = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = null),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 50f, maxFareRupees = null),
            filter2DistanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 5f, maxDropDistanceKm = 20f)
        )

        val custom = GoToGroup(
            id = "g-custom",
            name = "Custom",
            isEnabled = true,
            areas = listOf("Custom Land"),
            minFareRupees = 200f,
            maxPickupDistanceKm = 1f,
            maxDropDistanceKm = 6f,
            overrideMinFare = true,
            overrideMaxPickupDistance = true,
            overrideMaxDropDistance = true
        )

        val result = engine.evaluateRide(
            input = ride(fare = 120f, pickup = 0.5f, drop = 5f, dropArea = "Custom Land"),
            filterConfig = config,
            goToGroups = listOf(custom)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("MIN_FARE_FILTER_RULE", result.appliedRule)
        assertTrue(result.reason.contains("GO TO Custom"))
    }

    @Test
    fun goToCustomMaxFare_remainsBackwardCompatible() {
        val config = RideFilterConfig(
            filterMode = FilterMode.FARE,
            fareFilterConfig = FareFilterConfig(minFareRupees = 50f, maxFareRupees = null),
            isFilter2Enabled = true,
            filter2FareFilterConfig = FareFilterConfig(minFareRupees = 50f, maxFareRupees = null)
        )

        val legacyCustom = GoToGroup(
            id = "g-max-fare",
            name = "Legacy Max Fare",
            isEnabled = true,
            areas = listOf("Legacy Zone"),
            maxFareRupees = 150f,
            overrideMaxFare = true
        )

        val result = engine.evaluateRide(
            input = ride(fare = 180f, pickup = 0.5f, drop = 5f, dropArea = "Legacy Zone"),
            filterConfig = config,
            goToGroups = listOf(legacyCustom)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("MAX_FARE_FILTER_RULE", result.appliedRule)
    }

    private fun ride(
        fare: Float,
        pickup: Float?,
        drop: Float?,
        dropArea: String = ""
    ) = RideRuleInput(
        platform = RidePlatform.RAPIDO,
        fareInRupees = fare,
        pickupDistanceKm = pickup,
        dropDistanceKm = drop,
        dropArea = dropArea
    )
}
