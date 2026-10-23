package com.example

import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.platform.RapidoExactCardMatch
import com.example.service.PendingRapidoOffer
import com.example.service.RapidoConfirmationOwnership
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Regression: parsed offer and ACTION_CLICK must belong to one same card. */
class RapidoExactCardSafetyTest {
    private val filtered = RideRuleInput(
        platform = RidePlatform.RAPIDO, fareInRupees = 52f,
        pickupDistanceKm = 0.5f, pickupArea = "Abids",
        dropDistanceKm = 3f, dropArea = "Koti", bookingId = "RL_filtered")
    private val accepted = filtered.copy(
        fareInRupees = 95f, baseFareInRupees = 85f,
        tipFareInRupees = 10f, dropArea = "Tank Bund",
        bookingId = "RL_accepted")

    @Test fun firstVisibleCardFilteredButSecondEligibleSelectsOnlySecond() {
        assertEquals(1, RapidoExactCardMatch.uniqueIndex(accepted,
            listOf(filtered, accepted)))
        assertNull(RapidoExactCardMatch.uniqueIndex(filtered.copy(
            fareInRupees = 75f), listOf(filtered, accepted)))
    }

    @Test fun cardReorderReacquiresExactEligibleCardNotFirstGlobalButton() {
        assertEquals(1, RapidoExactCardMatch.uniqueIndex(accepted,
            listOf(filtered, accepted)))
        assertEquals(0, RapidoExactCardMatch.uniqueIndex(accepted,
            listOf(accepted, filtered)))
        assertNull(RapidoExactCardMatch.uniqueIndex(accepted,
            listOf(filtered, filtered)))
    }

    @Test fun ambiguousIdenticalCardsFailClosedInsteadOfChoosingFirst() {
        assertNull(RapidoExactCardMatch.uniqueIndex(accepted,
            listOf(accepted, accepted.copy(bookingId = "RL_new"))))
    }

    @Test fun exactIdentityChecksFarePickupDropAndTips() {
        assertFalse(RapidoExactCardMatch.same(accepted, filtered))
        assertFalse(RapidoExactCardMatch.same(accepted,
            accepted.copy(tipFareInRupees = 4f)))
        assertFalse(RapidoExactCardMatch.same(accepted,
            accepted.copy(dropArea = "Different destination")))
        assertTrue(RapidoExactCardMatch.same(accepted,
            accepted.copy(bookingId = "RL_same_card_generation")))
    }

    private fun pending(id: String, live: Boolean = false) = PendingRapidoOffer(
        offer = accepted.copy(bookingId = id),
        ruleResult = RideRuleResult(RuleDecision.ACCEPT, "pass", "STANDARD_ACCEPT_RULE"),
        offerFingerprint = id, clickTimestamp = 1234L,
        pendingStartedElapsedMs = 0L, pendingStartedElapsedNs = 0L,
        requiresLiveOwnership = live)

    @Test fun unrelatedAcceptedScreenMustNeverConfirmMultiplePendingOffers() {
        val first = pending("RL_A")
        val second = pending("RL_B")
        val unrelatedScreen = listOf("Go to Pickup Zone")
        assertFalse(RapidoConfirmationOwnership.belongsTo(first, unrelatedScreen, 2))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            second, unrelatedScreen, 2,
            observation = com.example.platform.RapidoObservationStatus.CONFIRMED,
            originalCardDeparted = true))
    }

    @Test fun liveOwnershipNeverAcceptsUnrelatedNonAccessibilityRoot() {
        val live = pending("RL_A", live = true)
        val unrelatedScreen = listOf("Go to Pickup Zone")
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            live, unrelatedScreen, 1,
            observation = com.example.platform.RapidoObservationStatus.CONFIRMED,
            originalCardDeparted = true))
        live.sawMatchingTransition = true
        // A generic List or unrelated previous ride is not a live Rapido root,
        // even if a transitional marker was observed earlier.
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            live, unrelatedScreen, 1,
            observation = com.example.platform.RapidoObservationStatus.CONFIRMED,
            originalCardDeparted = true))
    }

    @Test fun liveRuleDecisionPrecedesReliablePhysicalActionAndKeepsStrictParsing() {
        fun source(path: String) =
            listOf(File("src/main/java/com/example/" + path),
                File("app/src/main/java/com/example/" + path))
                .first { it.isFile }.readText()
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val platform = source("platform/PlatformAdapters.kt")
        val service = source("service/RideAccessibilityService.kt")
        assertTrue(coordinator.contains("ruleResult.decision == RuleDecision.ACCEPT"))
        assertTrue(coordinator.contains("latestAcceptable"))
        assertTrue(coordinator.contains("adapter.performAcceptWithNode(rootNode, offer.bookingId)"))
        assertTrue(coordinator.contains("performRejectForExactCard("))
        val liveRoute = coordinator.substringAfter("val rapidoResult = when {")
            .substringBefore("actionEndTime = System.currentTimeMillis()")
        assertFalse(liveRoute.contains("performAcceptForExactCard("))
        assertFalse(liveRoute.contains("performApprovedLiveAccept("))
        assertTrue(liveRoute.contains("if (dispatched)"))
        assertTrue(service.contains("rapido.parseVisibleOfferCards(verifiedRoot, onCardFound)"))
        assertTrue(service.contains("exactRapidoCard = exactCard, latencyTrace = latencyTrace"))
        assertFalse(service.contains("matchingAdapter.parseNodeHierarchy(verifiedRoot)"))
        val discovery = platform.substringAfter("fun parseVisibleOfferCards(")
            .substringBefore("private fun reacquireCurrentExactCard(")
        assertTrue(discovery.contains("parseExactOfferCard(card)"))
        val strictParser = platform.substringAfter("private fun parseExactOfferCard(")
            .substringBefore("override fun parseNodeHierarchy(")
        assertTrue(strictParser.contains("findVisibleAcceptInsideCard(card)"))
        assertTrue(strictParser.contains("strictlyScoped = true"))
        assertFalse(strictParser.contains("findAcceptNode("))
        val sharedParser = platform.substringAfter("private fun parseOfferFromVerifiedRoot(")
            .substringBefore("private fun findBoundedSecondDistance(")
        assertTrue(sharedParser.contains("if (strictlyScoped) node"))
        assertTrue(sharedParser.contains("if (!strictlyScoped &&"))
        val accept = platform.substringAfter("fun performAcceptForExactCard(")
            .substringBefore("private fun parseExactOfferCard(")
        val reject = platform.substringAfter("fun performRejectForExactCard(")
            .substringBefore("fun performAcceptForExactCard(")
        // The old exact-card accept gateway may remain for compatibility,
        // but it must not be called from the production live Accept route.
        assertTrue(accept.contains("performApprovedLiveAccept("))
        assertTrue(reject.contains("performApprovedLiveReject("))
        assertFalse(accept.contains("reacquireCurrentExactCard("))
        assertFalse(reject.contains("reacquireCurrentExactCard("))
    }

    @Test fun approvedPhysicalAcceptRejectRetainVisibleActionAndGestureSafeguards() {
        fun source(relative: String): String {
            val path = "src/main/java/com/example/" + relative
            return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
        }
        val code = source("platform/PlatformAdapters.kt")
        val accept = code.substringAfter("override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {")
            .substringBefore("override fun performReject(rootNode: Any?, bookingId: String?): Boolean {")
        val reject = code.substringAfter("fun performApprovedLiveReject(")
            .substringBefore("fun findVisibleAcceptInsideCard(")
        assertTrue(accept.contains("findAcceptNode(node)"))
        assertTrue(accept.contains("targetNode.isVisibleToUser"))
        assertTrue(accept.contains("findClickableTarget(targetNode) ?: targetNode"))
        assertTrue(accept.contains("clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertTrue(accept.contains("targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertFalse(accept.contains("getActivePlatformRootNode("))
        assertFalse(accept.contains("performApprovedLiveAccept("))
        assertTrue(reject.contains("findMinusButtonSibling(accept, card)"))
        assertTrue(reject.contains("label.contains(\"cancel\")"))
        assertTrue(reject.contains("label.contains(\"close\")"))
        assertTrue(reject.contains("bounds.centerX() < acceptBounds.centerX()"))
        assertTrue(reject.contains("target.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertTrue(reject.contains("dispatchLastResortTap("))
    }

}
