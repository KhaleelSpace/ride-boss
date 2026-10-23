package com.example

import com.example.platform.RapidoAcceptLatencyTrace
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

    @Test fun approvedLiveActionUsesSuppliedHierarchyWithoutSecondSnapshotGate() {
        val platform = source("platform/PlatformAdapters.kt")
        val accept = platform.substringAfter("fun performAcceptForExactCard(")
            .substringBefore("private fun parseExactOfferCard(")
        val physical = platform.substringAfter("fun performApprovedLiveAccept(")
            .substringBefore("fun performApprovedLiveReject(")
        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(coordinator.contains("suppliedRoot = rootNode"))
        assertTrue(accept.contains("performApprovedLiveAccept(supplied, offer.bookingId"))
        assertFalse(accept.contains("reacquireCurrentExactCard("))
        assertTrue(physical.contains("findAcceptNode(suppliedRoot)"))
        assertTrue(physical.contains("findClickableTarget(cta)"))
        assertTrue(physical.contains("target.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertTrue(physical.contains("cta.performAction(AccessibilityNodeInfo.ACTION_CLICK)"))
        assertFalse(physical.contains("freshCardSupplier()"))
        assertFalse(physical.contains("getActivePlatformRootNode("))
        assertFalse(physical.contains("Thread.sleep("))
        assertFalse(physical.contains("delay("))
        assertTrue(physical.contains("RapidoAcceptResult.Failed"))
        assertTrue(physical.contains("RapidoAcceptResult.PendingConfirmation"))
    }

    @Test fun traceFormattingHappensOnlyAfterPhysicalDispatch() {
        val executor = source("platform/PlatformAdapters.kt")
        val begin = executor.substringAfter("fun dispatchActionClick(actionNode:")
            .substringBefore("var clickDispatched = dispatchActionClick")
        assertTrue(begin.indexOf("action.performAction(AccessibilityNodeInfo.ACTION_CLICK)") <
            begin.indexOf("it.logAfterDispatch(dispatched)"))
        val live = executor.substringAfter("fun performApprovedLiveAccept(")
            .substringBefore("fun performApprovedLiveReject(")
        assertTrue(live.indexOf("target.performAction(AccessibilityNodeInfo.ACTION_CLICK)") <
            live.indexOf("it.logAfterDispatch(dispatched)"))
        assertTrue(source("platform/RapidoAcceptLatencyTrace.kt")
            .contains("LATENCY_MONOTONIC_MS dispatched="))
    }
}
