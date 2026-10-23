package com.example

import com.example.platform.RapidoAcceptLatencyTrace
import com.example.platform.dispatchDirectAcceptClick
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic stage and architectural checks, not a substitute for Samsung timings. */
class RapidoAcceptanceHotPathTest {
    private fun source(file: String): String {
        val path = "src/main/java/com/example/" + file
        return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
    }

    @Test fun monotonicTimelineComputesElapsedFromInjectedNanosecondsOnly() {
        val trace = RapidoAcceptLatencyTrace(
            eventReceivedNs = 1_000_000L,
            rootAcquiredNs = 2_000_000L,
            cardDiscoveredNs = 3_000_000L,
            parsedNs = 4_000_000L,
            ruleEvaluatedNs = 5_000_000L,
            identityVerifiedNs = 6_000_000L,
            ctaFoundNs = 7_000_000L,
            dispatchedNs = 8_000_000L,
            wholeWindowCardScans = 1, cardCount = 2
        )
        assertEquals(7_000_000L, trace.eventToDispatchNs())
        assertEquals(1, trace.wholeWindowCardScans)
        assertEquals(2, trace.cardCount)
        assertNotNull(trace.eventToDispatchNs())
    }

    @Test fun noHistoryScreenshotOrNetworkOperationAheadOfInitialLiveAccept() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val live = coordinator.substringAfter("val offerFingerprint = generateOfferFingerprint(offer)")
            .substringBefore("val rapidoResult = when {")
        assertFalse(live.contains("recordEvaluatedRide("))
        assertFalse(live.contains("captureScreenshot("))
        assertFalse(live.contains("NetworkClient"))
        assertTrue(coordinator.contains("cachedRules.value ?: return RideProcessingResult"))
        assertTrue(coordinator.contains("if (latestRules === rules)"))
        val service = source("service/RideAccessibilityService.kt")
        assertTrue(service.indexOf("coordinator.processOffer(") <
            service.indexOf("RealOrderScreenshotManager.captureScreenshot("))
    }

    @Test fun validFirstEventIsNotDelayedAndDuplicatesCoalesce() {
        val service = source("service/RideAccessibilityService.kt")
        assertTrue(service.contains("isProcessingJobActive.compareAndSet(false, true)"))
        assertTrue(service.contains("isRecheckPending.set(true)"))
        assertTrue(service.contains("workerJob = serviceScope.launch"))
        val executor = source("platform/PlatformAdapters.kt")
        val initial = executor.substringAfter("private fun performAcceptAndVerifyInternal(")
            .substringBefore("override fun performFreshRecoveryClick")
        assertFalse(initial.contains("Thread.sleep("))
        assertFalse(initial.contains("delay("))
    }

    @Test fun liveApprovedOfferUsesHistoricalOriginalRootRouteOnly() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val platform = source("platform/PlatformAdapters.kt")
        val approved = coordinator.substringAfter("if (ruleResult.decision == RuleDecision.ACCEPT) {")
            .substringBefore("val rapidoResult = when {")
        val liveDispatch = coordinator.substringAfter("val rapidoResult = when {")
            .substringBefore("actionEndTime = System.currentTimeMillis()")
        assertTrue(approved.contains("latestAcceptable"))
        assertTrue(liveDispatch.contains("liveRuntime && rootNode is AccessibilityNodeInfo ->"))
        assertTrue(liveDispatch.contains("adapter.performAcceptWithNode(rootNode, offer.bookingId)"))
        assertFalse(liveDispatch.contains("performAcceptForExactCard("))
        assertFalse(liveDispatch.contains("performApprovedLiveAccept("))
        assertFalse(liveDispatch.contains("reacquireCurrentExactCard("))
        assertTrue(liveDispatch.contains("if (dispatched)"))
        assertTrue(liveDispatch.contains("RapidoAcceptResult.PendingConfirmation"))
        assertTrue(liveDispatch.contains("RapidoAcceptResult.Failed("))
        assertTrue(platform.contains("return actionExecutor.performAccept(rootNode, bookingId)"))
        val direct = platform.substringAfter("override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {")
            .substringBefore("override fun performReject(rootNode: Any?, bookingId: String?): Boolean {")
        assertTrue(direct.contains("findAcceptNode(node)"))
        assertTrue(direct.contains("findClickableTarget(targetNode) ?: targetNode"))
        assertTrue(direct.contains("clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertTrue(direct.contains("targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertFalse(direct.contains("performAcceptAndVerify("))
        assertFalse(direct.contains("reacquireCurrentExactCard("))
        assertFalse(direct.contains("performApprovedLiveAccept("))
        assertFalse(direct.contains("Thread.sleep("))
        assertFalse(direct.contains("delay("))
    }

    @Test fun alreadyCompleteLiveCardNeverWaitsForIncompleteSibling() {
        val service = source("service/RideAccessibilityService.kt")
        val scan = service.substringAfter("var fullCardScans = 1")
            .substringBefore("val cardParsedNs = SystemClock.elapsedRealtimeNanos()")
        assertTrue(scan.contains("if (exactCards.none {"))
        assertTrue(scan.contains("!com.example.rules.RideRuleEngine.isLiveOfferIncomplete(it.offer, filterConfig)"))
        assertTrue(scan.contains("if (exactCards.any {"))
        assertTrue(scan.contains("exactCards = exactCards.filter {"))
        // Existing retries remain for a genuinely empty/incomplete-only card.
        assertTrue(scan.contains("longArrayOf(35L, 75L, 150L)"))
    }

    @Test fun directAcceptLatencyIsLoggedOnlyAfterPhysicalAction() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val live = coordinator.substringAfter("liveRuntime && rootNode is AccessibilityNodeInfo -> {")
            .substringBefore("liveRuntime -> com.example.platform.RapidoAcceptResult.Failed(")
        assertTrue(live.contains("adapter.performAcceptWithNode(rootNode, offer.bookingId)"))
        assertTrue(live.contains("logAfterDispatch(dispatched)"))
        assertTrue(live.indexOf("adapter.performAcceptWithNode(rootNode, offer.bookingId)") <
            live.indexOf("logAfterDispatch(dispatched)"))
        assertFalse(live.contains("Thread.sleep("))
        assertFalse(live.contains("delay("))
        assertFalse(live.contains("captureScreenshot("))
        assertFalse(live.contains("recordEvaluatedRide("))
    }

    @Test fun physicalActionTriesParentThenImmediateCtaOnceAndStopsOnSuccess() {
        val calls = mutableListOf<String>()
        val primaryWorks = dispatchDirectAcceptClick(
            primary = { calls.add("parent"); true },
            fallback = { calls.add("cta"); true }
        )
        assertTrue(primaryWorks)
        assertEquals(listOf("parent"), calls)

        calls.clear()
        val ctaWorks = dispatchDirectAcceptClick(
            primary = { calls.add("parent"); false },
            fallback = { calls.add("cta"); true }
        )
        assertTrue(ctaWorks)
        assertEquals(listOf("parent", "cta"), calls)

        calls.clear()
        val failed = dispatchDirectAcceptClick(
            primary = { calls.add("parent"); false },
            fallback = { calls.add("cta"); false }
        )
        assertFalse(failed)
        assertEquals(listOf("parent", "cta"), calls)

        calls.clear()
        assertFalse(dispatchDirectAcceptClick(
            primary = { calls.add("cta"); false }, fallback = null))
        assertEquals(listOf("cta"), calls)
    }

    @Test fun dispatchFailureDoesNotRegisterPendingOrAcceptedHistory() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val live = coordinator.substringAfter("val rapidoResult = when {")
            .substringBefore("actionEndTime = System.currentTimeMillis()")
        assertTrue(live.contains("if (dispatched)"))
        assertTrue(live.contains("RapidoAcceptResult.Failed("))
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
        assertTrue(coordinator.contains("if (offer.platform == RidePlatform.RAPIDO && acceptState == AcceptState.PENDING_CONFIRMATION) {"))
    }

    @Test fun originalRootDispatchIsPriorToConfirmationObservationAndDiagnostics() {
        val platform = source("platform/PlatformAdapters.kt")
        val direct = platform.substringAfter("override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {")
            .substringBefore("override fun performReject(rootNode: Any?, bookingId: String?): Boolean {")
        assertTrue(direct.indexOf("dispatchDirectAcceptClick(") <
            direct.indexOf("Log.i("))
        assertFalse(direct.contains("checkConfirmationObservation("))
        assertFalse(direct.contains("refresh()"))
        assertTrue(source("platform/RapidoAcceptLatencyTrace.kt")
            .contains("LATENCY_MONOTONIC_MS dispatched="))
    }
}
