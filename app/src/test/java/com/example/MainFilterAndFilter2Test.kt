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
    fun mainOnlyOn_match_accepts() {
        val result = evaluate(
            config(
                main = true,
                filter2 = false,
                filter3 = false,
                mainFare = 100f,
                mainPickup = 1f,
                mainDrop = 6f
            ),
            ride(fare = 120f, pickup = 0.5f, drop = 5f)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Main Filter"))
    }

    @Test
    fun mainOnlyOn_fail_isNotAccepted() {
        val result = evaluate(
            config(
                main = true,
                filter2 = false,
                filter3 = false,
                mainFare = 100f,
                mainPickup = 0.5f,
                mainDrop = 4f
            ),
            ride(fare = 90f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.appliedRule)
    }

    @Test
    fun filter2OnlyOn_match_accepts() {
        val result = evaluate(
            config(
                main = false,
                filter2 = true,
                filter3 = false,
                filter2Fare = 80f,
                filter2Pickup = 1.5f,
                filter2Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_2_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun filter3OnlyOn_match_accepts() {
        val result = evaluate(
            config(
                main = false,
                filter2 = false,
                filter3 = true,
                filter3Fare = 90f,
                filter3Pickup = 2f,
                filter3Drop = 12f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_3_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun mainFail_filter2Match_accepts() {
        val result = evaluate(
            config(
                main = true,
                filter2 = true,
                filter3 = false,
                mainFare = 200f,
                mainPickup = 0.3f,
                mainDrop = 2f,
                filter2Fare = 80f,
                filter2Pickup = 2f,
                filter2Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_2_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun mainFail_filter3Match_accepts() {
        val result = evaluate(
            config(
                main = true,
                filter2 = false,
                filter3 = true,
                mainFare = 200f,
                mainPickup = 0.3f,
                mainDrop = 2f,
                filter3Fare = 80f,
                filter3Pickup = 2f,
                filter3Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_3_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun filter2Fail_filter3Match_accepts() {
        val result = evaluate(
            config(
                main = false,
                filter2 = true,
                filter3 = true,
                filter2Fare = 150f,
                filter2Pickup = 0.5f,
                filter2Drop = 5f,
                filter3Fare = 80f,
                filter3Pickup = 2f,
                filter3Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_3_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun allThreeOn_anyOneMatch_accepts() {
        val result = evaluate(
            config(
                main = true,
                filter2 = true,
                filter3 = true,
                mainFare = 200f,
                mainPickup = 0.3f,
                mainDrop = 2f,
                filter2Fare = 150f,
                filter2Pickup = 0.5f,
                filter2Drop = 5f,
                filter3Fare = 80f,
                filter3Pickup = 2f,
                filter3Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_3_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun disabledFilter_isIgnored() {
        val result = evaluate(
            config(
                main = true,
                filter2 = false,
                filter3 = false,
                mainFare = 200f,
                mainPickup = 0.3f,
                mainDrop = 2f,
                filter2Fare = 1f,
                filter2Pickup = 99f,
                filter2Drop = 99f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.appliedRule)
    }

    @Test
    fun allThreeOff_doesNotAcceptEverything() {
        val result = evaluate(
            config(main = false, filter2 = false, filter3 = false),
            ride(fare = 999f, pickup = 0.1f, drop = 0.1f)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_HOME_FILTERS_ENABLED_RULE", result.appliedRule)
        assertEquals("Turn on at least one filter", result.reason)
    }

    @Test
    fun legacyGlobalMode_isNeutralized_allCriteriaStillApply() {
        val cfg = config(
            main = true,
            filter2 = false,
            filter3 = false,
            mainFare = 80f,
            mainPickup = 0.5f,
            mainDrop = 4f
        ).copy(filterMode = FilterMode.FARE)

        val result = evaluate(
            cfg,
            ride(fare = 120f, pickup = 2f, drop = 8f)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Pickup"))
    }

    @Test
    fun goToHomeSettings_mainFilterMatch_accepts() {
        val result = evaluate(
            config(
                main = true,
                filter2 = true,
                filter3 = true,
                mainFare = 100f,
                mainPickup = 1f,
                mainDrop = 6f,
                filter2Fare = 200f,
                filter2Pickup = 0.3f,
                filter2Drop = 2f,
                filter3Fare = 300f,
                filter3Pickup = 0.2f,
                filter3Drop = 1f
            ),
            ride(fare = 120f, pickup = 0.5f, drop = 5f, dropArea = "Home Land"),
            goTo = listOf(homeGroup())
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Home Settings"))
        assertTrue(result.reason.contains("Main Filter"))
    }

    @Test
    fun goToHomeSettings_filter2Match_accepts() {
        val result = evaluate(
            config(
                main = true,
                filter2 = true,
                filter3 = false,
                mainFare = 200f,
                mainPickup = 0.3f,
                mainDrop = 2f,
                filter2Fare = 80f,
                filter2Pickup = 2f,
                filter2Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Home Land"),
            goTo = listOf(homeGroup())
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_FILTER_2_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Filter 2"))
    }

    @Test
    fun goToHomeSettings_filter3Match_accepts() {
        val result = evaluate(
            config(
                main = false,
                filter2 = true,
                filter3 = true,
                filter2Fare = 200f,
                filter2Pickup = 0.3f,
                filter2Drop = 2f,
                filter3Fare = 80f,
                filter3Pickup = 2f,
                filter3Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Home Land"),
            goTo = listOf(homeGroup())
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_FILTER_3_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Filter 3"))
    }

    @Test
    fun goToCustomSettings_passes() {
        val custom = customGroup(
            minFare = 100f,
            maxFare = 200f,
            maxPickup = 1.5f,
            maxDrop = 8f
        )

        val result = evaluate(
            config(main = false, filter2 = false, filter3 = false),
            ride(fare = 150f, pickup = 1f, drop = 6f, dropArea = "Custom Land"),
            goTo = listOf(custom)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_CUSTOM_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun goToCustomSettings_fail_cannotBeRescuedByAnyHomeFilter() {
        val custom = customGroup(
            minFare = 200f,
            maxFare = 300f,
            maxPickup = 1f,
            maxDrop = 6f
        )

        val result = evaluate(
            config(
                main = true,
                filter2 = true,
                filter3 = true,
                mainFare = 50f,
                mainPickup = 5f,
                mainDrop = 20f,
                filter2Fare = 50f,
                filter2Pickup = 5f,
                filter2Drop = 20f,
                filter3Fare = 50f,
                filter3Pickup = 5f,
                filter3Drop = 20f
            ),
            ride(fare = 120f, pickup = 0.5f, drop = 5f, dropArea = "Custom Land"),
            goTo = listOf(custom)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("MIN_FARE_FILTER_RULE", result.appliedRule)
        assertTrue(result.reason.contains("GO TO Custom"))
    }

    @Test
    fun noGoEnabled_match_blocks() {
        val result = evaluate(
            config(main = false, filter2 = false, filter3 = true, filter3Fare = 50f, filter3Pickup = 5f, filter3Drop = 20f),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Blocked Road"),
            noGo = listOf(NoGoGroup(id = "ng", name = "Danger", isEnabled = true, areas = listOf("Blocked Road")))
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
    }

    @Test
    fun noGoDisabled_match_isIgnored() {
        val result = evaluate(
            config(main = true, filter2 = false, filter3 = false, mainFare = 80f, mainPickup = 2f, mainDrop = 10f),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Blocked Road"),
            noGo = listOf(NoGoGroup(id = "ng", name = "Danger", isEnabled = false, areas = listOf("Blocked Road")))
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun noGo_overridesAllThreeAndGoTo() {
        val result = evaluate(
            config(
                main = true,
                filter2 = true,
                filter3 = true,
                mainFare = 50f,
                mainPickup = 5f,
                mainDrop = 20f,
                filter2Fare = 50f,
                filter2Pickup = 5f,
                filter2Drop = 20f,
                filter3Fare = 50f,
                filter3Pickup = 5f,
                filter3Drop = 20f
            ),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Home Land"),
            noGo = listOf(NoGoGroup(id = "ng", name = "Danger", isEnabled = true, areas = listOf("Home Land"))),
            goTo = listOf(homeGroup())
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
    }

    @Test
    fun goToDisabled_isIgnored() {
        val disabled = GoToGroup(
            id = "go-off",
            name = "Disabled",
            isEnabled = false,
            areas = listOf("Different Place")
        )

        val result = evaluate(
            config(main = true, filter2 = false, filter3 = false, mainFare = 80f, mainPickup = 2f, mainDrop = 10f),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Other Place"),
            goTo = listOf(disabled)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun legacyCustomMaxFare_stillWorks() {
        val legacyCustom = GoToGroup(
            id = "g-max-fare",
            name = "Legacy Max Fare",
            isEnabled = true,
            areas = listOf("Legacy Zone"),
            maxFareRupees = 150f,
            overrideMaxFare = true
        )

        val result = evaluate(
            config(main = true, filter2 = true, filter3 = true),
            ride(fare = 180f, pickup = 0.5f, drop = 5f, dropArea = "Legacy Zone"),
            goTo = listOf(legacyCustom)
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("MAX_FARE_FILTER_RULE", result.appliedRule)
    }

    @Test
    fun fastestMode_keepsExistingPickupOnlyPriority() {
        val cfg = config(main = false, filter2 = false, filter3 = false).copy(
            isFastestModeEnabled = true,
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1f, maxDropDistanceKm = 1f)
        )

        val result = evaluate(
            cfg,
            ride(fare = 10f, pickup = 0.5f, drop = 50f, dropArea = "Blocked Road"),
            noGo = listOf(NoGoGroup(id = "ng", name = "Danger", isEnabled = true, areas = listOf("Blocked Road")))
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FASTEST_MODE_RULE", result.appliedRule)
    }

    private fun config(
        main: Boolean = true,
        filter2: Boolean = false,
        filter3: Boolean = false,
        mainFare: Float = 80f,
        mainPickup: Float = 0.7f,
        mainDrop: Float = 6f,
        filter2Fare: Float = 80f,
        filter2Pickup: Float = 0.7f,
        filter2Drop: Float = 6f,
        filter3Fare: Float = 80f,
        filter3Pickup: Float = 0.7f,
        filter3Drop: Float = 6f
    ) = RideFilterConfig(
        isMainFilterEnabled = main,
        fareFilterConfig = FareFilterConfig(mainFare, null),
        distanceFilterConfig = DistanceFilterConfig(mainPickup, mainDrop),
        isFilter2Enabled = filter2,
        filter2FareFilterConfig = FareFilterConfig(filter2Fare, null),
        filter2DistanceFilterConfig = DistanceFilterConfig(filter2Pickup, filter2Drop),
        isFilter3Enabled = filter3,
        filter3FareFilterConfig = FareFilterConfig(filter3Fare, null),
        filter3DistanceFilterConfig = DistanceFilterConfig(filter3Pickup, filter3Drop)
    )

    private fun homeGroup() = GoToGroup(
        id = "g-home",
        name = "Home",
        isEnabled = true,
        areas = listOf("Home Land")
    )

    private fun customGroup(
        minFare: Float,
        maxFare: Float,
        maxPickup: Float,
        maxDrop: Float
    ) = GoToGroup(
        id = "g-custom",
        name = "Custom",
        isEnabled = true,
        areas = listOf("Custom Land"),
        minFareRupees = minFare,
        maxFareRupees = maxFare,
        maxPickupDistanceKm = maxPickup,
        maxDropDistanceKm = maxDrop,
        overrideMinFare = true,
        overrideMaxFare = true,
        overrideMaxPickupDistance = true,
        overrideMaxDropDistance = true
    )

    private fun evaluate(
        config: RideFilterConfig,
        input: RideRuleInput,
        noGo: List<NoGoGroup> = emptyList(),
        goTo: List<GoToGroup> = emptyList()
    ) = engine.evaluateRide(
        input = input,
        filterConfig = config,
        noGoAreas = noGo,
        goToGroups = goTo
    )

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
