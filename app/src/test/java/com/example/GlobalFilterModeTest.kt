package com.example

import com.example.model.*
import com.example.rules.RideRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GlobalFilterModeTest {
    private val engine = RideRuleEngine()
    private fun offer(fare: Float = 150f, pickup: Float? = 1f, drop: Float? = 6f) =
        RideRuleInput(RidePlatform.RAPIDO, fare, pickup, "Old City", drop, "Hitech City")

    @Test fun retiredGlobalModeAlwaysUsesAllMainCriteria() {
        FilterMode.values().forEach { legacyMode ->
            val config = RideFilterConfig(
                filterMode = legacyMode,
                fareFilterConfig = FareFilterConfig(100f),
                distanceFilterConfig = DistanceFilterConfig(2f, 8f),
                additionalNormalFilters = emptyList()
            )
            assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(offer(), config).decision)
            assertNotEquals(RuleDecision.ACCEPT, engine.evaluateRide(offer(fare = 90f), config).decision)
            assertNotEquals(RuleDecision.ACCEPT, engine.evaluateRide(offer(pickup = 3f), config).decision)
            assertNotEquals(RuleDecision.ACCEPT, engine.evaluateRide(offer(drop = 9f), config).decision)
        }
    }

    @Test fun retiredExtraAmountRulesCannotRescueFailedMainOrMultipleFilters() {
        val config = RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = emptyList(),
            extraAmountFilters = listOf(DynamicFilterRule("legacy-extra", true, 20f, 2f, 8f))
        )
        val result = engine.evaluateRide(
            offer(fare = 10f, pickup = 0.5f, drop = 2f).copy(extraAmountInRupees = 50f),
            config
        )
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_HOME_FILTERS_ENABLED_RULE", result.appliedRule)
    }
}
