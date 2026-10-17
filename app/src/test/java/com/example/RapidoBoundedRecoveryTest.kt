package com.example

import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoAcceptResult
import com.example.platform.RapidoActionExecutor
import com.example.platform.RapidoAdapter
import com.example.platform.RapidoObservationStatus
import com.example.service.RapidoRecoveryGuard
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recovery policy is pure. The real executor is never asked to click unless
 * the live service confirms current card identity, app state, eligibility and CTA. */
class RapidoBoundedRecoveryTest {
    private fun may(
        status: RapidoObservationStatus = RapidoObservationStatus.NONE,
        pending: Boolean = true,
        attempted: Boolean = false,
        ms: Long = 50L
    ) = RapidoRecoveryGuard.mayAttempt(pending, attempted, ms, status)

    @Test fun a_firstClickAlreadyConfirmedNeverSchedulesRecovery() {
        assertFalse(may(status = RapidoObservationStatus.CONFIRMED))
    }

    @Test fun b_dispatchedButUnconfirmedAllowsOneEventOrShortFallbackCheck() {
        assertFalse(may(ms = -1L))
        assertTrue(may(ms = 0L))
        assertTrue(may(ms = RapidoRecoveryGuard.FALLBACK_FRESH_CHECK_MS))
        assertTrue(may(ms = 500L))
        assertFalse(may(ms = 501L))
        assertFalse(may(attempted = true))
        assertEquals(50L, RapidoRecoveryGuard.FALLBACK_FRESH_CHECK_MS)
    }

    @Test fun c_recoveryConfirmationIsAcceptedOnlyOnObservedState() {
        val none = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf("Accept", "₹100", "Pickup 0.8 km"))
        val accepted = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf("Go to pickup zone", "Arrived at pickup"))
        assertEquals(RapidoObservationStatus.NONE, none.status)
        assertEquals(RapidoObservationStatus.CONFIRMED, accepted.status)
        assertFalse(may(status = accepted.status))
    }

    @Test fun d_screenOrOfferChangedMustFailClosedAndNotDispatch() {
        // Identity verification is performed separately from the pure time gate.
        // The source contract makes the caller demand same visible-card UUID.
        val code = source("service/RideProcessingCoordinator.kt")
        assertTrue(code.contains("verifySameVisibleRapidoOffer(pending.offer, fresh)"))
        assertTrue(code.contains("pendingConfirmations[pending.offerFingerprint] !== pending"))
        val svc = source("service/RideAccessibilityService.kt")
        assertTrue(svc.contains("observed.bookingId == original.bookingId"))
        assertTrue(svc.contains("liveOfferIdentity.onOfferAbsent()"))
    }

    @Test fun e_missingAcceptDoesNotUseRecoveryClickOrBlindGesture() {
        val executor = DefaultRapidoActionExecutor()
        assertFalse(executor.performFreshRecoveryClick(null, null))
        val code = source("platform/PlatformAdapters.kt")
        val block = code.substringAfter("override fun performFreshRecoveryClick(rootNode: Any?, bookingId: String?): Boolean {")
            .substringBefore("override fun performAccept(rootNode")
        assertTrue(block.contains("findAcceptNode(fresh) ?: return false"))
        assertTrue(block.contains("accept.isEnabled"))
        assertTrue(block.contains("target.isVisibleToUser"))
        assertFalse(block.contains("dispatchLastResortTap"))
    }

    @Test fun f_takenByAnotherOrTransitionalNeverStartsRecovery() {
        assertFalse(may(status = RapidoObservationStatus.TAKEN_BY_ANOTHER))
        assertFalse(may(status = RapidoObservationStatus.TRANSITIONAL))
        val taken = DefaultRapidoActionExecutor.checkConfirmationObservation(
            listOf("Sorry, order is already accepted by another captain"))
        assertEquals(RapidoObservationStatus.TAKEN_BY_ANOTHER, taken.status)
    }

    @Test fun g_ineligibleAndNoGoStayAheadOfRecoveryDispatch() {
        val code = source("service/RideProcessingCoordinator.kt")
        val section = code.substringAfter("private fun trySinglePendingRecovery(")
            .substringBefore("fun registerPendingRapidoConfirmation")
        assertTrue(section.indexOf("ruleEngine.evaluateRide") < section.indexOf("performFreshRecoveryClick"))
        assertTrue(section.contains("latestEligibility.decision != RuleDecision.ACCEPT"))
        assertTrue(section.contains("!cachedEngineEnabled"))
        assertTrue(section.contains("RideRuntime.health.requested"))
    }

    @Test fun h_duplicateEventSuppressionRemainsInBothLayers() {
        assertTrue(source("service/RideAccessibilityService.kt").contains("isDuplicateOffer(classifiedOffer)"))
        assertTrue(source("service/RideProcessingCoordinator.kt").contains("hasPendingConfirmationForBooking(offer.bookingId)"))
    }

    @Test fun i_initialFalseClickStillHasFreshNodeAndGestureFallback() {
        val code = source("platform/PlatformAdapters.kt")
        val initial = code.substringAfter("override fun performAcceptAndVerify(rootNode:")
            .substringBefore("override fun performFreshRecoveryClick(rootNode")
        assertTrue(initial.contains("if (!clickDispatched && initialDispatchAttempts < 2)"))
        assertTrue(initial.contains("activeNodeSupplier?.invoke()"))
        assertTrue(initial.contains("dispatchLastResortTap(tapX, tapY)"))
    }

    @Test fun j_secondUnconfirmedClickCannotTriggerThirdRecovery() {
        assertFalse(may(attempted = true, ms = 1000L))
        assertFalse(may(ms = 501L))
        val code = source("service/RideProcessingCoordinator.kt")
        assertTrue(code.contains("pending.recoveryAttempted = true"))
        val recovery = source("platform/PlatformAdapters.kt")
            .substringAfter("override fun performFreshRecoveryClick(rootNode: Any?, bookingId: String?): Boolean {")
            .substringBefore("override fun performAccept(rootNode")
        assertEquals(1, recovery.split("performAction(AccessibilityNodeInfo.ACTION_CLICK)").size - 1)
    }

    @Test fun k_confirmationBetweenDispatchAndRecoveryCancelsRetry() {
        assertFalse(may(status = RapidoObservationStatus.CONFIRMED))
        assertFalse(may(pending = false))
        val code = source("service/RideProcessingCoordinator.kt")
        assertTrue(code.contains("DefaultRapidoActionExecutor.checkConfirmationObservation(fresh).status !="))
    }

    @Test fun l_bundleMultiStopExtraRulesRemainInSameRideRuleEngine() {
        val code = source("service/RideProcessingCoordinator.kt")
        assertTrue(code.contains("ruleEngine.evaluateRide(pending.offer"))
        assertTrue(source("service/RideAccessibilityService.kt")
            .contains("hasStopBadgeOnVerifiedOffer(freshRoot)"))
        val action = source("platform/PlatformAdapters.kt")
        assertTrue(action.contains("fun performFreshRecoveryClick(rootNode: Any?, bookingId: String?): Boolean"))
    }

    @Test fun m_monotonicTimingPresentWithoutNewPreClickSleep() {
        val service = source("service/RideAccessibilityService.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val executor = source("platform/PlatformAdapters.kt")
        assertTrue(service.contains("T0 scanStartedNs="))
        assertTrue(service.contains("T1 parsedNs="))
        assertTrue(coordinator.contains("T2 eligibilityDecidedNs="))
        assertTrue(executor.contains("T3 targetFoundNs="))
        assertTrue(executor.contains("T4 clickDispatchedNs="))
        assertTrue(executor.contains("T5 clickResultNs="))
        assertTrue(coordinator.contains("T6 confirmedNs="))
        assertTrue(coordinator.contains("R0 checkNs="))
        assertTrue(executor.contains("R1 freshTargetNs="))
        assertTrue(executor.contains("R2 clickDispatchedNs="))
        assertTrue(coordinator.contains("R3 final="))
        val initial = executor.substringAfter("override fun performAcceptAndVerify(rootNode:")
            .substringBefore("override fun performFreshRecoveryClick(rootNode")
        assertFalse(initial.contains("Thread.sleep("))
        assertFalse(initial.contains("delay("))
    }

    @Test fun n_eventDrivenRecoveryUsesOnlyRapidoContentAndWindowChanges() {
        val service = source("service/RideAccessibilityService.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(service.contains("val recoveryRefresh = isRapidoEvent && when (event.eventType)"))
        assertTrue(service.contains("AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED"))
        assertTrue(service.contains("AccessibilityEvent.TYPE_WINDOWS_CHANGED"))
        assertTrue(service.contains("onRapidoAccessibilityRefresh(SystemClock.elapsedRealtimeNanos())"))
        assertTrue(coordinator.contains("receivedNs > it.pendingStartedElapsedNs"))
        assertTrue(coordinator.contains("trySinglePendingRecovery(pending)"))
    }

    @Test fun o_singleFallbackFetchesNewHierarchyWithoutReuseOrContinuousLoop() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(coordinator.contains("delay(RapidoRecoveryGuard.FALLBACK_FRESH_CHECK_MS)"))
        assertTrue(coordinator.contains("val dispatchRoot = activeNodeSupplier?.invoke() as? AccessibilityNodeInfo"))
        assertTrue(coordinator.contains("verifySameVisibleRapidoOffer(pending.offer, dispatchRoot)"))
        assertTrue(coordinator.contains("initialFallbackUsed: Boolean = false"))
        assertTrue(coordinator.contains("recoveryAttempted = initialFallbackUsed"))
        assertTrue(coordinator.contains("dispatchedClicks = if (initialFallbackUsed) 2 else 1"))
        assertFalse(coordinator.contains("delay(900L)"))
        assertFalse(coordinator.contains("delay(5L)"))
    }

    @Test fun p_firstFailedActionFallbackConsumesBudgetAndDisablesLaterRecovery() {
        val executor = source("platform/PlatformAdapters.kt")
        val initial = executor.substringAfter("override fun performAcceptAndVerify(rootNode:")
            .substringBefore("override fun performFreshRecoveryClick(rootNode")
        assertTrue(initial.contains("var initialDispatchAttempts = 0"))
        assertTrue(initial.contains("initialDispatchAttempts >= 2"))
        assertTrue(initial.contains("initialDispatchAttempts++"))
        assertTrue(initial.contains("RapidoAcceptResult.PendingAfterFallback"))
        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(coordinator.contains("RapidoAcceptResult.PendingAfterFallback"))
        assertTrue(coordinator.contains("initialFallbackUsed = rapidoResult is"))
        assertFalse(may(attempted = true))
    }

    @Test fun q_noPreClickTimerAndNotificationTimeoutStillOneMillisecond() {
        val service = source("service/RideAccessibilityService.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val platform = source("platform/PlatformAdapters.kt")
        assertTrue(service.contains("notificationTimeout = 1"))
        val initial = platform.substringAfter("override fun performAcceptAndVerify(rootNode:")
            .substringBefore("override fun performFreshRecoveryClick(rootNode")
        assertFalse(initial.contains("delay("))
        assertFalse(initial.contains("Thread.sleep("))
        val beforeFirstClick = coordinator.substringAfter("val tRule = System.currentTimeMillis()")
            .substringBefore("val rapidoResult = adapter.performAcceptWithResult(")
        assertFalse(beforeFirstClick.contains("delay("))
        assertFalse(beforeFirstClick.contains("Thread.sleep("))
        assertFalse(beforeFirstClick.contains("recordEvaluatedRide("))
        assertFalse(beforeFirstClick.contains("captureScreenshot("))
    }

    @Test fun trueActionClickInDefaultExecutorIsOnlyPendingConfirmation() {
        val executor = object : RapidoActionExecutor {
            override fun performAccept(rootNode: Any?, bookingId: String?) = true
            override fun performReject(rootNode: Any?, bookingId: String?) = false
            override fun verifyStateTransition(rootNode: Any?) = false
        }
        assertTrue(executor.performAcceptAndVerify(Any(), null) is RapidoAcceptResult.PendingConfirmation)
    }

    @Test fun executorDelegationDoesNotTranslateDispatchedIntoConfirmed() {
        class Fake : RapidoActionExecutor {
            var first = 0
            var recoveries = 0
            override fun performAccept(rootNode: Any?, bookingId: String?) = true
            override fun performReject(rootNode: Any?, bookingId: String?) = false
            override fun verifyStateTransition(rootNode: Any?) = false
            override fun performAcceptAndVerify(rootNode: Any?, bookingId: String?): RapidoAcceptResult {
                first++
                return RapidoAcceptResult.PendingConfirmation
            }
            override fun performFreshRecoveryClick(rootNode: Any?, bookingId: String?): Boolean {
                recoveries++
                return true
            }
        }
        val fake = Fake()
        val adapter = RapidoAdapter(actionExecutor = fake)
        assertTrue(adapter.performAcceptWithResult(Any(), null) is RapidoAcceptResult.PendingConfirmation)
        assertEquals(1, fake.first)
        assertEquals(0, fake.recoveries)
        assertTrue(adapter.performFreshRecoveryClick(Any(), null))
        assertEquals(1, fake.recoveries)
    }

    private fun source(relative: String): String {
        val path = "src/main/java/com/example/$relative"
        return listOf(File(path), File("app/$path")).first { it.isFile }.readText()
    }
}
