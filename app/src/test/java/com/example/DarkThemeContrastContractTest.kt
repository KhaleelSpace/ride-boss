package com.example

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guard theme-only fixes without changing ride acceptance, filtering, or saved settings. */
class DarkThemeContrastContractTest {
    private fun source(relative: String): String {
        val roots = listOf(File("src/main/java/com/example"), File("app/src/main/java/com/example"))
        return File(roots.first { it.exists() }, relative).readText()
    }

    @Test
    fun enabledCardsHaveDarkSurfaceWithLightTextAndSharedForestAccents() {
        val theme = source("ui/theme/Theme.kt")
        val common = source("ui/components/CommonComponents.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val home = source("ui/screens/home/HomeScreen.kt")

        assertTrue(theme.contains("private val DarkFilterCard = Color(0xFF263C2D)"))
        assertTrue(theme.contains("isSystemInDarkTheme() && enabled -> DarkFilterCard"))
        assertTrue(theme.contains("onSurface = NaturalCanvas"))
        assertTrue(theme.contains("fun rideBossFilterCardBackground(enabled: Boolean)"))
        assertTrue(theme.contains("fun rideBossFilterAccent()"))
        assertTrue(common.contains("containerColor = rideBossFilterCardBackground(enabled)"))
        assertTrue(dynamic.contains("containerColor = rideBossFilterCardBackground(draft.enabled)"))
        assertTrue(common.contains("focusedTextColor = MaterialTheme.colorScheme.onSurface"))
        assertTrue(dynamic.contains("unfocusedTextColor = MaterialTheme.colorScheme.onSurface"))
        assertTrue(home.contains("color = rideBossFilterAccent()"))
        assertFalse(common.contains("containerColor = if (enabled) NaturalSageContainer else MaterialTheme.colorScheme.surface"))
    }

    @Test
    fun pickupGuardAndQuickRandomSwitchesKeepVisibleGreenTracks() {
        val theme = source("ui/theme/Theme.kt")
        val settings = source("ui/screens/settings/SettingsScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        assertTrue(theme.contains("private val DarkSwitchTrack = Color(0xFF347749)"))
        assertTrue(theme.contains("checkedThumbColor = Color.White"))
        assertTrue(theme.contains("checkedTrackColor = if (isSystemInDarkTheme()) DarkSwitchTrack else PrimaryForest"))
        assertTrue(settings.contains("colors = rideBossSwitchColors()"))
        assertTrue(settings.contains("color = rideBossFilterCardBackground(config.pickupRejectGuardEnabled)"))
        assertTrue(settings.contains("pickup_reject_guard_toggle"))
        assertTrue(filters.contains("containerColor = rideBossFilterCardBackground(config.isFastestModeEnabled)"))
        assertTrue(filters.contains("colors = rideBossSwitchColors()"))
    }
}
