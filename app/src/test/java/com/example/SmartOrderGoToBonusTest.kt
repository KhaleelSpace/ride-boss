package com.example

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.SmartOrderDecision
import com.example.model.SmartOrderScorer
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartOrderGoToBonusTest {
    private fun abidsOrder() = RideRuleInput(
        platform = RidePlatform.RAPIDO,
        fareInRupees = 140f,
        baseFareInRupees = 118f,
        tipFareInRupees = 22f,
        extraAmountInRupees = 22f,
        pickupDistanceKm = 0.4f,
        pickupArea = "Pickup",
        dropDistanceKm = 7.3f,
        dropArea = "Abids",
        detectedTimestamp = Instant.parse("2026-12-19T06:30:00Z").toEpochMilli()
    )

    @Test
    fun exactGoToMatchAddsFifteenPointsAndCapsFinalScoreAtOneHundred() {
        val withoutMatch = requireNotNull(SmartOrderScorer.score(abidsOrder()))
        val withMatch = requireNotNull(
            SmartOrderScorer.score(abidsOrder(), hasExactGoToMatch = true)
        )

        assertEquals(87, withoutMatch.score)
        assertEquals(0f, withoutMatch.goToMatchBonusPoints, 0.001f)

        assertEquals(87, withMatch.scoreBeforeGoToBonus)
        assertEquals(15f, withMatch.goToMatchBonusPoints, 0.001f)
        assertEquals(100, withMatch.score)

        assertEquals(
            SmartOrderDecision.ACCEPT_TARGET,
            SmartOrderScorer.dispositionForScore(withoutMatch.score, 0)
        )
        assertEquals(
            SmartOrderDecision.ACCEPT_TARGET,
            SmartOrderScorer.dispositionForScore(withMatch.score, 0)
        )
    }

    @Test
    fun exactGoToBonusDoesNotLiftAnOfferBelowTheSafetyFloor() {
        val low = abidsOrder().copy(
            fareInRupees = 30f,
            baseFareInRupees = 30f,
            tipFareInRupees = 0f,
            extraAmountInRupees = 0f,
            pickupDistanceKm = 5f,
            dropDistanceKm = 15f
        )
        val score = requireNotNull(
            SmartOrderScorer.score(low, hasExactGoToMatch = true)
        )

        assertTrue(score.scoreBeforeGoToBonus < SmartOrderScorer.SAFETY_FLOOR_SCORE)
        assertEquals(0f, score.goToMatchBonusPoints, 0.001f)
        assertEquals(score.scoreBeforeGoToBonus, score.score)
        assertEquals(
            SmartOrderDecision.SKIP_SAFETY_FLOOR,
            SmartOrderScorer.dispositionForScore(score.score, 100)
        )
    }

    @Test
    fun absentExactGoToMatchKeepsRateCardScoreUnchanged() {
        val score = requireNotNull(
            SmartOrderScorer.score(abidsOrder(), hasExactGoToMatch = false)
        )
        assertEquals(87, score.score)
        assertEquals(0f, score.goToMatchBonusPoints, 0.001f)
    }
}