package com.example

import com.example.model.DynamicFilterRule
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.rules.RideRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/** Retired Extra Amount rules never participate; Main and Multiple remain independent alternatives. */
class NormalExtraOrCompositionTest {
    private val engine = RideRuleEngine()
    private val offer = RideRuleInput(
        platform = RidePlatform.RAPIDO, fareInRupees = 121f,
        pickupDistanceKm = 0.6f, pickupArea = "Mecca Masjid",
        dropDistanceKm = 5f, dropArea = "Hitech City",
        extraAmountInRupees = 40f
    )

    @Test fun legacyExtraAmountRulesCannotAcceptWhenNormalFiltersAreDisabled() {
        val config = RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = emptyList(),
            extraAmountFilters = listOf(DynamicFilterRule("legacy-extra", true, 30f, 1f, 7f))
        )
        val result = engine.evaluateRide(offer, config)
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_HOME_FILTERS_ENABLED_RULE", result.appliedRule)
    }

    @Test fun MainAndMultipleFiltersRemainIndependentOrAlternatives() {
        val config = RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = listOf(DynamicFilterRule("normal-two", true, 100f, 1f, 7f)),
            extraAmountFilters = listOf(DynamicFilterRule("legacy-extra", true, 500f, 0.1f, 1f))
        )
        val result = engine.evaluateRide(offer, config)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_2_ACCEPT_RULE", result.appliedRule)
    }
}
