package com.example

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.example.model.TimeBasedOrderFilter
import com.example.repository.RidePreferencesRepository
import com.example.repository.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimeBasedFiltersMasterToggleTest {

    private lateinit var context: Context
    private lateinit var repository: RidePreferencesRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        repository = RidePreferencesRepository(context)
    }

    private fun rules() = listOf(
        TimeBasedOrderFilter(
            id = "rule-1", enabled = false,
            minFareRupees = 80f, maxPickupKm = 0.6f, maxDropTimeMinutes = 20f
        ),
        TimeBasedOrderFilter(
            id = "rule-2", enabled = true,
            minFareRupees = 95f, maxPickupKm = 0.7f, maxDropTimeMinutes = 25f
        ),
        TimeBasedOrderFilter(
            id = "rule-3", enabled = false,
            minFareRupees = 120f, maxPickupKm = 1.0f, maxDropTimeMinutes = 35f
        )
    )

    @Test
    fun masterOnEnablesEverySavedRuleAndMasterOffDisablesEverySavedRule() = runBlocking {
        val original = rules()
        repository.setTimeBasedFilters(original)

        repository.setTimeBasedFiltersMasterEnabled(true)
        val enabled = repository.filterConfig.first()
        assertTrue(enabled.timeBasedFiltersMasterEnabled)
        assertEquals(original.size, enabled.timeBasedFilters.size)
        assertTrue(enabled.timeBasedFilters.all { it.enabled })
        assertEquals(original.map { it.copy(enabled = true) }, enabled.timeBasedFilters)

        repository.setTimeBasedFiltersMasterEnabled(false)
        val disabled = RidePreferencesRepository(context).filterConfig.first()
        assertFalse(disabled.timeBasedFiltersMasterEnabled)
        assertEquals(original.size, disabled.timeBasedFilters.size)
        assertTrue(disabled.timeBasedFilters.none { it.enabled })
        assertEquals(original.map { it.copy(enabled = false) }, disabled.timeBasedFilters)
    }

    @Test
    fun masterOnRejectsIncompleteRowsWithoutPartiallyEnablingRules() = runBlocking {
        val incomplete = listOf(
            TimeBasedOrderFilter(
                id = "complete", enabled = false,
                minFareRupees = 100f, maxPickupKm = 0.8f, maxDropTimeMinutes = 30f
            ),
            TimeBasedOrderFilter(
                id = "incomplete", enabled = false,
                minFareRupees = 120f, maxPickupKm = 1.0f, maxDropTimeMinutes = null
            )
        )
        repository.setTimeBasedFilters(incomplete)

        val failure = runCatching {
            repository.setTimeBasedFiltersMasterEnabled(true)
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        val saved = repository.filterConfig.first()
        assertFalse(saved.timeBasedFiltersMasterEnabled)
        assertEquals(incomplete, saved.timeBasedFilters)
        assertTrue(saved.timeBasedFilters.none { it.enabled })
    }

    @Test
    fun oneTimeMigrationSynchronizesLegacyRowsToThePreviouslySavedMaster() = runBlocking {
        val original = rules().map { it.copy(enabled = false) }
        repository.setTimeBasedFilters(original)
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("time_based_filters_master_v1")] = true
        }

        repository.migrateTimeBasedFiltersMasterBulkToggleOnce()
        val migrated = repository.filterConfig.first()
        assertTrue(migrated.timeBasedFiltersMasterEnabled)
        assertTrue(migrated.timeBasedFilters.all { it.enabled })
        assertEquals(original.map { it.copy(enabled = true) }, migrated.timeBasedFilters)

        // The migration flag makes the compatibility pass idempotent and does not
        // overwrite legitimate individual row changes made after the first launch.
        val individuallyAdjusted = migrated.timeBasedFilters.mapIndexed { index, row ->
            if (index == 1) row.copy(enabled = false) else row
        }
        repository.setTimeBasedFilters(individuallyAdjusted)
        repository.migrateTimeBasedFiltersMasterBulkToggleOnce()
        assertEquals(individuallyAdjusted, repository.filterConfig.first().timeBasedFilters)
    }

    @Test
    fun migrationKeepsAllRulesOffWhenThePreviouslySavedMasterWasOff() = runBlocking {
        val original = rules().map { it.copy(enabled = true) }
        repository.setTimeBasedFilters(original)
        context.dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("time_based_filters_master_v1")] = false
        }

        repository.migrateTimeBasedFiltersMasterBulkToggleOnce()
        val migrated = repository.filterConfig.first()
        assertFalse(migrated.timeBasedFiltersMasterEnabled)
        assertTrue(migrated.timeBasedFilters.none { it.enabled })
        assertEquals(original.map { it.copy(enabled = false) }, migrated.timeBasedFilters)
    }
}
