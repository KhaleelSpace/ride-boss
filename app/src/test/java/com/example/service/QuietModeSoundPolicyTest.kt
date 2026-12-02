package com.example.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietModeSoundPolicyTest {
    @Test
    fun quietModeOnlyOverridesAnEnabledSoundPreference() {
        assertTrue(shouldPlayRideDecisionChime(soundAlertsEnabled = true, quietModeEnabled = false))
        assertFalse(shouldPlayRideDecisionChime(soundAlertsEnabled = true, quietModeEnabled = true))
        assertFalse(shouldPlayRideDecisionChime(soundAlertsEnabled = false, quietModeEnabled = false))
        assertFalse(shouldPlayRideDecisionChime(soundAlertsEnabled = false, quietModeEnabled = true))
    }
}
