package com.example

import com.example.repository.parseLocalityImportText
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalityImportParsingTest {

    @Test
    fun `parses copied lists and removes repeated names ignoring case`() {
        val parsed = parseLocalityImportText(
            """
            PICKUP & DROP AREAS
            1. Ameerpet
            2) Abids
            - AMEERPET
            A A
            A A
            Copy Title Names
            """.trimIndent()
        )

        assertEquals(listOf("Ameerpet", "Abids", "A A"), parsed.names)
        assertEquals(2, parsed.duplicatesInInput)
        assertEquals(0, parsed.invalidEntries)
    }

    @Test
    fun `rejects address lines and action labels`() {
        val parsed = parseLocalityImportText(
            """
            Ameerpet, Hyderabad
            Pickup
            12 Main Road
            Flat 4, Madhapur
            """.trimIndent()
        )

        assertEquals(emptyList<String>(), parsed.names)
        assertEquals(0, parsed.duplicatesInInput)
        assertEquals(4, parsed.invalidEntries)
    }

    @Test
    fun `preserves genuinely distinct locality spellings`() {
        val parsed = parseLocalityImportText(
            """
            Yakutpura
            Yakhutpura
            YAKUTPURA
            """.trimIndent()
        )

        assertEquals(listOf("Yakutpura", "Yakhutpura"), parsed.names)
        assertEquals(1, parsed.duplicatesInInput)
        assertEquals(0, parsed.invalidEntries)
    }
}