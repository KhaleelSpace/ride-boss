package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.example.database.RideBossDatabase
import com.example.database.RideHistoryEntity
import com.example.repository.RideHistoryRepository
import com.example.service.RealOrderScreenshotManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RideHistoryAccountIsolationTest {
    private lateinit var database: RideBossDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, RideBossDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sameDeviceKeepsHistorySeparatedForTwoAccountsWithSameRideId() = runBlocking {
        val accountA = RideHistoryRepository(database.rideHistoryDao(), "account-a")
        val accountB = RideHistoryRepository(database.rideHistoryDao(), "account-b")

        accountA.recordRideHistory(history("ride-same-id", "account-a", "Account A pickup"))
        accountB.recordRideHistory(history("ride-same-id", "account-b", "Account B pickup"))

        assertEquals("Account A pickup", accountA.historyList.first().single().pickupArea)
        assertEquals("Account B pickup", accountB.historyList.first().single().pickupArea)

        accountA.clearHistory()
        assertEquals(0, accountA.historyList.first().size)
        assertEquals(1, accountB.historyList.first().size)
        assertEquals("Account B pickup", accountB.historyList.first().single().pickupArea)
    }

    @Test
    fun switchingLocalAccountChangesVisibleHistoryWithoutCopyingRecords() = runBlocking {
        val repository = RideHistoryRepository(database.rideHistoryDao(), "account-a")
        repository.recordRideHistory(history("ride-a", "account-a", "A only"))
        val other = RideHistoryRepository(database.rideHistoryDao(), "account-b")
        other.recordRideHistory(history("ride-b", "account-b", "B only"))

        assertEquals(listOf("ride-a"), repository.historyList.first().map { it.id })
        repository.setCurrentAccountUserId("account-b")
        assertEquals(listOf("ride-b"), repository.historyList.first().map { it.id })
        repository.setCurrentAccountUserId("account-a")
        assertEquals(listOf("ride-a"), repository.historyList.first().map { it.id })
    }

    @Test
    fun localHistoryScreenshotNamespacesAreDifferentForDifferentAccounts() {
        val accountAScope = RealOrderScreenshotManager.accountScopeKeyForUserId("account-a")
        val accountBScope = RealOrderScreenshotManager.accountScopeKeyForUserId("account-b")
        val unassignedScope = RealOrderScreenshotManager.accountScopeKeyForUserId(null)

        assertNotEquals(accountAScope, accountBScope)
        assertNotEquals(accountAScope, unassignedScope)
        assertNotEquals(accountBScope, unassignedScope)
    }

    @Test
    fun legacyUnownedHistoryRemainsHiddenFromAllAccounts() = runBlocking {
        database.rideHistoryDao().insertRide(history("legacy", "", "Legacy local record"))

        val accountA = RideHistoryRepository(database.rideHistoryDao(), "account-a")
        val accountB = RideHistoryRepository(database.rideHistoryDao(), "account-b")

        assertEquals(0, accountA.historyList.first().size)
        assertEquals(0, accountB.historyList.first().size)
        assertEquals(
            listOf("legacy"),
            database.rideHistoryDao().getHistoryForAccount("").first().map { it.id }
        )
    }

    private fun history(id: String, userId: String, pickupArea: String) = RideHistoryEntity(
        id = id,
        accountUserId = userId,
        platform = "Rapido",
        dateString = "23 Nov 2026",
        timeString = "10:00 AM",
        fare = 100f,
        pickupDistance = 0.5f,
        pickupArea = pickupArea,
        dropDistance = 2f,
        dropArea = "Destination",
        decision = "SUCCESS-ACCEPTED",
        decisionReason = "Accepted",
        processingTimeMs = 10L,
        screenshotRef = null,
        timestamp = 1_795_423_200_000L
    )
}
