package com.example.service

import com.example.model.RideRuleInput
import com.example.model.RidePlatform
import kotlin.math.abs

/**
 * Compares the parsed content of the same visible Rapido card.
 * bookingId is deliberately excluded: the live service assigns an ephemeral RL_ identity,
 * while a fresh hierarchy parse may expose a different parser-generated RP_ identifier.
 */
internal fun isSameLiveRapidoOfferCard(expected: RideRuleInput, actual: RideRuleInput): Boolean {
    fun normalizeArea(value: String): String =
        value.trim().lowercase().replace(Regex("""\\s+"""), " ")

    fun sameNumber(left: Float?, right: Float?, tolerance: Float = 0.02f): Boolean =
        when {
            left == null && right == null -> true
            left == null || right == null -> false
            else -> abs(left - right) <= tolerance
        }

    return expected.platform == RidePlatform.RAPIDO &&
        actual.platform == RidePlatform.RAPIDO &&
        sameNumber(expected.fareInRupees, actual.fareInRupees) &&
        sameNumber(expected.pickupDistanceKm, actual.pickupDistanceKm) &&
        sameNumber(expected.dropDistanceKm, actual.dropDistanceKm) &&
        normalizeArea(expected.pickupArea) == normalizeArea(actual.pickupArea) &&
        normalizeArea(expected.dropArea) == normalizeArea(actual.dropArea) &&
        sameNumber(expected.baseFareInRupees, actual.baseFareInRupees) &&
        sameNumber(expected.tipFareInRupees, actual.tipFareInRupees) &&
        sameNumber(expected.extraAmountInRupees, actual.extraAmountInRupees) &&
        expected.isBundleOrder == actual.isBundleOrder &&
        expected.isMultiStopOrder == actual.isMultiStopOrder
}

import java.util.UUID

/**
 * One identity per observed live Rapido card, never derived from fare/distances alone.
 * Classification changes keep the same identity so a late Stop badge may be re-evaluated.
 * A confirmed card disappearance resets identity, even if the next offer has identical details.
 */
class LiveRapidoOfferIdentity {
    private var visibleKey: String? = null
    private var visibleWindowId: Int? = null
    private var visibleBookingId: String? = null

    @Synchronized
    fun observe(offer: RideRuleInput, windowId: Int): RideRuleInput {
        fun area(value: String) = value.trim().lowercase().replace(Regex("""\s+"""), " ")
        // Include a source booking/order identifier when the parser can expose one.
        // Fare/distance/location remains part of the card signature, but identical
        // cards with distinct external IDs must not share a live identity.
        val sourceBookingId = offer.bookingId.orEmpty().trim().lowercase()
        val key = listOf(
            sourceBookingId,
            offer.platform.name, offer.fareInRupees.toString(),
            offer.pickupDistanceKm?.toString() ?: "?",
            offer.dropDistanceKm?.toString() ?: "?",
            area(offer.pickupArea), area(offer.dropArea),
            offer.baseFareInRupees?.toString() ?: "?",
            offer.tipFareInRupees?.toString() ?: "?"
        ).joinToString("|")
        if (visibleBookingId == null || visibleKey != key || visibleWindowId != windowId) {
            visibleBookingId = "RL_${UUID.randomUUID()}"
            visibleKey = key
            visibleWindowId = windowId
        }
        return offer.copy(bookingId = visibleBookingId)
    }

    @Synchronized
    fun onOfferAbsent() {
        visibleBookingId = null
        visibleKey = null
        visibleWindowId = null
    }
}
