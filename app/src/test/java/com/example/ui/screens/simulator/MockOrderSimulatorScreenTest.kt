package com.example.ui.screens.simulator

import com.example.model.RidePlatform
import com.example.model.RuleDecision
import org.junit.Assert.assertEquals
import org.junit.Test

class MockOrderSimulatorScreenTest {

    @Test
    fun rapidoRejectDecisionUsesWouldRejectHeadline() {
        assertEquals(
            "WOULD REJECT",
            mockOrderDecisionHeadline(RidePlatform.RAPIDO, RuleDecision.REJECT)
        )
    }

    @Test
    fun noGoRejectIsNotDisplayedAsIgnore() {
        val headline = mockOrderDecisionHeadline(RidePlatform.RAPIDO, RuleDecision.REJECT)

        assertEquals("WOULD REJECT", headline)
        assertEquals(false, headline == "WOULD IGNORE")
    }

    @Test
    fun ignoreDecisionKeepsWouldIgnoreHeadline() {
        assertEquals(
            "WOULD IGNORE",
            mockOrderDecisionHeadline(RidePlatform.RAPIDO, RuleDecision.IGNORE)
        )
    }

    @Test
    fun skipDecisionUsesWouldSkipHeadline() {
        assertEquals(
            "WOULD SKIP",
            mockOrderDecisionHeadline(RidePlatform.RAPIDO, RuleDecision.SKIP)
        )
    }

    @Test
    fun uberKeepsRideRulesPrefixForEachDecision() {
        assertEquals(
            "RIDE RULES: WOULD REJECT",
            mockOrderDecisionHeadline(RidePlatform.UBER, RuleDecision.REJECT)
        )
    }
}
