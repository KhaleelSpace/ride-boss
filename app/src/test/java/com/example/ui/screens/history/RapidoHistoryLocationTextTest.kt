package com.example.ui.screens.history

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RapidoHistoryLocationTextTest {
    @Test
    fun boldsOnlyTheRapidoLocalityTitleAndPreservesAddress() {
        val formatted = rapidoHistoryLocationText(
            "Lakdikapul Metro - 6-2-284, beside Bin Siddiq Apartment, Lakdikapul, 500004",
            Color.Black
        )

        assertEquals(
            "Lakdikapul Metro - 6-2-284, beside Bin Siddiq Apartment, Lakdikapul, 500004",
            formatted.text
        )
        val titleStyle = formatted.spanStyles.single()
        assertEquals(0, titleStyle.start)
        assertEquals("Lakdikapul Metro".length, titleStyle.end)
        assertEquals(FontWeight.Bold, titleStyle.item.fontWeight)
        assertEquals(Color.Black, titleStyle.item.color)
    }

    @Test
    fun leavesLocationsWithoutRapidoTitleSeparatorUnstyled() {
        val formatted = rapidoHistoryLocationText("Lakdikapul Metro", Color.Black)

        assertEquals("Lakdikapul Metro", formatted.text)
        assertTrue(formatted.spanStyles.isEmpty())
    }
}
