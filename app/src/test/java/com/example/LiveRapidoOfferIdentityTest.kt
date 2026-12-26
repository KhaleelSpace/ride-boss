package com.example

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.service.LiveRapidoOfferIdentity
import com.example.service.isSameLiveRapidoOfferCard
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

    @Test fun freshParserIdentityMayDifferButSameCardDetailsStillMatch() {
        val reviewed = offer().copy(bookingId = "RL_reviewed_card")
        val reparsed = offer().copy(bookingId = "RP_parser_card")
        assertTrue(isSameLiveRapidoOfferCard(reviewed, reparsed))
    }

    @Test fun changedDropAreaDoesNotMatchTheReviewedCard() {
        assertTrue(!isSameLiveRapidoOfferCard(offer(), offer(drop = "Kachiguda")))
    }

    @Test fun repeatedEventsForSameVisibleCard_shareIdentity() {
        val tracker = LiveRapidoOfferIdentity()
        assertEquals(tracker.observe(offer(), 11).bookingId, tracker.observe(offer(), 11).bookingId)
    }

    @Test fun partialFareBreakdownDoesNotCreateANewVisibleCardIdentity() {
        val tracker = LiveRapidoOfferIdentity()
        val partial = offer().copy(baseFareInRupees = null, tipFareInRupees = null, extraAmountInRupees = null)
        val complete = offer().copy(baseFareInRupees = 81f, tipFareInRupees = 12f, extraAmountInRupees = 12f)

        assertEquals(tracker.observe(partial, 11).bookingId, tracker.observe(complete, 11).bookingId)
    }

    @Test fun localityOnlyAndExpandedAddressReadsKeepTheSameVisibleCardIdentity() {
        val tracker = LiveRapidoOfferIdentity()
        val localityOnly = offer().copy(
            pickupArea = "Shalibanda Charminar",
            dropArea = "Falaknuma Genius Institute"
        )
        val expandedAddress = localityOnly.copy(
            pickupArea = "Shalibanda Charminar - 19-2-25/3 Sattar Bagh, Jahanuma, Ramnas Pura, 500053",
            dropArea = "Falaknuma - Genius Institute, Gazia-E-Millat Colony, Chandrayangutta, Hyderabad, Telangana, India"
        )

        assertEquals(tracker.observe(localityOnly, 11).bookingId, tracker.observe(expandedAddress, 11).bookingId)
    }

    @Test fun differentDropLocalityStillCreatesANewVisibleCardIdentity() {
        val tracker = LiveRapidoOfferIdentity()
        val first = tracker.observe(offer(drop = "Falaknuma Genius Institute"), 11).bookingId
        val second = tracker.observe(offer(drop = "Madhapur Ayyappa Society"), 11).bookingId

        assertNotEquals(first, second)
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

    @Test fun sameVisibleDetailsButDifferentSourceBookingIds_haveIndependentIdentities() {
        val tracker = LiveRapidoOfferIdentity()
        val first = tracker.observe(offer().copy(bookingId = "rapido-order-1001"), 11).bookingId
        val second = tracker.observe(offer().copy(bookingId = "rapido-order-1002"), 11).bookingId
        assertNotEquals(first, second)
    }

}
