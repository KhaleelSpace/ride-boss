package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HomeFilterUiContractTest {

    @Test
    fun home_hasCompactAutomation_threeFilters_andProfileLogo() {
        val source = source("ui/screens/home/HomeScreen.kt")

        assertTrue(source.contains("RIDE CONTROL"))
        assertTrue(source.contains("Ride Boss Automation"))
        assertTrue(source.contains("START RIDE BOSS"))
        assertTrue(source.contains("RIDE FILTERS"))
        assertTrue(source.contains("Choose the ride rules that suit you."))

        assertTrue(source.contains("FILTER 1"))
        assertTrue(source.contains("Main Filter"))
        assertTrue(source.contains("Primary ride rules"))

        assertTrue(source.contains("FILTER 2"))
        assertTrue(source.contains("Filter 2"))
        assertTrue(source.contains("Second ride option"))

        assertTrue(source.contains("FILTER 3"))
        assertTrue(source.contains("Filter 3"))
        assertTrue(source.contains("Third ride option"))

        assertTrue(source.contains("Turn on at least one filter"))
        assertTrue(source.contains("home_profile_logo"))

        assertFalse(source.contains("Global Filter Mode"))
        assertFalse(source.contains("Fare Only"))
        assertFalse(source.contains("DRIVER PROFILE"))
        assertFalse(source.contains("AUTOMATION CONTROL"))
    }

    @Test
    fun homeAndFilters_editSameThreeFilterConfiguration() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")

        for (source in listOf(home, filters)) {
            assertTrue(source.contains("isMainFilterEnabled"))
            assertTrue(source.contains("fareFilterConfig = FareFilterConfig"))
            assertTrue(source.contains("distanceFilterConfig = DistanceFilterConfig"))

            assertTrue(source.contains("isFilter2Enabled"))
            assertTrue(source.contains("filter2FareFilterConfig = FareFilterConfig"))
            assertTrue(source.contains("filter2DistanceFilterConfig = DistanceFilterConfig"))

            assertTrue(source.contains("isFilter3Enabled"))
            assertTrue(source.contains("filter3FareFilterConfig = FareFilterConfig"))
            assertTrue(source.contains("filter3DistanceFilterConfig = DistanceFilterConfig"))

            assertFalse(source.contains("Global Filter Mode"))
            assertFalse(source.contains("Fare Only"))
        }
    }

    @Test
    fun filtersPage_hasVisibleOnOffForAllThreeFilters() {
        val source = source("ui/screens/filters/RideFiltersScreen.kt")

        assertTrue(source.contains("FILTER 1"))
        assertTrue(source.contains("FILTER 2"))
        assertTrue(source.contains("FILTER 3"))
        assertTrue(source.contains("text = if (enabled) \"ON\" else \"OFF\""))
        assertTrue(source.contains("SAVE FILTER SETTINGS"))
    }

    @Test
    fun areaUi_usesHomeAndCustomLanguage_andKeepsMaxFareVisible() {
        val source = source("ui/screens/areas/AreasScreen.kt")

        assertTrue(source.contains("USE HOME SETTINGS"))
        assertTrue(source.contains("CUSTOM AREA SETTINGS"))
        assertTrue(source.contains("Use Home settings or set different rules for this area."))
        assertTrue(source.contains("Settings: Home"))
        assertTrue(source.contains("Settings: Custom"))
        assertTrue(source.contains("Max Fare"))

        assertFalse(source.contains("USE MAIN SETTINGS"))
        assertFalse(source.contains("SET AREA SETTINGS"))
        assertFalse(source.contains("Filters: Global"))
    }

    @Test
    fun existingProfile_showsMembershipAndAdminInformation() {
        val source = source("ui/screens/account/ReadOnlyProfileScreen.kt")

        assertTrue(source.contains("Current Plan"))
        assertTrue(source.contains("Membership"))
        assertTrue(source.contains("Admin Role"))
    }

    private fun source(relative: String): String {
        val direct = File("src/main/java/com/example/$relative")
        return if (direct.exists()) direct.readText()
        else File("app/src/main/java/com/example/$relative").readText()
    }
}
