package com.example.ui.screens.history

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvExportSafetyTest {
    @Test
    fun formulaMarkersAreEscapedEvenAfterLeadingWhitespace() {
        assertEquals("\"'=1+1\"", csvCell("=1+1"))
        assertEquals("\"'  =1+1\"", csvCell("  =1+1"))
        assertEquals("\"'\\t+cmd\"", csvCell("\\t+cmd"))
        assertEquals("\"'\\uFEFF@SUM(A1)\"", csvCell("\\uFEFF@SUM(A1)"))
    }

    @Test
    fun ordinaryValuesAndQuotesRemainValidCsv() {
        assertEquals("\"Hyderabad\"", csvCell("Hyderabad"))
        assertEquals("\"A \"\"B\"\"", csvCell("A \"B\""))
        assertEquals("\"Line 1 Line 2\"", csvCell("Line 1\\nLine 2"))
    }
}
