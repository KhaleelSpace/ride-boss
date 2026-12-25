package com.example

import com.example.service.buildDropNavigationTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DropLocationNavigationTest {

    @Test
    fun navigationUsesVenueAndCompleteAddressBeforeBroadLocality() {
        val target = buildDropNavigationTarget(
            "Shamshabad - Aliya Garden Function Hall, aliya.garden, Omer Colony, " +
                "Hafiz Baba Nagar South, Hafiz Baba Nagar"
        )

        assertEquals(
            "Aliya Garden Function Hall, aliya.garden, Omer Colony, " +
                "Hafiz Baba Nagar South, Hafiz Baba Nagar, Shamshabad",
            target?.query
        )
        assertTrue(target?.turnByTurnUri?.startsWith("google.navigation:q=") == true)
        assertTrue(target?.turnByTurnUri?.contains("Aliya%20Garden%20Function%20Hall") == true)
        assertTrue(target?.turnByTurnUri?.contains("Hafiz%20Baba%20Nagar%20South") == true)
        assertTrue(target?.turnByTurnUri?.contains("Shamshabad") == true)
        assertTrue(target?.directionsUri?.contains("destination=Aliya%20Garden%20Function%20Hall") == true)
        assertTrue(target?.directionsUri?.contains("Hafiz%20Baba%20Nagar%20South") == true)
    }

    @Test
    fun navigationKeepsStreetAndVenueDetailsForMalakpetAndSakinaHospital() {
        val malakpet = buildDropNavigationTarget(
            "Malakpet - Osmani Gunj, Seena Bakery Ln, Osmani Gunj, Jam Bagh, 500012"
        )
        assertEquals(
            "Osmani Gunj, Seena Bakery Ln, Osmani Gunj, Jam Bagh, 500012, Malakpet",
            malakpet?.query
        )

        val sakina = buildDropNavigationTarget(
            "Shamshabad - Sakina Hospital, Jahangirabad Road, Tulsi Nagar, " +
                "Jahangirabad, Chandrayangutta"
        )
        assertEquals(
            "Sakina Hospital, Jahangirabad Road, Tulsi Nagar, Jahangirabad, " +
                "Chandrayangutta, Shamshabad",
            sakina?.query
        )
        assertTrue(sakina?.turnByTurnUri?.contains("Sakina%20Hospital") == true)
        assertTrue(sakina?.turnByTurnUri?.contains("Jahangirabad%20Road") == true)
    }

    @Test
    fun navigationPreservesCompleteAddressWhenThereIsNoLocalityPrefix() {
        val target = buildDropNavigationTarget(
            "Sakina Hospital, Jahangirabad Road, Tulsi Nagar, Chandrayangutta"
        )
        assertEquals(
            "Sakina Hospital, Jahangirabad Road, Tulsi Nagar, Chandrayangutta",
            target?.query
        )
    }

    @Test
    fun navigationRejectsOnlyMissingOrPlaceholderDestinations() {
        assertNull(buildDropNavigationTarget(null))
        assertNull(buildDropNavigationTarget(" "))
        assertNull(buildDropNavigationTarget("Not available"))
        assertEquals("Malakpet", buildDropNavigationTarget("Malakpet")?.query)
        assertFalse(buildDropNavigationTarget("Malakpet")?.turnByTurnUri?.contains("destination=") == true)
    }
}
