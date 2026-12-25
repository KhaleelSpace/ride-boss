package com.example

import com.example.database.MonthlyAreaRecord
import com.example.repository.aggregateLifetimeAreaRecords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LifetimeAreaAggregationTest {
    @Test
    fun `merges same locality across months and preserves pickup drop history`() {
        val records = listOf(
            MonthlyAreaRecord("2026-12", "ameerpet", "Ameerpet", true, false, 100L, null, 200L),
            MonthlyAreaRecord("2027-01", "ameerpet", "AMEERPET", false, true, null, 300L, 400L),
            MonthlyAreaRecord("2027-01", "madhapur", "Madhapur", true, false, 500L, null, 600L),
            MonthlyAreaRecord("2027-01", "yakutpura", "Yakutpura", true, false, 700L, null, 700L),
            MonthlyAreaRecord("2027-01", "yakhutpura", "Yakhutpura", false, true, null, 800L, 800L)
        )

        val lifetime = aggregateLifetimeAreaRecords(records)

        assertEquals(4, lifetime.size)

        val ameerpet = lifetime.single { it.canonicalName == "ameerpet" }
        assertEquals("Ameerpet", ameerpet.displayName)
        assertTrue(ameerpet.pickupSeen)
        assertTrue(ameerpet.dropSeen)
        assertEquals(100L, ameerpet.firstPickupAt)
        assertEquals(300L, ameerpet.firstDropAt)
        assertEquals(400L, ameerpet.lastSeenAt)

        assertEquals(1, lifetime.count { it.canonicalName == "yakutpura" })
        assertEquals(1, lifetime.count { it.canonicalName == "yakhutpura" })
    }

@Test
    fun `merges only the confirmed Tadbun OCR aliases and preserves all evidence`() {
        val records = listOf(
            MonthlyAreaRecord(
                "2026-12", "tadbun falaknuma", "TadBun Falaknuma",
                true, false, 100L, null, 120L
            ),
            MonthlyAreaRecord(
                "2027-01", "tadbun falaknunma", "TadBun Falaknunma",
                false, true, null, 200L, 220L
            ),
            MonthlyAreaRecord(
                "2027-01", "todrln lalaknuma", "TodRLn Lalaknuma",
                true, true, 300L, 400L, 450L
            )
        )

        val lifetime = aggregateLifetimeAreaRecords(records)

        assertEquals(1, lifetime.size)
        val tadbun = lifetime.single()
        assertEquals("tadbun falaknuma", tadbun.canonicalName)
        assertEquals("TadBun Falaknuma", tadbun.displayName)
        assertTrue(tadbun.pickupSeen)
        assertTrue(tadbun.dropSeen)
        assertEquals(100L, tadbun.firstPickupAt)
        assertEquals(200L, tadbun.firstDropAt)
        assertEquals(450L, tadbun.lastSeenAt)
    }
}
