package com.example

import com.example.model.KmEarningsSet
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.rules.SmartDrivoEarningsPolicy
import org.junit.Assert.*
import org.junit.Test

class SmartDrivoEarningsPolicyTest {
    private fun offer(fare: Float = 180f, pickup: Float? = 1f, drop: Float? = 6f) =
        RideRuleInput(RidePlatform.RAPIDO, fare, pickup, "Pickup", drop, "Drop")
    private fun set(index: Int, pickup: Float = 2f, drop: Float = 4f, rate: Float = 25f) =
        KmEarningsSet("set-$index", true, pickup, drop, rate)

    @Test fun eachOfFiveSetsCanIndependentlyQualify() {
        for (winner in 1..5) {
            val sets = (1..5).map { index ->
                set(index, pickup = 2f, drop = 4f, rate = if (index == winner) 30f else 31f)
            }
            val result = SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(), sets)
            assertTrue("Set $winner should pass independently", result.matched)
            assertTrue(result.reason.contains("set-$winner"))
        }
    }

    @Test fun eachSetRequiresAllThreeConditionsAndUsesOrAcrossSets() {
        val one = set(1, pickup = 1f, drop = 5f, rate = 30f)
        assertTrue(SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(180f, 1f, 6f), listOf(one)).matched)
        assertFalse(SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(180f, 1.01f, 6f), listOf(one)).matched)
        assertFalse(SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(180f, 1f, 4.99f), listOf(one)).matched)
        assertFalse(SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(174f, 1f, 6f), listOf(one)).matched)

        val strict = set(2, pickup = 0.2f, drop = 9f, rate = 90f)
        val permissive = set(3, pickup = 1f, drop = 4f, rate = 30f)
        assertTrue(SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(), listOf(strict, permissive)).matched)
    }

    @Test fun rupeesPerKmUsesDropDistanceOnly() {
        val result = SmartDrivoEarningsPolicy.evaluateKmEarnings(
            offer(120f, 2f, 4f), listOf(set(1, pickup = 2f, drop = 4f, rate = 29.99f))
        )
        assertTrue(result.matched)
        assertEquals(30f, result.effectiveRupeesPerDropKm ?: 0f, 0.001f)
    }

    @Test fun missingZeroOrNonFiniteDropDistanceFailsClosed() {
        val sets = listOf(set(1, rate = 0f))
        assertEquals("KM_EARNINGS_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(drop = null), sets).rule)
        assertEquals("KM_EARNINGS_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(drop = 0f), sets).rule)
        assertEquals("KM_EARNINGS_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(drop = Float.NaN), sets).rule)
    }

    @Test fun zeroFareCannotQualifyKmEarningsOrMinimumHourly() {
        assertEquals("KM_EARNINGS_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateKmEarnings(
                offer(fare = 0f), listOf(set(1, rate = 30f))
            ).rule)
        assertEquals("MIN_HOURLY_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateMinimumHourly(
                offer(fare = 0f), 0f, 2f
            ).rule)
    }

    @Test fun invalidEnabledRowDoesNotBlockAnotherValidOrMatchingRow() {
        val result = SmartDrivoEarningsPolicy.evaluateKmEarnings(
            offer(), listOf(KmEarningsSet("incomplete", true), set(2, rate = 30f))
        )
        assertTrue(result.matched)
        assertEquals("KM_EARNINGS_INVALID_SET",
            SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(), listOf(KmEarningsSet("bad", true))).rule)
    }

    @Test fun rejectsMoreThanFiveSets() {
        try {
            SmartDrivoEarningsPolicy.evaluateKmEarnings(offer(), (1..6).map { set(it) })
            fail("Six sets should be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun hourlyRateUsesTwentyKmphAndFiveMinuteWait() {
        val result = SmartDrivoEarningsPolicy.evaluateMinimumHourly(offer(175f, 2f, 8f), 300f, 2f)
        assertTrue(result.matched)
        assertEquals(35f, result.estimatedTripMinutes ?: 0f, 0.001f)
        assertEquals(300f, result.estimatedHourlyRupees ?: 0f, 0.001f)
    }

    @Test fun hourlyFailsWhenPickupTooFarOrRateTooLowOrNumbersMissing() {
        assertFalse(SmartDrivoEarningsPolicy.evaluateMinimumHourly(offer(175f, 2.1f, 8f), 300f, 2f).matched)
        assertFalse(SmartDrivoEarningsPolicy.evaluateMinimumHourly(offer(100f, 2f, 8f), 300f, 2f).matched)
        assertEquals("MIN_HOURLY_DATA_UNAVAILABLE",
            SmartDrivoEarningsPolicy.evaluateMinimumHourly(offer(pickup = null), 200f, 2f).rule)
    }
}
