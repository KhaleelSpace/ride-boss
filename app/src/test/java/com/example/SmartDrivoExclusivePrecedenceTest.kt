package com.example

import com.example.model.*
import com.example.rules.RideRuleEngine
import com.example.rules.SmartDrivoEarningsPolicy
import org.junit.Assert.*
import org.junit.Test

class SmartDrivoExclusivePrecedenceTest {
    private val engine = RideRuleEngine()

    private fun offer(
        fare: Float = 180f,
        pickup: Float? = 1f,
        drop: Float? = 6f,
        destination: String = "Hitech City"
    ) = RideRuleInput(
        platform = RidePlatform.RAPIDO,
        fareInRupees = fare,
        pickupDistanceKm = pickup,
        pickupArea = "Old City",
        dropDistanceKm = drop,
        dropArea = destination
    )

    private fun eligibleConfig(mode: ExclusiveSmartFilterMode) = RideFilterConfig(
        exclusiveSmartFilterMode = mode,
        fareMatchMinFareRupees = 100f,
        fareMatchMaxFareRupees = 250f,
        distanceMatchMaxPickupKm = 1.5f,
        distanceMatchMaxDropKm = 8f,
        kmEarningsSets = listOf(KmEarningsSet("km-1", true, 2f, 4f, 25f)),
        minHourlyRupeesPerHour = 250f,
        minHourlyMaxPickupKm = 2f,
        isMainFilterEnabled = false,
        additionalNormalFilters = emptyList(),
        extraAmountFilters = emptyList()
    )

    @Test fun noGoIsAuthoritativeForEveryExclusiveModeAndQuickRandom() {
        val blocked = listOf(NoGoGroup("no", "Blocked", areas = listOf("Hitech City")))
        val modes = listOf(
            ExclusiveSmartFilterMode.FARE_MATCH,
            ExclusiveSmartFilterMode.DISTANCE_MATCH,
            ExclusiveSmartFilterMode.KM_EARNINGS,
            ExclusiveSmartFilterMode.MINIMUM_HOURLY
        )
        modes.forEach { mode ->
            val result = engine.evaluateRide(offer(), eligibleConfig(mode), blocked)
            assertEquals(mode.name, "NO_GO_AREA_RULE", result.appliedRule)
            assertNotEquals(mode.name, RuleDecision.ACCEPT, result.decision)
        }
        val quickRandom = engine.evaluateRide(
            offer(), eligibleConfig(ExclusiveSmartFilterMode.STANDARD).copy(isFastestModeEnabled = true),
            blocked
        )
        assertEquals("NO_GO_AREA_RULE", quickRandom.appliedRule)
        assertNotEquals(RuleDecision.ACCEPT, quickRandom.decision)
    }

    @Test fun goToMismatchIsNotBypassedByExclusiveModesOrQuickRandom() {
        val goTo = listOf(GoToGroup("go", "Preferred", areas = listOf("Airport")))
        listOf(
            ExclusiveSmartFilterMode.FARE_MATCH,
            ExclusiveSmartFilterMode.DISTANCE_MATCH,
            ExclusiveSmartFilterMode.KM_EARNINGS,
            ExclusiveSmartFilterMode.MINIMUM_HOURLY
        ).forEach { mode ->
            val result = engine.evaluateRide(offer(), eligibleConfig(mode), goToGroups = goTo)
            assertEquals(mode.name, "GO_TO_AREA_MISMATCH_RULE", result.appliedRule)
            assertNotEquals(mode.name, RuleDecision.ACCEPT, result.decision)
        }
        val speed = engine.evaluateRide(
            offer(), eligibleConfig(ExclusiveSmartFilterMode.STANDARD).copy(isFastestModeEnabled = true),
            goToGroups = goTo
        )
        assertEquals("GO_TO_AREA_MISMATCH_RULE", speed.appliedRule)
    }

    @Test fun goToCustomFailureCannotBeRescuedByExclusiveMode() {
        val custom = listOf(GoToGroup(
            id = "custom", name = "Hitech Custom", areas = listOf("Hitech City"),
            overrideMinFare = true, minFareRupees = 300f
        ))
        listOf(
            ExclusiveSmartFilterMode.FARE_MATCH,
            ExclusiveSmartFilterMode.DISTANCE_MATCH,
            ExclusiveSmartFilterMode.KM_EARNINGS,
            ExclusiveSmartFilterMode.MINIMUM_HOURLY
        ).forEach { mode ->
            val result = engine.evaluateRide(offer(), eligibleConfig(mode), goToGroups = custom)
            assertEquals(mode.name, "MIN_FARE_FILTER_RULE", result.appliedRule)
            assertNotEquals(mode.name, RuleDecision.ACCEPT, result.decision)
        }
    }

    @Test fun goToCustomPassKeepsExistingCustomDecisionPriority() {
        val custom = listOf(GoToGroup(
            id = "custom", name = "Hitech Custom", areas = listOf("Hitech City"),
            overrideMinFare = true, minFareRupees = 150f
        ))
        val result = engine.evaluateRide(
            offer(), eligibleConfig(ExclusiveSmartFilterMode.KM_EARNINGS).copy(
                kmEarningsSets = listOf(KmEarningsSet("too-strict", true, 0.1f, 20f, 900f))
            ), goToGroups = custom
        )
        assertEquals("GO_TO_CUSTOM_ACCEPT_RULE", result.appliedRule)
        assertEquals(RuleDecision.ACCEPT, result.decision)
    }

    @Test fun standardModeRemainsTheExistingNormalFilterPath() {
        val config = RideFilterConfig(
            exclusiveSmartFilterMode = ExclusiveSmartFilterMode.STANDARD,
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 150f),
            distanceFilterConfig = DistanceFilterConfig(1.5f, 8f)
        )
        val pass = engine.evaluateRide(offer(), config)
        assertEquals("STANDARD_ACCEPT_RULE", pass.appliedRule)
        assertEquals(RuleDecision.ACCEPT, pass.decision)
        val fail = engine.evaluateRide(offer(fare = 100f), config)
        // Keep the existing engine's aggregated failure rule/diagnostic behavior unchanged.
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", fail.appliedRule)
        assertTrue(fail.reason.contains("Fare"))
        assertNotEquals(RuleDecision.ACCEPT, fail.decision)
    }

    @Test fun missingOrInvalidDataNeverQualifiesTheExclusivePolicy() {
        val sets = listOf(KmEarningsSet("a", true, 2f, 4f, 25f))
        assertEquals("KM_EARNINGS_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(drop = null), sets).rule)
        assertEquals("KM_EARNINGS_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(drop = 0f), sets).rule)
        assertEquals("MIN_HOURLY_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateMinimumHourly(offer(pickup = null), 200f, 2f).rule)
        assertEquals("DISTANCE_MATCH_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateDistanceMatch(offer(drop = Float.NaN), 2f, 8f).rule)
        assertEquals("FARE_MATCH_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateFareMatch(offer(fare = Float.NaN), 100f, 200f).rule)
    }

    @Test fun quickRandomCannotRunWhileGoToIsEnabledEvenWhenDestinationMatches() {
        val goTo = listOf(GoToGroup("go", "Preferred", areas = listOf("Hitech City")))
        val result = engine.evaluateRide(
            offer(), eligibleConfig(ExclusiveSmartFilterMode.STANDARD).copy(isFastestModeEnabled = true),
            goToGroups = goTo
        )
        assertEquals("FASTEST_MODE_GO_TO_CONFLICT", result.appliedRule)
        assertNotEquals(RuleDecision.ACCEPT, result.decision)
    }

    @Test fun fareMatchUsesInclusiveRangeAndRejectsUnconfiguredOrReversedBounds() {
        assertTrue(SmartDrivoEarningsPolicy.evaluateFareMatch(offer(fare = 100f), 100f, 180f).matched)
        assertTrue(SmartDrivoEarningsPolicy.evaluateFareMatch(offer(fare = 180f), 100f, 180f).matched)
        assertEquals("FARE_MATCH_INVALID_SETTINGS",
            SmartDrivoEarningsPolicy.evaluateFareMatch(offer(), null, null).rule)
        assertEquals("FARE_MATCH_INVALID_SETTINGS",
            SmartDrivoEarningsPolicy.evaluateFareMatch(offer(), 250f, 100f).rule)
    }

    @Test fun distanceMatchUsesIndependentMaximumPickupAndDropDistances() {
        assertTrue(SmartDrivoEarningsPolicy.evaluateDistanceMatch(offer(pickup = 1f, drop = 6f), 1f, 6f).matched)
        assertFalse(SmartDrivoEarningsPolicy.evaluateDistanceMatch(offer(pickup = 1.1f), 1f, 6f).matched)
        assertFalse(SmartDrivoEarningsPolicy.evaluateDistanceMatch(offer(drop = 6.1f), 1f, 6f).matched)
    }

    @Test fun kmEarningsOrAndAndDropOnlyFormulaRemainStable() {
        val valid = KmEarningsSet("second", true, 1.2f, 4f, 30f)
        val invalid = KmEarningsSet("first", true)
        val result = SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(), listOf(invalid, valid))
        assertTrue(result.matched)
        assertEquals(30f, result.effectiveRupeesPerDropKm ?: 0f, 0.001f)
    }

    @Test fun liveCompletenessUsesOnlyTheFieldsRequiredByEachMode() {
        val basic = offer(destination = "Hitech City")
        val noDistances = basic.copy(pickupDistanceKm = null, dropDistanceKm = null)
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(
            noDistances, eligibleConfig(ExclusiveSmartFilterMode.FARE_MATCH)
        ))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            noDistances, eligibleConfig(ExclusiveSmartFilterMode.DISTANCE_MATCH)
        ))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            noDistances, eligibleConfig(ExclusiveSmartFilterMode.KM_EARNINGS)
        ))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            noDistances, eligibleConfig(ExclusiveSmartFilterMode.MINIMUM_HOURLY)
        ))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            noDistances, eligibleConfig(ExclusiveSmartFilterMode.STANDARD)
        ))
    }

    @Test fun destinationRemainsRequiredForExclusiveModesSoNoGoCannotBeSkipped() {
        val missingDestination = offer().copy(dropArea = "Not available")
        listOf(
            ExclusiveSmartFilterMode.FARE_MATCH,
            ExclusiveSmartFilterMode.DISTANCE_MATCH,
            ExclusiveSmartFilterMode.KM_EARNINGS,
            ExclusiveSmartFilterMode.MINIMUM_HOURLY
        ).forEach { mode ->
            assertTrue(
                "Destination required for $mode",
                RideRuleEngine.isLiveOfferIncomplete(missingDestination, eligibleConfig(mode))
            )
        }
    }

    @Test fun fareMatchDoesNotTreatMissingOrZeroFareAsComplete() {
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            offer(fare = 0f), eligibleConfig(ExclusiveSmartFilterMode.FARE_MATCH)
        ))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            offer(fare = Float.NaN), eligibleConfig(ExclusiveSmartFilterMode.FARE_MATCH)
        ))
    }

    @Test fun minimumHourlyUsesTwentyKmphAndFiveMinuteWait() {
        val result = SmartDrivoEarningsPolicy.evaluateMinimumHourly(offer(175f, 2f, 8f), 300f, 2f)
        assertTrue(result.matched)
        assertEquals(35f, result.estimatedTripMinutes ?: 0f, 0.001f)
        assertEquals(300f, result.estimatedHourlyRupees ?: 0f, 0.001f)
    }
}
