package com.example

import com.example.ui.screens.history.acceptedHistoryMatchSummary
import com.example.ui.screens.history.sanitizeDisplayReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryCompactReasonTest {

    private fun historySummary(reason: String): String =
        acceptedHistoryMatchSummary(reason, localTimestamp(15, 0))

    private fun localTimestamp(hourOfDay: Int, minute: Int): Long =
        java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, hourOfDay)
            set(java.util.Calendar.MINUTE, minute)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis



    @Test fun pickupFailureUsesMaxInsteadOfMaximum() {
        assertEquals(
            "Pickup too far: 1.5 km • Max 0.8 km",
            sanitizeDisplayReason("Filter 2: Pickup 1.5 km exceeds maximum 0.8 km")
        )
    }

    @Test fun dropFailureUsesMaxInsteadOfMaximum() {
        assertEquals(
            "Drop too far: 4.8 km • Max 2.5 km",
            sanitizeDisplayReason("Main Filter: Drop 4.8 km exceeds maximum 2.5 km")
        )
    }

    @Test fun fareFailureUsesMinInsteadOfMinimumAndPreservesWholeNumbers() {
        assertEquals(
            "Fare too low: ₹70 • Min ₹78",
            sanitizeDisplayReason("Filter 12: Fare ₹70 is below minimum ₹78")
        )
    }

    @Test fun extraFailureUsesShortDriverFriendlyText() {
        assertEquals(
            "Extra too low: ₹18 • Min ₹20",
            sanitizeDisplayReason("Extra Filter 13: Header extra ₹18 below minimum ₹20")
        )
    }

    @Test fun missingVerifiedHeaderExtraHasOneShortReason() {
        assertEquals(
            "No extra amount found",
            sanitizeDisplayReason("Extra Filter 7: No verified +₹ extra in Rapido offer header")
        )
    }

    @Test fun multipleFailedFiltersShowOnlyFirstMeaningfulFailureInOriginalOrder() {
        val stored = listOf(
            "No enabled filter matched",
            "Main Filter: Drop 4.8 km exceeds maximum 2.5 km",
            "Filter 2: Pickup 1.5 km exceeds maximum 0.8 km",
            "Filter 16: Fare ₹70 is below minimum ₹78",
            "Extra Filter 20: Header extra ₹18 below minimum ₹20",
            "Latency 45 ms", "Clicks: 0"
        ).joinToString(" • ")
        val displayed = sanitizeDisplayReason(stored)
        assertEquals("Drop too far: 4.8 km • Max 2.5 km", displayed)
        assertFalse(displayed.contains("Filter"))
        assertFalse(displayed.contains("Extra"))
        assertFalse(displayed.contains("No enabled filter matched"))
        // Stored decision reason is not rewritten by the display formatter.
        assertTrue(stored.contains("Extra Filter 20:"))
    }

    @Test fun extraFailureCanBeFirstAndIsNotReorderedBehindNormalFailure() {
        assertEquals(
            "Extra too low: ₹18 • Min ₹20",
            sanitizeDisplayReason(
                "No enabled filter matched • Extra Filter 2: Header extra ₹18 below minimum ₹20" +
                    " • Filter 3: Drop 4.8 km exceeds maximum 2.5 km"
            )
        )
    }

    @Test fun rapidModeDistanceFailureDoesNotShowComparisonSymbols() {
        val shown = sanitizeDisplayReason("Random Mode: Pickup 1.5 km > Max 0.8 km")
        assertEquals("Pickup too far: 1.5 km • Max 0.8 km", shown)
        assertFalse(shown.contains(">"))
        assertFalse(shown.contains("<"))
    }

    @Test fun bundleAndGenericFallbackAreShort() {
        assertEquals("Bundle ride", sanitizeDisplayReason("Bundle Orders OFF"))
        assertEquals("No matching filter", sanitizeDisplayReason("No enabled filter matched"))
    }

    @Test fun metadataAndBundleTypePrefixDoNotOverrideFirstFailure() {
        assertEquals(
            "Fare too low: ₹70 • Min ₹78",
            sanitizeDisplayReason(
                "Bundle Order + Multi-Stop Order • No enabled filter matched" +
                    " • Main Filter: Fare ₹70 is below minimum ₹78" +
                    " • Extra Filter 1: No verified +₹ extra in Rapido offer header"
            )
        )
    }


    @Test fun historyDropEstimateUsesTheOrderTimestampLocalTime() {
        val reason =
            "PURE FILTER MATCHED: Main Filter MATCHED | Fare 90/80 PASS | " +
                "Pickup 0.3/0.6 km PASS | Drop 4.8/5 km PASS"

        val daytime = acceptedHistoryMatchSummary(reason, localTimestamp(15, 0))
        val night = acceptedHistoryMatchSummary(reason, localTimestamp(22, 0))

        assertTrue(daytime.contains("Drop time ~20 min"))
        assertTrue(night.contains("Drop time ~15 min"))
    }

    @Test fun acceptedTimeBasedHistoryUsesSmartDrivoStyleMatchedSummary() {
        assertEquals(
            "Time-Based Filter 4 · Fare ₹213/₹190 ✓ · Pickup 0.2/1 km ✓ · Drop 44/45 min ✓ · GO TO matched area: 'Sattar Bagh'",
            historySummary(
                "TIME-BASED FILTER 4 MATCHED | Fare 213/190 PASS | Pickup 0.2/1 km PASS | Drop 44/45 min PASS | " +
                    "Drop time is estimated from distance, not live traffic. • Matched Locality 'Sattar Bagh' • " +
                    "Detected 15:19:53.720 • Decision 15:19:53.7"
            )
        )
    }

    @Test fun acceptedTimeBasedHistoryShowsWinningNormalFilterAndTimeBasedGate() {
        assertEquals(
            "Main Filter · Fare ₹105/₹80 ✓ · Pickup 0.3/0.6 km ✓ · Drop 5.8/15 km ✓ · Drop time ~23 min · " +
                "Time-Based Filter 1 · Fare ₹105/₹80 ✓ · Pickup 0.3/0.6 km ✓ · Drop 28/35 min ✓ · " +
                "GO TO matched area: 'OC Titles'",
            historySummary(
                "Ride meets Main Filter (Fare: ₹105, Pickup: 0.3 km, Drop: 5.8 km) • " +
                    "PURE FILTER MATCHED: Main Filter MATCHED | Fare ₹105/₹80 PASS | " +
                    "Pickup 0.3/0.6 km PASS | Drop 5.8/15 km PASS | " +
                    "TIME-BASED FILTER 1 MATCHED | Fare 105/80 PASS | " +
                    "Pickup 0.3/0.6 km PASS | Drop 28/35 min PASS | " +
                    "Drop time is estimated from distance, not live traffic. • " +
                    "Matched Locality 'OC Titles'"
            )
        )
    }

    @Test fun acceptedHistoryShowsSmartOrderScoreReceipt() {
        assertEquals(
            "Main Filter · Fare ₹105/₹80 ✓ · Pickup 0.3/0.6 km ✓ · Drop 5.8/15 km ✓ · Drop time ~23 min · " +
                "Time-Based Filter 1 · Fare ₹105/₹80 ✓ · Pickup 0.3/0.6 km ✓ · Drop 28/35 min ✓ · " +
                "Smart Order 82/80 ✓ · GO TO matched area: 'OC Titles'",
            historySummary(
                "Ride meets Main Filter • PURE FILTER MATCHED: Main Filter MATCHED | " +
                    "Fare ₹105/₹80 PASS | Pickup 0.3/0.6 km PASS | Drop 5.8/15 km PASS | " +
                    "TIME-BASED FILTER 1 MATCHED | Fare 105/80 PASS | Pickup 0.3/0.6 km PASS | " +
                    "Drop 28/35 min PASS | SMART ORDER ACCEPT MATCHED | Score 82/80 | " +
                    "Base ₹100 + Tip ₹5 | Pickup 0.3 km | Drop 5.8 km | Total 6.1 km | " +
                    "Matched Locality 'OC Titles'"
            )
        )
    }

    @Test fun smartOrderSkippedOrMissingDataIsVisibleInHistory() {
        assertEquals(
            "Smart Order 72/80 ✗",
            historySummary(
                "SMART ORDER ACCEPT SKIPPED | Score 72/80 | Below target score."
            )
        )
        assertEquals(
            "Smart Order score unavailable ✗",
            historySummary(
                "SMART ORDER ACCEPT SKIPPED | Score unavailable/80 | Required data missing."
            )
        )
    }

    @Test fun smartOrderSkippedHistoryShowsNumericScoreAndMatchedAreaTogether() {
        assertEquals(
            "Smart Order 73/80 ✗ · GO TO matched area: 'Adjacent Zone'",
            historySummary(
                "SMART ORDER ACCEPT SKIPPED | Score 73/80 | Below target score. • " +
                    "Matched GO TO Area 'Adjacent Zone'"
            )
        )
    }

    @Test fun smartOrderSkippedHistoryKeepsGenericMatchedAreaWithNumericScore() {
        assertEquals(
            "Smart Order 73/80 ✗ · Matched area: 'NC Areas'",
            historySummary(
                "SMART ORDER ACCEPT SKIPPED | Score 73/80 | Below target score. • " +
                    "Matched Locality 'NC Areas'"
            )
        )
    }

    @Test fun unavailableSmartOrderScoreStillKeepsMatchedAreaContext() {
        assertEquals(
            "Smart Order score unavailable ✗ · GO TO matched area: 'Adjacent Zone'",
            historySummary(
                "SMART ORDER ACCEPT SKIPPED | Score unavailable/80 | Required data missing. • " +
                    "Matched GO TO Area 'Adjacent Zone'"
            )
        )
    }

    @Test fun acceptedTimeBasedHistoryShowsFailureMarkForAnyNonPassingComparison() {
        assertEquals(
            "Time-Based Filter 2 · Fare ₹90/₹100 ✗ · Pickup 0.4/0.8 km ✓ · Drop 22/20 min ✗",
            historySummary(
                "TB F2 NOT MATCHED | Fare 90/100 FAIL | Pickup 0.4/0.8 km PASS | Drop 22/20 min FAIL"
            )
        )
    }

    @Test fun acceptedGoToHistoryAddsMatchedAreaWordToTheReason() {
        assertEquals(
            "Matched GO TO 'Office' + Custom Area Settings · GO TO matched area: 'Sattar Bagh'",
            historySummary(
                "Matched GO TO 'Office' + Custom Area Settings • Matched Locality 'Sattar Bagh'"
            )
        )
    }

    @Test fun timeBasedHistoryReasonExpandsLegacyAbbreviationAndUsesPassFailWords() {
        val shown = sanitizeDisplayReason(
            "TB F1 NOT MATCHED \u00B7 Fare 132/80 \u2713 \u00B7 Pickup 0.4/0.6 km \u2713 \u00B7 Drop 30/20 min \u2717 \u00C2\u00B7 Drop time is estimated from distance, not live traffic."
        )
        assertEquals(
            "TIME-BASED FILTER 1 NOT MATCHED | Fare 132/80 PASS | Pickup 0.4/0.6 km PASS | Drop 30/20 min FAIL | Drop time is estimated from distance, not live traffic.",
            shown
        )
    }
    @Test fun rejectedPureFilterHistoryShowsClosestFilterMatchAndRedCrossToken() {
        assertEquals(
            "Filter 3 · Fare ₹92/₹95 ✗ · Pickup 0.6/0.7 km ✓ · Drop 4.1/5 km ✓ · Drop time ~18 min",
            historySummary(
                "No enabled filter matched • PURE FILTER CLOSEST: Filter 3 NOT MATCHED | " +
                    "Fare 92/95 FAIL | Pickup 0.6/0.7 km PASS | Drop 4.1/5 km PASS"
            )
        )
    }

    @Test fun acceptedPureFilterHistoryShowsTheActualMatchedFilter() {
        assertEquals(
            "Main Filter · Fare ₹213/₹190 ✓ · Pickup 0.2/1 km ✓ · Drop 13/15 km ✓ · Drop time ~44 min",
            historySummary(
                "Ride meets Main Filter • PURE FILTER MATCHED: Main Filter MATCHED | " +
                    "Fare 213/190 PASS | Pickup 0.2/1 km PASS | Drop 13/15 km PASS"
            )
        )
    }

    @Test fun closestFilterMatchCanBeAnExtraAmountFilter() {
        assertEquals(
            "Extra Filter 2 · Extra +₹18/+₹20 ✗ · Pickup 0.4/0.8 km ✓ · Drop 4.1/5 km ✓ · Drop time ~18 min",
            historySummary(
                "No enabled filter matched • PURE FILTER CLOSEST: Extra Filter 2 NOT MATCHED | " +
                    "Extra +₹18/₹20 FAIL | Pickup 0.4/0.8 km PASS | Drop 4.1/5 km PASS"
            )
        )
    }

    @Test fun closestFilterMatchCanBeTheMainFilter() {
        assertEquals(
            "Main Filter · Fare ₹281/₹80 ✓ · Pickup 0.9/0.6 km ✗ · Drop 12.3/15 km ✓ · Drop time ~42 min",
            historySummary(
                "No enabled filter matched • PURE FILTER CLOSEST: Main Filter NOT MATCHED | " +
                    "Fare 281/80 PASS | Pickup 0.9/0.6 km FAIL | Drop 12.3/15 km PASS"
            )
        )
    }

    @Test fun pureFilterHistoryShowsEstimatedDropJourneyTimeWithoutInventingATimeLimit() {
        val shown = historySummary(
            "No enabled filter matched • PURE FILTER CLOSEST: Filter 2 NOT MATCHED | " +
                "Fare 121/130 FAIL | Pickup 0.6/1 km PASS | Drop 4.1/5 km PASS"
        )
        assertTrue(shown.contains("Drop 4.1/5 km ✓"))
        assertTrue(shown.contains("Drop time ~18 min"))
        assertFalse(shown.contains("18/"))
    }

    @Test fun ignoredTimeBasedFilterHistoryKeepsTheClosestRowAndFailureCross() {
        assertEquals(
            "Time-Based Filter 10 · Fare ₹164/₹350 ✗ · Pickup 1.3/1.3 km ✓ · Drop 29/59 min ✓",
            historySummary(
                "TIME-BASED FILTER 10 NOT MATCHED | Fare 164/350 FAIL | " +
                    "Pickup 1.3/1.3 km PASS | Drop 29/59 min PASS"
            )
        )
    }

    @Test fun historyShowsExplicitNoGoAreaMatchAndRejectReason() {
        assertEquals(
            "NO GO matched area: 'Blocked Drop'",
            historySummary("Manual Choice — NO GO Drop Area: 'Blocked Drop' • Reject • Matched NO GO Area 'Blocked Drop'")
        )
    }

    @Test fun historyShowsExplicitGoToAreaMatch() {
        assertEquals(
            "GO TO matched area: 'Office'",
            historySummary("Matched GO TO Area 'Office'")
        )
    }

    @Test fun historyShowsGoToMismatchAsFailureWithoutChangingDecision() {
        assertEquals(
            "GO TO mismatch: drop is outside enabled areas ✗",
            historySummary("Manual Choice — Drop area 'Other' outside enabled GO TO areas")
        )
    }

    @Test fun legacyRapidoConfirmationReasonHidesCorruptedTimingMetadata() {
        val legacyBullet = "\u00E2\u20AC\u00A2"
        val legacyArrow = "\u00E2\u2020\u2019"
        val stored = "Accept not positively confirmed within 15000ms" +
            " $legacyBullet Detected 14:46:16.390" +
            " $legacyBullet Decision 14:46:16.390" +
            " $legacyArrow Matched Locality 'Falaknuma'"

        assertEquals(
            "Accept not positively confirmed within 15000ms",
            sanitizeDisplayReason(stored)
        )
        assertEquals(
            "Falaknuma",
            Regex("Matched Locality '([^']+)'").find(stored)?.groupValues?.get(1)
        )
        assertTrue(stored.contains(legacyBullet))
        assertTrue(stored.contains(legacyArrow))
    }


}
