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
        val key = listOf(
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

    // Multi-card offers each retain their own generation. Identical-looking
    // simultaneous cards cannot be distinguished reliably and are excluded.
    private val visibleCards = mutableMapOf<String, String>()
    private var cardsWindowId: Int? = null

    private fun cardKey(offer: RideRuleInput): String = listOf(
        offer.platform.name, offer.fareInRupees.toString(),
        offer.pickupDistanceKm?.toString(), offer.dropDistanceKm?.toString(),
        offer.pickupArea.trim().lowercase(), offer.dropArea.trim().lowercase(),
        offer.baseFareInRupees?.toString(), offer.tipFareInRupees?.toString()
        // Stop/Bundle classification can arrive later on the SAME visible card.
    ).joinToString("|")

    /** No indices/order in identity; reordering cards does not transfer identity. */
    @Synchronized
    fun observeVisibleCards(offers: List<RideRuleInput>, windowId: Int): List<RideRuleInput> {
        if (cardsWindowId != windowId) {
            visibleCards.clear()
            cardsWindowId = windowId
        }
        val grouped = offers.groupingBy(::cardKey).eachCount()
        val distinct = offers.filter { grouped[cardKey(it)] == 1 }
        val visible = distinct.map(::cardKey).toSet()
        visibleCards.keys.retainAll(visible)
        return distinct.map { offer ->
            val id = visibleCards.getOrPut(cardKey(offer)) { "RL_${UUID.randomUUID()}" }
            offer.copy(bookingId = id)
        }
    }

    @Synchronized
    fun onOfferAbsent() {
        visibleBookingId = null
        visibleKey = null
        visibleWindowId = null
        visibleCards.clear()
        cardsWindowId = null
    }
}
