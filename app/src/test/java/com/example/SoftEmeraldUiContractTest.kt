package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Presentation-only regression contracts for the selected Soft Emerald Colorful theme. */
class SoftEmeraldUiContractTest {
    private fun source(relative: String): String {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        return File(root, relative).readText()
    }

    @Test
    fun softPaletteHasBothLightAndDarkVariants() {
        val palette = source("java/com/example/ui/theme/SoftEmeraldColors.kt")
        for (tone in listOf("Mint", "Blue", "Amber", "Rose", "Lavender")) {
            assertTrue(palette.contains("RideSoft" + tone + " ="))
            assertTrue(palette.contains("RideSoft" + tone + "Dark ="))
        }
        assertTrue(palette.contains("isSystemInDarkTheme()"))
    }

    @Test
    fun rideScreensUsePastelSurfacesWithoutRemovingExistingControls() {
        val home = source("java/com/example/ui/screens/home/HomeScreen.kt")
        assertTrue(home.contains("ride_stats_dashboard_card"))
        assertTrue(home.contains("home_automation_card"))
        assertTrue(home.contains("RideSoftAmber"))
        assertTrue(home.contains("RideSoftMint"))
        assertTrue(home.contains("RideSoftRose"))
        assertTrue(home.contains("RideSoftBlue"))

        val filters = source("java/com/example/ui/screens/filters/RideFiltersScreen.kt")
        assertTrue(filters.contains("RideSoftBlue"))
        assertTrue(filters.contains("RideSoftLavender"))
        assertTrue(filters.contains("toggle_bundle_orders"))
        assertTrue(filters.contains("toggle_multi_stop_orders"))
        assertTrue(filters.contains("filters_extra_amount_filters"))

        val areas = source("java/com/example/ui/screens/areas/AreasScreen.kt")
        assertTrue(areas.contains("rideBossCardColors(paletteIndex)"))
        assertTrue(areas.contains("color = palette.chip"))
        assertTrue(areas.contains(".background(palette.chip"))
        assertTrue(areas.contains("copy_area_group"))

        val history = source("java/com/example/ui/screens/history/RideHistoryScreen.kt")
        for (label in listOf("Accepted", "Filtered", "Not Confirmed", "Skipped")) {
            assertTrue(history.contains("\"" + label + "\" -> rideBossSoftSurface"))
        }
        assertTrue(history.contains("classifyRideHistoryOutcome"))
    }

    @Test
    fun moreHasSoftColorActionsAndContactKeepsExistingOfficialLinks() {
        val more = source("java/com/example/ui/screens/more/MoreScreen.kt")
        for (action in listOf("My Profile", "My Membership", "Payment History", "Settings", "Driver Tutorial")) {
            assertTrue(more.contains("\"" + action + "\" -> rideBossCardColors"))
        }
        assertTrue(more.contains("onClick = onNavigateToContact"))
        assertTrue(more.contains("icon = Icons.Default.Help,"))
        assertTrue(more.contains("\"CONTACT RIDE BOSS\" -> rideBossCardColors(0)"))
        val contact = source("java/com/example/ui/screens/contact/ContactScreen.kt")
        assertTrue(contact.contains("https://www.youtube.com/shorts/PEt3C4bNvwk"))
        assertTrue(contact.contains("contact_official_channels"))
        assertTrue(contact.contains("contact_tutorial_card"))
    }
    @Test
    fun enabledMainAndMultipleFiltersUseReadableBlueCards() {
        val theme = source("java/com/example/ui/theme/Theme.kt")
        assertTrue(theme.contains("enabled -> RideSoftBlue"))
        assertTrue(theme.contains("private val DarkFilterCard = RideSoftBlueDark"))
        val components = source("java/com/example/ui/components/CommonComponents.kt")
        assertTrue(components.contains("val palette = rideBossMainFilterCardColors()"))
        assertTrue(components.contains("containerColor = palette.background"))
    }

    @Test
    fun bothAreaTabsUsePastelCardsWithReadableSubAreaChips() {
        val areas = source("java/com/example/ui/screens/areas/AreasScreen.kt")
        assertTrue(areas.contains("containerColor = palette.background"))
        assertTrue(areas.contains("paletteIndex = goToGroups.indexOfFirst"))
        assertTrue(areas.contains("paletteIndex = noGoAreas.indexOfFirst"))
        assertTrue(areas.contains("hasMatchingCopy = group.id in matchingCopies.first"))
        assertTrue(areas.contains("hasMatchingCopy = area.id in matchingCopies.second"))
    }



    @Test
    fun historyTodaySummaryUsesAllFourPastelColorsInLightAndDark() {
        val history = source("java/com/example/ui/screens/history/RideHistoryScreen.kt")
        val palette = source("java/com/example/ui/theme/SoftEmeraldColors.kt")
        assertTrue(history.contains("history_today_summary_card"))
        assertTrue(history.contains("Brush.horizontalGradient("))
        for (tone in listOf("Mint", "Rose", "Amber", "Blue")) {
            assertTrue(palette.contains("RideHistoryToday" + tone + " ="))
            assertTrue(palette.contains("RideHistoryToday" + tone + "Dark ="))
            assertTrue(history.contains("rideBossSoftSurface(RideHistoryToday" + tone + ", RideHistoryToday" + tone + "Dark)"))
        }
        assertTrue(history.contains("StatItem(label = \"Accepted\", value = \"\$accepted\", color = PrimaryForest)"))
        assertTrue(history.contains("StatItem(label = \"Filtered\", value = \"\$filtered\", color = CrimsonRed)"))
        assertTrue(history.contains("StatItem(label = \"Not Confirmed\", value = \"\$notConfirmed\", color = RideAccentAmber)"))
        assertTrue(history.contains("StatItem(label = \"Skipped\", value = \"\$skipped\", color = RideAccentBlue)"))
        val statItem = history.substringAfter("private fun StatItem(")
        assertTrue(statItem.contains("color = MaterialTheme.colorScheme.onSurface"))
    }

    @Test
    fun historyCardsMatchTheirRecordedOutcomeWithDistinctPlatformColors() {
        val history = source("java/com/example/ui/screens/history/RideHistoryScreen.kt")
        val palette = source("java/com/example/ui/theme/SoftEmeraldColors.kt")
        assertTrue(history.contains("history_order_card"))
        assertTrue(history.contains("val outcome = classifyRideHistoryOutcome(item.decision, item.decisionReason, isBundleOrder)"))
        assertTrue(history.contains("CardDefaults.cardColors(containerColor = cardColor)"))
        assertTrue(history.contains("SolidColor(cardBorderColor)"))
        for ((status, tone) in listOf(
            "ACCEPTED" to "RideSoftMint",
            "FILTERED" to "RideSoftRose",
            "NOT_CONFIRMED" to "RideSoftAmber",
            "SKIPPED" to "RideHistorySkippedBlue"
        )) {
            val dark = tone + "Dark"
            assertTrue(history.contains("RideHistoryOutcome." + status + " -> rideBossSoftSurface(" + tone + ", " + dark + ")"))
        }
        for ((platform, tone) in listOf(
            "rapido" to "RideHistoryRapidoCream",
            "uber" to "RideHistoryUberGray",
            "ola" to "RideHistoryOlaLime"
        )) {
            assertTrue(history.contains("\"" + platform + "\" -> rideBossSoftSurface(" + tone + ", " + tone + "Dark)"))
            assertTrue(palette.contains(tone + " ="))
            assertTrue(palette.contains(tone + "Dark ="))
        }
        assertTrue(history.contains("color = MaterialTheme.colorScheme.onSurfaceVariant"))
        for (label in listOf("Accepted", "Filtered", "Not Confirmed", "Skipped")) {
            assertTrue(history.contains("\"" + label + "\" -> rideBossSoftSurface"))
        }
        // The decision and bundle classification are still handled by the existing engine.
        assertTrue(history.contains("StatusBadge("))
        assertTrue(history.contains("classifyRideHistoryOutcome(decision, reason, isBundleOrder)"))
    }


}
