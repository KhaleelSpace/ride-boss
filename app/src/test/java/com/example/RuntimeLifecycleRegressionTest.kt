package com.example

import com.example.service.*
import com.example.model.*
import org.junit.Assert.*
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RuntimeLifecycleRegressionTest {
    @After fun cleanup() {
        RideRuntime.health.request(false)
        RideRuntime.health.accessibility(false)
        RideRuntime.health.foreground(false)
    }
    private fun healthy() {
        RideRuntime.health.request(true)
        RideRuntime.health.accessibility(true)
        RideRuntime.health.foreground(true)
        RideRuntime.health.probe(true)
    }
    @Test fun actualInterruptPublishesRecovery() {
        healthy()
        Robolectric.buildService(RideAccessibilityService::class.java).get().onInterrupt()
        assertEquals(RuntimeHealth.RECOVERING, RideRuntime.health.state.value)
    }
    @Test fun actualUnbindPublishesAccessibilityRequired() {
        healthy()
        Robolectric.buildService(RideAccessibilityService::class.java).get().onUnbind(null)
        // Accessibility remains granted after unbind: the runtime is connecting, not healthy.
        assertEquals(RuntimeHealth.ACCESSIBILITY_CONNECTING, RideRuntime.health.state.value)
        // Explicitly revoked permission still requires Accessibility setup.
        RideRuntime.health.accessibilityPermission(false)
        assertEquals(RuntimeHealth.ACCESSIBILITY_REQUIRED, RideRuntime.health.state.value)
    }
    @Test fun actualForegroundDestroyRevokesHealthy() {
        healthy()
        Robolectric.buildService(RideBossForegroundService::class.java).get().onDestroy()
        assertNotEquals(RuntimeHealth.HEALTHY, RideRuntime.health.state.value)
    }
    @Test fun missingPopupContextCannotPause() {
        val overlay = RideOverlayManager()
        val offer = RideRuleInput(platform = RidePlatform.RAPIDO, fareInRupees = 100f,
            pickupDistanceKm = 1f, dropDistanceKm = 3f, pickupArea = "A", dropArea = "B")
        val result = RideRuleResult(decision = RuleDecision.ACCEPT, reason = "confirmed",
            appliedRule = "TEST", processingTimeMs = 0)
        overlay.showOfferPopup(offer, result, 300)
        assertFalse(overlay.isProcessingPaused)
        overlay.dismissPopup()
        assertFalse(overlay.isProcessingPaused)
        assertNull(overlay.activePopup.value)
    }
}
