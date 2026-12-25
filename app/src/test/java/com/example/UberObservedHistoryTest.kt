package com.example

import com.example.database.RideHistoryEntity
import com.example.model.RideHistoryOutcome
import com.example.model.classifyRideHistoryOutcome
import com.example.model.isIgnoredRideHistoryRecord
import com.example.ui.screens.history.calculateHistorySnapshotTotals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UberObservedHistoryTest {
    private fun observedOffer() = RideHistoryEntity(
        id = "UBER_LIVE_TEST",
        platform = "Uber",
        dateString = "18 Dec 2026",
        timeString = "05:35 AM",
        fare = 50f,
        pickupDistance = 0.5f,
        pickupArea = "Jahanuma, Hyderabad 500053",
        dropDistance = 1.4f,
        dropArea = "Tad Bun, Hyderabad 500053",
        decision = "UBER_OBSERVED",
        decisionReason = "Pickup ETA: 4 min • Drop ETA: 4 min • Observed only; no Uber action taken.",
        processingTimeMs = 0L,
        screenshotRef = null,
        timestamp = 1_797_575_732_000L
    )

    @Test
    fun uberObservedIsItsOwnOutcomeAndNeverIgnored() {
        assertEquals(RideHistoryOutcome.OBSERVED, classifyRideHistoryOutcome("UBER_OBSERVED"))
        assertFalse(isIgnoredRideHistoryRecord("UBER_OBSERVED"))
    }

    @Test
    fun historySnapshotCountsObservedSeparatelyFromCustomerOutcomes() {
        val totals = calculateHistorySnapshotTotals(listOf(observedOffer()))
        assertEquals(1, totals.totalOrders)
        assertEquals(1, totals.observed)
        assertEquals(0, totals.accepted)
        assertEquals(0, totals.filtered)
        assertEquals(0, totals.skipped)
        assertEquals(0, totals.rejected)
        assertEquals(0, totals.notConfirmed)
        assertEquals(0f, totals.acceptedFareRupees)
    }
}