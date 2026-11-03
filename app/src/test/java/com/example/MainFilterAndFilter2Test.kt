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
import com.example.service.RideAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MainFilterAndFilter2Test {

    private val engine = RideRuleEngine()

    @Test
    fun filter1OnlyOn_match_accepts() {
        assertAcceptedBy(
            expectedRule = "STANDARD_ACCEPT_RULE",
            config = config(f1 = true, f1Fare = 100f, f1Pickup = 1f, f1Drop = 6f)
        )
    }

    @Test
    fun filter2OnlyOn_match_accepts() {
        assertAcceptedBy(
            expectedRule = "FILTER_2_ACCEPT_RULE",
            config = config(f2 = true, f2Fare = 100f, f2Pickup = 1f, f2Drop = 6f)
        )
    }

    @Test
    fun filter3OnlyOn_match_accepts() {
        assertAcceptedBy(
            expectedRule = "FILTER_3_ACCEPT_RULE",
            config = config(f3 = true, f3Fare = 100f, f3Pickup = 1f, f3Drop = 6f)
        )
    }

    @Test
    fun filter4OnlyOn_match_accepts() {
        assertAcceptedBy(
            expectedRule = "FILTER_4_ACCEPT_RULE",
            config = config(f4 = true, f4Fare = 100f, f4Pickup = 1f, f4Drop = 6f)
        )
    }

    @Test
    fun filter5OnlyOn_match_accepts() {
        assertAcceptedBy(
            expectedRule = "FILTER_5_ACCEPT_RULE",
            config = config(f5 = true, f5Fare = 100f, f5Pickup = 1f, f5Drop = 6f)
        )
    }

    @Test
    fun filter6OnlyOn_match_accepts() {
        assertAcceptedBy(
            expectedRule = "FILTER_6_ACCEPT_RULE",
            config = config(f6 = true, f6Fare = 100f, f6Pickup = 1f, f6Drop = 6f)
        )
    }

    @Test
    fun filter1Fails_filter4Matches() {
        val result = evaluate(
            config(
                f1 = true, f4 = true,
                f1Fare = 200f, f1Pickup = 0.2f, f1Drop = 2f,
                f4Fare = 80f, f4Pickup = 2f, f4Drop = 10f
            ),
            standardRide()
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_4_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun filter2Fails_filter5Matches() {
        val result = evaluate(
            config(
                f2 = true, f5 = true,
                f2Fare = 200f, f2Pickup = 0.2f, f2Drop = 2f,
                f5Fare = 80f, f5Pickup = 2f, f5Drop = 10f
            ),
            standardRide()
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_5_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun filter3Fails_filter6Matches() {
        val result = evaluate(
            config(
                f3 = true, f6 = true,
                f3Fare = 200f, f3Pickup = 0.2f, f3Drop = 2f,
                f6Fare = 80f, f6Pickup = 2f, f6Drop = 10f
            ),
            standardRide()
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_6_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun allSixEnabled_anyOneMatch_accepts() {
        val result = evaluate(
            config(
                f1 = true, f2 = true, f3 = true, f4 = true, f5 = true, f6 = true,
                f1Fare = 300f, f1Pickup = 0.2f, f1Drop = 1f,
                f2Fare = 300f, f2Pickup = 0.2f, f2Drop = 1f,
                f3Fare = 300f, f3Pickup = 0.2f, f3Drop = 1f,
                f4Fare = 300f, f4Pickup = 0.2f, f4Drop = 1f,
                f5Fare = 300f, f5Pickup = 0.2f, f5Drop = 1f,
                f6Fare = 80f, f6Pickup = 2f, f6Drop = 10f
            ),
            standardRide()
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_6_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun disabledFilters_areIgnored() {
        val result = evaluate(
            config(
                f1 = true,
                f1Fare = 200f, f1Pickup = 0.2f, f1Drop = 2f,
                f4 = false, f4Fare = 1f, f4Pickup = 99f, f4Drop = 99f,
                f5 = false, f5Fare = 1f, f5Pickup = 99f, f5Drop = 99f,
                f6 = false, f6Fare = 1f, f6Pickup = 99f, f6Drop = 99f
            ),
            standardRide()
        )
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.appliedRule)
    }

    @Test
    fun allSixOff_noNormalMatch() {
        val result = evaluate(
            config(),
            ride(fare = 999f, pickup = 0.1f, drop = 0.1f)
        )
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_HOME_FILTERS_ENABLED_RULE", result.appliedRule)
        assertEquals("Turn on at least one filter", result.reason)
    }

    @Test
    fun legacyGlobalMode_noLongerAffectsEligibility() {
        val result = evaluate(
            config(f1 = true, f1Fare = 80f, f1Pickup = 0.5f, f1Drop = 4f)
                .copy(filterMode = FilterMode.FARE),
            ride(fare = 120f, pickup = 2f, drop = 8f)
        )
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Pickup"))
    }

    @Test
    fun goToUseFilterSettings_usesEnabledFilter1Through6() {
        val result = evaluate(
            config(
                f1 = true, f2 = true, f3 = true, f4 = true, f5 = true, f6 = true,
                f1Fare = 300f, f1Pickup = 0.2f, f1Drop = 1f,
                f2Fare = 300f, f2Pickup = 0.2f, f2Drop = 1f,
                f3Fare = 300f, f3Pickup = 0.2f, f3Drop = 1f,
                f4Fare = 300f, f4Pickup = 0.2f, f4Drop = 1f,
                f5Fare = 300f, f5Pickup = 0.2f, f5Drop = 1f,
                f6Fare = 80f, f6Pickup = 2f, f6Drop = 10f
            ),
            ride(fare = 120f, pickup = 1f, drop = 8f, dropArea = "Home Land"),
            goTo = listOf(filterSettingsGroup())
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_FILTER_6_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Filter Settings"))
        assertTrue(result.reason.contains("Filter 6"))
    }

    @Test
    fun goToCustom_cannotBeRescuedByAnyOfSixFilters() {
        val result = evaluate(
            config(
                f1 = true, f2 = true, f3 = true, f4 = true, f5 = true, f6 = true,
                f1Fare = 50f, f1Pickup = 5f, f1Drop = 20f,
                f2Fare = 50f, f2Pickup = 5f, f2Drop = 20f,
                f3Fare = 50f, f3Pickup = 5f, f3Drop = 20f,
                f4Fare = 50f, f4Pickup = 5f, f4Drop = 20f,
                f5Fare = 50f, f5Pickup = 5f, f5Drop = 20f,
                f6Fare = 50f, f6Pickup = 5f, f6Drop = 20f
            ),
            ride(fare = 120f, pickup = 0.5f, drop = 5f, dropArea = "Custom Land"),
            goTo = listOf(customGroup(minFare = 200f, maxFare = 300f, maxPickup = 1f, maxDrop = 6f))
        )
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("MIN_FARE_FILTER_RULE", result.appliedRule)
        assertTrue(result.reason.contains("GO TO Custom"))
    }

    @Test
    fun repeatedGoToArea_anyPassingCustomGroupAccepts() {
        val strict = GoToGroup(
            id = "strict",
            name = "A Strict",
            isEnabled = true,
            areas = listOf("Yakutpura"),
            minFareRupees = 200f,
            overrideMinFare = true
        )
        val passing = GoToGroup(
            id = "passing",
            name = "B Passing",
            isEnabled = true,
            areas = listOf("Yakutpura"),
            minFareRupees = 50f,
            overrideMinFare = true
        )

        val result = evaluate(
            config(),
            ride(fare = 100f, pickup = 0.5f, drop = 5f, dropArea = "Yakutpura, Main Road"),
            goTo = listOf(strict, passing)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_CUSTOM_ACCEPT_RULE", result.appliedRule)
        assertEquals("B Passing", result.matchedArea)
    }

    @Test
    fun repeatedGoToArea_filterSettingsSiblingCanPassWhenCustomSiblingFails() {
        val strict = GoToGroup(
            id = "strict",
            name = "Strict Custom",
            isEnabled = true,
            areas = listOf("Yakutpura"),
            minFareRupees = 200f,
            overrideMinFare = true
        )
        val filterSettings = GoToGroup(
            id = "filter",
            name = "Filter Group",
            isEnabled = true,
            areas = listOf("Yakutpura")
        )

        val result = evaluate(
            config(f1 = true, f1Fare = 50f, f1Pickup = 5f, f1Drop = 20f),
            ride(fare = 100f, pickup = 0.5f, drop = 5f, dropArea = "Yakutpura, Main Road"),
            goTo = listOf(strict, filterSettings)
        )

        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
        assertEquals("Filter Group", result.matchedArea)
    }

    @Test
    fun repeatedNoGoArea_anyActiveMatchingGroupBlocks() {
        val result = evaluate(
            config(f1 = true, f1Fare = 50f, f1Pickup = 5f, f1Drop = 20f),
            ride(fare = 100f, pickup = 0.5f, drop = 5f, dropArea = "Yakutpura, Main Road"),
            noGo = listOf(
                NoGoGroup(id = "off", name = "Old Block", isEnabled = false, areas = listOf("Yakutpura")),
                NoGoGroup(id = "on", name = "Danger Zone", isEnabled = true, areas = listOf("Yakutpura"))
            )
        )

        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
        assertEquals("Danger Zone", result.matchedArea)
    }

    @Test
    fun legacyMaxFareOnlyGroup_usesSixFiltersAndDoesNotCapFare() {
        val result = evaluate(
            config(f6 = true, f6Fare = 50f, f6Pickup = 5f, f6Drop = 20f),
            ride(fare = 180f, pickup = 0.5f, drop = 5f, dropArea = "Legacy Zone"),
            goTo = listOf(
                GoToGroup(
                    id = "legacy-max",
                    name = "Legacy Max Fare",
                    isEnabled = true,
                    areas = listOf("Legacy Zone"),
                    maxFareRupees = 150f,
                    overrideMaxFare = true
                )
            )
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("GO_TO_FILTER_6_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun customGoTo_ignoresSavedMaxFareButEnforcesMinFarePickupAndDrop() {
        val group = customGroup(minFare = 200f, maxFare = 300f, maxPickup = 1f, maxDrop = 6f)
        val accepted = evaluate(
            config(),
            ride(fare = 950f, pickup = 0.5f, drop = 5f, dropArea = "Custom Land"),
            goTo = listOf(group)
        )
        assertEquals(RuleDecision.ACCEPT, accepted.decision)
        assertEquals("GO_TO_CUSTOM_ACCEPT_RULE", accepted.appliedRule)

        val rejectedPickup = evaluate(
            config(),
            ride(fare = 950f, pickup = 2f, drop = 5f, dropArea = "Custom Land"),
            goTo = listOf(group)
        )
        assertEquals(RuleDecision.IGNORE, rejectedPickup.decision)
        assertEquals("GO_TO_DISTANCE_MISMATCH_RULE", rejectedPickup.appliedRule)
    }

    @Test
    fun noGo_overridesAllSixAndGoTo() {
        val result = evaluate(
            config(
                f1 = true, f2 = true, f3 = true, f4 = true, f5 = true, f6 = true,
                f1Fare = 50f, f1Pickup = 5f, f1Drop = 20f,
                f2Fare = 50f, f2Pickup = 5f, f2Drop = 20f,
                f3Fare = 50f, f3Pickup = 5f, f3Drop = 20f,
                f4Fare = 50f, f4Pickup = 5f, f4Drop = 20f,
                f5Fare = 50f, f5Pickup = 5f, f5Drop = 20f,
                f6Fare = 50f, f6Pickup = 5f, f6Drop = 20f
            ),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Home Land"),
            noGo = listOf(NoGoGroup(id = "ng", name = "Danger", isEnabled = true, areas = listOf("Home Land"))),
            goTo = listOf(filterSettingsGroup())
        )
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
    }

    @Test
    fun noGoOff_isIgnored() {
        val result = evaluate(
            config(f4 = true, f4Fare = 80f, f4Pickup = 2f, f4Drop = 10f),
            ride(fare = 120f, pickup = 1f, drop = 5f, dropArea = "Blocked Road"),
            noGo = listOf(NoGoGroup(id = "ng", name = "Danger", isEnabled = false, areas = listOf("Blocked Road")))
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_4_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun fastestMode_keepsExistingPickupOnlyPriority() {
        val cfg = config(f1 = true, f1Pickup = 0.2f).copy(
            isFastestModeEnabled = true,
            fastestModeMaxPickupDistanceKm = 1f
        )
        val result = evaluate(
            cfg,
            ride(fare = 10f, pickup = 0.5f, drop = 50f, dropArea = "Blocked Road"),
            noGo = listOf(NoGoGroup(id = "ng", name = "Danger", isEnabled = true, areas = listOf("Blocked Road")))
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FASTEST_MODE_RULE", result.appliedRule)
    }

    @Test
    fun fastestMode_usesDedicatedMaximumPickupDistance() {
        val cfg = config(f1 = true, f1Pickup = 5f).copy(
            isFastestModeEnabled = true,
            fastestModeMaxPickupDistanceKm = 1f
        )
        val result = evaluate(
            cfg,
            ride(fare = 500f, pickup = 1.2f, drop = 1f, dropArea = "Anywhere")
        )
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("FASTEST_MODE_MAX_PICKUP_RULE", result.appliedRule)
    }

    private fun assertAcceptedBy(expectedRule: String, config: RideFilterConfig) {
        val result = evaluate(config, standardRide())
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals(expectedRule, result.appliedRule)
    }

    private fun config(
        f1: Boolean = false,
        f2: Boolean = false,
        f3: Boolean = false,
        f4: Boolean = false,
        f5: Boolean = false,
        f6: Boolean = false,
        f1Fare: Float = 80f,
        f1Pickup: Float = 0.7f,
        f1Drop: Float = 6f,
        f2Fare: Float = 80f,
        f2Pickup: Float = 0.7f,
        f2Drop: Float = 6f,
        f3Fare: Float = 80f,
        f3Pickup: Float = 0.7f,
        f3Drop: Float = 6f,
        f4Fare: Float = 80f,
        f4Pickup: Float = 0.7f,
        f4Drop: Float = 6f,
        f5Fare: Float = 80f,
        f5Pickup: Float = 0.7f,
        f5Drop: Float = 6f,
        f6Fare: Float = 80f,
        f6Pickup: Float = 0.7f,
        f6Drop: Float = 6f
    ) = RideFilterConfig(
        isMainFilterEnabled = f1,
        fareFilterConfig = FareFilterConfig(f1Fare, null),
        distanceFilterConfig = DistanceFilterConfig(f1Pickup, f1Drop),
        isFilter2Enabled = f2,
        filter2FareFilterConfig = FareFilterConfig(f2Fare, null),
        filter2DistanceFilterConfig = DistanceFilterConfig(f2Pickup, f2Drop),
        isFilter3Enabled = f3,
        filter3FareFilterConfig = FareFilterConfig(f3Fare, null),
        filter3DistanceFilterConfig = DistanceFilterConfig(f3Pickup, f3Drop),
        isFilter4Enabled = f4,
        filter4FareFilterConfig = FareFilterConfig(f4Fare, null),
        filter4DistanceFilterConfig = DistanceFilterConfig(f4Pickup, f4Drop),
        isFilter5Enabled = f5,
        filter5FareFilterConfig = FareFilterConfig(f5Fare, null),
        filter5DistanceFilterConfig = DistanceFilterConfig(f5Pickup, f5Drop),
        isFilter6Enabled = f6,
        filter6FareFilterConfig = FareFilterConfig(f6Fare, null),
        filter6DistanceFilterConfig = DistanceFilterConfig(f6Pickup, f6Drop)
    )

    private fun filterSettingsGroup() = GoToGroup(
        id = "g-filter",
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

    private fun standardRide() = ride(fare = 120f, pickup = 1f, drop = 5f)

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

    // GO TO uses the same complete sub-area boundaries as NO GO, never partial words.
    @Test
    fun goTo_differentNamedLocationsDoNotMatchGenericAddressWords() {
        val differentLocations = listOf(
            "Uppuguda Station Road" to "Kacheguda Station Road, Hyderabad",
            "Saleheen Colony" to "Royal Colony, Hyderabad",
            "Vattepally Nagar" to "Humayun Nagar, Hyderabad",
            "Afzal Gunj" to "Maharaj Gunj, Hyderabad",
            "Sultan Bazar" to "Nizam Bazar, Hyderabad",
            "Begum Bazaar" to "Sultan Bazaar, Hyderabad",
            "Banjara Hills" to "Jubilee Hills, Hyderabad"
        )
        differentLocations.forEach { (savedSubArea, otherDrop) ->
            val goTo = GoToGroup(
                id = "go-to-name", name = "My destination group",
                isEnabled = true, areas = listOf(savedSubArea)
            )
            val result = engine.evaluateRide(
                input = RideRuleInput(
                    platform = RidePlatform.RAPIDO, fareInRupees = 150f,
                    pickupDistanceKm = 1f, dropDistanceKm = 3f,
                    pickupArea = savedSubArea, dropArea = otherDrop
                ),
                filterConfig = noGoMatchingTestConfig(),
                goToGroups = listOf(goTo)
            )
            assertEquals("Different drop must not match GO TO '$savedSubArea'",
                "GO_TO_AREA_MISMATCH_RULE", result.appliedRule)
        }
    }

    @Test
    fun goTo_fullSavedSubAreaMatchesWithinLongDropAddress() {
        val matchingNames = listOf(
            "Uppuguda Station Road" to "Near UPPUGUDA STATION ROAD, Hyderabad",
            "Saleheen Colony" to "SALEHEEN-COLONY, Hyderabad",
            "Banjara Hills" to "Banjara Hills, Road No 12, Hyderabad",
            "Afzal Gunj" to "Afzal Gunj, Bus Stop, Hyderabad",
            "Sultan Bazar" to "Sultan Bazar, Shopping Street, Hyderabad",
            "Begum Bazaar" to "Begum Bazaar, Hyderabad"
        )
        matchingNames.forEach { (savedSubArea, validDrop) ->
            val result = engine.evaluateRide(
                input = RideRuleInput(
                    platform = RidePlatform.RAPIDO, fareInRupees = 150f,
                    pickupDistanceKm = 1f, dropDistanceKm = 3f, dropArea = validDrop
                ),
                filterConfig = noGoMatchingTestConfig(),
                goToGroups = listOf(GoToGroup(
                    id = "go-to-complete", name = "Any group heading",
                    isEnabled = true, areas = listOf(savedSubArea)
                ))
            )
            assertEquals("Full GO TO '$savedSubArea' should match",
                "GO_TO_AREA_ACCEPT_RULE", result.appliedRule)
            assertEquals(RuleDecision.ACCEPT, result.decision)
        }
    }

    @Test
    fun goTo_genericOnlyNamesCannotMatch_andDisabledGroupIsIgnored() {
        val genericWords = listOf(
            "Station", "Road", "Colony", "Nagar", "Gunj",
            "Bazar", "Bazaar", "Hills"
        )
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 150f,
            pickupDistanceKm = 1f, dropDistanceKm = 3f,
            dropArea = "Jubilee Hills, Afzal Gunj Station Road, Hyderabad"
        )
        val group = GoToGroup(
            id = "generic", name = "Jubilee Hills", isEnabled = true,
            areas = genericWords
        )
        val config = noGoMatchingTestConfig()
        val blocked = engine.evaluateRide(ride, config, goToGroups = listOf(group))
        assertEquals("GO_TO_AREA_MISMATCH_RULE", blocked.appliedRule)
        val disabled = engine.evaluateRide(
            ride, config, goToGroups = listOf(group.copy(isEnabled = false))
        )
        assertEquals(RuleDecision.ACCEPT, disabled.decision)
    }

    @Test
    fun noGo_genericGunjBazarBazaarHillsNagarDoNotBlockOtherNamedDrops() {
        val differentLocations = listOf(
            "Maharaj Gunj" to "Afzal Gunj Station, Hyderabad",
            "Sultan Bazar" to "Nizam Bazar, Hyderabad",
            "Begum Bazaar" to "Sultan Bazaar, Hyderabad",
            "Banjara Hills" to "Jubilee Hills, Hyderabad",
            "Vattepally Nagar" to "Humayun Nagar, Hyderabad"
        )
        differentLocations.forEach { (savedSubArea, otherDrop) ->
            val result = engine.evaluateRide(
                input = RideRuleInput(
                    platform = RidePlatform.RAPIDO, fareInRupees = 150f,
                    pickupDistanceKm = 1f, dropDistanceKm = 3f,
                    pickupArea = savedSubArea, dropArea = otherDrop
                ),
                filterConfig = noGoMatchingTestConfig(),
                noGoAreas = listOf(NoGoGroup(
                    id = "no-go-name", name = "NO GO",
                    isEnabled = true, areas = listOf(savedSubArea)
                ))
            )
            assertEquals("Different drop must not match NO GO '$savedSubArea'",
                RuleDecision.ACCEPT, result.decision)
        }
    }

    // Regression: generic address words must not reject unrelated destinations.
    @Test
    fun noGo_ignoresStationAndRoadFromDifferentNamedLocation() {
        val noGo = NoGoGroup(
            id = "station-road", name = "SOUTH-CENTRAL / OLD CITY", isEnabled = true,
            areas = listOf("Uppuguda Station Road", "Station", "Road")
        )
        val result = engine.evaluateRide(
            input = RideRuleInput(
                platform = RidePlatform.RAPIDO, fareInRupees = 103f,
                pickupDistanceKm = 1.4f, pickupArea = "Uppuguda Station Road",
                dropDistanceKm = 3.6f,
                dropArea = "Kachiguda - Kacheguda Station, Nimboliadda, Hyderabad"
            ),
            filterConfig = noGoMatchingTestConfig(),
            noGoAreas = listOf(noGo)
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
    }

    @Test
    fun noGo_ignoresColonyFromDifferentNamedColony_evenForBundle() {
        val noGo = NoGoGroup(
            id = "colony", name = "CONGESTED/ROUGH", isEnabled = true,
            areas = listOf("Saleheen Colony", "Colony")
        )
        val result = engine.evaluateRide(
            input = RideRuleInput(
                platform = RidePlatform.RAPIDO, fareInRupees = 94f,
                pickupDistanceKm = 1.6f, pickupArea = "Saleheen Colony",
                dropDistanceKm = 3f, isBundleOrder = true,
                dropArea = "Mehdipatnam Road, Royal Colony, Humayun Nagar, Hyderabad"
            ),
            filterConfig = noGoMatchingTestConfig(),
            noGoAreas = listOf(noGo)
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
    }

    @Test
    fun noGo_blocksCompleteNamedDropButAllowsPickup_andHonorsDisabledGroup() {
        val noGo = NoGoGroup(
            id = "named-no-go", name = "NO GO", isEnabled = true,
            areas = listOf("Uppuguda Station Road", "Saleheen Colony")
        )
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 125f,
            pickupDistanceKm = 1f, pickupArea = "Kachiguda Station",
            dropDistanceKm = 3f, dropArea = "Near UPPUGUDA STATION ROAD, Hyderabad"
        )
        val config = noGoMatchingTestConfig()
        val blocked = engine.evaluateRide(ride, config, noGoAreas = listOf(noGo))
        assertEquals(RuleDecision.REJECT, blocked.decision)
        assertEquals("NO_GO_AREA_RULE", blocked.appliedRule)

        val punctuation = engine.evaluateRide(
            ride.copy(dropArea = "SALEHEEN-COLONY, Hyderabad"),
            config, noGoAreas = listOf(noGo)
        )
        assertEquals("NO_GO_AREA_RULE", punctuation.appliedRule)
        assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(
            ride.copy(dropArea = "Other area", pickupArea = "Uppuguda Station Road"),
            config, noGoAreas = listOf(noGo)
        ).decision)
        assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(
            ride, config, noGoAreas = listOf(noGo.copy(isEnabled = false))
        ).decision)
    }

    private fun noGoMatchingTestConfig() = RideFilterConfig(
        fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
        distanceFilterConfig = DistanceFilterConfig(
            maxPickupDistanceKm = 5f, maxDropDistanceKm = 30f
        ),
        isAutoRejectBadOrdersEnabled = true,
        isBundleOrdersEnabled = true
    )


    @Test
    fun liveRapidoDetection_retriesOnlyMissingScreens_withoutChangingAcceptRoutine() {
        val direct = File("src/main/java/com/example/service/RideAccessibilityService.kt")
        val service = (if (direct.exists()) direct
            else File("app/src/main/java/com/example/service/RideAccessibilityService.kt")).readText()
        assertTrue(service.contains("notificationTimeout = 1"))
        assertTrue(service.contains("AccessibilityEvent.TYPE_WINDOWS_CHANGED"))
        assertTrue(service.contains("AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS"))
        assertTrue(service.contains("RAPIDO_WINDOW_ROOT_UNAVAILABLE"))
        assertTrue(service.contains("RAPIDO_EXACT_CARD_INCOMPLETE"))
        assertTrue(service.contains("RAPIDO_EXACT_CARD_UNVERIFIED"))
        assertTrue(service.contains("longArrayOf(25L, 60L, 120L)"))
        assertTrue(service.contains("longArrayOf(35L, 75L, 150L)"))
        // Live forwarding stays on the original verified offer and foreground gates.
        assertTrue(service.contains("if (matchingAdapter.platform != RidePlatform.RAPIDO) return"))
        assertTrue(service.contains("liveOfferIdentity.observeVisibleCards("))
        assertTrue(service.contains("if (uniqueOffers.size != exactCards.size)"))
        assertTrue(service.contains("coordinator.processOffer("))
        assertTrue(service.contains("offer = offer, rootNode = verifiedRoot, liveRuntime = true"))
        assertTrue(service.contains("if (isDuplicateOffer(offer)) continue"))
        assertTrue(service.contains("if (isRapidoForegroundForAutomation())"))
    }

    @Test
    fun accessibilityManifest_usesSameEventConfiguration() {
        val direct = File("src/main/res/xml/accessibility_service_config.xml")
        val xml = (if (direct.exists()) direct
            else File("app/src/main/res/xml/accessibility_service_config.xml")).readText()
        assertTrue(xml.contains("typeWindowStateChanged|typeWindowContentChanged|typeWindowsChanged"))
        assertTrue(xml.contains("flagReportViewIds"))
        assertTrue(xml.contains("android:notificationTimeout=\"1\""))
        assertTrue(xml.contains("android:packageNames=\"com.rapido.rider,com.sec.android.app.launcher,com.android.systemui\""))
    }

    @Test
    fun multiStopLabels_areStandalone_andIgnoreUnrelatedAddresses() {
        val valid = listOf("1 Stop", "+ 1 Stop", "2 Stops", "3 Stops", "4 Stops", "12 Stops")
        valid.forEach { label ->
            assertTrue("Expected special-offer label: $label",
                RideAccessibilityService.isStopCountBadgeText(label))
        }
        val ordinary = listOf("1 Stop Road", "1 Stop Station Road", "Road", "Station",
            "Royal Colony", "Order 1", "10 Stops Avenue")
        ordinary.forEach { label ->
            assertFalse("Must not treat unrelated text as multi-stop: $label",
                RideAccessibilityService.isStopCountBadgeText(label))
        }
    }

    @Test
    fun independentBundleAndMultiStopSettings_gateOnlyTheirOwnType() {
        val normal = standardRide()
        val bundle = normal.copy(isBundleOrder = true)
        val multiStop = normal.copy(isMultiStopOrder = true)
        val matched = config(f1 = true, f1Fare = 80f, f1Pickup = 2f, f1Drop = 10f)

        // New installations and upgrades default to safe OFF, independently.
        assertFalse(RideFilterConfig().isMultiStopOrdersEnabled)
        assertEquals("RAPIDO_BUNDLE_IGNORED",
            evaluate(matched.copy(isBundleOrdersEnabled = false, isMultiStopOrdersEnabled = true), bundle).appliedRule)
        assertEquals("Bundle Orders OFF",
            evaluate(matched.copy(isBundleOrdersEnabled = false, isMultiStopOrdersEnabled = true), bundle).reason)
        assertEquals("RAPIDO_MULTI_STOP_IGNORED",
            evaluate(matched.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = false), multiStop).appliedRule)
        assertEquals("Multi-Stop Orders OFF",
            evaluate(matched.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = false), multiStop).reason)

        assertEquals(RuleDecision.ACCEPT,
            evaluate(matched.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = false), bundle).decision)
        assertEquals(RuleDecision.ACCEPT,
            evaluate(matched.copy(isBundleOrdersEnabled = false, isMultiStopOrdersEnabled = true), multiStop).decision)
        assertEquals(RuleDecision.ACCEPT,
            evaluate(matched.copy(isBundleOrdersEnabled = false, isMultiStopOrdersEnabled = false), normal).decision)

        val both = normal.copy(isBundleOrder = true, isMultiStopOrder = true)
        assertEquals("RAPIDO_BUNDLE_IGNORED",
            evaluate(matched.copy(isBundleOrdersEnabled = false, isMultiStopOrdersEnabled = true), both).appliedRule)
        assertEquals("RAPIDO_MULTI_STOP_IGNORED",
            evaluate(matched.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = false), both).appliedRule)
        val bothOn = evaluate(matched.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = true), both)
        assertEquals(RuleDecision.ACCEPT, bothOn.decision)
        assertTrue(bothOn.reason.contains("Bundle ride"))
        assertTrue(bothOn.reason.contains("Multi-Stop ride"))
    }

    @Test
    fun multiStopEnabled_stillHonorsFareDistanceAndNoGoRules() {
        val multiStop = standardRide().copy(isMultiStopOrder = true)
        val base = config(f1 = true, f1Fare = 80f, f1Pickup = 2f, f1Drop = 10f)
            .copy(isMultiStopOrdersEnabled = true, isBundleOrdersEnabled = false)
        val fareFailure = evaluate(base.copy(
            fareFilterConfig = FareFilterConfig(minFareRupees = 500f)), multiStop)
        assertEquals(RuleDecision.IGNORE, fareFailure.decision)
        assertTrue(fareFailure.appliedRule != "RAPIDO_MULTI_STOP_IGNORED")
        assertTrue(fareFailure.reason.contains("Multi-Stop ride"))
    }

    @Test
    fun independentSettings_saveLoadBackupAndUiContracts() {
        fun source(path: String): String {
            val direct = File("src/main/java/com/example/" + path)
            return (if (direct.exists()) direct else File("app/src/main/java/com/example/" + path)).readText()
        }
        val prefs = source("repository/RidePreferencesRepository.kt")
        val backup = source("network/model/UserDataBackupModels.kt")
        val ui = source("ui/screens/filters/RideFiltersScreen.kt")
        val service = source("service/RideAccessibilityService.kt")
        val rule = source("rules/RideRuleEngine.kt")
        assertTrue(prefs.contains("booleanPreferencesKey(\"bundle_orders_enabled\")"))
        assertTrue(prefs.contains("booleanPreferencesKey(\"multi_stop_orders_enabled\")"))
        assertTrue(prefs.contains("prefs[Keys.MULTI_STOP_ORDERS_ENABLED] ?: false"))
        assertTrue(prefs.contains("prefs[Keys.MULTI_STOP_ORDERS_ENABLED] = config.isMultiStopOrdersEnabled"))
        assertTrue(prefs.contains("prefs[Keys.MULTI_STOP_ORDERS_ENABLED] = snapshot.multiStopOrdersEnabled"))
        assertTrue(prefs.contains("multiStopOrdersEnabled = config.isMultiStopOrdersEnabled"))
        assertTrue(backup.contains("@Json(name = \"multiStopOrdersEnabled\") val multiStopOrdersEnabled: Boolean = false"))
        assertTrue(ui.contains("text = \"Bundle Orders\""))
        assertTrue(ui.contains("text = \"Multi-Stop Orders\""))
        assertTrue(ui.contains("testTag(\"toggle_bundle_orders\")"))
        assertTrue(ui.contains("testTag(\"toggle_multi_stop_orders\")"))
        assertTrue(service.contains("parsed.copy(isMultiStopOrder = true)"))
        assertTrue(service.contains("hasStopBadgeOnVerifiedOffer(freshRoot)"))
        assertFalse(service.contains("parsed.copy(isBundleOrder = true)"))
        assertTrue(service.contains("RAPIDO_MULTI_STOP_IGNORED"))
        assertTrue(rule.contains("reason = \"Bundle Orders OFF\""))
        assertTrue(rule.contains("reason = \"Multi-Stop Orders OFF\""))
    }

    @Test
    fun floatingRapidoWindows_onlyAllowVerifiedPlatformWindowEvents() {
        val direct = File("src/main/java/com/example/service/RideAccessibilityService.kt")
        val service = (if (direct.exists()) direct
            else File("app/src/main/java/com/example/service/RideAccessibilityService.kt")).readText()
        assertTrue(service.contains("FLOATING_WINDOW_EVENT_PACKAGES"))
        assertTrue(service.contains("if (!isRapidoEvent && (!isWindowTransition || pkg !in FLOATING_WINDOW_EVENT_PACKAGES)) return"))
        assertTrue(service.contains("findPlatformRootNodeForPackage(RAPIDO_CAPTAIN_PACKAGE) == null"))
        assertTrue(service.contains("pendingPackageName = RAPIDO_CAPTAIN_PACKAGE"))
        assertTrue(service.contains("offer = offer, rootNode = verifiedRoot, liveRuntime = true"))
        assertTrue(service.contains("liveOfferIdentity.observeVisibleCards("))
        assertTrue(service.contains("hasStopBadgeOnVerifiedOffer(freshRoot)"))
        assertTrue(service.contains("parsed.copy(isMultiStopOrder = true)"))
        assertTrue(service.contains("windowList.firstOrNull"))
        assertTrue(service.contains("window.layer < topApplicationLayer"))
        assertTrue(service.contains("isMatchingPlatformPackage(winPkg, targetPackage)"))
    }
    @Test
    fun incompleteLiveOffers_waitUntilRequiredFieldsExist() {
        val complete = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 109f,
            pickupDistanceKm = 1.2f, dropDistanceKm = 5.0f,
            pickupArea = "Shalibanda", dropArea = "Abids"
        )
        val config = RideFilterConfig()
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(complete, config))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(complete.copy(pickupDistanceKm = null), config))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(complete.copy(dropDistanceKm = null), config))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(complete.copy(dropArea = "Not available"), config))
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(
            complete.copy(dropDistanceKm = null, dropArea = ""),
            config.copy(isFastestModeEnabled = true)
        ))
    }

    @Test
    fun missingDistance_cannotPassEnabledMaxPickupOrMaxDrop() {
        val config = RideFilterConfig(
            fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 8f)
        )
        val ride = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 120f,
            pickupDistanceKm = 1f, dropDistanceKm = 6f,
            pickupArea = "Shalibanda", dropArea = "Abids"
        )
        val noPickup = engine.evaluateRide(ride.copy(pickupDistanceKm = null), config)
        val noDrop = engine.evaluateRide(ride.copy(dropDistanceKm = null), config)
        assertEquals(RuleDecision.IGNORE, noPickup.decision)
        assertEquals(RuleDecision.IGNORE, noDrop.decision)
        assertTrue(noPickup.reason.contains("Pickup distance missing"))
        assertTrue(noDrop.reason.contains("Drop distance missing"))
    }

    @Test
    fun floatingRootAndFailedReadDiagnostics_areCovered() {
        fun readMainSource(relativePath: String): String {
            val direct = File("src/main/java/com/example/$relativePath")
            return (if (direct.exists()) direct else File("app/src/main/java/com/example/$relativePath")).readText()
        }
        val parser = readMainSource("platform/PlatformAdapters.kt")
        val service = readMainSource("service/RideAccessibilityService.kt")
        val hook = readMainSource("service/ScreenshotHistoryHook.kt")
        assertTrue(parser.contains("while (current != null && depth <= 8)"))
        assertTrue(parser.contains("if (current == rootNode) break"))
        assertTrue(service.contains("RAPIDO_RETRY_EXHAUSTED_ROOT"))
        assertTrue(service.contains("RAPIDO_EXACT_CARD_INCOMPLETE"))
        assertTrue(service.contains("RAPIDO_EXACT_CARD_UNVERIFIED"))
        assertTrue(service.contains("RAPIDO_AMBIGUOUS_IDENTICAL_CARDS_SKIPPED"))
        assertTrue(service.contains("RAPIDO_DUPLICATE_SUPPRESSED_SERVICE"))
        assertTrue(service.contains("liveOfferIdentity.observeVisibleCards("))
        assertTrue(service.contains("if (uniqueOffers.size != exactCards.size)"))
        assertTrue(hook.contains("result.appliedRule == \"RAPIDO_BUNDLE_IGNORED\""))
        assertTrue(hook.contains("RAPIDO_HISTORY_WRITE_SUCCESS"))
    }

}
