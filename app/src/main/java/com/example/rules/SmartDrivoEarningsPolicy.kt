package com.example.rules

import com.example.model.KmEarningsSet
import com.example.model.RideRuleInput

data class SmartDrivoEarningsEvaluation(
    val matched: Boolean,
    val rule: String,
    val reason: String,
    val effectiveRupeesPerDropKm: Float? = null,
    val estimatedHourlyRupees: Float? = null,
    val estimatedTripMinutes: Float? = null
)

/**
 * Pure, deterministic implementation of the SmartDrivo APK's observable earning formulas.
 * No Accessibility calls, action dispatch or booking side effects belong in this policy.
 */
object SmartDrivoEarningsPolicy {
    const val AVERAGE_SPEED_KM_PER_HOUR = 20f
    const val WAITING_ALLOWANCE_MINUTES = 5f
    const val MAX_KM_EARNINGS_SETS = 5

    fun evaluateKmEarnings(
        offer: RideRuleInput,
        sets: List<KmEarningsSet>
    ): SmartDrivoEarningsEvaluation {
        require(sets.size <= MAX_KM_EARNINGS_SETS) { "At most five KM Earnings sets are supported." }
        val active = sets.filter { it.enabled }
        if (active.isEmpty()) {
            return SmartDrivoEarningsEvaluation(false, "KM_EARNINGS_NO_ACTIVE_SET", "No KM Earnings set is enabled.")
        }
        // Sets are independent: an incomplete enabled row cannot disqualify a different
        // complete row that matches. If no enabled row is complete, fail closed.
        val validSets = active.filter { it.isValid() }
        if (validSets.isEmpty()) {
            return SmartDrivoEarningsEvaluation(
                false, "KM_EARNINGS_INVALID_SET",
                "All enabled KM Earnings sets are incomplete or invalid."
            )
        }
        val pickup = offer.pickupDistanceKm
        val drop = offer.dropDistanceKm
        if (!offer.fareInRupees.isFinite() || offer.fareInRupees <= 0f ||
            pickup?.isFinite() != true || drop?.isFinite() != true || drop <= 0f
        ) {
            return SmartDrivoEarningsEvaluation(false, "KM_EARNINGS_DATA_UNAVAILABLE",
                "KM Earnings needs a valid fare, pickup distance and non-zero DROP distance.")
        }
        val rupeesPerDropKm = offer.fareInRupees / drop
        val matchedSet = validSets.firstOrNull { set ->
            pickup <= set.maxPickupKm!! &&
                drop >= set.minDropKm!! &&
                rupeesPerDropKm >= set.minRupeesPerDropKm!!
        }
        return if (matchedSet != null) {
            SmartDrivoEarningsEvaluation(
                true, "KM_EARNINGS_SET_MATCH",
                "KM Earnings ${matchedSet.id} matched: Pickup ${pickup} km, Drop ${drop} km, ₹/drop-km ${"%.2f".format(java.util.Locale.US, rupeesPerDropKm)}.",
                effectiveRupeesPerDropKm = rupeesPerDropKm
            )
        } else {
            SmartDrivoEarningsEvaluation(false, "KM_EARNINGS_NO_SET_MATCH",
                "No enabled KM Earnings set matched all three limits.",
                effectiveRupeesPerDropKm = rupeesPerDropKm)
        }
    }

    fun evaluateFareMatch(
        offer: RideRuleInput,
        minimumFare: Float?,
        maximumFare: Float?
    ): SmartDrivoEarningsEvaluation {
        val minimumValid = minimumFare == null || minimumFare.isFinite() && minimumFare >= 0f
        val maximumValid = maximumFare == null || maximumFare.isFinite() && maximumFare >= 0f
        if (!minimumValid || !maximumValid || minimumFare == null && maximumFare == null ||
            minimumFare != null && maximumFare != null && minimumFare > maximumFare
        ) {
            return SmartDrivoEarningsEvaluation(
                false, "FARE_MATCH_INVALID_SETTINGS",
                "Set a valid minimum fare, maximum fare, or both."
            )
        }
        val fare = offer.fareInRupees
        if (!fare.isFinite() || fare <= 0f) {
            return SmartDrivoEarningsEvaluation(
                false, "FARE_MATCH_DATA_UNAVAILABLE",
                "Fare Match needs a valid offer fare."
            )
        }
        val matched = (minimumFare == null || fare >= minimumFare) &&
            (maximumFare == null || fare <= maximumFare)
        return SmartDrivoEarningsEvaluation(
            matched,
            if (matched) "FARE_MATCH" else "FARE_MATCH_NO_MATCH",
            "Fare ₹${fare} is ${if (matched) "within" else "outside"} the configured fare range."
        )
    }

    fun evaluateDistanceMatch(
        offer: RideRuleInput,
        maximumPickupKm: Float?,
        maximumDropKm: Float?
    ): SmartDrivoEarningsEvaluation {
        if (maximumPickupKm?.let { it.isFinite() && it >= 0f } != true ||
            maximumDropKm?.let { it.isFinite() && it >= 0f } != true
        ) {
            return SmartDrivoEarningsEvaluation(
                false, "DISTANCE_MATCH_INVALID_SETTINGS",
                "Set valid maximum pickup and maximum drop distances."
            )
        }
        val pickup = offer.pickupDistanceKm
        val drop = offer.dropDistanceKm
        if (pickup?.isFinite() != true || drop?.isFinite() != true || pickup < 0f || drop < 0f) {
            return SmartDrivoEarningsEvaluation(
                false, "DISTANCE_MATCH_DATA_UNAVAILABLE",
                "Distance Match needs valid pickup and drop distances."
            )
        }
        val matched = pickup <= maximumPickupKm && drop <= maximumDropKm
        return SmartDrivoEarningsEvaluation(
            matched,
            if (matched) "DISTANCE_MATCH" else "DISTANCE_MATCH_NO_MATCH",
            "Pickup ${pickup} km / maximum ${maximumPickupKm} km; Drop ${drop} km / maximum ${maximumDropKm} km."
        )
    }

    fun evaluateMinimumHourly(
        offer: RideRuleInput,
        minimumRupeesPerHour: Float?,
        maximumPickupKm: Float?
    ): SmartDrivoEarningsEvaluation {
        if (minimumRupeesPerHour?.let { it.isFinite() && it >= 0f } != true ||
            maximumPickupKm?.let { it.isFinite() && it >= 0f } != true
        ) {
            return SmartDrivoEarningsEvaluation(false, "MIN_HOURLY_INVALID_SETTINGS",
                "Enter valid minimum hourly earnings and maximum pickup settings.")
        }
        val pickup = offer.pickupDistanceKm
        val drop = offer.dropDistanceKm
        if (!offer.fareInRupees.isFinite() || offer.fareInRupees <= 0f ||
            pickup?.isFinite() != true || drop?.isFinite() != true || pickup < 0f || drop < 0f
        ) {
            return SmartDrivoEarningsEvaluation(false, "MIN_HOURLY_DATA_UNAVAILABLE",
                "Minimum ₹/Hour needs valid fare, pickup distance and drop distance.")
        }
        val tripMinutes = ((pickup + drop) / AVERAGE_SPEED_KM_PER_HOUR) * 60f + WAITING_ALLOWANCE_MINUTES
        if (!tripMinutes.isFinite() || tripMinutes <= 0f) {
            return SmartDrivoEarningsEvaluation(false, "MIN_HOURLY_INVALID_ESTIMATE",
                "Could not calculate an estimated trip duration.")
        }
        val hourly = offer.fareInRupees * 60f / tripMinutes
        val pickupPasses = pickup <= maximumPickupKm
        val hourlyPasses = hourly >= minimumRupeesPerHour
        return SmartDrivoEarningsEvaluation(
            pickupPasses && hourlyPasses,
            if (pickupPasses && hourlyPasses) "MIN_HOURLY_MATCH" else "MIN_HOURLY_NO_MATCH",
            "Estimated ₹/hour ${"%.2f".format(java.util.Locale.US, hourly)}; pickup ${pickup} km / max ${maximumPickupKm} km; estimate ${"%.1f".format(java.util.Locale.US, tripMinutes)} min.",
            estimatedHourlyRupees = hourly,
            estimatedTripMinutes = tripMinutes
        )
    }
}
