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

/** A successful dispatch enters observation-only pending; never a timed/event retry. */
class RapidoBoundedRecoveryTest {
    private fun source(relative: String): String {
        val path = "src/main/java/com/example/" + relative
        return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
    }

    @Test fun initialSuccessBlocksAllPendingRecoveryEvenIfOfferStillVisible() {
        RapidoObservationStatus.entries.forEach { status ->
            assertFalse(RapidoRecoveryGuard.mayAttempt(
                pending = true, alreadyAttempted = false, elapsedMs = 50L,
                observation = status, initialDispatchSucceeded = true))
        }
        assertFalse(RapidoRecoveryGuard.mayAttempt(
            pending = false, alreadyAttempted = false, elapsedMs = 50L,
            observation = RapidoObservationStatus.NONE, initialDispatchSucceeded = false))
    }

    @Test fun initialSuccessfulAcceptHasOnePhysicalDispatchWhilePending() {
        class Fake : RapidoActionExecutor {
            var initialClicks = 0
            var recoveryClicks = 0
            override fun performAccept(rootNode: Any?, bookingId: String?) = true
            override fun performReject(rootNode: Any?, bookingId: String?) = false
            override fun verifyStateTransition(rootNode: Any?) = false
            override fun performAcceptAndVerify(rootNode: Any?, bookingId: String?): RapidoAcceptResult {
                initialClicks++
                return RapidoAcceptResult.PendingConfirmation
            }
            override fun performFreshRecoveryClick(rootNode: Any?, bookingId: String?): Boolean {
                recoveryClicks++
                return true
            }
        }
        val fake = Fake()
        val adapter = RapidoAdapter(actionExecutor = fake)
        assertTrue(adapter.performAcceptWithResult(Any(), "offer") is RapidoAcceptResult.PendingConfirmation)
        assertEquals(1, fake.initialClicks)
        assertEquals(0, fake.recoveryClicks)
        assertFalse(RapidoRecoveryGuard.mayAttempt(
            true, false, 50L, RapidoObservationStatus.NONE, true))
    }

    @Test fun failedInitialClickStillHasExistingBoundedFreshAndGestureFallbacks() {
        val initial = source("platform/PlatformAdapters.kt")
            .substringAfter("override fun performAcceptAndVerify(rootNode:")
            .substringBefore("override fun performFreshRecoveryClick(rootNode")
        assertTrue(initial.contains("if (!clickDispatched && initialDispatchAttempts < 2)"))
        assertTrue(initial.contains("freshCardSupplier()"))
        assertFalse(initial.contains("val freshRoot = try"))
        assertTrue(initial.contains("Never issue a second ACTION_CLICK"))
        assertTrue(initial.contains("dispatchLastResortTap(tapX, tapY)"))
        assertTrue(initial.contains("initialDispatchAttempts >= 2"))
        assertFalse(initial.contains("Thread.sleep("))
        assertFalse(initial.contains("delay("))
        assertFalse(DefaultRapidoActionExecutor().performFreshRecoveryClick(null, null))
    }

    @Test fun pendingEventAndPollingNeverCallAnyRecoveryClick() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val events = coordinator.substringAfter("fun onRapidoAccessibilityRefresh(receivedNs: Long)")
            .substringBefore("fun registerPendingRapidoConfirmation(")
        val register = coordinator.substringAfter("fun registerPendingRapidoConfirmation(")
            .substringBefore("suspend fun checkPendingConfirmations(")
        assertTrue(events.contains("checkPendingConfirmations(root)"))
        assertFalse(events.contains("performFreshRecoveryClick"))
        assertFalse(events.contains("trySinglePendingRecovery"))
        assertFalse(register.contains("FALLBACK_FRESH_CHECK_MS"))
        assertFalse(register.contains("trySinglePendingRecovery"))
        assertTrue(register.contains("pollIntervalMs = 150L"))
        assertTrue(register.contains("pending=observation_only"))
        assertTrue(coordinator.contains("dispatchedClicks = if (initialFallbackUsed) 2 else 1"))
    }

    @Test fun confirmedAndFailureHandlersClaimSamePendingOnlyOnce() {
        val code = source("service/RideProcessingCoordinator.kt")
        val success = code.substringAfter("suspend fun onRapidoConfirmed(")
            .substringBefore("suspend fun onRapidoFailed(")
        val failure = code.substringAfter("suspend fun onRapidoFailed(")
            .substringBefore("private fun hasRecentlySoundedOffer(")
        assertTrue(success.contains("pendingConfirmations[pending.offerFingerprint] !== pending"))
        assertTrue(failure.contains("pendingConfirmations[pending.offerFingerprint] !== pending"))
        assertTrue(success.contains("truthfulDecision = \"SUCCESS-ACCEPTED\""))
        assertTrue(failure.contains("truthfulDecision = \"ACCEPT DECISION\""))
        assertTrue(success.contains("markActionExecuted(it)"))
        assertTrue(success.contains("confirmationMarker="))
    }

    @Test fun timeoutPerformsLastObservationAndCannotOverwriteConfirmedResult() {
        val code = source("service/RideProcessingCoordinator.kt")
        val finish = code.substringAfter("val finalObservation =")
            .substringBefore("suspend fun checkPendingConfirmations(")
        assertTrue(finish.contains("RapidoObservationStatus.CONFIRMED"))
        assertTrue(finish.contains("onRapidoConfirmed(pending, finalObservation.matchedMarker"))
        assertTrue(finish.contains("onRapidoFailed(pending, isTakenByAnother = false"))
    }

    @Test fun noInitialAcceptDelayAndFastOneMillisecondAccessibilitySettingPreserved() {
        val initial = source("platform/PlatformAdapters.kt")
            .substringAfter("override fun performAcceptAndVerify(rootNode:")
            .substringBefore("override fun performFreshRecoveryClick(rootNode")
        assertFalse(initial.contains("Thread.sleep("))
        assertFalse(initial.contains("delay("))
        assertTrue(source("service/RideAccessibilityService.kt").contains("notificationTimeout = 1"))
    }
}
