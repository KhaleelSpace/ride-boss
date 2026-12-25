package com.example

import com.example.database.RideHistoryEntity
import com.example.ui.screens.history.calculateHistorySnapshotTotals
import com.example.ui.screens.history.historyTimestampRange
import org.junit.Assert.assertEquals
import org.junit.Test

class HistorySnapshotTotalsTest {
    @Test
    fun acceptedFareCountsOnlyAcceptedRealRideRecords() {
        val records = listOf(
            ride("accepted-1", "SUCCESS-ACCEPTED", "Accepted", 141f),
            ride("filtered-1", "IGNORED", "Fare below minimum", 95f),
            ride("rejected-1", "SUCCESS-REJECTED", "Rejected by NO GO", 120f),
            ride("pending-1", "ACCEPT DECISION", "Accept result pending confirmation", 80f),
            ride("reject-pending-1", "REJECT PENDING", "Reject dispatched; waiting for Rapido", 75f),
            ride("skipped-1", "SKIPPED", "NO GO • Skip", 70f),
            ride("RH_MOCK-accepted", "SUCCESS-ACCEPTED", "[MOCK SIMULATION] Accepted", 999f)
        )

        val totals = calculateHistorySnapshotTotals(records)

        assertEquals(6, totals.totalOrders)
        assertEquals(1, totals.accepted)
        assertEquals(2, totals.filtered)
        assertEquals(2, totals.notConfirmed)
        assertEquals(1, totals.skipped)
        assertEquals(2, totals.ignored)
        assertEquals(1, totals.rejected)
        // The visible History outcome categories are disjoint and account for every real order.
        assertEquals(
            totals.totalOrders,
            totals.accepted + totals.ignored + totals.rejected + totals.notConfirmed
        )
        assertEquals(141f, totals.acceptedFareRupees, 0f)
    }

    @Test
    fun todayYesterdayAndWeekRangesUseLocalCalendarDays() {
        val now = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 5, 15, 30, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val today = historyTimestampRange("TODAY", now)
        val yesterday = historyTimestampRange("YESTERDAY", now)
        val week = historyTimestampRange("WEEK", now)
        val oneDay = 24L * 60 * 60 * 1000

        assertEquals(oneDay, today.last - today.first + 1L)
        assertEquals(oneDay, yesterday.last - yesterday.first + 1L)
        assertEquals(7L * oneDay, week.last - week.first + 1L)
        assertEquals(today.first - oneDay, yesterday.first)
        assertEquals(today.first - 6L * oneDay, week.first)
    }

    @Test
    fun emptyHistoryProducesZeroSnapshotTotals() {
        assertEquals(0, calculateHistorySnapshotTotals(emptyList()).totalOrders)
        assertEquals(0f, calculateHistorySnapshotTotals(emptyList()).acceptedFareRupees, 0f)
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
