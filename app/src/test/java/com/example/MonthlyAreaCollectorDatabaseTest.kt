package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.ImportedAreaRecord
import com.example.database.LifetimeAreaOrderRecord
import com.example.database.LifetimeAreaOrderState
import com.example.database.MonthlyAreaCollectorDatabase
import com.example.database.MonthlyAreaRecord
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import android.content.Context

@RunWith(RobolectricTestRunner::class)
class MonthlyAreaCollectorDatabaseTest {
    private lateinit var database: MonthlyAreaCollectorDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            MonthlyAreaCollectorDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `same locality is independently retained once for pickup and drop in a month`() = runBlocking {
        val dao = database.monthlyAreaCollectorDao()
        dao.insertIfMissing(MonthlyAreaRecord("2026-12", "ameerpet", "Ameerpet", false, false, null, null, 100L))
        dao.markPickup("2026-12", "ameerpet", 100L)
        dao.insertIfMissing(MonthlyAreaRecord("2026-12", "ameerpet", "AMEERPET", false, false, null, null, 200L))
        dao.markDrop("2026-12", "ameerpet", 200L)
        dao.markPickup("2026-12", "ameerpet", 300L)

        val records = dao.observeMonth("2026-12").first()
        assertEquals(1, records.size)
        assertTrue(records.single().pickupSeen)
        assertTrue(records.single().dropSeen)
        assertEquals(100L, records.single().firstPickupAt)
        assertEquals(200L, records.single().firstDropAt)
    }

    @Test
    fun `deleting one locality removes its monthly and imported rows but preserves all others`() = runBlocking {
        val dao = database.monthlyAreaCollectorDao()
        dao.insertIfMissing(MonthlyAreaRecord("2026-11", "ameerpet", "Ameerpet", true, false, 100L, null, 100L))
        dao.insertIfMissing(MonthlyAreaRecord("2026-12", "ameerpet", "Ameerpet", false, true, null, 200L, 200L))
        dao.insertIfMissing(MonthlyAreaRecord("2026-12", "madhapur", "Madhapur", true, false, 300L, null, 300L))
        dao.insertImportedIfMissing(ImportedAreaRecord("ameerpet", "Ameerpet", 400L))
        dao.insertImportedIfMissing(ImportedAreaRecord("gachibowli", "Gachibowli", 500L))

        dao.deleteMonthlyByCanonicalName("ameerpet")
        dao.deleteImportedByCanonicalName("ameerpet")

        assertEquals(listOf("madhapur"), dao.getMonthlyCanonicalNames().distinct())
        assertEquals(listOf("gachibowli"), dao.getImportedCanonicalNames())
    }

    @Test
    fun `same locality in another month remains a separate monthly row`() = runBlocking {
        val dao = database.monthlyAreaCollectorDao()
        dao.insertIfMissing(MonthlyAreaRecord("2026-12", "madhapur", "Madhapur", false, false, null, null, 100L))
        dao.markPickup("2026-12", "madhapur", 100L)
        dao.insertIfMissing(MonthlyAreaRecord("2027-01", "madhapur", "Madhapur", false, false, null, null, 200L))
        dao.markDrop("2027-01", "madhapur", 200L)

        assertEquals(1, dao.observeMonth("2026-12").first().size)
        assertEquals(1, dao.observeMonth("2027-01").first().size)
        assertEquals(listOf("2027-01", "2026-12"), dao.observeMonths().first())
    }

    @Test
    fun `lifetime order metadata persists independently from monthly activity updates`() = runBlocking {
        val dao = database.monthlyAreaCollectorDao()
        dao.insertLifetimeAreaOrder(
            LifetimeAreaOrderRecord("existing-area", sequence = 0L, isBaseline = true, baselinePosition = 7L, addedAt = 0L)
        )
        dao.insertLifetimeAreaOrderState(LifetimeAreaOrderState(initializedAt = 1_000L))
        dao.insertIfMissing(MonthlyAreaRecord("2026-12", "existing-area", "Existing Area", true, false, 100L, null, 200L))
        dao.markPickup("2026-12", "existing-area", 9_000L)

        val order = dao.getLifetimeAreaOrder("existing-area")
        assertEquals(true, order?.isBaseline)
        assertEquals(7L, order?.baselinePosition)
        assertEquals(1_000L, dao.getLifetimeAreaOrderState()?.initializedAt)
        assertEquals(9_000L, dao.observeMonth("2026-12").first().single().lastSeenAt)
    }
}
