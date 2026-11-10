package com.example

import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.platform.RapidoAdapter
import com.example.rules.RideRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicExtraAmountFiltersTest {
    private val rapido = RapidoAdapter()
    private val card = listOf("Pickup 0.6 km", "Drop 7.2 km", "Mecca Masjid", "Hitech City")

    @Test fun screenshot103Plus37Banner30Uses37() {
        val details = rapido.parseNodeTexts(listOf("₹103 + ₹37", "Customer added ₹30 extra") + card)
        assertEquals(140f, details!!.fareInRupees, 0.01f)
        assertEquals(103f, details.baseFareInRupees!!, 0.01f)
        assertEquals(37f, details.extraAmountInRupees!!, 0.01f)
    }

    @Test fun screenshot86Plus14Banner5Uses14() {
        val details = rapido.parseNodeTexts(listOf("₹86 + ₹14", "Customer added ₹5 extra") + card)
        assertEquals(100f, details!!.fareInRupees, 0.01f)
        assertEquals(14f, details.extraAmountInRupees!!, 0.01f)
    }

    @Test fun customerBannerOnlyIsNotHeaderExtra() {
        val details = rapido.parseNodeTexts(listOf("₹86", "Customer added ₹30 extra") + card)
        assertEquals(86f, details!!.fareInRupees, 0.01f)
        assertNull(details.extraAmountInRupees)
    }

    @Test fun bannerBeforeHeaderDoesNotBecomeBaseFare() {
        val details = rapido.parseNodeTexts(listOf("Customer added ₹30 extra", "₹86") + card)
        assertEquals(86f, details!!.fareInRupees, 0.01f)
        assertNull(details.extraAmountInRupees)
    }

    @Test fun extraRuleMatchesHeaderExtraWithIndependentDistanceConstraints() {
        val input = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 140f, extraAmountInRupees = 37f,
            pickupDistanceKm = 0.6f, dropDistanceKm = 7.2f,
            pickupArea = "Mecca Masjid", dropArea = "Hitech City"
        )
        val config = RideFilterConfig(
            isMainFilterEnabled = false, additionalNormalFilters = emptyList(),
            extraAmountFilters = listOf(DynamicFilterRule("extra-one", true, 30f, 1f, 8f))
        )
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(input, config).decision)
        assertEquals(RuleDecision.IGNORE, RideRuleEngine().evaluateRide(
            input.copy(extraAmountInRupees = null), config).decision)
    }

    @Test fun missingHeaderExtraNeverRescuedByDistanceOnlyExtraRule() {
        val input = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 100f,
            extraAmountInRupees = null, pickupDistanceKm = 0.4f,
            dropDistanceKm = 1.2f, pickupArea = "A", dropArea = "B"
        )
        val config = RideFilterConfig(
            isMainFilterEnabled = false, additionalNormalFilters = emptyList(),
            extraAmountFilters = listOf(DynamicFilterRule("distance-extra", true, null, 1f, 3f))
        )
        val result = RideRuleEngine().evaluateRide(input, config)
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertTrue(result.reason.contains("verified +₹"))
    }

    @Test fun normalOrExtraFiltersAreAlternativesNotAndRequirements() {
        val input = RideRuleInput(
            RidePlatform.RAPIDO, 90f, 0.6f, "Pickup", 7.2f, "Drop",
            extraAmountInRupees = 37f
        )
        val config = RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = listOf(DynamicFilterRule("normal", true, 200f, 1f, 8f)),
            extraAmountFilters = listOf(DynamicFilterRule("extra", true, 30f, 1f, 8f))
        )
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(input, config).decision)
    }

    @Test fun migrationKeepsAllSixOriginalIdentitiesAndCriteria() {
        val source = RideFilterConfig(isFilter2Enabled = true)
        val migrated = DynamicFilterRules.fromLegacy(source)
        assertEquals(5, migrated.size)
        assertEquals("legacy-filter-2", migrated[0].id)
        assertTrue(migrated[0].enabled)
        assertEquals(80f, migrated[0].minimumRupees!!, 0.01f)
        assertEquals("legacy-filter-6", migrated[4].id)
        assertFalse(migrated[4].enabled)
    }

    @Test fun dragOrderAndUndoPreserveStableIdentity() {
        val a = DynamicFilterRule("stable-a", true, 80f, 1f, 8f)
        val b = DynamicFilterRule("stable-b", true, 90f, 2f, 9f)
        assertEquals(listOf("stable-b", "stable-a"),
            DynamicFilterRules.move(listOf(a,b),0,1).map { it.id })
        assertEquals(listOf(a, b), DynamicFilterRules.restore(listOf(b), a, 0))
        assertEquals(listOf(a,b), DynamicFilterRules.addOne(listOf(a,b)).take(2))
    }

    @Test fun validationCatchesNewDuplicateDecimalEquivalentAndInvalidEnabledRule() {
        val a = DynamicFilterRule("a", true, 80.0f, 1.0f, 8.0f)
        val b = DynamicFilterRule("b", true, 80f, 1f, 8f)
        assertTrue(DynamicFilterRules.hasNewDuplicate(a, listOf(b)))
        assertFalse(DynamicFilterRules.allValid(listOf(DynamicFilterRule("bad", true))))
        assertFalse(DynamicFilterRules.allValid(listOf(DynamicFilterRule("empty-disabled"))))
    }
}
