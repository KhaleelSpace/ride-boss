package com.example

import com.example.model.AreaCollectorTextRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AreaCollectorTextRulesTest {
    @Test
    fun `accepts a standalone locality title`() {
        assertEquals("Ameerpet", AreaCollectorTextRules.normalizeTitle(" Ameerpet "))
    }

    @Test
    fun `rejects full address lines and numbered address fragments`() {
        assertNull(AreaCollectorTextRules.normalizeTitle("Ameerpet, Hyderabad"))
        assertNull(AreaCollectorTextRules.normalizeTitle("12 Main Road"))
        assertNull(AreaCollectorTextRules.normalizeTitle("Flat 4, Madhapur"))
    }

    @Test
    fun `rejects UI labels and action text`() {
        listOf(
            "Pickup", "Destination", "Accept Order", "Reject Recommended",
            "Skip Ride", "Confirm Order", "Customer Details"
        ).forEach { label ->
            assertNull("Must reject UI/action text: $label", AreaCollectorTextRules.normalizeTitle(label))
        }
    }

    @Test
    fun `canonical key ignores case and repeated whitespace`() {
        assertEquals("kukat pally", AreaCollectorTextRules.canonicalKey("  KUKAT   PALLY  "))
    }

    @Test
    fun `strips reported customer and merchant suffixes from OCR titles`() {
        listOf(
            "Nehru Zoological Park- ASif",
            "Nehru Zoological Park- SARA MEDICAL",
            "Nehru Zoological Park- United",
            "Nehru Zoological Park- Yousuf",
            "Nehru Zoological Park-"
        ).forEach { title ->
            assertEquals(
                "Nehru Zoological Park",
                AreaCollectorTextRules.normalizeOcrTitle(title)
            )
        }

        assertEquals(
            "Shalibanda Charminar",
            AreaCollectorTextRules.normalizeOcrTitle("Shalibanda Charminar-")
        )
        assertEquals(
            "Shah Gunj",
            AreaCollectorTextRules.normalizeOcrTitle("Shah Gunj - Sultan Manzil")
        )
    }

    @Test
    fun `preserves an internal hyphen without a suffix separator`() {
        assertEquals(
            "Banjara-Hills",
            AreaCollectorTextRules.normalizeOcrTitle("Banjara-Hills")
        )
    }

@Test
    fun `rejects short OCR noise but keeps a named Auto locality`() {
        listOf("A.A.", "A A", "Auto").forEach { noise ->
            assertNull(
                "OCR noise must not be saved as a locality: $noise",
                AreaCollectorTextRules.normalizeOcrTitle(noise)
            )
        }
        assertEquals(
            "Auto Nagar",
            AreaCollectorTextRules.normalizeOcrTitle("Auto Nagar")
        )
    }

    @Test
    fun `normalizes only the confirmed Tadbun OCR spelling aliases`() {
        listOf(
            "TadBun Falaknuma",
            "TadBun Falaknunma",
            "TodRLn Lalaknuma"
        ).forEach { title ->
            assertEquals(
                "TadBun Falaknuma",
                AreaCollectorTextRules.normalizeOcrTitle(title)
            )
        }
        assertEquals(
            "tadbun falaknuma",
            AreaCollectorTextRules.canonicalOcrKey("TodRLn Lalaknuma")
        )
    }

    @Test
    fun `handles Unicode dash suffixes without damaging internal hyphens`() {
        assertEquals(
            "Nehru Zoological Park",
            AreaCollectorTextRules.normalizeOcrTitle("Nehru Zoological Park\u2013 ASif")
        )
        assertEquals(
            "Nehru Zoological Park",
            AreaCollectorTextRules.normalizeOcrTitle("Nehru Zoological Park\u2014 SARA MEDICAL")
        )
        assertEquals(
            "Banjara-Hills",
            AreaCollectorTextRules.normalizeOcrTitle("Banjara-Hills")
        )
    }
}
