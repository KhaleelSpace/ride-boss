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
        assertTrue(areas.contains("rideBossSoftSurface(RideSoftBlue, RideSoftBlueDark)"))
        assertTrue(areas.contains("rideBossSoftSurface(RideAreaGoChip, RideAreaGoChipDark)"))
        assertTrue(areas.contains("rideBossSoftSurface(RideAreaNoGoChip, RideAreaNoGoChipDark)"))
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
            assertTrue(more.contains("\"" + action + "\" -> rideBossSoftSurface"))
        }
        assertTrue(more.contains("onClick = onNavigateToContact"))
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
        assertTrue(components.contains("containerColor = rideBossFilterCardBackground(enabled)"))
    }

    @Test
    fun bothAreaTabsUseBlueCardsWithDistinctReadableSubAreaChips() {
        val areas = source("java/com/example/ui/screens/areas/AreasScreen.kt")
        assertTrue(areas.contains("containerColor = rideBossSoftSurface(RideSoftBlue, RideSoftBlueDark)"))
        assertTrue(areas.contains("RideAreaGoChip, RideAreaGoChipDark"))
        assertTrue(areas.contains("RideAreaNoGoChip, RideAreaNoGoChipDark"))
        assertTrue(areas.contains("hasMatchingCopy = group.id in matchingCopies.first"))
        assertTrue(areas.contains("hasMatchingCopy = area.id in matchingCopies.second"))
    }


    @Test
    fun historyTodaySummaryAndOrderCardsUseMatchingSoftBlueWhileStatusesRemainDistinct() {
        val history = source("java/com/example/ui/screens/history/RideHistoryScreen.kt")
        val background = "CardDefaults.cardColors(containerColor = rideBossSoftSurface(RideSoftBlue, RideSoftBlueDark))"
        assertTrue(history.split(background).size - 1 == 2)
        assertTrue(history.contains("history_today_summary_card"))
        assertTrue(history.contains("history_order_card"))
        assertTrue(history.contains("\"Accepted\" -> rideBossSoftSurface(RideSoftMint, RideSoftMintDark)"))
        assertTrue(history.contains("\"Filtered\" -> rideBossSoftSurface(RideSoftRose, RideSoftRoseDark)"))
        assertTrue(history.contains("\"Not Confirmed\" -> rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark)"))
        assertTrue(history.contains("\"Skipped\" -> rideBossSoftSurface(RideHistorySkippedBlue, RideHistorySkippedBlueDark)"))
    }


    @Test
    fun historySummaryUsesBlueSurfaceAndDistinctColorfulCountersInBothThemes() {
        val palette = source("java/com/example/ui/theme/SoftEmeraldColors.kt")
        val history = source("java/com/example/ui/screens/history/RideHistoryScreen.kt")
        assertTrue(history.contains("history_today_summary_card"))
        assertTrue(history.contains("rideBossSoftSurface(RideSoftBlue, RideSoftBlueDark)"))
        assertTrue(history.contains("StatItem(label = \"Accepted\", value = \"$accepted\", color = PrimaryForest)"))
        assertTrue(history.contains("StatItem(label = \"Filtered\", value = \"$filtered\", color = CrimsonRed)"))
        assertTrue(history.contains("StatItem(label = \"Not Confirmed\", value = \"$notConfirmed\", color = RideAccentAmber)"))
        assertTrue(history.contains("StatItem(label = \"Skipped\", value = \"$skipped\", color = RideAccentBlue)"))
        for (status in listOf("Accepted", "Filtered", "Not Confirmed", "Skipped")) {
            assertTrue(history.contains("\"" + status + "\" -> rideBossSoftSurface"))
        }
        assertTrue(palette.contains("RideHistorySkippedBlue ="))
        assertTrue(palette.contains("RideHistorySkippedBlueDark ="))
        assertTrue(history.contains("rideBossSoftSurface(RideHistorySkippedBlue, RideHistorySkippedBlueDark)"))
        assertTrue(history.contains("color = MaterialTheme.colorScheme.onSurface,\\n            textAlign = TextAlign.Center")
            || history.contains("color = MaterialTheme.colorScheme.onSurface,\n            textAlign = TextAlign.Center"))
    }

}
