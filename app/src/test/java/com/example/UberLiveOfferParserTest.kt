package com.example

import com.example.model.UberAccessibilityTextNode
import com.example.model.UberLiveOfferParser
import com.example.model.UberScreenshotOcrLine
import com.example.model.UberScreenshotOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UberLiveOfferParserTest {
    private fun node(text: String, top: Int, bottom: Int, className: String = "android.widget.TextView", clickable: Boolean = false) =
        UberAccessibilityTextNode(text, className, top, bottom, clickable)

    @Test
    fun parsesCapturedUberOfferWithoutPickupDropTextLabels() {
        val offer = UberLiveOfferParser.parse(
            listOf(
                node("Auto", 823, 920),
                node("₹50", 920, 1124),
                node("₹35.71/km est.", 1124, 1208),
                node("Cash payment", 1208, 1305),
                node("4 min (0.5 km)", 1380, 1488),
                node("19-3-713/A/16, Jahanuma, Jahanuma, Nawab Saheb Kunta, Hyderabad, 500053", 1488, 1680),
                node("4 mins (1.4 km)", 1680, 1788),
                node("New Shamsheer Gunj Rd, Rajan Colony, Tad Bun, Hyderabad, 500053", 1788, 1980),
                node("Match", 2028, 2172, "android.widget.Button", true)
            )
        )

        assertNotNull(offer)
        assertEquals(50f, offer!!.fareRupees)
        assertEquals(4, offer.pickupEtaMinutes)
        assertEquals(0.5f, offer.pickupDistanceKm)
        assertEquals("19-3-713/A/16, Jahanuma, Jahanuma, Nawab Saheb Kunta, Hyderabad, 500053", offer.pickupAddress)
        assertEquals(4, offer.dropEtaMinutes)
        assertEquals(1.4f, offer.dropDistanceKm)
        assertEquals("New Shamsheer Gunj Rd, Rajan Colony, Tad Bun, Hyderabad, 500053", offer.dropAddress)
        assertEquals("Cash payment", offer.paymentMethod)
        assertEquals("Auto", offer.vehicleCategory)
        assertEquals(35.71f, offer.estimatedRupeesPerKm!!, 0.001f)
    }

    @Test
    fun rejectsOnlineScreenWithoutMatchButtonAndOfferRows() {
        val result = UberLiveOfferParser.parse(
            listOf(node("You're online", 2000, 2100), node("Trip Radar 0", 2100, 2200))
        )
        assertNull(result)
    }

    @Test
    fun rejectsCardWhenEitherOrderedAddressIsMissing() {
        val result = UberLiveOfferParser.parse(
            listOf(
                node("₹50", 920, 1124),
                node("4 min (0.5 km)", 1380, 1488),
                node("Pickup address, Hyderabad 500053", 1488, 1680),
                node("4 mins (1.4 km)", 1680, 1788),
                node("Match", 2028, 2172, "android.widget.Button", true)
            )
        )
        assertNull(result)
    }
    @Test
    fun parsesUberOfferFromScreenshotOcrWithWrappedPickupAndDropAddresses() {
        val offer = UberScreenshotOcrParser.parse(
            listOf(
                UberScreenshotOcrLine("Auto", 100, 120),
                UberScreenshotOcrLine("Rs. 65.74", 130, 150),
                UberScreenshotOcrLine("Rs. 34.60/km est.", 155, 175),
                UberScreenshotOcrLine("Cash payment", 180, 200),
                UberScreenshotOcrLine("8 min", 230, 250),
                UberScreenshotOcrLine("1.3 km", 252, 272),
                UberScreenshotOcrLine("19-3-713/A/16, Jahanuma, Jahanuma", 280, 302),
                UberScreenshotOcrLine("Nawab Saheb Kunta, Hyderabad, 500053", 305, 330),
                UberScreenshotOcrLine("7 min (1.9 km)", 345, 365),
                UberScreenshotOcrLine("New Shamsheer Gunj Rd, Rajan Colony, Tad Bun", 370, 395),
                UberScreenshotOcrLine("Hyderabad, 500053", 397, 420),
                UberScreenshotOcrLine("Match", 430, 455)
            )
        )

        assertNotNull(offer)
        assertEquals(65.74f, offer!!.fareRupees, 0.001f)
        assertEquals(8, offer.pickupEtaMinutes)
        assertEquals(1.3f, offer.pickupDistanceKm, 0.001f)
        assertEquals(7, offer.dropEtaMinutes)
        assertEquals(1.9f, offer.dropDistanceKm, 0.001f)
        assertEquals("Cash payment", offer.paymentMethod)
        assertEquals("Auto", offer.vehicleCategory)
        assertEquals(34.60f, offer.estimatedRupeesPerKm!!, 0.001f)
        assertEquals(
            "19-3-713/A/16, Jahanuma, Jahanuma, Nawab Saheb Kunta, Hyderabad, 500053",
            offer.pickupAddress
        )
        assertEquals(
            "New Shamsheer Gunj Rd, Rajan Colony, Tad Bun, Hyderabad, 500053",
            offer.dropAddress
        )
    }

    @Test
    fun screenshotOcrRejectsOnlineScreenWithoutVisibleMatchButton() {
        val offer = UberScreenshotOcrParser.parse(
            listOf(
                UberScreenshotOcrLine("You're online", 100, 130),
                UberScreenshotOcrLine("Trip Radar 0", 140, 170)
            )
        )
        assertNull(offer)
    }
}