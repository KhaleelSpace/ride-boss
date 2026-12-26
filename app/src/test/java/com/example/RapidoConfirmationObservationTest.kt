package com.example

import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoObservationStatus
import com.example.platform.RapidoRejectObservationStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class RapidoConfirmationObservationTest {

    @Test
    fun autoOrderDetailsWithPickupDropInfo_confirmsAcceptedOrder() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf(
                "Auto Order Details",
                "Order ID : #RD17911408225247363",
                "Pickup and Drop info",
                "Pickup",
                "Drop"
            )
        )

        assertEquals(RapidoObservationStatus.CONFIRMED, observation.status)
        assertEquals("auto order details", observation.matchedMarker)
    }

    @Test
    fun goToDropScreenWithMatchingDestination_confirmsAcceptedOrder() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf(
                "Go to drop",
                "Drop location",
                "hajera",
                "Genius Institute, Gazia-E-Millat Colony, Chandrayangutta, Hyderabad, Telangana, India",
                "Complete Ride"
            ),
            expectedDropArea = "Falaknuma - Genius Institute, Gazia-E-Millat Colony, Chandrayangutta"
        )

        assertEquals(RapidoObservationStatus.CONFIRMED, observation.status)
        assertEquals("go to drop", observation.matchedMarker)
    }

    @Test
    fun goToDropScreenWithDifferentDestination_doesNotConfirm() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf(
                "Go to drop",
                "Drop location",
                "Genius Institute, Gazia-E-Millat Colony, Chandrayangutta",
                "Complete Ride"
            ),
            expectedDropArea = "Madhapur - Ayyappa Society"
        )

        assertEquals(RapidoObservationStatus.NONE, observation.status)
    }

    @Test
    fun goToDropScreenWithoutExpectedOfferDestination_doesNotConfirm() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf("Go to drop", "Drop location", "Complete Ride")
        )

        assertEquals(RapidoObservationStatus.NONE, observation.status)
    }

    @Test
    fun completeRideLabelAlone_doesNotConfirm() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf("Complete Ride")
        )

        assertEquals(RapidoObservationStatus.NONE, observation.status)
    }

    @Test
    fun genericAutoOrderDetailsAlone_doesNotConfirm() {
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf("Auto Order Details")
        )

        assertEquals(RapidoObservationStatus.NONE, observation.status)
    }

    @Test
    fun genericRejectAndDeclineControlsDoNotConfirmRejection() {
        val buttonLabels = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
            listOf("Accept", "Decline", "Reject", "Order details")
        )
        assertEquals(RapidoRejectObservationStatus.NONE, buttonLabels.status)
    }

    @Test
    fun onlyExplicitPositiveResultTextConfirmsRejection() {
        val positive = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
            listOf("Order declined successfully")
        )
        assertEquals(RapidoRejectObservationStatus.REJECTED, positive.status)
        assertEquals("order declined successfully", positive.matchedMarker)
    }

    @Test
    fun rejectionProcessingTextRemainsPending() {
        val pending = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
            listOf("Processing rejection")
        )
        assertEquals(RapidoRejectObservationStatus.TRANSITIONAL, pending.status)
    }

    @Test
    fun acceptedRideMarkersCannotConfirmRejection() {
        val accepted = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
            listOf("Order accepted", "Go to pickup zone")
        )
        assertEquals(RapidoRejectObservationStatus.NONE, accepted.status)
    }

    @Test
    fun preExistingRejectionMessageCannotConfirmANewRejectAction() {
        val observation = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
            rootNode = listOf("Order declined successfully"),
            previousTextSnapshot = setOf("order declined successfully"),
            reviewedOfferCardStillVisible = false
        )
        assertEquals(RapidoRejectObservationStatus.NONE, observation.status)
    }

    @Test
    fun positiveRejectionTextDoesNotConfirmWhileReviewedOfferCardIsStillVisible() {
        val observation = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
            rootNode = listOf("Order declined successfully", "₹120", "Pickup 0.5 km", "Drop 4.2 km"),
            previousTextSnapshot = setOf("₹120", "Pickup 0.5 km", "Drop 4.2 km"),
            reviewedOfferCardStillVisible = true
        )
        assertEquals(RapidoRejectObservationStatus.NONE, observation.status)
    }

    @Test
    fun onlyNewPositiveRejectionTextAfterReviewedCardDisappearsConfirms() {
        val observation = DefaultRapidoActionExecutor.checkRejectConfirmationObservation(
            rootNode = listOf("Order declined successfully"),
            previousTextSnapshot = setOf("₹120", "Pickup 0.5 km", "Drop 4.2 km"),
            reviewedOfferCardStillVisible = false
        )
        assertEquals(RapidoRejectObservationStatus.REJECTED, observation.status)
    }
}
