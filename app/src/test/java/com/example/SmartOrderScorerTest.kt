package com.example

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.SmartOrderDecision
import com.example.model.SmartOrderScorer
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartOrderScorerTest {

    private fun offer(
        fare: Float = 133f,
        baseFare: Float? = 93f,
        tipFare: Float? = 40f,
        pickupKm: Float? = 0.2f,
        dropKm: Float? = 3.5f,
        detectedTimestamp: Long = 0L,
        platform: RidePlatform = RidePlatform.RAPIDO
    ) = RideRuleInput(
        platform = platform,
        fareInRupees = fare,
        pickupDistanceKm = pickupKm,
        dropDistanceKm = dropKm,
        baseFareInRupees = baseFare,
        tipFareInRupees = tipFare,
        extraAmountInRupees = tipFare,
        detectedTimestamp = detectedTimestamp,
        pickupArea = "Pickup",
        dropArea = "Drop",
        bookingId = "SMART_ORDER_TEST"
    )

    @Test
    fun daytimeRateCardUsesDropDistanceAndFortyFivePointWeight() {
        val result = requireNotNull(SmartOrderScorer.score(offer()))

        assertEquals(3.7f, result.totalDistanceKm, 0.001f)
        assertEquals(72f, result.expectedRateCardFareRupees, 0.001f)
        assertEquals(45f, result.rateCardFarePoints, 0.001f)
        assertEquals(93f, result.baseFareRupees, 0.001f)
        assertEquals(25f, result.pickupDistancePoints, 0.001f)
        assertEquals(15f, result.dropDistancePoints, 0.001f)
        assertEquals(12f, result.tipBonusPoints, 0.001f)
        assertEquals(97, result.scoreBeforeGoToBonus)
        assertEquals(97, result.score)
        assertFalse(result.isNightRateApplied)
    }

    @Test
    fun rateCardMinimumFareOfFiftyIsAppliedForShortDrop() {
        val result = requireNotNull(
            SmartOrderScorer.score(
                offer(
                    fare = 40f,
                    baseFare = 40f,
                    tipFare = 0f,
                    pickupKm = 0.2f,
                    dropKm = 1f
                )
            )
        )

        assertEquals(50f, result.expectedRateCardFareRupees, 0.001f)
        assertEquals(36f, result.rateCardFarePoints, 0.001f)
        assertEquals(76, result.score)
    }

    @Test
    fun daytimeAndNightRateUseTheOfferDetectedTimestamp() {
        val daytime = Instant.parse("2026-12-19T06:30:00Z").toEpochMilli()
        val nighttime = Instant.parse("2026-12-19T16:30:00Z").toEpochMilli()

        val day = requireNotNull(
            SmartOrderScorer.score(
                offer(
                    fare = 140f,
                    baseFare = 118f,
                    tipFare = 22f,
                    pickupKm = 0.4f,
                    dropKm = 7.3f,
                    detectedTimestamp = daytime
                )
            )
        )
        val night = requireNotNull(
            SmartOrderScorer.score(
                offer(
                    fare = 140f,
                    baseFare = 118f,
                    tipFare = 22f,
                    pickupKm = 0.4f,
                    dropKm = 7.3f,
                    detectedTimestamp = nighttime
                )
            )
        )

        assertEquals(117.6f, day.expectedRateCardFareRupees, 0.01f)
        assertEquals(176.4f, night.expectedRateCardFareRupees, 0.01f)
        assertEquals(45f, day.rateCardFarePoints, 0.001f)
        assertEquals(30.10f, night.rateCardFarePoints, 0.02f)
        assertEquals(87, day.score)
        assertEquals(72, night.score)
        assertFalse(day.isNightRateApplied)
        assertTrue(night.isNightRateApplied)
    }

    @Test
    fun nightRateStartsAtTenPmAndEndsAtFiveAmIndiaTime() {
        val atTenPm = Instant.parse("2026-12-19T16:30:00Z").toEpochMilli()
        val atFourFiftyNineAm = Instant.parse("2026-12-19T23:29:00Z").toEpochMilli()
        val atFiveAm = Instant.parse("2026-12-19T23:30:00Z").toEpochMilli()
        val atNineFiftyNinePm = Instant.parse("2026-12-19T16:29:00Z").toEpochMilli()

        assertTrue(requireNotNull(SmartOrderScorer.score(offer(detectedTimestamp = atTenPm))).isNightRateApplied)
        assertTrue(requireNotNull(SmartOrderScorer.score(offer(detectedTimestamp = atFourFiftyNineAm))).isNightRateApplied)
        assertFalse(requireNotNull(SmartOrderScorer.score(offer(detectedTimestamp = atFiveAm))).isNightRateApplied)
        assertFalse(requireNotNull(SmartOrderScorer.score(offer(detectedTimestamp = atNineFiftyNinePm))).isNightRateApplied)
    }

    @Test
    fun longNightOfferDoesNotReachTargetJustBecauseTotalFareIsHigh() {
        val timestamp = Instant.parse("2026-12-19T16:46:00Z").toEpochMilli()
        val result = requireNotNull(
            SmartOrderScorer.score(
                offer(
                    fare = 310f,
                    baseFare = 206f,
                    tipFare = 104f,
                    pickupKm = 0.6f,
                    dropKm = 14.8f,
                    detectedTimestamp = timestamp
                )
            )
        )

        assertEquals(15.4f, result.totalDistanceKm, 0.001f)
        assertEquals(311.4f, result.expectedRateCardFareRupees, 0.01f)
        assertEquals(71, result.score)
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            SmartOrderScorer.dispositionForScore(result.score, 0)
        )
    }

    @Test
    fun missingBaseFareFailsClosed() {
        assertNull(SmartOrderScorer.score(offer(baseFare = null)))
    }

    @Test
    fun missingPickupOrDropDistanceFailsClosed() {
        assertNull(SmartOrderScorer.score(offer(pickupKm = null)))
        assertNull(SmartOrderScorer.score(offer(dropKm = null)))
    }

    @Test
    fun invalidFareOrDistanceFailsClosed() {
        assertNull(SmartOrderScorer.score(offer(fare = 50f, baseFare = 60f)))
        assertNull(SmartOrderScorer.score(offer(pickupKm = -0.1f)))
        assertNull(SmartOrderScorer.score(offer(dropKm = Float.NaN)))
        assertNull(SmartOrderScorer.score(offer(pickupKm = 0f, dropKm = 0f)))
        assertNull(SmartOrderScorer.score(offer(tipFare = Float.NaN)))
    }

    @Test
    fun nonRapidoOfferIsNotScored() {
        assertNull(SmartOrderScorer.score(offer(platform = RidePlatform.OLA)))
    }

    @Test
    fun seventyNinePointTargetAcceptsImmediatelyRegardlessOfPreviousSkips() {
        assertEquals(
            SmartOrderDecision.ACCEPT_TARGET,
            SmartOrderScorer.dispositionForScore(79, 0)
        )
        assertEquals(
            SmartOrderDecision.ACCEPT_TARGET,
            SmartOrderScorer.dispositionForScore(95, 100)
        )
    }

    @Test
    fun scoresBetweenFiftyAndSeventyEightWaitForBetterOffer() {
        for (skipCount in listOf(0, 3, 10, 100)) {
            assertEquals(
                SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
                SmartOrderScorer.dispositionForScore(78, skipCount)
            )
            assertEquals(
                SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
                SmartOrderScorer.dispositionForScore(60, skipCount)
            )
            assertEquals(
                SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
                SmartOrderScorer.dispositionForScore(59, skipCount)
            )
        }
    }

    @Test
    fun seventyEightWaitsButSeventyNineMeetsTheNewTarget() {
        assertEquals(
            SmartOrderDecision.SKIP_WAITING_FOR_BETTER,
            SmartOrderScorer.dispositionForScore(78, 0)
        )
        assertEquals(
            SmartOrderDecision.ACCEPT_TARGET,
            SmartOrderScorer.dispositionForScore(79, 0)
        )
    }

    @Test
    fun belowSafetyFloorNeverAcceptsEvenWithGoToBonusEligibility() {
        assertEquals(
            SmartOrderDecision.SKIP_SAFETY_FLOOR,
            SmartOrderScorer.dispositionForScore(49, 100)
        )
    }

    @Test
    fun missingDataProducesSafeSkipEvaluation() {
        val result = SmartOrderScorer.evaluate(
            offer(baseFare = null),
            consecutiveSmartSkips = 0
        )

        assertNull(result.score)
        assertEquals(SmartOrderDecision.SKIP_MISSING_DATA, result.decision)
    }

    @Test
    fun actualAbidsExampleScoresEightySevenBeforeGoToBonus() {
        val result = requireNotNull(
            SmartOrderScorer.score(
                offer(
                    fare = 140f,
                    baseFare = 118f,
                    tipFare = 22f,
                    pickupKm = 0.4f,
                    dropKm = 7.3f,
                    detectedTimestamp = Instant.parse("2026-12-19T06:30:00Z").toEpochMilli()
                )
            )
        )

        assertEquals(45f, result.rateCardFarePoints, 0.001f)
        assertEquals(25f, result.pickupDistancePoints, 0.001f)
        assertEquals(10.5f, result.dropDistancePoints, 0.001f)
        assertEquals(6.6f, result.tipBonusPoints, 0.02f)
        assertEquals(87, result.score)
        assertEquals(
            SmartOrderDecision.ACCEPT_TARGET,
            SmartOrderScorer.dispositionForScore(result.score, 0)
        )
    }
}