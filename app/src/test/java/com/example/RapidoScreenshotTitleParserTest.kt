package com.example

import com.example.model.RapidoScreenshotTitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RapidoScreenshotTitleParserTest {
    @Test
    fun `assigns first title to pickup and second title to drop`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("₹51 + ₹2", 300, 326),
                line("1 km", 380, 404),
                line("Shalibanda Charminar -", 410, 438),
                line("19-3-704, Pardi Wada", 444, 468),
                line("1 km", 520, 544),
                line("Shah Gunj - Sultan Manzil,", 550, 578),
                line("Fateh Darwaza Road", 584, 610)
            )
        )

        assertTrue(result.isSuccess)
        assertEquals("Shalibanda Charminar", result.pickupTitle)
        assertEquals("Shah Gunj", result.dropTitle)
    }

    @Test
    fun `reads only the top card when several order cards are visible`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1 km", 100, 124),
                line("Shalibanda Charminar -", 130, 158),
                line("19-3-704, Pardi Wada", 164, 190),
                line("1 km", 220, 244),
                line("Shah Gunj - Sultan Manzil", 250, 278),
                line("Fateh Darwaza Road", 284, 310),
                // Lower card: ignored after the top-card pair has been identified.
                line("0.2 km", 520, 544),
                line("Lower Card Pickup", 550, 578),
                line("2.7 km", 650, 674),
                line("Lower Card Drop", 680, 708)
            )
        )

        assertTrue(result.isSuccess)
        assertEquals("Shalibanda Charminar", result.pickupTitle)
        assertEquals("Shah Gunj", result.dropTitle)
    }

    @Test
    fun `blocks rather than pairing top card pickup with next card pickup`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1 km", 100, 124),
                line("Shalibanda Charminar", 130, 158),
                line("19-3-704, Pardi Wada", 164, 190),
                // The next recognized distance is far below and likely belongs to another card.
                line("0.2 km", 520, 544),
                line("Lower Card Pickup", 550, 578),
                line("2.7 km", 650, 674),
                line("Lower Card Drop", 680, 708)
            )
        )

        assertFalse(result.isSuccess)
        assertEquals(
            RapidoScreenshotTitleParser.STATUS_BLOCKED_TOP_CARD_BOUNDARY_UNCLEAR,
            result.status
        )
    }

    @Test
    fun `blocks when fewer than two distance rows are recognized`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1 km", 100, 124),
                line("Shalibanda Charminar", 130, 158),
                line("Pardi Wada", 164, 190)
            )
        )

        assertFalse(result.isSuccess)
        assertEquals(RapidoScreenshotTitleParser.STATUS_BLOCKED_TOP_CARD_NOT_FOUND, result.status)
    }

    @Test
    fun `blocks when title is missing and only address text follows distance`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1.8 km", 100, 124),
                line("19-2-180/52, Narsi Reddy Nagar", 130, 158),
                line("2.8 km", 220, 244),
                line("H.No 4-23-70, Near Masjid", 250, 278)
            )
        )

        assertFalse(result.isSuccess)
        assertEquals(RapidoScreenshotTitleParser.STATUS_BLOCKED_PICKUP_TITLE_UNCLEAR, result.status)
    }

    @Test
    fun `blocks when title is too far below distance marker`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1 km", 100, 124),
                line("Shalibanda Charminar", 190, 218),
                line("1 km", 300, 324),
                line("Shah Gunj", 330, 358)
            )
        )

        assertFalse(result.isSuccess)
        assertEquals(RapidoScreenshotTitleParser.STATUS_BLOCKED_PICKUP_TITLE_UNCLEAR, result.status)
    }

    private fun line(text: String, top: Int, bottom: Int) =
        RapidoScreenshotTitleParser.OcrLine(text, top, bottom)

    @Test
    fun `trims customer suffixes from live screenshot title rows`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1 km", 100, 124),
                line("Nehru Zoological Park- ASif", 130, 158),
                line("1.2 km", 220, 244),
                line("Nehru Zoological Park- SARA MEDICAL", 250, 278)
            )
        )

        assertTrue(result.isSuccess)
        assertEquals("Nehru Zoological Park", result.pickupTitle)
        assertEquals("Nehru Zoological Park", result.dropTitle)
    }

    @Test
    fun `trims terminal and spaced suffix dashes from screenshot titles`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1 km", 100, 124),
                line("Shalibanda Charminar-", 130, 158),
                line("1.2 km", 220, 244),
                line("Shah Gunj - Sultan Manzil", 250, 278)
            )
        )

        assertTrue(result.isSuccess)
        assertEquals("Shalibanda Charminar", result.pickupTitle)
        assertEquals("Shah Gunj", result.dropTitle)
    }

@Test
    fun `blocks OCR noise instead of recording it as a live locality`() {
        listOf("A.A.", "A A", "Auto").forEach { noise ->
            val result = RapidoScreenshotTitleParser.parse(
                listOf(
                    line("1 km", 100, 124),
                    line(noise, 130, 158),
                    line("1.2 km", 220, 244),
                    line("Abids", 250, 278)
                )
            )

            assertFalse("Must block OCR noise: $noise", result.isSuccess)
            assertEquals(
                RapidoScreenshotTitleParser.STATUS_BLOCKED_PICKUP_TITLE_UNCLEAR,
                result.status
            )
        }
    }

    @Test
    fun `normalizes confirmed Tadbun spelling errors in live screenshot titles`() {
        val result = RapidoScreenshotTitleParser.parse(
            listOf(
                line("1 km", 100, 124),
                line("TodRLn Lalaknuma", 130, 158),
                line("1.2 km", 220, 244),
                line("TadBun Falaknunma", 250, 278)
            )
        )

        assertTrue(result.isSuccess)
        assertEquals("TadBun Falaknuma", result.pickupTitle)
        assertEquals("TadBun Falaknuma", result.dropTitle)
    }
}
