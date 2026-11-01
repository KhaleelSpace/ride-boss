package com.example

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI-only contracts for the 20 fixed deep-color cards on PR #101. */
class RotatingPaletteUiContractTest {
    private fun source(relative: String): String {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        return File(root, "java/com/example/$relative").readText()
    }

    @Test
    fun paletteHasTwentyUniqueDarkLightModeTonesAndAccessibleText() {
        val palette = source("ui/theme/RideCardPalette.kt")
        val swatches = Regex("""RideCardTone\(Color\(0xFF([0-9A-F]{6})\)""")
            .findAll(palette).map { it.groupValues[1] }.toList()
        assertEquals(20, swatches.size)
        assertEquals("All 20 default light-theme backgrounds must be unique", 20, swatches.distinct().size)
        val mainBackground = Regex("""MainFilterLightBackground = Color\\(0xFF([0-9A-F]{6})\\)""")
            .find(palette)?.groupValues?.get(1)
        assertTrue("Main Filter needs its own 21st dark background", mainBackground != null)
        assertFalse("Main Filter must not reuse one of the 20 palette colors", swatches.contains(mainBackground))
        assertEquals("Main + 20 shared card colors must all be distinct", 21,
            (swatches + listOfNotNull(mainBackground)).distinct().size)
        assertTrue(palette.contains("fun rideBossMainFilterCardColors()"))
        // Dark cards have enough luminance contrast for light foreground text.
        fun channel(value: Int): Double {
            val srgb = value / 255.0
            return if (srgb <= 0.04045) srgb / 12.92 else Math.pow((srgb + 0.055) / 1.055, 2.4)
        }
        for (hex in swatches + listOfNotNull(mainBackground)) {
            val red = channel(hex.substring(0, 2).toInt(16))
            val green = channel(hex.substring(2, 4).toInt(16))
            val blue = channel(hex.substring(4, 6).toInt(16))
            val luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue
            assertTrue("Insufficient white text contrast for #" + hex, 1.05 / (luminance + 0.05) >= 5.0)
        }
        for (pair in listOf(
            "tone.lightBackground, tone.darkBackground",
            "tone.lightBorder, tone.darkBorder",
            "tone.lightChip, tone.darkChip"
        )) {
            assertTrue(palette.contains("rideBossSoftSurface($pair)"))
        }
        assertTrue(palette.contains("index % rideCardTones.size"))
        assertTrue(palette.contains("fun rideBossCardColors(index: Int)"))
        assertTrue(palette.contains("val content: Color = Color.White"))
        assertTrue(palette.contains("val secondary: Color = Color(0xFFE8EDF2)"))
        assertFalse(palette.contains("RideRuleEngine"))
    }

    @Test
    fun normalAndExtraFiltersUseIndependentFixedColorSlotsWhileControlsRemain() {
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        assertTrue(dynamic.contains("rideBossCardColors(if (extra) index + 10 else index)"))
        assertTrue(dynamic.contains("containerColor = palette.background"))
        assertTrue(dynamic.contains("color = palette.border"))
        assertTrue(dynamic.contains("color = palette.chip"))
        assertTrue(dynamic.contains("colors = rideBossSwitchColors()"))
        assertTrue(dynamic.contains("persistOrder()"))
        assertTrue(dynamic.contains("onPersistRules("))
    }

    @Test
    fun bothAreaSidesKeepIndependentColorsAndReadableMatchingChips() {
        val areas = source("ui/screens/areas/AreasScreen.kt")
        assertTrue(areas.contains("paletteIndex = goToGroups.indexOfFirst"))
        assertTrue(areas.contains("paletteIndex = noGoAreas.indexOfFirst"))
        assertEquals(2, Regex("val palette = rideBossCardColors\\(paletteIndex\\)").findAll(areas).count())
        assertEquals(2, Regex("containerColor = palette.background").findAll(areas).count())
        assertTrue(areas.contains("color = palette.chip"))
        assertTrue(areas.contains(".background(palette.chip"))
        assertTrue(areas.contains("onCopy = { copyRequest"))
        assertTrue(areas.contains("onToggle = { isChecked"))
    }

    @Test
    fun quickRandomAndRideControlsHaveDistinctColorsWithoutChangingBehavior() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        assertTrue(filters.contains("val quickRandomColors = rideBossCardColors(11)"))
        assertTrue(filters.contains("val rideControlsColors = rideBossCardColors(19)"))
        assertTrue(filters.contains("containerColor = quickRandomColors.background"))
        assertTrue(filters.contains("containerColor = rideControlsColors.background"))
        assertTrue(filters.contains("DirectFilterToggle.QUICK_RANDOM"))
        assertTrue(filters.contains("DirectFilterToggle.BAD_RIDE_ALERT"))
        assertTrue(filters.contains("toggle_multi_stop_orders"))
        assertTrue(filters.contains("toggle_bundle_orders"))
    }
}
