package com.example

import com.example.ui.screens.history.sanitizeDisplayReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideHistoryDisplayReasonTest {

    @Test
    fun goToMismatch_showsShortDropAreaTitleWithoutRepeatingFareBreakdown() {
        val reason =
            "Drop area 'Falaknuma - Asra kids wear, 262/25, Holy joseph high school, Bibi Ka Chashma Rd, Mustafa Nagar, Vattepally, Hyderabad, Telangana 500053, India' does not match any enabled GO TO area • Base ₹64 + Tip ₹26"

        assertEquals(
            "Drop not in GO TO area: Falaknuma",
            sanitizeDisplayReason(reason)
        )
    }

    @Test
    fun noEnabledFilterMatch_showsFirstShortFailureOnly() {
        val reason =
            "No enabled filter matched • Main Filter: Pickup 2.6 km exceeds maximum 0.6 km • Filter 2: Pickup 2.6 km exceeds maximum 0.7 km • Filter 3: Fare ₹92 is below minimum ₹95 • Filter 4: Fare ₹92 is below minimum ₹118 • Filter 5: Fare ₹92 is below minimum ₹136 • Filter 6: Fare ₹92 is below minimum ₹157 • Base ₹89 + Tip ₹3"

        assertEquals(
            "Pickup too far: 2.6 km • Max 0.6 km",
            sanitizeDisplayReason(reason)
        )
    }

    @Test
    fun acceptedReasonRetainsMatchWhileFailureReasonGetsShortFriendlyText() {
        assertEquals(
            "Ride meets Filter 2 (Fare: ₹94, Pickup: 0.5 km, Drop: 4.0 km)",
            sanitizeDisplayReason(
                "Ride meets Filter 2 (Fare: ₹94, Pickup: 0.5 km, Drop: 4.0 km) • Base ₹79 + Tip ₹15"
            )
        )

        assertEquals(
            "Fare too low: ₹69 • Min ₹500",
            sanitizeDisplayReason(
                "Fare ₹69 is below minimum ₹500 • Base ₹60 + Tip ₹9"
            )
        )
    }

    @Test
    fun displayFormattingDoesNotModifyStoredReasonOrRemoveFareBreakdownFromStoredValue() {
        val stored = "No enabled filter matched • Main Filter: Fare ₹69 is below minimum ₹500 • Base ₹60 + Tip ₹9"
        assertEquals("Fare too low: ₹69 • Min ₹500", sanitizeDisplayReason(stored))
        assertTrue(stored.contains("Base ₹60 + Tip ₹9"))
        assertTrue(stored.contains("Main Filter:"))
    }

}
