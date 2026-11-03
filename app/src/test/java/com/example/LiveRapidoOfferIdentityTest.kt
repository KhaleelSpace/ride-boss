package com.example

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.service.LiveRapidoOfferIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveRapidoOfferIdentityTest {
    private fun offer(fare: Float = 109f, drop: String = "Abids", stop: Boolean = false) =
        RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = fare,
            pickupDistanceKm = 1.7f,
            dropDistanceKm = 6.4f,
            pickupArea = "Shalibanda Charminar",
            dropArea = drop,
            isMultiStopOrder = stop
        )

    @Test fun repeatedEventsForSameVisibleCard_shareIdentity() {
        val tracker = LiveRapidoOfferIdentity()
        assertEquals(tracker.observe(offer(), 11).bookingId, tracker.observe(offer(), 11).bookingId)
    }

    @Test fun changingOnlyStopClassification_preservesCardIdentityForReevaluation() {
        val tracker = LiveRapidoOfferIdentity()
        assertEquals(tracker.observe(offer(), 11).bookingId, tracker.observe(offer(stop = true), 11).bookingId)
    }

    @Test fun differentOffersWithSameFareAndDistances_doNotCollide() {
        val tracker = LiveRapidoOfferIdentity()
        assertNotEquals(tracker.observe(offer(), 11).bookingId, tracker.observe(offer(drop = "Kachiguda"), 11).bookingId)
    }

    @Test fun nextIdenticalCardAfterConfirmedAbsence_hasNewHistoryIdentity() {
        val tracker = LiveRapidoOfferIdentity()
        val first = tracker.observe(offer(), 11).bookingId
        tracker.onOfferAbsent()
        val second = tracker.observe(offer(), 11).bookingId
        assertTrue(first!!.startsWith("RL_"))
        assertNotEquals(first, second)
    }

    @Test fun newWindowWithIdenticalOffer_hasIndependentIdentity() {
        val tracker = LiveRapidoOfferIdentity()
        assertNotEquals(tracker.observe(offer(), 11).bookingId, tracker.observe(offer(), 12).bookingId)
    }
    @Test fun twoVisibleCardsKeepDistinctIdentityAcrossReorder() {
        val tracker = LiveRapidoOfferIdentity()
        val a = offer(fare = 52f)
        val b = offer(fare = 95f, drop = "Tank Bund")
        val first = tracker.observeVisibleCards(listOf(a, b), 11)
        assertEquals(2, first.size)
        assertNotEquals(first[0].bookingId, first[1].bookingId)
        val reordered = tracker.observeVisibleCards(listOf(b, a), 11)
        assertEquals(first[1].bookingId, reordered[0].bookingId)
        assertEquals(first[0].bookingId, reordered[1].bookingId)
    }

    @Test fun identicalSimultaneousCardsAreAmbiguousAndSkipped() {
        val tracker = LiveRapidoOfferIdentity()
        assertTrue(tracker.observeVisibleCards(listOf(offer(), offer()), 11).isEmpty())
    }

    @Test fun absentCardCannotInheritPreviousGenerationOnReturn() {
        val tracker = LiveRapidoOfferIdentity()
        val first = tracker.observeVisibleCards(listOf(offer()), 11).single().bookingId
        assertTrue(tracker.observeVisibleCards(emptyList(), 11).isEmpty())
        val next = tracker.observeVisibleCards(listOf(offer()), 11).single().bookingId
        assertNotEquals(first, next)
    }

}
