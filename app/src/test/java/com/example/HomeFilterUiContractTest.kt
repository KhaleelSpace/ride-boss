package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HomeFilterUiContractTest {

    @Test
    fun home_hasCompactAutomation_mainFilter_filter2_andProfileLogo() {
        val source = source("ui/screens/home/HomeScreen.kt")

        assertTrue(source.contains("Ride Boss Automation"))
        assertTrue(source.contains("START RIDE BOSS"))
        assertTrue(source.contains("Global Filter Mode"))
        assertTrue(source.contains("Main Filter"))
        assertTrue(source.contains("Primary ride rules"))
        assertTrue(source.contains("Filter 2"))
        assertTrue(source.contains("Alternate ride rules"))
        assertTrue(source.contains("home_profile_logo"))

        assertFalse(source.contains("DRIVER PROFILE"))
        assertFalse(source.contains("AUTOMATION CONTROL"))
    }

    @Test
    fun filtersPage_editsSameMainAndFilter2Configuration() {
        val source = source("ui/screens/filters/RideFiltersScreen.kt")

        assertTrue(source.contains("Main Filter"))
        assertTrue(source.contains("Filter 2"))
        assertTrue(source.contains("fareFilterConfig = FareFilterConfig"))
        assertTrue(source.contains("filter2FareFilterConfig = FareFilterConfig"))
        assertTrue(source.contains("distanceFilterConfig = DistanceFilterConfig"))
        assertTrue(source.contains("filter2DistanceFilterConfig = DistanceFilterConfig"))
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
