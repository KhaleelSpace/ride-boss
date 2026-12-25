package com.example

import com.example.model.UberEtaEvaluator
import com.example.model.UberEtaLimits
import com.example.model.UberEtaStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UberEtaEvaluatorTest {

    private val demoLimits = UberEtaLimits(
        maxPickupEtaMinutes = 15,
        maxDropEtaMinutes = 25,
        maxTotalRideEtaMinutes = 40
    )

    @Test
    fun sampleUberOfferSixPlusEightPasses() {
        val result = UberEtaEvaluator.evaluate(6, 8, demoLimits)

        assertEquals(UberEtaStatus.PASS, result.status)
        assertEquals(14L, result.totalEtaMinutes)
    }

    @Test
    fun sampleUberOfferTwoPlusFivePasses() {
        val result = UberEtaEvaluator.evaluate(2, 5, demoLimits)

        assertEquals(UberEtaStatus.PASS, result.status)
        assertEquals(7L, result.totalEtaMinutes)
    }

    @Test
    fun sampleUberOfferFourPlusNinePasses() {
        val result = UberEtaEvaluator.evaluate(4, 9, demoLimits)

        assertEquals(UberEtaStatus.PASS, result.status)
        assertEquals(13L, result.totalEtaMinutes)
    }

    @Test
    fun pickupLimitExceededIsFiltered() {
        val result = UberEtaEvaluator.evaluate(16, 10, demoLimits)

        assertEquals(UberEtaStatus.FILTERED, result.status)
        assertTrue(result.reason.contains("Pickup ETA"))
    }

    @Test
    fun dropLimitExceededIsFiltered() {
        val result = UberEtaEvaluator.evaluate(10, 26, demoLimits)

        assertEquals(UberEtaStatus.FILTERED, result.status)
        assertTrue(result.reason.contains("Drop ETA"))
    }

    @Test
    fun totalLimitExceededIsFiltered() {
        val limits = UberEtaLimits(
            maxPickupEtaMinutes = 20,
            maxDropEtaMinutes = 30,
            maxTotalRideEtaMinutes = 40
        )

        val result = UberEtaEvaluator.evaluate(15, 26, limits)

        assertEquals(UberEtaStatus.FILTERED, result.status)
        assertEquals(41L, result.totalEtaMinutes)
        assertTrue(result.reason.contains("Total ETA"))
    }

    @Test
    fun pickupOnlyLimitDoesNotRequireDropEta() {
        val result = UberEtaEvaluator.evaluate(
            pickupEtaMinutes = 10,
            dropEtaMinutes = null,
            limits = UberEtaLimits(maxPickupEtaMinutes = 15)
        )

        assertEquals(UberEtaStatus.PASS, result.status)
        assertEquals(null, result.totalEtaMinutes)
    }

    @Test
    fun missingRequiredPickupEtaIsUnavailable() {
        val result = UberEtaEvaluator.evaluate(null, 8, demoLimits)

        assertEquals(UberEtaStatus.UNAVAILABLE, result.status)
    }

    @Test
    fun missingRequiredDropEtaIsUnavailable() {
        val result = UberEtaEvaluator.evaluate(6, null, demoLimits)

        assertEquals(UberEtaStatus.UNAVAILABLE, result.status)
    }

    @Test
    fun totalOnlyLimitRequiresBothTimes() {
        val limits = UberEtaLimits(maxTotalRideEtaMinutes = 40)

        val result = UberEtaEvaluator.evaluate(6, null, limits)

        assertEquals(UberEtaStatus.UNAVAILABLE, result.status)
    }

    @Test
    fun noConfiguredLimitsAreInvalid() {
        val result = UberEtaEvaluator.evaluate(6, 8, UberEtaLimits())

        assertEquals(UberEtaStatus.UNAVAILABLE, result.status)
    }

    @Test
    fun zeroLimitIsInvalid() {
        val result = UberEtaEvaluator.evaluate(
            6,
            8,
            UberEtaLimits(maxPickupEtaMinutes = 0)
        )

        assertEquals(UberEtaStatus.INVALID_LIMITS, result.status)
    }

    @Test
    fun negativeOfferEtaIsUnavailable() {
        val result = UberEtaEvaluator.evaluate(-1, 8, demoLimits)

        assertEquals(UberEtaStatus.UNAVAILABLE, result.status)
    }
}