package com.example

import com.example.ui.screens.history.sanitizeDisplayReason
import org.junit.Assert.assertEquals
import org.junit.Test

class RideHistoryDisplayReasonTest {

    @Test
    fun goToMismatch_showsOnlyDropAreaTitleAndKeepsFareBreakdown() {
        val reason =
            "Drop area 'Falaknuma - Asra kids wear, 262/25, Holy joseph high school, Bibi Ka Chashma Rd, Mustafa Nagar, Vattepally, Hyderabad, Telangana 500053, India' does not match any enabled GO TO area • Base ₹64 + Tip ₹26"

        assertEquals(
            "Drop area 'Falaknuma' does not match any enabled GO TO area • Base ₹64 + Tip ₹26",
            sanitizeDisplayReason(reason)
        )
    }

    @Test
    fun acceptedAndFilterReasons_remainUnchanged() {
        assertEquals(
            "Ride meets Filter 2 (Fare: ₹94, Pickup: 0.5 km, Drop: 4.0 km) • Base ₹79 + Tip ₹15",
            sanitizeDisplayReason(
                "Ride meets Filter 2 (Fare: ₹94, Pickup: 0.5 km, Drop: 4.0 km) • Base ₹79 + Tip ₹15"
            )
        )

        assertEquals(
            "Fare ₹69 is below minimum ₹500 • Base ₹60 + Tip ₹9",
            sanitizeDisplayReason(
                "Fare ₹69 is below minimum ₹500 • Base ₹60 + Tip ₹9"
            )
        )
    }
}
