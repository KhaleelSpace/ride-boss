package com.example.service

import com.example.model.RideRuleInput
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
