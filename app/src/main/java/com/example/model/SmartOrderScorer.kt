package com.example.model

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Rapido Smart Order scoring based on the displayed base fare and the supplied
 * Rapido rate-card figures. This scorer never dispatches accessibility actions.
 */
data class SmartOrderScore(
    val score: Int,
    val totalDistanceKm: Float,
    val expectedRateCardFareRupees: Float,
    val rateCardFarePoints: Float,
    val baseFareRupees: Float,
    val pickupDistancePoints: Float,
    val dropDistancePoints: Float,
    val tipBonusPoints: Float,
    val scoreBeforeGoToBonus: Int,
    val goToMatchBonusPoints: Float,
    val tipFareRupees: Float,
    val isNightRateApplied: Boolean
)

enum class SmartOrderDecision {
    ACCEPT_TARGET,
    SKIP_WAITING_FOR_BETTER,
    // Retained for compatibility with existing logs/history. The scorer never returns these.
    ACCEPT_FALLBACK,
    SKIP_BELOW_FALLBACK,
    SKIP_SAFETY_FLOOR,
    SKIP_MISSING_DATA
}

data class SmartOrderEvaluation(
    val score: SmartOrderScore?,
    val decision: SmartOrderDecision,
    val reason: String
)

object SmartOrderScorer {
    const val TARGET_SCORE = 80
    // Retained for tracker compatibility only; skips no longer unlock fallback acceptance.
    const val MAX_CONSECUTIVE_SKIPS = 3
    @Deprecated("Fallback acceptance is disabled.")
    const val FALLBACK_SCORE = 60
    const val SAFETY_FLOOR_SCORE = 50
    const val GO_TO_MATCH_BONUS_POINTS = 15f

    const val RATE_CARD_BASE_FARE_RUPEES = 30f
    const val RATE_CARD_PER_KM_RUPEES = 12f
    const val RATE_CARD_MINIMUM_FARE_RUPEES = 50f
    const val NIGHT_RATE_MULTIPLIER = 1.5f

    private const val MAX_RATE_CARD_POINTS = 45f
    private const val MAX_TIP_FOR_BONUS_RUPEES = 50f
    private const val MAX_TIP_POINTS = 15f
    private val INDIA_TIME_ZONE = TimeZone.getTimeZone("Asia/Kolkata")

    /**
     * Rapido rate-card benchmark:
     * max(50, 30 + 12 × drop distance).
     * The 50% night uplift applies from 22:00 inclusive until 05:00 exclusive,
     * using the offer's detected timestamp in Asia/Kolkata.
     */
    private fun isNightRate(timestamp: Long): Boolean {
        val calendar = Calendar.getInstance(INDIA_TIME_ZONE)
        calendar.timeInMillis = timestamp
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        return hour >= 22 || hour < 5
    }

    fun score(
        offer: RideRuleInput,
        hasExactGoToMatch: Boolean = false
    ): SmartOrderScore? {
        if (offer.platform != RidePlatform.RAPIDO) return null

        val baseFare = offer.baseFareInRupees ?: return null
        val pickupKm = offer.pickupDistanceKm ?: return null
        val dropKm = offer.dropDistanceKm ?: return null
        val totalFare = offer.fareInRupees

        if (!baseFare.isFinite() || baseFare <= 0f) return null
        if (!totalFare.isFinite() || totalFare <= 0f) return null
        if (baseFare > totalFare + 0.01f) return null
        if (!pickupKm.isFinite() || pickupKm < 0f) return null
        if (!dropKm.isFinite() || dropKm < 0f) return null

        val totalDistance = pickupKm + dropKm
        if (!totalDistance.isFinite() || totalDistance <= 0f) return null

        // The Rapido parser maps the verified offer-header + amount here.
        val tip = offer.tipFareInRupees ?: offer.extraAmountInRupees ?: 0f
        if (!tip.isFinite() || tip < 0f || tip > totalFare) return null

        val nightRate = isNightRate(offer.detectedTimestamp)
        val daytimeExpectedFare = maxOf(
            RATE_CARD_MINIMUM_FARE_RUPEES,
            RATE_CARD_BASE_FARE_RUPEES + RATE_CARD_PER_KM_RUPEES * dropKm
        )
        val expectedRateCardFare = daytimeExpectedFare *
            if (nightRate) NIGHT_RATE_MULTIPLIER else 1f

        if (!expectedRateCardFare.isFinite() || expectedRateCardFare <= 0f) return null

        val rateCardPoints =
            (baseFare / expectedRateCardFare).coerceIn(0f, 1f) * MAX_RATE_CARD_POINTS

        val pickupPoints = when {
            pickupKm <= 0.5f -> 25f
            pickupKm <= 1.0f -> 21.25f
            pickupKm <= 1.5f -> 17.5f
            pickupKm <= 2.0f -> 12.5f
            pickupKm <= 3.0f -> 6.25f
            else -> 0f
        }

        val dropPoints = when {
            dropKm <= 4.0f -> 15f
            dropKm <= 8.0f -> 10.5f
            else -> 4.5f
        }

        val tipPoints =
            (tip.coerceAtMost(MAX_TIP_FOR_BONUS_RUPEES) /
                MAX_TIP_FOR_BONUS_RUPEES) * MAX_TIP_POINTS

        val scoreBeforeGoToBonus = (
            rateCardPoints + pickupPoints + dropPoints + tipPoints
        ).roundToInt().coerceIn(0, 100)

        // GO TO cannot rescue an offer below the original safety floor.
        val goToBonus = if (
            hasExactGoToMatch && scoreBeforeGoToBonus >= SAFETY_FLOOR_SCORE
        ) GO_TO_MATCH_BONUS_POINTS else 0f

        val finalScore = (scoreBeforeGoToBonus + goToBonus)
            .roundToInt()
            .coerceIn(0, 100)

        return SmartOrderScore(
            score = finalScore,
            totalDistanceKm = totalDistance,
            expectedRateCardFareRupees = expectedRateCardFare,
            rateCardFarePoints = rateCardPoints,
            baseFareRupees = baseFare,
            pickupDistancePoints = pickupPoints,
            dropDistancePoints = dropPoints,
            tipBonusPoints = tipPoints,
            scoreBeforeGoToBonus = scoreBeforeGoToBonus,
            goToMatchBonusPoints = goToBonus,
            tipFareRupees = tip,
            isNightRateApplied = nightRate
        )
    }

    /**
     * Only scores of 80 or above qualify. Consecutive skips do not change
     * the target and can never enable fallback acceptance.
     */
    @Suppress("UNUSED_PARAMETER")
    fun dispositionForScore(
        score: Int,
        consecutiveSmartSkips: Int
    ): SmartOrderDecision {
        val safeScore = score.coerceIn(0, 100)
        return when {
            safeScore < SAFETY_FLOOR_SCORE ->
                SmartOrderDecision.SKIP_SAFETY_FLOOR
            safeScore >= TARGET_SCORE ->
                SmartOrderDecision.ACCEPT_TARGET
            else ->
                SmartOrderDecision.SKIP_WAITING_FOR_BETTER
        }
    }

    fun evaluate(
        offer: RideRuleInput,
        consecutiveSmartSkips: Int,
        hasExactGoToMatch: Boolean = false
    ): SmartOrderEvaluation {
        val calculatedScore = score(offer, hasExactGoToMatch)
            ?: return SmartOrderEvaluation(
                score = null,
                decision = SmartOrderDecision.SKIP_MISSING_DATA,
                reason = "Required Rapido base fare or pickup/drop distance is missing or invalid."
            )

        val decision = dispositionForScore(
            score = calculatedScore.score,
            consecutiveSmartSkips = consecutiveSmartSkips
        )

        val reason = when (decision) {
            SmartOrderDecision.ACCEPT_TARGET ->
                "Target score reached."

            SmartOrderDecision.SKIP_WAITING_FOR_BETTER ->
                "Below target score; waiting for an offer scoring at least 80."

            SmartOrderDecision.ACCEPT_FALLBACK ->
                "Legacy fallback decision; disabled by the current scoring policy."

            SmartOrderDecision.SKIP_BELOW_FALLBACK ->
                "Legacy fallback state; fallback acceptance is disabled."

            SmartOrderDecision.SKIP_SAFETY_FLOOR ->
                "Below the Smart Order safety floor; never auto-accept."

            SmartOrderDecision.SKIP_MISSING_DATA ->
                "Required offer data is unavailable."
        }

        return SmartOrderEvaluation(
            score = calculatedScore,
            decision = decision,
            reason = reason
        )
    }
}