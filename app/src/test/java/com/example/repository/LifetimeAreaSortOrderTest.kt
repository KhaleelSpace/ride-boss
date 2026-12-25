package com.example.repository

import com.example.database.ImportedAreaRecord
import com.example.database.LifetimeAreaOrderRecord
import com.example.database.MonthlyAreaRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class LifetimeAreaSortOrderTest {
    @Test
    fun newLocalitiesSortByImmutableAddedAtAboveStableExistingBaseline() {
        val monthly = listOf(
            // Existing localities have newer activity timestamps, but their baseline order is frozen.
            MonthlyAreaRecord("2026-12", "existing-first", "Existing First", true, false, 100L, null, 9_000L),
            MonthlyAreaRecord("2026-12", "existing-second", "Existing Second", false, true, null, 200L, 100L),
            MonthlyAreaRecord("2026-12", "new-ocr", "New OCR", true, false, 300L, null, 9_000L),
            MonthlyAreaRecord("2026-12", "new-ocr-latest", "New OCR Latest", false, true, null, 400L, 1_200L)
        )
        val imported = listOf(
            ImportedAreaRecord("new-import", "New Import", importedAt = 800L)
        )
        val order = listOf(
            LifetimeAreaOrderRecord("existing-first", sequence = 0L, isBaseline = true, baselinePosition = 0L, addedAt = 0L),
            LifetimeAreaOrderRecord("existing-second", sequence = 1L, isBaseline = true, baselinePosition = 1L, addedAt = 0L),
            LifetimeAreaOrderRecord("new-ocr", sequence = 2L, isBaseline = false, baselinePosition = -1L, addedAt = 700L),
            LifetimeAreaOrderRecord("new-ocr-latest", sequence = 3L, isBaseline = false, baselinePosition = -1L, addedAt = 1_200L),
            LifetimeAreaOrderRecord("new-import", sequence = 4L, isBaseline = false, baselinePosition = -1L, addedAt = 800L)
        )

        val sorted = aggregateLifetimeAreaRecords(monthly, imported, order).map { it.canonicalName }

        assertEquals(
            listOf("new-ocr-latest", "new-import", "new-ocr", "existing-first", "existing-second"),
            sorted
        )
    }

    @Test
    fun firstBaselineSeedUsesCurrentDateModifiedOrderOnlyOnce() {
        val monthly = listOf(
            MonthlyAreaRecord("2026-12", "ameerpet", "Ameerpet", true, false, 100L, null, 500L),
            MonthlyAreaRecord("2026-12", "madhapur", "Madhapur", false, true, null, 200L, 700L)
        )
        val imported = listOf(
            ImportedAreaRecord("madhapur", "Madhapur", importedAt = 1_000L),
            ImportedAreaRecord("gachibowli", "Gachibowli", importedAt = 800L)
        )

        val seededBaseline = aggregateLifetimeAreaRecords(monthly, imported)

        assertEquals(listOf("madhapur", "gachibowli", "ameerpet"), seededBaseline.map { it.canonicalName })
    }
}
