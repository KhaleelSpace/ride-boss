package com.example

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI-only regression tests for twenty light cards, an independent Main Filter, and readable labels. */
class RotatingPaletteUiContractTest {
    private fun source(relative: String): String {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        return File(root, "java/com/example/$relative").readText()
    }

    @Test
    fun paletteHasTwentyUniqueLightTonesAndAccessibleText() {
        val palette = source("ui/theme/RideCardPalette.kt")
        val swatches = Regex("""RideCardTone\(Color\(0xFF([0-9A-F]{6})\)""")
            .findAll(palette).map { it.groupValues[1] }.toList()
        assertEquals(20, swatches.size)
        assertEquals("All 20 default light-theme backgrounds must be unique", 20, swatches.distinct().size)
        val mainBackground = Regex("""MainFilterLightBackground = Color\(0xFF([0-9A-F]{6})\)""")
            .find(palette)?.groupValues?.get(1)
        assertTrue("Main Filter needs its own 21st light background", mainBackground != null)
        assertFalse("Main Filter must not reuse one of the 20 palette colors", swatches.contains(mainBackground))
        assertEquals("Main + 20 shared card colors must all be distinct", 21,
            (swatches + listOfNotNull(mainBackground)).distinct().size)
        assertTrue(palette.contains("fun rideBossMainFilterCardColors()"))
        // All 21 pale backgrounds need legible dark primary and secondary labels.
        fun channel(value: Int): Double {
            val srgb = value / 255.0
            return if (srgb <= 0.04045) srgb / 12.92 else Math.pow((srgb + 0.055) / 1.055, 2.4)
        }
        for (hex in swatches + listOfNotNull(mainBackground)) {
            val red = channel(hex.substring(0, 2).toInt(16))
            val green = channel(hex.substring(2, 4).toInt(16))
            val blue = channel(hex.substring(4, 6).toInt(16))
            val luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue
            val primaryLuminance = 0.2126 * channel(0x1E) + 0.7152 * channel(0x2D) + 0.0722 * channel(0x38)
            val secondaryLuminance = 0.2126 * channel(0x42) + 0.7152 * channel(0x53) + 0.0722 * channel(0x63)
            assertTrue("Weak primary text contrast for #" + hex,
                (luminance + 0.05) / (primaryLuminance + 0.05) >= 7.0)
            assertTrue("Weak secondary text contrast for #" + hex,
                (luminance + 0.05) / (secondaryLuminance + 0.05) >= 4.5)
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
        assertTrue(palette.contains("val content: Color = Color(0xFF1E2D38)"))
        assertTrue(palette.contains("val secondary: Color = Color(0xFF425363)"))
        assertFalse(palette.contains("RideRuleEngine"))
    }

    @Test
    fun numericLabelsStayInsideTheirCardsWithoutFloatingOverInputOutlines() {
        val main = source("ui/components/CommonComponents.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val settings = source("ui/screens/settings/AdminSettingsScreen.kt")
        val mainInput = main.substringAfter("private fun RideFilterNumberField(")
        val dynamicInput = dynamic.substringAfter("private fun DynamicFilterNumberField(")
        for (input in listOf(mainInput, dynamicInput)) {
            assertTrue(input.contains("Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp))"))
            assertTrue(input.contains("text = label,"))
            assertTrue(input.contains("modifier = Modifier.fillMaxWidth().onFocusChanged"))
            assertFalse(input.contains("label = { Text(label,"))
        }
        assertTrue(filters.contains("text = \"Maximum Pickup Distance (km)\""))
        assertTrue(filters.contains("label = null,"))
        assertTrue(settings.contains("text = \"Max Pickup (km)\""))
        assertFalse(settings.contains("label = { Text(\"Max Pickup (km)\""))
        // Validation, persistence, and manual-choice controls remain connected.
        assertTrue(mainInput.contains("commitCompletedDraft()"))
        assertTrue(dynamicInput.contains("currentOnCommit()"))
        assertTrue(settings.contains("pickup_reject_guard_toggle"))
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
