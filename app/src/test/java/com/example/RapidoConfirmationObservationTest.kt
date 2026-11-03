package com.example

import android.view.accessibility.AccessibilityNodeInfo
import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoObservationStatus
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.service.PendingRapidoOffer
import com.example.service.RapidoConfirmationOwnership
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RapidoConfirmationObservationTest {
    private fun observe(vararg labels: String) =
        DefaultRapidoActionExecutor.checkConfirmationObservation(labels.toList())

    private fun livePending(transitionSeen: Boolean = false) = PendingRapidoOffer(
        offer = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 95f,
            pickupDistanceKm = 0.4f, pickupArea = "Abids",
            dropDistanceKm = 4f, dropArea = "Koti", bookingId = "RL_LIVE_CONFIRM"
        ),
        ruleResult = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Matching filter",
            appliedRule = "TEST_ACCEPT"
        ),
        offerFingerprint = "live-confirmation-test",
        clickTimestamp = System.currentTimeMillis(),
        boundWindowId = 9001,
        requiresLiveOwnership = true,
        sawMatchingTransition = transitionSeen
    )

    private fun liveRoot(
        packageName: String = "com.rapido.rider",
        labels: List<String> = listOf("Go to Pickup Zone")
    ) = AccessibilityNodeInfo.obtain().apply {
        this.packageName = packageName
        isVisibleToUser = true
        labels.forEach { label ->
            shadowOf(this).addChild(AccessibilityNodeInfo.obtain().apply {
                text = label
                isVisibleToUser = true
                isEnabled = true
            })
        }
    }

    @Test fun directStrongSuccessWithoutTransitionCanConfirmNewWindow() {
        val pending = livePending(transitionSeen = false)
        val root = liveRoot()
        assertTrue("Test represents a changed post-Accept window",
            root.windowId != pending.boundWindowId)
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(root)
        assertEquals(RapidoObservationStatus.CONFIRMED, observation.status)
        assertTrue(RapidoConfirmationOwnership.mayConfirm(
            pending, root, 1, observation.status,
            originalCardDeparted = true, foregroundSafe = true))
    }

    @Test fun multiplePendingMissingCardUnsafeForegroundAndUnrelatedPackagesNeverConfirm() {
        val pending = livePending()
        val root = liveRoot()
        val strong = RapidoObservationStatus.CONFIRMED
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, root, 2, strong, originalCardDeparted = true, foregroundSafe = true))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, root, 0, strong, originalCardDeparted = true, foregroundSafe = true))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, root, 1, strong, originalCardDeparted = false, foregroundSafe = true))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, root, 1, strong, originalCardDeparted = true, foregroundSafe = false))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, liveRoot(packageName = "com.android.systemui"),
            1, strong, originalCardDeparted = true, foregroundSafe = true))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending.copy(offer = pending.offer.copy(bookingId = "RP_UNOWNED")),
            root, 1, strong, originalCardDeparted = true, foregroundSafe = true))
    }

    @Test fun offerAndGenericDashboardCannotConfirmEvenAfterCardDeparture() {
        val pending = livePending()
        val root = liveRoot(labels = listOf("New Ride Offer", "Accept", "Customer", "Trip"))
        val observation = DefaultRapidoActionExecutor.checkConfirmationObservation(root)
        assertEquals(RapidoObservationStatus.NONE, observation.status)
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, root, 1, observation.status,
            originalCardDeparted = true, foregroundSafe = true))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, liveRoot(), 1, RapidoObservationStatus.TRANSITIONAL,
            originalCardDeparted = true, foregroundSafe = true))
    }

    @Test fun missedOrderAndAnotherCaptainOverrideStrongSuccessAndCannotConfirm() {
        val pending = livePending()
        val labels = listOf("You missed the order",
            "Sorry, this order was accepted by another captain.", "Go to Pickup Zone")
        val observation = observe(*labels.toTypedArray())
        assertEquals(RapidoObservationStatus.TAKEN_BY_ANOTHER, observation.status)
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            pending, liveRoot(labels = labels), 1, observation.status,
            originalCardDeparted = true, foregroundSafe = true))
    }

    @Test fun confirmationOnlyGateLeavesPhysicalAcceptAndRejectRoutesUntouched() {
        val source = listOf(
            File("src/main/java/com/example/service/RideProcessingCoordinator.kt"),
            File("app/src/main/java/com/example/service/RideProcessingCoordinator.kt")
        ).first { it.isFile }.readText()
        assertTrue(source.contains("adapter.performAcceptWithNode(rootNode, offer.bookingId)"))
        assertTrue(source.contains("performRejectForExactCard("))
        val ownership = source.substringAfter("internal object RapidoConfirmationOwnership {")
            .substringBefore("data class PendingRapidoOffer(")
        assertFalse(ownership.contains("root.windowId == pending.boundWindowId"))
        assertFalse(ownership.contains("pending.sawMatchingTransition)"))
        assertTrue(ownership.contains("observation == RapidoObservationStatus.CONFIRMED"))
        assertTrue(ownership.contains("originalCardDeparted"))
    }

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
    private fun acceptedNodeTree(acceptVisible: Boolean, acceptEnabled: Boolean): AccessibilityNodeInfo {
        val root = AccessibilityNodeInfo.obtain().apply { isVisibleToUser = true }
        val postAccept = AccessibilityNodeInfo.obtain().apply {
            text = "Go to Pickup Zone"
            isVisibleToUser = true
            isEnabled = true
        }
        val accept = AccessibilityNodeInfo.obtain().apply {
            text = "Accept"
            isClickable = true
            isVisibleToUser = acceptVisible
            isEnabled = acceptEnabled
        }
        shadowOf(root).addChild(postAccept)
        shadowOf(root).addChild(accept)
        return root
    }

    @Test fun hiddenOrDisabledAcceptNodeCannotVetoRealPostAcceptScreen() {
        assertEquals(RapidoObservationStatus.CONFIRMED,
            DefaultRapidoActionExecutor.checkConfirmationObservation(
                acceptedNodeTree(acceptVisible = false, acceptEnabled = true)).status)
        assertEquals(RapidoObservationStatus.CONFIRMED,
            DefaultRapidoActionExecutor.checkConfirmationObservation(
                acceptedNodeTree(acceptVisible = true, acceptEnabled = false)).status)
    }

    @Test fun genuinelyVisibleEnabledClickableAcceptPreventsFalseConfirmation() {
        assertEquals(RapidoObservationStatus.NONE,
            DefaultRapidoActionExecutor.checkConfirmationObservation(
                acceptedNodeTree(acceptVisible = true, acceptEnabled = true)).status)
    }

}
