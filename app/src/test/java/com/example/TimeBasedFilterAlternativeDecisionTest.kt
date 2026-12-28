package com.example

import com.example.model.RuleDecision
import com.example.model.RideRuleResult
import com.example.model.TimeBasedFilterDecisionPolicy
import com.example.model.TimeBasedFilterHistoryDetail
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeBasedFilterAlternativeDecisionTest {
    private fun matched() = TimeBasedFilterHistoryDetail(
        matched = true,
        rowNumber = 1,
        message = "TIME-BASED FILTER 1 MATCHED | Fare 159/100 PASS | Pickup 1.3/1.5 PASS | Drop 39/40 min PASS"
    )

    @Test
    fun matchingTimeBasedRowCanQualifyWhenHomeFiltersAreAllOff() {
        val result = TimeBasedFilterDecisionPolicy.applyAsAlternative(
            RideRuleResult(RuleDecision.IGNORE, "Turn on at least one filter", "NO_HOME_FILTERS_ENABLED_RULE"),
            matched()
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("TIME_BASED_FILTER_ACCEPT_RULE", result.appliedRule)
    }

    @Test
    fun matchingTimeBasedRowCanQualifyWhenEveryHomeFilterFamilyMisses() {
        val result = TimeBasedFilterDecisionPolicy.applyAsAlternative(
            RideRuleResult(RuleDecision.IGNORE, "No enabled filter matched", "ENABLED_FILTERS_NO_MATCH_RULE"),
            matched()
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
    }

    @Test
    fun matchingTimeBasedRowCannotOverrideNoGoOrGoToMismatch() {
        listOf("NO_GO_AREA_RULE", "GO_TO_AREA_MISMATCH_RULE").forEach { veto ->
            val result = TimeBasedFilterDecisionPolicy.applyAsAlternative(
                RideRuleResult(RuleDecision.REJECT, "Area veto", veto),
                matched()
            )
            assertEquals(veto, RuleDecision.REJECT, result.decision)
            assertEquals(veto, result.appliedRule)
        }
    }

    @Test
    fun unmatchedTimeBasedRowDoesNotChangeExistingHomeFilterDecision() {
        val original = RideRuleResult(RuleDecision.IGNORE, "Home filter miss", "ENABLED_FILTERS_NO_MATCH_RULE")
        val result = TimeBasedFilterDecisionPolicy.applyAsAlternative(
            original,
            TimeBasedFilterHistoryDetail(false, 1, "TIME-BASED FILTER 1 NOT MATCHED")
        )
        assertEquals(original, result)
    }

    @Test
    fun homeFilterAcceptRemainsAcceptedEvenWhenTimeBasedRowDoesNotMatch() {
        val original = RideRuleResult(RuleDecision.ACCEPT, "Main Filter matched", "STANDARD_ACCEPT_RULE")
        val result = TimeBasedFilterDecisionPolicy.applyAsAlternative(
            original,
            TimeBasedFilterHistoryDetail(false, 1, "TIME-BASED FILTER 1 NOT MATCHED")
        )
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
    }
}
