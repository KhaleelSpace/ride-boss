package com.example

import com.example.model.DynamicFilterRule
import com.example.model.FareFilterConfig
import com.example.model.DistanceFilterConfig
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.platform.RapidoAdapter
import com.example.rules.RideRuleEngine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Normal = Main OR enabled Multiple. Extra = enabled green-header +₹ filters.
 * Eligibility = Normal OR Extra; NO GO still wins before either family.
 */
class NormalExtraOrCompositionTest {
    private val engine = RideRuleEngine()
    private val normal = DynamicFilterRule("normal-two", true, 150f, 1f, 7f)
    private val extra = DynamicFilterRule("extra-one", true, 30f, 1f, 7f)
    private val offer = RideRuleInput(
        platform = RidePlatform.RAPIDO,
        fareInRupees = 121f, baseFareInRupees = 81f,
        extraAmountInRupees = 40f, tipFareInRupees = 40f,
        pickupDistanceKm = 0.6f, pickupArea = "Mecca Masjid",
        dropDistanceKm = 5f, dropArea = "Hitech City"
    )
    private fun config(
        main: Boolean = false,
        multiple: Boolean = true,
        extraMaster: Boolean = true,
        normalEnabled: Boolean = true,
        extraEnabled: Boolean = true
    ) = RideFilterConfig(
        isMainFilterEnabled = main,
        fareFilterConfig = FareFilterConfig(150f),
        distanceFilterConfig = DistanceFilterConfig(1f, 7f),
        additionalNormalFilters = listOf(normal.copy(enabled = normalEnabled)),
        extraAmountFilters = listOf(extra.copy(enabled = extraEnabled)),
        multipleFiltersMasterEnabled = multiple,
        extraFiltersMasterEnabled = extraMaster
    )

    @Test fun normalOnlyMatchAllowsRideWhenExtraFails() {
        val result = engine.evaluateRide(offer.copy(extraAmountInRupees = 10f),
            config(main = true, multiple = false))
        // Main normally requires 150; adjust Normal to match total 121.
        val normalPass = config(main = true, multiple = false).copy(
            fareFilterConfig = FareFilterConfig(100f)
        )
        val winner = engine.evaluateRide(offer.copy(extraAmountInRupees = 10f), normalPass)
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals(RuleDecision.ACCEPT, winner.decision)
        assertEquals("STANDARD_ACCEPT_RULE", winner.appliedRule)
    }

    @Test fun extraOnlyMatchRescuesRideWhenAllEnabledNormalFiltersFail() {
        val result = engine.evaluateRide(offer, config(main = true, multiple = true))
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("EXTRA_FILTER_1_ACCEPT_RULE", result.appliedRule)
    }

    @Test fun bothMatchReturnsOneDeterministicAcceptDecision() {
        val both = config(main = true).copy(fareFilterConfig = FareFilterConfig(100f))
        val result = engine.evaluateRide(offer, both)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
        // A single ACCEPT decision reaches one coordinator action, not one per filter.
        assertTrue(result.reason.contains("Main Filter"))
    }

    @Test fun neitherFamilyMatchesStaysFiltered() {
        val result = engine.evaluateRide(offer.copy(extraAmountInRupees = 20f), config(main = true))
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.appliedRule)
    }

    @Test fun extraMasterOffDoesNotAffectPassingNormalFamily() {
        val passingMain = config(main = true, extraMaster = false)
            .copy(fareFilterConfig = FareFilterConfig(100f))
        val pass = engine.evaluateRide(offer, passingMain)
        assertEquals(RuleDecision.ACCEPT, pass.decision)
        assertEquals("STANDARD_ACCEPT_RULE", pass.appliedRule)
        val fail = engine.evaluateRide(offer, config(main = true, extraMaster = false))
        assertEquals(RuleDecision.IGNORE, fail.decision)
    }

    @Test fun multipleMasterOffDoesNotAffectPassingExtraFamily() {
        val result = engine.evaluateRide(offer, config(main = false, multiple = false))
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("EXTRA_FILTER_1_ACCEPT_RULE", result.appliedRule)
    }

    @Test fun disabledIndividualSwitchesDoNotQualifyAnyFamily() {
        val result = engine.evaluateRide(offer,
            config(main = false, normalEnabled = false, extraEnabled = false))
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_HOME_FILTERS_ENABLED_RULE", result.appliedRule)
    }

    @Test fun missingHeaderExtraDoesNotBlockPassingNormalFamily() {
        val passingNormal = config(main = true).copy(fareFilterConfig = FareFilterConfig(100f))
        val result = engine.evaluateRide(offer.copy(extraAmountInRupees = null), passingNormal)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }

    @Test fun missingHeaderExtraCannotRescueFailedNormalFamily() {
        val result = engine.evaluateRide(offer.copy(extraAmountInRupees = null), config(main = true))
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertTrue(result.reason.contains("verified +₹"))
    }

    @Test fun noGoHardBlockOverridesBothMatchingFamilies() {
        val both = config(main = true).copy(fareFilterConfig = FareFilterConfig(100f))
        val blocked = NoGoGroup(id = "blocked", name = "Blocked drops", areas = listOf("Hitech City"))
        val result = engine.evaluateRide(offer, both, noGoAreas = listOf(blocked))
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertEquals("NO_GO_AREA_RULE", result.appliedRule)
    }

    @Test fun headerTip40NotBase81OrTotal121UsedForExtraEligibility() {
        val adapter = RapidoAdapter()
        val parsed = adapter.parseNodeTexts(listOf("₹81 + ₹40", "Pickup 0.6 km", "Drop 5 km",
            "Mecca Masjid", "Hitech City"))!!
        assertEquals(81f, parsed.baseFareInRupees!!, 0.01f)
        assertEquals(121f, parsed.fareInRupees, 0.01f)
        assertEquals(40f, parsed.extraAmountInRupees!!, 0.01f)
        val onlyExtra = config(main = false, multiple = false).copy(
            extraAmountFilters = listOf(DynamicFilterRule("extra-min50", true, 50f, 1f, 7f))
        )
        val result = engine.evaluateRide(parsed, onlyExtra)
        assertEquals(RuleDecision.IGNORE, result.decision)
        assertTrue(result.reason.contains("extra ₹40"))
        // Total ₹121 or base ₹81 must NOT satisfy extra minimum ₹50.
    }

    @Test fun unverifiedCustomerAddedBannerDoesNotBecomeHeaderExtra() {
        val parsed = RapidoAdapter().parseNodeTexts(
            listOf("₹81", "Customer added ₹40 extra", "Pickup 0.6 km",
                "Drop 5 km", "Mecca Masjid", "Hitech City"))!!
        assertNull(parsed.extraAmountInRupees)
        assertEquals(RuleDecision.IGNORE,
            engine.evaluateRide(parsed, config(main = false, multiple = false)).decision)
    }

    @Test fun oneRuleEngineResultAndUnmodifiedClickPathContract() {
        val rules = source("rules/RideRuleEngine.kt")
        assertTrue(rules.contains("val positiveFilterMatch = normalMatch != null || extraMatch != null"))
        assertTrue(rules.contains("val matchedCandidate = normalMatch ?: extraMatch"))
        assertTrue(rules.contains("if (!positiveFilterMatch)"))
        assertTrue(rules.indexOf("val matchedNoGo =") < rules.indexOf("val evaluatedNormal ="))
        assertTrue(rules.contains("filterConfig.multipleFiltersMasterEnabled && rule.enabled"))
        assertTrue(rules.contains("filterConfig.extraFiltersMasterEnabled && rule.enabled"))
        assertTrue(rules.contains("input.extraAmountInRupees"))
        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(coordinator.contains("val ruleResult = ruleEngine.evaluateRide("))
        assertTrue(coordinator.contains("if (ruleResult.decision == RuleDecision.ACCEPT)"))
        assertFalse(rules.contains("performAcceptWithResult("))
    }

    private fun source(relative: String): String {
        val path = "src/main/java/com/example/$relative"
        return listOf(File(path), File("app/$path")).first { it.isFile }.readText()
    }
}
