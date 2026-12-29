package com.example

import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicFilterValidationTest {
    private val main = DynamicFilterRule("main-filter", true, 145f, 1.2f, 6.5f)
    private val normal = DynamicFilterRule("normal-1", true, 165f, 1.2f, 8.5f)
    private val extra = DynamicFilterRule("extra-1", true, 37f, 1.2f, 6.5f)

    @Test fun normalRuleMatchingMainIsRejectedEvenWhenOff() {
        val duplicateOfMain = main.copy(id = "normal-2", enabled = false)
        assertTrue(DynamicFilterRules.introducesDuplicate(
            edited = listOf(normal, duplicateOfMain),
            previouslySaved = listOf(normal),
            fixedPeers = listOf(main)
        ))
    }

    @Test fun normalRuleMatchingAnotherNormalIsRejectedEvenWhenOff() {
        val duplicateNormal = normal.copy(id = "normal-2", enabled = false)
        assertTrue(DynamicFilterRules.introducesDuplicate(
            edited = listOf(normal, duplicateNormal),
            previouslySaved = listOf(normal),
            fixedPeers = listOf(main)
        ))
    }

    @Test fun extraRulesCompareOnlyToOtherExtraRules() {
        val anotherExtra = extra.copy(id = "extra-2", enabled = false)
        assertTrue(DynamicFilterRules.introducesDuplicate(
            edited = listOf(extra, anotherExtra),
            previouslySaved = listOf(extra),
            fixedPeers = emptyList()
        ))
    }

    @Test fun sameNumericValuesInNormalAndExtraAreNotDuplicates() {
        val normalMatchingExtra = extra.copy(id = "normal-2")
        assertFalse(DynamicFilterRules.introducesDuplicate(
            edited = listOf(normalMatchingExtra),
            previouslySaved = emptyList(),
            fixedPeers = listOf(main)
        ))
        assertFalse(DynamicFilterRules.introducesDuplicate(
            edited = listOf(extra),
            previouslySaved = emptyList(),
            fixedPeers = emptyList()
        ))
    }

    @Test fun changingMainToDuplicateExistingNormalIsRejected() {
        val newMain = main.copy(
            minimumRupees = normal.minimumRupees,
            maxPickupKm = normal.maxPickupKm,
            maxDropKm = normal.maxDropKm
        )
        assertTrue(DynamicFilterRules.mainEditIntroducesDuplicate(main, newMain, listOf(normal)))
        assertTrue(DynamicFilterRules.mainEditIntroducesDuplicate(
            newMain.copy(enabled = false), newMain, listOf(normal.copy(enabled = false))
        ))
    }

    @Test fun savingUnchangedMainDoesNotBreakPreexistingLegacyDuplicates() {
        val legacyNormal = main.copy(id = "legacy-filter-2", enabled = false)
        assertFalse(DynamicFilterRules.mainEditIntroducesDuplicate(main, main, listOf(legacyNormal)))
        assertFalse(DynamicFilterRules.introducesDuplicate(
            edited = listOf(legacyNormal),
            previouslySaved = listOf(legacyNormal),
            fixedPeers = listOf(main)
        ))
    }

    @Test fun blankRulesCannotBeSavedRegardlessOfEnabledState() {
        val blankOff = DynamicFilterRule(id = "draft-off", enabled = false)
        val blankOn = blankOff.copy(id = "draft-on", enabled = true)
        assertFalse(DynamicFilterRules.allValid(listOf(blankOff)))
        assertFalse(DynamicFilterRules.allValid(listOf(blankOn)))
        assertTrue(DynamicFilterRules.allValid(listOf(blankOff.copy(maxPickupKm = 0.8f))))
        assertEquals("Enter at least one filter value.", DynamicFilterRules.EMPTY_RULE_MESSAGE)
    }

    @Test fun persistenceDropsBlankOffAndOnRulesButKeepsPopulatedRules() {
        val populated = DynamicFilterRule("populated", enabled = false, maxDropKm = 6.5f)
        val rules = listOf(
            DynamicFilterRule("blank-off", enabled = false),
            populated,
            DynamicFilterRule("blank-on", enabled = true)
        )
        assertEquals(listOf(populated), DynamicFilterRules.persistable(rules))
    }

    @Test fun multipleFiltersAllowsTenRowsWhileExtraAmountFiltersRemainAtFive() {
        val tenNormal = (1..DynamicFilterRules.MAX_NORMAL_RULES).map {
            DynamicFilterRule(id = "normal-rule-$it", minimumRupees = it.toFloat())
        }
        val fiveExtra = (1..DynamicFilterRules.MAX_EXTRA_RULES).map {
            DynamicFilterRule(id = "extra-rule-$it", minimumRupees = it.toFloat())
        }
        assertEquals(10, tenNormal.size)
        assertEquals(10, DynamicFilterRules.addOne(tenNormal).size)
        assertEquals(5, DynamicFilterRules.addOne(fiveExtra.take(4), DynamicFilterRules.MAX_EXTRA_RULES).size)
        assertEquals(5, DynamicFilterRules.addOne(fiveExtra, DynamicFilterRules.MAX_EXTRA_RULES).size)
        assertEquals("Maximum 10 Multiple Filters reached.", DynamicFilterRules.maximumMessage(false))
        assertEquals("Maximum 5 Extra Amount Filters reached.", DynamicFilterRules.maximumMessage(true))
    }

    @Test fun existingTwentyRulesRemainValidAndPersistableForSafeReductionToTen() {
        val existingTwenty = (1..DynamicFilterRules.MAX_STORED_RULES).map {
            DynamicFilterRule(id = "legacy-rule-$it", minimumRupees = it.toFloat())
        }
        assertTrue(DynamicFilterRules.allValid(existingTwenty))
        assertEquals(20, DynamicFilterRules.persistable(existingTwenty).size)

        val userReducedToTen = existingTwenty.take(DynamicFilterRules.MAX_NORMAL_RULES)
        assertTrue(DynamicFilterRules.allValid(userReducedToTen))
        assertEquals(10, userReducedToTen.size)
        assertFalse(DynamicFilterRules.allValid(existingTwenty + DynamicFilterRule("overflow", minimumRupees = 21f)))
    }

    @Test fun duplicateDialogUsesExactApprovedTitle() {
        assertEquals("Duplicate Filter Rule", DynamicFilterRules.DUPLICATE_DIALOG_TITLE)
    }
}
