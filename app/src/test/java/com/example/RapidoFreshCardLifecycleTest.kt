package com.example

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideFilterConfig
import com.example.model.RuleDecision
import com.example.platform.RapidoExactCardMatch
import com.example.rules.RideRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Deterministic simulation of Samsung replacing AccessibilityNodeInfo handles.
 * No device/AccessibilityService is invoked here; physical click coverage still
 * requires Robolectric/instrumented tests and a real Samsung validation run.
 */
class RapidoFreshCardLifecycleTest {
    private val approved = RideRuleInput(
        platform = RidePlatform.RAPIDO, fareInRupees = 95f,
        baseFareInRupees = 85f, tipFareInRupees = 10f,
        pickupDistanceKm = 0.4f, pickupArea = "Abids",
        dropDistanceKm = 4f, dropArea = "Koti", bookingId = "RL_initial")

    private data class RectData(val l: Int, val t: Int, val r: Int, val b: Int) {
        fun contains(other: RectData) =
            l <= other.l && t <= other.t && r >= other.r && b >= other.b &&
            other.r > other.l && other.b > other.t
    }

    private class SimulatedCard(
        val ride: RideRuleInput,
        val box: RectData = RectData(0, 0, 360, 240),
        val accept: RectData = RectData(200, 160, 330, 212),
        val reject: RectData = RectData(12, 164, 57, 210),
        val clickWorks: Boolean = true,
        val gestureWorks: Boolean = true
    ) {
        var clickCount = 0
        var gestureCount = 0
        fun dispatch(control: RectData): Boolean {
            if (!box.contains(control)) return false
            clickCount++
            if (clickWorks) return true
            gestureCount++
            return gestureWorks
        }
    }

    private fun fresh(offer: RideRuleInput, cards: List<SimulatedCard>) =
        RapidoExactCardMatch.selectUnique(offer, cards) { it.ride }

    @Test fun staleOldCardReplacedByNewCurrentCardAllowsExactAccept() {
        val obsolete = SimulatedCard(approved)
        val current = SimulatedCard(approved.copy(bookingId = "RL_current"))
        val rebound = fresh(approved, listOf(current))
        assertSame(current, rebound)
        assertTrue(rebound!!.dispatch(rebound.accept))
        assertEquals(0, obsolete.clickCount)
        assertEquals(1, current.clickCount)
    }

    @Test fun detachedOriginalCardIdentityIsNeverRequired() {
        val old = SimulatedCard(approved)
        val current = SimulatedCard(approved.copy(bookingId = "RL_replacement"))
        assertSame(current, fresh(approved, listOf(current)))
        assertFalse(old === current)
    }

    @Test fun staleOldCardReplacedByNewCurrentCardAllowsExactReject() {
        val obsolete = SimulatedCard(approved)
        val current = SimulatedCard(approved.copy(bookingId = "RL_current"))
        assertTrue(fresh(approved, listOf(current))!!.dispatch(current.reject))
        assertEquals(0, obsolete.clickCount)
        assertEquals(1, current.clickCount)
    }

    @Test fun failedAcceptClickUsesOneVerifiedGesture() {
        val card = SimulatedCard(approved, clickWorks = false)
        assertTrue(fresh(approved, listOf(card))!!.dispatch(card.accept))
        assertEquals(1, card.clickCount)
        assertEquals(1, card.gestureCount)
    }

    @Test fun failedRejectClickUsesOneVerifiedGesture() {
        val card = SimulatedCard(approved, clickWorks = false)
        assertTrue(fresh(approved, listOf(card))!!.dispatch(card.reject))
        assertEquals(1, card.clickCount)
        assertEquals(1, card.gestureCount)
    }

    @Test fun twoIdenticalCurrentCardsFailClosed() {
        val cards = listOf(SimulatedCard(approved), SimulatedCard(approved.copy(bookingId = "RL_2")))
        assertNull(fresh(approved, cards))
        assertTrue(cards.all { it.clickCount == 0 && it.gestureCount == 0 })
    }

    @Test fun disappearedOriginalWithUnrelatedOfferFailsClosed() {
        val unrelated = SimulatedCard(approved.copy(fareInRupees = 120f))
        assertNull(fresh(approved, listOf(unrelated)))
        assertEquals(0, unrelated.clickCount)
    }

    @Test fun multipleDifferentVisibleCardsDispatchOnlyMatchingOne() {
        val first = SimulatedCard(approved.copy(fareInRupees = 52f))
        val second = SimulatedCard(approved)
        val third = SimulatedCard(approved.copy(dropArea = "Other destination"))
        val selected = fresh(approved, listOf(first, second, third))
        assertSame(second, selected)
        assertTrue(selected!!.dispatch(second.accept))
        assertEquals(0, first.clickCount)
        assertEquals(1, second.clickCount)
        assertEquals(0, third.clickCount)
    }

    @Test fun acceptGestureMustRemainWithinVerifiedCard() {
        val outside = SimulatedCard(approved, accept = RectData(280, 160, 390, 212), clickWorks = false)
        assertFalse(outside.dispatch(outside.accept))
        assertEquals(0, outside.clickCount)
        assertEquals(0, outside.gestureCount)
    }

    @Test fun rejectGestureMustRemainWithinVerifiedCard() {
        val outside = SimulatedCard(approved, reject = RectData(-20, 160, 57, 210), clickWorks = false)
        assertFalse(outside.dispatch(outside.reject))
        assertEquals(0, outside.clickCount)
        assertEquals(0, outside.gestureCount)
    }

    @Test fun successfulInitialAcceptNeverCausesSecondAction() {
        val card = SimulatedCard(approved)
        assertTrue(card.dispatch(card.accept))
        assertEquals(1, card.clickCount)
        assertEquals(0, card.gestureCount)
    }

    @Test fun pickupGuardFarRideRequiresRejectAndNearbyRideNoPhysicalAction() {
        val cfg = RideFilterConfig(pickupRejectGuardEnabled = true, pickupRejectGuardMaxPickupKm = 0.6f)
        val near = approved.copy(pickupDistanceKm = 0.6f)
        val far = approved.copy(pickupDistanceKm = 0.7f)
        val engine = RideRuleEngine()
        val nearDecision = engine.evaluatePickupRejectGuard(near, cfg, emptyList())
        val farDecision = engine.evaluatePickupRejectGuard(far, cfg, emptyList())
        val nearCard = SimulatedCard(near)
        val farCard = SimulatedCard(far)
        if (nearDecision.decision == RuleDecision.REJECT) nearCard.dispatch(nearCard.reject)
        if (farDecision.decision == RuleDecision.REJECT) farCard.dispatch(farCard.reject)
        assertEquals(0, nearCard.clickCount)
        assertEquals(1, farCard.clickCount)
    }

    @Test fun noGoRejectUsesOnlyMatchingFreshCard() {
        val current = SimulatedCard(approved)
        val other = SimulatedCard(approved.copy(dropArea = "Different area"))
        assertTrue(fresh(approved, listOf(other, current))!!.dispatch(current.reject))
        assertEquals(0, other.clickCount)
        assertEquals(1, current.clickCount)
    }

    @Test fun failedPhysicalDispatchNeverStartsFakePendingConfirmation() {
        val coordinator = listOf(
            File("src/main/java/com/example/service/RideProcessingCoordinator.kt"),
            File("app/src/main/java/com/example/service/RideProcessingCoordinator.kt")
        ).first { it.isFile }.readText()
        val failed = coordinator.substringAfter(
            "is com.example.platform.RapidoAcceptResult.Failed -> {")
            .substringBefore("clearActionForBooking(offer.bookingId)")
        assertTrue(failed.contains("acceptState = AcceptState.ACCEPT_FAILED"))
        assertTrue(failed.contains("actionSuccess = false"))
        assertTrue(failed.contains("clicksDispatched = 0"))
        assertFalse(failed.contains("registerPendingRapidoConfirmation("))
        val pending = coordinator.substringAfter(
            "is com.example.platform.RapidoAcceptResult.PendingAfterFallback -> {")
            .substringBefore("is com.example.platform.RapidoAcceptResult.TakenByAnother -> {")
        assertTrue(pending.contains("registerPendingRapidoConfirmation("))
    }

    @Test fun liveDispatchUsesSuppliedRootAndNeverRequiresFreshExactCard() {
        val file = listOf(File("src/main/java/com/example/platform/PlatformAdapters.kt"),
            File("app/src/main/java/com/example/platform/PlatformAdapters.kt"))
            .first { it.isFile }.readText()
        val accept = file.substringAfter("override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {")
            .substringBefore("override fun performReject(rootNode: Any?, bookingId: String?): Boolean {")
        val reject = file.substringAfter("fun performRejectForExactCard(")
            .substringBefore("fun performAcceptForExactCard(")
        assertTrue(accept.contains("findAcceptNode(node)"))
        assertTrue(accept.contains("findClickableTarget(targetNode) ?: targetNode"))
        assertTrue(reject.contains("suppliedRoot ?: initiallyVerifiedCard"))
        assertTrue(reject.contains("performApprovedLiveReject(supplied"))
        assertFalse(accept.contains("reacquireCurrentExactCard("))
        assertFalse(reject.contains("reacquireCurrentExactCard("))
        assertTrue(accept.contains("clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertTrue(accept.contains("targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertFalse(accept.contains("Thread.sleep("))
        val coordinator = listOf(File("src/main/java/com/example/service/RideProcessingCoordinator.kt"),
            File("app/src/main/java/com/example/service/RideProcessingCoordinator.kt"))
            .first { it.isFile }.readText()
        val liveRoute = coordinator.substringAfter("val rapidoResult = when {")
            .substringBefore("actionEndTime = System.currentTimeMillis()")
        assertTrue(liveRoute.contains("adapter.performAcceptWithNode(rootNode, offer.bookingId)"))
        assertFalse(liveRoute.contains("performAcceptForExactCard("))
        assertTrue(liveRoute.contains("RapidoAcceptResult.PendingConfirmation"))
        val workingReject = file.substringAfter("fun performApprovedLiveReject(")
            .substringBefore("fun findVisibleAcceptInsideCard(")
        assertTrue(workingReject.contains("findRejectNode(suppliedRoot)"))
        assertTrue(workingReject.contains("findMinusButtonSibling(accept, card)"))
        assertTrue(workingReject.contains("dispatchLastResortTap("))
        assertTrue(workingReject.contains("label.contains(\"cancel\")"))
        assertTrue(workingReject.contains("label.contains(\"close\")"))
    }

}
