package com.example

import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoObservationStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RapidoConfirmationObservationTest {
    private fun observe(vararg labels: String) =
        DefaultRapidoActionExecutor.checkConfirmationObservation(labels.toList())

    @Test fun thanksForAcceptingCheckingStatusIsTransitional() {
        assertEquals(RapidoObservationStatus.TRANSITIONAL,
            observe("Thanks for accepting", "Checking order status").status)
    }

    @Test fun takenByAnotherOverridesEvenStrongPositiveMarker() {
        assertEquals(RapidoObservationStatus.TAKEN_BY_ANOTHER,
            observe("Sorry, order is already accepted by another captain",
                "Go to Pickup Zone").status)
    }

    @Test fun postAcceptPickupAndArrivalMarkersConfirm() {
        assertEquals(RapidoObservationStatus.CONFIRMED, observe("Go to Pickup Zone").status)
        assertEquals(RapidoObservationStatus.CONFIRMED,
            observe("Arrived", "Message customer").status)
        assertEquals(RapidoObservationStatus.CONFIRMED,
            observe("Send message to customer").status)
        assertEquals(RapidoObservationStatus.CONFIRMED,
            observe("Customer details", "Navigate to pickup").status)
        assertEquals(RapidoObservationStatus.CONFIRMED,
            observe("Do not Cancel", "Confirm").status)
    }

    @Test fun genericOfferWordsAndConfirmAloneNeverProveSuccess() {
        assertEquals(RapidoObservationStatus.NONE,
            observe("Customer", "Trip", "Navigate", "Pickup location").status)
        assertEquals(RapidoObservationStatus.NONE, observe("Confirm").status)
        assertEquals(RapidoObservationStatus.NONE, observe("Do not Cancel").status)
        assertEquals(RapidoObservationStatus.NONE, observe("Auto Order Details").status)
    }

    @Test fun autoOrderDetailsWithPickupDropInfoStillConfirms() {
        val observation = observe("Auto Order Details",
            "Order ID : #RD17911408225247363", "Pickup and Drop info")
        assertEquals(RapidoObservationStatus.CONFIRMED, observation.status)
        assertEquals("auto order details", observation.matchedMarker)
    }

    @Test fun confirmationScannerRejectsHiddenDisabledOrNonActionableAccept() {
        // Source-level contract supplements the observable text scenarios.
        val source = listOf(
            File("src/main/java/com/example/platform/PlatformAdapters.kt"),
            File("app/src/main/java/com/example/platform/PlatformAdapters.kt")
        ).first { it.isFile }.readText()
        val observation = source.substringAfter("fun checkConfirmationObservation(rootNode: Any?)")
            .substringBefore("fun isRapidoBundleOrder")
        assertTrue(observation.contains("hasVisibleActionableAccept(rootNode)"))
        assertFalse(observation.contains("findAcceptNode(rootNode)"))
        val scanner = source.substringAfter("private fun hasVisibleActionableAccept(")
            .substringBefore("private fun isValidAcceptNode(")
        assertTrue(scanner.contains("!node.isVisibleToUser"))
        assertTrue(scanner.contains("!node.isEnabled"))
        assertTrue(scanner.contains("isClickableOrHasClickAction(current)"))
        assertTrue(scanner.contains("isValidAcceptNode(node)"))
        assertTrue(scanner.contains("if (scan(child, depth + 1))"))
        assertTrue(source.contains("extractVisibleConfirmationTexts(rootNode, texts"))
    }
}
