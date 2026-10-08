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
    fun noEnabledFilterMatch_keepsFirstFailureOnlyAndFareBreakdown() {
        val reason =
            "No enabled filter matched • Main Filter: Pickup 2.6 km exceeds maximum 0.6 km • Filter 2: Pickup 2.6 km exceeds maximum 0.7 km • Filter 3: Fare ₹92 is below minimum ₹95 • Filter 4: Fare ₹92 is below minimum ₹118 • Filter 5: Fare ₹92 is below minimum ₹136 • Filter 6: Fare ₹92 is below minimum ₹157 • Base ₹89 + Tip ₹3"

        assertEquals(
            "No enabled filter matched • Pickup 2.6 km exceeds maximum 0.6 km • Base ₹89 + Tip ₹3",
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
