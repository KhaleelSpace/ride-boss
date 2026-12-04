package com.example

import com.example.database.RideHistoryEntity
import com.example.model.RideHistoryOutcome
import com.example.ui.screens.history.calculateHistorySnapshotTotals
import org.junit.Assert.assertEquals
import org.junit.Test

class HistorySnapshotTotalsTest {
    @Test
    fun acceptedFareCountsOnlyAcceptedRealRideRecords() {
        val records = listOf(
            ride("accepted-1", "SUCCESS-ACCEPTED", "Accepted", 141f),
            ride("filtered-1", "IGNORED", "Fare below minimum", 95f),
            ride("rejected-1", "SUCCESS-REJECTED", "Rejected by NO GO", 120f),
            ride("pending-1", "ACCEPT DECISION", "Accept not confirmed", 80f),
            ride("skipped-1", "SKIPPED", "NO GO • Skip", 70f),
            ride("RH_MOCK-accepted", "SUCCESS-ACCEPTED", "[MOCK SIMULATION] Accepted", 999f)
        )

        val totals = calculateHistorySnapshotTotals(records)

        assertEquals(5, totals.totalOrders)
        assertEquals(1, totals.accepted)
        assertEquals(2, totals.filtered)
        assertEquals(1, totals.notConfirmed)
        assertEquals(1, totals.skipped)
        assertEquals(141f, totals.acceptedFareRupees)
    }

    @Test
    fun emptyHistoryProducesZeroSnapshotTotals() {
        assertEquals(0, calculateHistorySnapshotTotals(emptyList()).totalOrders)
        assertEquals(0f, calculateHistorySnapshotTotals(emptyList()).acceptedFareRupees)
    }

    private fun ride(
        id: String,
        decision: String,
        reason: String,
        fare: Float
    ) = RideHistoryEntity(
        id = id,
        platform = "Rapido",
        dateString = "05 Dec 2026",
        timeString = "03:00 am",
        fare = fare,
        pickupDistance = 0.5f,
        pickupArea = "Pickup",
        dropDistance = 5f,
        dropArea = "Drop",
        decision = decision,
        decisionReason = reason,
        processingTimeMs = 1L,
        timestamp = System.currentTimeMillis()
    )
}
