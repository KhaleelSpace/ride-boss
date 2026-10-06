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
