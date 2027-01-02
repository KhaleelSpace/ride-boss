package com.example.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeBasedDropTimeEstimatorTest {
    @Test
    fun estimatesDropMinutesUsingDistanceFormulaAndFiveMinuteBuffer() {
        assertEquals(5, TimeBasedDropTimeEstimator.BUFFER_MINUTES)
        assertEquals(22, TimeBasedDropTimeEstimator.estimateMinutes(5.4f, 13, 0))
        assertEquals(27, TimeBasedDropTimeEstimator.estimateMinutes(7.2f, 13, 0))
    }

    @Test
    fun matchesSmartDrivoRapidoDropTATForFourPointEightKilometres() {
        // At 1:00 PM, the (4.8 km / 20 km/h) * 60 + 5 minute buffer = 19.4, rounded up to 20.
        assertEquals(20, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 13, 0))
    }


    @Test
    fun appliesFiveMinuteBufferOnlyFromOnePmUntilTenPmSameDay() {
        // The five-minute buffer applies from 1:00 PM through 9:59 PM only.
        assertEquals(20, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 13, 0))
        assertEquals(20, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 21, 59))

        // At exactly 10:00 PM the buffer turns off and remains off overnight.
        assertEquals(15, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 22, 0))
        assertEquals(15, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 23, 59))
        assertEquals(15, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 0, 0))
        assertEquals(15, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 8, 30))
        assertEquals(15, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 12, 59))

        // For a short trip, the 1:00 PM buffer produces six minutes; the 12:59 PM floor produces seven.
        assertEquals(6, TimeBasedDropTimeEstimator.estimateMinutes(0.3f, 13, 0))
        assertEquals(7, TimeBasedDropTimeEstimator.estimateMinutes(0.3f, 12, 59))
    }

    @Test
    fun enforcesSevenMinuteMinimumFromTenPmThroughTwelveFiftyNinePm() {
        assertEquals(7, TimeBasedDropTimeEstimator.NIGHT_MINIMUM_MINUTES)

        // The seven-minute floor applies from 10:00 PM through 12:59 PM the following day.
        assertEquals(7, TimeBasedDropTimeEstimator.estimateMinutes(1.3f, 22, 0))
        assertEquals(7, TimeBasedDropTimeEstimator.estimateMinutes(2.0f, 23, 59))
        assertEquals(7, TimeBasedDropTimeEstimator.estimateMinutes(1.3f, 0, 59))
        assertEquals(7, TimeBasedDropTimeEstimator.estimateMinutes(1.3f, 1, 0))
        assertEquals(7, TimeBasedDropTimeEstimator.estimateMinutes(0.3f, 12, 59))

        // At 1:00 PM the seven-minute floor ends and the five-minute buffer starts.
        assertEquals(6, TimeBasedDropTimeEstimator.estimateMinutes(0.3f, 13, 0))

        // At 9:59 PM the five-minute buffer is still active.
        assertEquals(9, TimeBasedDropTimeEstimator.estimateMinutes(1.3f, 21, 59))
    }

    @Test
    fun rejectsInvalidLocalTimeArguments() {
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 24, 0))
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(4.8f, 12, 60))
    }

    @Test
    fun rejectsMissingOrInvalidDistance() {
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(null))
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(-1f))
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(0f))
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(200.1f))
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(Float.NaN))
        assertEquals(null, TimeBasedDropTimeEstimator.estimateMinutes(Float.POSITIVE_INFINITY))
    }

    @Test
    fun bufferedEstimateIsTheValueUsedByTimeBasedFilterComparisons() {
        val bufferedMinutes = requireNotNull(TimeBasedDropTimeEstimator.estimateMinutes(6.5f, 13, 0))
        assertEquals(25, bufferedMinutes)

        val tooTight = TimeBasedOrderFilter("buffered-24", true, 80f, 0.6f, 24f)
        val realisticLimit = TimeBasedOrderFilter("buffered-25", true, 80f, 0.6f, 25f)

        assertFalse(tooTight.matches(100f, 0.3f, bufferedMinutes.toFloat()))
        assertTrue(realisticLimit.matches(100f, 0.3f, bufferedMinutes.toFloat()))

        val diagnostic = TimeBasedFilterHistoryDiagnosticBuilder.evaluate(
            listOf(tooTight), 100f, 0.3f, bufferedMinutes.toFloat()
        )
        assertFalse(diagnostic?.matched == true)
        assertTrue(diagnostic?.message?.contains("Drop 25/24 min FAIL") == true)
    }

    @Test
    fun criteriaWithinOneRowUseAndLogic() {
        val row = TimeBasedOrderFilter(
            id = "and",
            enabled = true,
            minFareRupees = 100f,
            maxPickupKm = 2f,
            maxDropTimeMinutes = 25f
        )
        assertTrue(row.matches(100f, 2f, 25f))
        assertFalse(row.matches(99f, 2f, 25f))
        assertFalse(row.matches(100f, 2.1f, 25f))
        assertFalse(row.matches(100f, 2f, 26f))
    }

    @Test
    fun enabledRowsCanBeOrAlternatives() {
        val first = TimeBasedOrderFilter("first", true, 100f, 1f, 20f)
        val second = TimeBasedOrderFilter("second", true, 150f, 3f, 30f)
        val fare = 160f
        val pickup = 2.5f
        val drop = 28f
        assertTrue(listOf(first, second).any { it.matches(fare, pickup, drop) })
    }

    @Test
    fun estimatesScreenshotDropDistancesWithFiveMinuteBuffer() {
        assertEquals(31, TimeBasedDropTimeEstimator.estimateMinutes(8.6f, 13, 0))
        assertEquals(13, TimeBasedDropTimeEstimator.estimateMinutes(2.4f, 13, 0))
        assertEquals(25, TimeBasedDropTimeEstimator.estimateMinutes(6.5f, 13, 0))
        assertEquals(34, TimeBasedDropTimeEstimator.estimateMinutes(9.5f, 13, 0))
    }

    @Test
    fun buildsMatchedRowHistoryComparison() {
        val row = TimeBasedOrderFilter("f1", true, 80f, 0.6f, 20f)
        val detail = TimeBasedFilterHistoryDiagnosticBuilder.evaluate(
            listOf(row), 88f, 0.3f, 13f
        )
        assertTrue(detail?.matched == true)
        assertEquals(
            "TIME-BASED FILTER 1 MATCHED | Fare 88/80 PASS | Pickup 0.3/0.6 km PASS | Drop 13/20 min PASS",
            detail?.message
        )
    }

    @Test
    fun buildsClosestUnmatchedFifthRowHistoryComparison() {
        val rows = List(4) {
            TimeBasedOrderFilter("inactive$it", false, 240f, 1.2f, 55f)
        } + TimeBasedOrderFilter("f5", true, 240f, 1.2f, 55f)

        val detail = TimeBasedFilterHistoryDiagnosticBuilder.evaluate(
            rows, 181f, 1.1f, 27f
        )
        assertFalse(detail?.matched == true)
        assertEquals(
            "TIME-BASED FILTER 5 NOT MATCHED | Fare 181/240 FAIL | Pickup 1.1/1.2 km PASS | Drop 27/55 min PASS",
            detail?.message
        )
    }

    @Test
    fun supportsTenTimeBasedRowsAndReportsRowTen() {
        val rows = (1..9).map {
            TimeBasedOrderFilter("f$it", true, 1000f, 0.6f, 20f)
        } + TimeBasedOrderFilter("f10", true, 80f, 0.6f, 20f)

        assertEquals(TimeBasedOrderFilterLimits.MAX_FILTERS, rows.size)
        val detail = TimeBasedFilterHistoryDiagnosticBuilder.evaluate(
            rows, 88f, 0.3f, 13f
        )
        assertTrue(detail?.matched == true)
        assertEquals(10, detail?.rowNumber)
        assertTrue(detail?.message?.startsWith("TIME-BASED FILTER 10 MATCHED") == true)
    }
}
