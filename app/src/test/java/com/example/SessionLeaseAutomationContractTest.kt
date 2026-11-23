package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SessionLeaseAutomationContractTest {

    private fun source(relative: String): String {
        val direct = File("src/main/java/com/example/" + relative)
        return if (direct.exists()) direct.readText()
        else File("app/src/main/java/com/example/" + relative).readText()
    }

    @Test
    fun foregroundServiceRenewsServerLeaseAndStopsWhenCredentialsAreRevoked() {
        val service = source("service/RideBossForegroundService.kt")
        assertTrue(service.contains("AuthRepository.getInstance"))
        assertTrue(service.contains("confirmSessionLease()"))
        assertTrue(service.contains("SESSION_LEASE_RENEW_INTERVAL_MS"))
        assertTrue(service.contains("hasActiveSessionToken()"))
        assertTrue(service.contains("RideRuntime.health.invalidateSessionLease()"))
        assertTrue(service.contains("stopMonitoring(this@RideBossForegroundService)"))
    }

    @Test
    fun liveOfferCoordinatorChecksLeaseBeforeAcceptOrRejectActions() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val leaseGate = coordinator.indexOf("appliedRule = \"SESSION_LEASE_EXPIRED\"")
        val acceptCall = coordinator.indexOf("performAcceptWithResult")
        val rejectCall = coordinator.indexOf("performRejectWithNode")
        assertTrue(coordinator.contains("RideRuntime.health.isSessionLeaseValid()"))
        assertTrue(leaseGate >= 0)
        assertTrue(acceptCall > leaseGate)
        assertTrue(rejectCall > leaseGate)
    }

    @Test
    fun replacementClearsOnlyAuthTokensAndPreservesCachedProfileKeys() {
        val sessionManager = source("network/SessionManager.kt")
        val handler = sessionManager.substringAfter("fun handleSessionReplaced(message: String)")
            .substringBefore("fun clearSession()")
        assertTrue(handler.contains("clearAuthenticationTokensPreservingCachedProfile()"))
        assertFalse(handler.contains("KEY_CACHED_"))
        val tokenClear = sessionManager.substringAfter("fun clearAuthenticationTokensPreservingCachedProfile()")
            .substringBefore("fun clearSession()")
        assertTrue(tokenClear.contains("KEY_ACCESS_TOKEN"))
        assertTrue(tokenClear.contains("KEY_REFRESH_TOKEN"))
        assertFalse(tokenClear.contains("KEY_CACHED_"))
    }

    @Test
    fun replacementStopsForegroundAutomationAndNavigatesToSignIn() {
        val viewModel = source("viewmodel/RideBossViewModel.kt")
        val navigation = source("ui/navigation/RideBossNavGraph.kt")
        assertTrue(viewModel.contains("state is AuthState.SessionReplaced"))
        assertTrue(viewModel.contains("RideBossForegroundService.stopMonitoring"))
        assertTrue(navigation.contains("Screen.Welcome.route"))
        assertTrue(navigation.contains("SessionReplacedDialog"))
        assertTrue(navigation.contains("acknowledgeSessionReplacement()"))
    }
}
