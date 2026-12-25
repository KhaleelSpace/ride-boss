package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DirectFilterToggle
import com.example.network.model.UserSettingsBackupDto
import com.example.repository.RidePreferencesRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EtaFilterPersistenceTest {

    private fun freshRepository(): RidePreferencesRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return RidePreferencesRepository(context).also { repository ->
            runBlocking { repository.resetUserScopedSettingsToDefaults() }
        }
    }

    @Test
    fun etaFilterDefaultsOffWithNoConfiguredLimits() = runBlocking {
        val config = freshRepository().filterConfig.first()

        assertFalse(config.isEtaFilterEnabled)
        assertNull(config.maxPickupEtaMinutes)
        assertNull(config.maxDropEtaMinutes)
        assertNull(config.maxTotalRideEtaMinutes)
    }

    @Test
    fun etaSettingsPersistAndRoundTripThroughAccountBackup() = runBlocking {
        val repository = freshRepository()

        repository.setEtaFilterSettings(
            enabled = true,
            pickupMinutes = 5,
            dropMinutes = 9,
            totalMinutes = 14
        )

        val saved = repository.filterConfig.first()
        assertTrue(saved.isEtaFilterEnabled)
        assertEquals(5, saved.maxPickupEtaMinutes)
        assertEquals(9, saved.maxDropEtaMinutes)
        assertEquals(14, saved.maxTotalRideEtaMinutes)

        val snapshot = repository.createBackupSnapshot()
        assertTrue(snapshot.etaFilterEnabled)
        assertEquals(5, snapshot.maxPickupEtaMinutes)
        assertEquals(9, snapshot.maxDropEtaMinutes)
        assertEquals(14, snapshot.maxTotalRideEtaMinutes)

        repository.setEtaFilterSettings(false, null, null, null)
        repository.restoreBackupSnapshot(snapshot)

        val restored = repository.filterConfig.first()
        assertTrue(restored.isEtaFilterEnabled)
        assertEquals(5, restored.maxPickupEtaMinutes)
        assertEquals(9, restored.maxDropEtaMinutes)
        assertEquals(14, restored.maxTotalRideEtaMinutes)
    }

    @Test
    fun etaOnlyWriteDoesNotChangeExistingFilterOrAreaMasterSettings() = runBlocking {
        val repository = freshRepository()

        repository.setDirectToggle(DirectFilterToggle.AUTO_REJECT, true)
        repository.setDirectToggle(DirectFilterToggle.BAD_RIDE_ALERT, true)
        repository.setDirectToggle(DirectFilterToggle.GO_TO_MASTER, false)
        repository.setDirectToggle(DirectFilterToggle.NO_GO_MASTER, true)

        val before = repository.filterConfig.first()

        repository.setEtaFilterSettings(
            enabled = true,
            pickupMinutes = 7,
            dropMinutes = null,
            totalMinutes = null
        )

        val after = repository.filterConfig.first()

        assertTrue(after.isEtaFilterEnabled)
        assertEquals(7, after.maxPickupEtaMinutes)
        assertNull(after.maxDropEtaMinutes)
        assertNull(after.maxTotalRideEtaMinutes)

        assertEquals(before.fareFilterConfig, after.fareFilterConfig)
        assertEquals(before.distanceFilterConfig, after.distanceFilterConfig)
        assertEquals(before.isMainFilterEnabled, after.isMainFilterEnabled)
        assertEquals(before.effectiveNormalFilters(), after.effectiveNormalFilters())
        assertEquals(before.extraAmountFilters, after.extraAmountFilters)

        assertTrue(after.isAutoDeclineBadRidesEnabled)
        assertTrue(after.isAutoRejectBadOrdersEnabled)
        assertFalse(after.goToGroupsMasterEnabled)
        assertTrue(after.noGoGroupsMasterEnabled)
    }

    @Test
    fun olderBackupPayloadDefaultsEtaFilterOffAndUnconfigured() {
        val adapter = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
            .adapter(UserSettingsBackupDto::class.java)

        val legacy = adapter.fromJson("""{"mainFilterEnabled":true}""")!!

        assertFalse(legacy.etaFilterEnabled)
        assertNull(legacy.maxPickupEtaMinutes)
        assertNull(legacy.maxDropEtaMinutes)
        assertNull(legacy.maxTotalRideEtaMinutes)
    }
}