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
    fun enabledCardsHaveReadableDarkSurfacesAndMatchingPastelAccents() {
        val theme = source("ui/theme/Theme.kt")
        val common = source("ui/components/CommonComponents.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val home = source("ui/screens/home/HomeScreen.kt")
        val palette = source("ui/theme/RideCardPalette.kt")

        assertTrue(theme.contains("private val DarkFilterCard = RideSoftBlueDark"))
        assertTrue(theme.contains("isSystemInDarkTheme() && enabled -> DarkFilterCard"))
        assertTrue(theme.contains("onSurface = NaturalCanvas"))
        assertTrue(theme.contains("fun rideBossFilterCardBackground(enabled: Boolean)"))
        assertTrue(theme.contains("fun rideBossFilterAccent()"))
        assertTrue(common.contains("val palette = rideBossMainFilterCardColors()"))
        assertTrue(common.contains("containerColor = palette.background"))
        assertTrue(dynamic.contains("val palette = rideBossCardColors(if (extra) index + 10 else index)"))
        assertTrue(dynamic.contains("containerColor = palette.background"))
        assertTrue(dynamic.contains("color = palette.border"))
        assertTrue(dynamic.contains("color = palette.chip"))
        assertTrue(palette.contains("tone.lightBackground, tone.darkBackground"))
        assertTrue(palette.contains("tone.lightBorder, tone.darkBorder"))
        assertTrue(palette.contains("tone.lightChip, tone.darkChip"))
        assertTrue(common.contains("focusedTextColor = MaterialTheme.colorScheme.onSurface"))
        assertTrue(dynamic.contains("unfocusedTextColor = MaterialTheme.colorScheme.onSurface"))
        assertTrue(home.contains("color = rideBossFilterAccent()"))
        assertFalse(common.contains("containerColor = if (enabled) NaturalSageContainer else MaterialTheme.colorScheme.surface"))
    }

    @Test
    fun pickupGuardAndQuickRandomSwitchesKeepVisibleGreenTracks() {
        val theme = source("ui/theme/Theme.kt")
        val settings = source("ui/screens/settings/AdminSettingsScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        assertTrue(theme.contains("private val DarkSwitchTrack = Color(0xFF347749)"))
        assertTrue(theme.contains("checkedThumbColor = Color.White"))
        assertTrue(theme.contains("checkedTrackColor = if (isSystemInDarkTheme()) DarkSwitchTrack else PrimaryForest"))
        assertTrue(settings.contains("colors = rideBossSwitchColors()"))
        assertTrue(settings.contains("val palette = rideBossCardColors(8)"))
        assertTrue(settings.contains("color = palette.background"))
        assertTrue(settings.contains("pickup_reject_guard_toggle"))
        assertTrue(filters.contains("val quickRandomColors = rideBossCardColors(11)"))
        assertTrue(filters.contains("containerColor = quickRandomColors.background"))
        assertTrue(filters.contains("SolidColor(quickRandomColors.border)"))
        assertTrue(filters.contains("colors = rideBossSwitchColors()"))
    }
}
