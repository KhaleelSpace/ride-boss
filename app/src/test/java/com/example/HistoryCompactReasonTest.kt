package com.example

import com.example.ui.screens.history.sanitizeDisplayReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryCompactReasonTest {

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
        val shown = sanitizeDisplayReason("Quick Random Mode: Pickup 1.5 km > Max 0.8 km")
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
}
