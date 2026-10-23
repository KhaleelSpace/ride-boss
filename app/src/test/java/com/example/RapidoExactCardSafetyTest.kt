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
        assertFalse(RapidoConfirmationOwnership.belongsTo(first, listOf("Go to Pickup Zone"), 2))
        assertFalse(RapidoConfirmationOwnership.mayConfirm(second, listOf("Go to Pickup Zone"), 2))
    }

    @Test fun liveSuccessNeedsOriginalWindowAndPostDispatchTransition() {
        val live = pending("RL_A", live = true)
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            live, listOf("Go to Pickup Zone"), 1))
        live.sawMatchingTransition = true
        // A generic unrelated List/previous ride is never an Android live window.
        assertFalse(RapidoConfirmationOwnership.mayConfirm(
            live, listOf("Go to Pickup Zone"), 1))
    }

    @Test fun selectionAndCoordinatorNeverCallGlobalAcceptInLivePath() {
        fun source(path: String) =
            listOf(File("src/main/java/com/example/" + path),
                File("app/src/main/java/com/example/" + path))
                .first { it.isFile }.readText()
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val platform = source("platform/PlatformAdapters.kt")
        val service = source("service/RideAccessibilityService.kt")
        assertTrue(coordinator.contains("ruleResult.decision == RuleDecision.ACCEPT"))
        assertTrue(coordinator.contains("adapter.performAcceptForExactCard("))
        assertTrue(coordinator.contains("exactRapidoCard, latencyTrace"))
        assertTrue(coordinator.contains("latestAcceptable"))
        // Auto Reject must also remain scoped; never use global reject targeting
        // from the real accessibility-event/liveRuntime branch.
        assertTrue(coordinator.contains("liveRuntime && offer.platform == RidePlatform.RAPIDO"))
        assertTrue(coordinator.contains("performRejectForExactCard("))
        assertTrue(platform.contains("fun performRejectInsideExactCard("))
        assertTrue(platform.contains("fun performRejectForExactCard("))
        assertTrue(platform.contains("RapidoExactCardMatch.same"))
        assertTrue(platform.contains("initiallyVerifiedCard"))
        assertTrue(platform.contains("performAcceptAndVerifyScoped"))
        assertTrue(platform.contains("val latest = try { freshCardSupplier() }"))
        // Accept discovery is a card-by-card scan with a timing callback;
        // the former no-callback string is obsolete, not a live global fallback.
        assertTrue(service.contains("rapido.parseVisibleOfferCards(verifiedRoot, onCardFound)"))
        assertTrue(service.contains("exactRapidoCard = exactCard, latencyTrace = latencyTrace"))
        assertFalse(service.contains("matchingAdapter.parseNodeHierarchy(verifiedRoot)"))
        assertFalse(service.contains("val classifiedOffer = liveOfferIdentity.observe("))

        // Real invariant: the live scan AND the pre-click verification call the
        // strict scoped parser, never the legacy parser that can widen to window.
        val liveCardDiscovery = platform.substringAfter("fun parseVisibleOfferCards(")
            .substringBefore("fun performAcceptForExactCard(")
        val livePreclickVerifier = platform.substringAfter("fun performAcceptForExactCard(")
            .substringBefore("private fun parseExactOfferCard(")
        val strictParser = platform.substringAfter("private fun parseExactOfferCard(")
            .substringBefore("override fun parseNodeHierarchy(")
        val sharedParser = platform.substringAfter("private fun parseOfferFromVerifiedRoot(")
            .substringBefore("private fun findBoundedSecondDistance(")
        assertTrue(liveCardDiscovery.contains("parseExactOfferCard(card)"))
        assertFalse(liveCardDiscovery.contains("parseNodeHierarchy(card)"))
        assertTrue(livePreclickVerifier.contains("reacquireCurrentExactCard("))
        assertTrue(livePreclickVerifier.contains("freshCardSupplier ="))
        assertFalse(livePreclickVerifier.contains("attached &&"))
        val freshSelector = platform.substringAfter("private fun reacquireCurrentExactCard(")
            .substringBefore("fun performRejectForExactCard(")
        assertTrue(freshSelector.contains("parseVisibleOfferCards(currentRoot)"))
        assertTrue(freshSelector.contains("RapidoExactCardMatch.selectUnique("))
        assertTrue(freshSelector.contains("if (exact == null)"))
        assertFalse(freshSelector.contains("findAcceptNode("))
        assertFalse(freshSelector.contains("searchRejectInNode("))
        assertFalse(livePreclickVerifier.contains("parseNodeHierarchy(card)"))
        assertTrue(strictParser.contains("findVisibleAcceptInsideCard(card)"))
        assertTrue(strictParser.contains("strictlyScoped = true"))
        assertFalse(strictParser.contains("findAcceptNode("))
        assertFalse(strictParser.contains("searchAcceptNode("))
        assertTrue(sharedParser.contains("if (strictlyScoped) node"))
        assertTrue(sharedParser.contains("if (!strictlyScoped &&"))
        val scopedAccept = platform.substringAfter("fun findVisibleAcceptInsideCard(")
            .substringBefore("private fun isValidAcceptNode(")
        assertTrue(scopedAccept.contains("findScopedVisibleAccept(card)"))
        assertTrue(scopedAccept.contains("!node.isVisibleToUser || !node.isEnabled"))
        assertFalse(scopedAccept.contains("findAcceptNode("))
        assertFalse(scopedAccept.contains("searchAcceptInNode("))
    }
    @Test fun verifiedAcceptCannotDispatchAWholeCardInsteadOfItsCTA() {
        fun source(relative: String): String {
            val path = "src/main/java/com/example/" + relative
            return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
        }
        val code = source("platform/PlatformAdapters.kt")
        val executor = code.substringAfter("private fun performAcceptAndVerifyInternal(")
            .substringBefore("override fun performFreshRecoveryClick(")
        val selector = code.substringAfter("private fun findClickableTarget(")
            .substringBefore("private fun findRejectNode(")
        assertTrue(executor.contains("findClickableTarget(accept, latest)"))
        assertFalse(executor.contains("findClickableTarget(accept, latest.parent)"))
        assertTrue(selector.contains("current != stopAtAncestor"))
        assertTrue(selector.contains("if (node == stopAtAncestor) null else node"))
        assertTrue(executor.contains("val insideVerifiedCard ="))
        assertTrue(executor.contains("cardBounds.contains(bounds)"))
        assertTrue(executor.contains("if (!clickDispatched && initialDispatchAttempts < 2)"))
        assertTrue(executor.contains("action.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertTrue(executor.contains("dispatchLastResortTap(tapX, tapY)"))
    }

}
