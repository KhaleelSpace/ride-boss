package com.example

import com.example.model.pickupLocalityForInsights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriverInsightsFormattingTest {
    @Test
    fun `extracts locality from the long pickup address shown in insights`() {
        val address =
            "Banjara Hills Road No 12 - 2, Venkateshwara Nagar, " +
            "Aurora Colony, Banjara Hills, secunderabad, 500034"

        assertEquals("Banjara Hills", pickupLocalityForInsights(address))
    }

    @Test
    fun `removes street details postal code and city suffix`() {
        assertEquals(
            "Madhapur",
            pickupLocalityForInsights("Flat 4, Madhapur, Hyderabad, 500081")
        )
    }

    @Test
    fun `preserves a standalone locality`() {
        assertEquals("Ameerpet", pickupLocalityForInsights(" Ameerpet "))
    }

    @Test
    fun `does not invent locality when only address and administrative details exist`() {
        assertNull(
            pickupLocalityForInsights("Road No 12, Secunderabad, 500034")
        )
    }
}