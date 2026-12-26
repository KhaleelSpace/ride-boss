package com.example.service

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import java.util.UUID
import kotlin.math.abs

/**
 * Compares the parsed content of the same visible Rapido card.
 * bookingId is deliberately excluded: the live service assigns an ephemeral RL_ identity,
 * while a fresh hierarchy parse may expose a different parser-generated RP_ identifier.
 */
internal fun isSameLiveRapidoOfferCard(expected: RideRuleInput, actual: RideRuleInput): Boolean {
    fun normalizeArea(value: String): String =
        value.lowercase()
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
            .replace(Regex("""\\s+"""), " ")

    fun sameArea(left: String, right: String): Boolean {
        val a = normalizeArea(left)
        val b = normalizeArea(right)
        if (a == b) return true
        if (a.isBlank() || b.isBlank()) return false

        // Accessibility can expose a locality-only title on one pass and the
        // expanded address on the next. Treat a complete token subset as the
        // same visible location, without matching on a single generic word.
        val aTokens = a.split(' ').filter(String::isNotBlank).toSet()
        val bTokens = b.split(' ').filter(String::isNotBlank).toSet()
        val smaller = if (aTokens.size <= bTokens.size) aTokens else bTokens
        val larger = if (aTokens.size <= bTokens.size) bTokens else aTokens
        if (smaller.size < 2) return false
        return smaller.all { it in larger }
    }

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
        sameArea(expected.pickupArea, actual.pickupArea) &&
        sameArea(expected.dropArea, actual.dropArea) &&
        expected.isBundleOrder == actual.isBundleOrder &&
        expected.isMultiStopOrder == actual.isMultiStopOrder
}

/**
 * One identity per observed live Rapido card, never derived from fare/distances alone.
 * Classification changes keep the same identity so a late Stop badge may be re-evaluated.
 * A confirmed card disappearance resets identity, even if the next offer has identical details.
 */
class LiveRapidoOfferIdentity {
    private var visibleOffer: RideRuleInput? = null
    private var visibleWindowId: Int? = null
    private var visibleBookingId: String? = null

    @Synchronized
    fun observe(offer: RideRuleInput, windowId: Int): RideRuleInput {
        val previousOffer = visibleOffer
        val sameVisibleCard = previousOffer != null &&
            visibleWindowId == windowId &&
            isSameLiveRapidoOfferCard(previousOffer, offer)

        if (!sameVisibleCard || visibleBookingId == null) {
            visibleBookingId = "RL_${UUID.randomUUID()}"
        }
        visibleOffer = offer
        visibleWindowId = windowId
        return offer.copy(bookingId = visibleBookingId)
    }

    @Synchronized
    fun onOfferAbsent() {
        visibleOffer = null
        visibleBookingId = null
        visibleWindowId = null
    }
}
