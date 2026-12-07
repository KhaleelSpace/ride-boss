package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.ExclusiveSmartFilterMode
import com.example.model.KmEarningsSet
import com.example.model.FilterMode
import com.example.model.RideFilterConfig
import com.example.network.model.UserSettingsBackupDto
import com.example.repository.RidePreferencesRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmartDrivoFilterPersistenceTest {
    private fun repository(): RidePreferencesRepository {
        val context: Context = ApplicationProvider.getApplicationContext()
        return RidePreferencesRepository(context).also { repository ->
            // DataStore is cached per Context. Reset it through DataStore itself rather
            // than deleting its backing file while the process still holds the instance.
            runBlocking { repository.resetUserScopedSettingsToDefaults() }
        }
    }

    @Test fun newSmartDrivoSettingsDefaultToStandardAndDisabledValues() = runBlocking {
        val config = repository().filterConfig.first()
        assertEquals(ExclusiveSmartFilterMode.STANDARD, config.exclusiveSmartFilterMode)
        assertTrue(config.kmEarningsSets.isEmpty())
        assertNull(config.minHourlyRupeesPerHour)
        assertNull(config.minHourlyMaxPickupKm)
        assertNull(config.fareMatchMinFareRupees)
        assertNull(config.fareMatchMaxFareRupees)
        assertNull(config.distanceMatchMaxPickupKm)
        assertNull(config.distanceMatchMaxDropKm)
    }

    @Test fun allExclusiveModesAndTheirSettingsPersistAndRoundTripThroughBackup() = runBlocking {
        val repository = repository()
        val original = repository.filterConfig.first()
        val sets = listOf(
            KmEarningsSet("one", true, 0.8f, 3f, 22f),
            KmEarningsSet("two", false, 1.5f, 5f, 30f),
            KmEarningsSet("three", false, 2f, 6f, 35f),
            KmEarningsSet("four", false, 2.5f, 7f, 40f),
            KmEarningsSet("five", false, 3f, 8f, 45f)
        )
        val updated = original.copy(
            exclusiveSmartFilterMode = ExclusiveSmartFilterMode.KM_EARNINGS,
            kmEarningsSets = sets,
            minHourlyRupeesPerHour = 275f,
            minHourlyMaxPickupKm = 1.2f,
            fareMatchMinFareRupees = 90f,
            fareMatchMaxFareRupees = 220f,
            distanceMatchMaxPickupKm = 1f,
            distanceMatchMaxDropKm = 9f
        )
        repository.setSmartDrivoFilterSettings(updated)
        val loaded = RidePreferencesRepository(ApplicationProvider.getApplicationContext()).filterConfig.first()
        assertEquals(updated.exclusiveSmartFilterMode, loaded.exclusiveSmartFilterMode)
        assertEquals(sets, loaded.kmEarningsSets)
        assertEquals(275f, loaded.minHourlyRupeesPerHour)
        assertEquals(1.2f, loaded.minHourlyMaxPickupKm)
        assertEquals(90f, loaded.fareMatchMinFareRupees)
        assertEquals(220f, loaded.fareMatchMaxFareRupees)
        assertEquals(1f, loaded.distanceMatchMaxPickupKm)
        assertEquals(9f, loaded.distanceMatchMaxDropKm)

        val snapshot = repository.createBackupSnapshot()
        assertEquals("KM_EARNINGS", snapshot.exclusiveSmartFilterMode)
        assertEquals(sets, snapshot.kmEarningsSets)
        assertEquals(90f, snapshot.fareMatchMinFareRupees)
        assertEquals(9f, snapshot.distanceMatchMaxDropKm)

        repository.setSmartDrivoFilterSettings(original.copy(
            exclusiveSmartFilterMode = ExclusiveSmartFilterMode.STANDARD,
            kmEarningsSets = emptyList(),
            minHourlyRupeesPerHour = null,
            minHourlyMaxPickupKm = null,
            fareMatchMinFareRupees = null,
            fareMatchMaxFareRupees = null,
            distanceMatchMaxPickupKm = null,
            distanceMatchMaxDropKm = null
        ))
        repository.restoreBackupSnapshot(snapshot)
        val restored = repository.filterConfig.first()
        assertEquals(updated.exclusiveSmartFilterMode, restored.exclusiveSmartFilterMode)
        assertEquals(sets, restored.kmEarningsSets)
        assertEquals(275f, restored.minHourlyRupeesPerHour)
        assertEquals(90f, restored.fareMatchMinFareRupees)
        assertEquals(9f, restored.distanceMatchMaxDropKm)
    }

    @Test fun globalFilterModePersistsAndRoundTripsWithoutChangingIndividualCriteria() = runBlocking {
        val repository = repository()
        val original = repository.filterConfig.first()
        val individualCriteria = original.copy(
            fareFilterConfig = com.example.model.FareFilterConfig(125f, 450f),
            distanceFilterConfig = com.example.model.DistanceFilterConfig(1.2f, 8.5f),
            additionalNormalFilters = listOf(
                com.example.model.DynamicFilterRule("filter-2", true, 140f, 1.4f, 7.5f)
            )
        )
        repository.updateFilterConfig(individualCriteria)
        repository.setGlobalFilterMode(FilterMode.FARE)

        val saved = repository.filterConfig.first()
        assertEquals(FilterMode.FARE, saved.filterMode)
        assertEquals(individualCriteria.fareFilterConfig, saved.fareFilterConfig)
        assertEquals(individualCriteria.distanceFilterConfig, saved.distanceFilterConfig)
        assertEquals(individualCriteria.effectiveNormalFilters(), saved.effectiveNormalFilters())

        val snapshot = repository.createBackupSnapshot()
        assertEquals("FARE", snapshot.filterMode)

        repository.setGlobalFilterMode(FilterMode.DISTANCE)
        repository.restoreBackupSnapshot(snapshot)
        val restored = repository.filterConfig.first()
        assertEquals(FilterMode.FARE, restored.filterMode)
        assertEquals(individualCriteria.fareFilterConfig, restored.fareFilterConfig)
        assertEquals(individualCriteria.distanceFilterConfig, restored.distanceFilterConfig)
        assertEquals(individualCriteria.effectiveNormalFilters(), restored.effectiveNormalFilters())
    }

    @Test fun olderBackupPayloadDefaultsToStandardWithoutChangingItsSchema() {
        val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory())
            .build().adapter(UserSettingsBackupDto::class.java)
        val legacy = adapter.fromJson("""{"mainFilterEnabled":true}""")
            ?: error("Legacy backup did not parse")
        assertEquals("STANDARD", legacy.exclusiveSmartFilterMode)
        assertTrue(legacy.kmEarningsSets.isEmpty())
        assertNull(legacy.minHourlyRupeesPerHour)
        assertNull(legacy.fareMatchMinFareRupees)
        assertNull(legacy.distanceMatchMaxDropKm)
    }

    @Test fun rejectsMoreThanFiveKmSetsAndDuplicateSetIds() = runBlocking {
        val repository = repository()
        val current = repository.filterConfig.first()
        try {
            repository.updateFilterConfig(current.copy(
                kmEarningsSets = (1..6).map { KmEarningsSet("set-$it", false) }
            ))
            fail("Six KM Earnings sets must be rejected")
        } catch (_: IllegalArgumentException) { }
        try {
            repository.updateFilterConfig(current.copy(
                kmEarningsSets = listOf(KmEarningsSet("duplicate"), KmEarningsSet("duplicate"))
            ))
            fail("Duplicate KM Earnings IDs must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun smartSettingsOnlySaveDoesNotChangeExistingLegacyFilters() = runBlocking {
        val repository = repository()
        val before = repository.filterConfig.first()
        repository.setSmartDrivoFilterSettings(before.copy(
            exclusiveSmartFilterMode = ExclusiveSmartFilterMode.FARE_MATCH,
            fareMatchMinFareRupees = 95f,
            fareMatchMaxFareRupees = 210f
        ))
        val after = repository.filterConfig.first()
        assertEquals(before.fareFilterConfig, after.fareFilterConfig)
        assertEquals(before.distanceFilterConfig, after.distanceFilterConfig)
        assertEquals(before.isMainFilterEnabled, after.isMainFilterEnabled)
        assertEquals(before.effectiveNormalFilters(), after.effectiveNormalFilters())
    }

    @Test fun enabledIncompleteKmEarningsSetCannotBeSaved() = runBlocking {
        val repository = repository()
        val current = repository.filterConfig.first()
        try {
            repository.setSmartDrivoFilterSettings(current.copy(
                exclusiveSmartFilterMode = ExclusiveSmartFilterMode.KM_EARNINGS,
                kmEarningsSets = listOf(KmEarningsSet("incomplete", true))
            ))
            fail("An enabled incomplete KM Earnings set must not be saved.")
        } catch (_: IllegalArgumentException) { }
    }
}
