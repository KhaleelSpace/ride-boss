package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DynamicFilterRule
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.network.model.UserSettingsBackupDto
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import com.example.ui.components.stackDynamicFilterActions
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DynamicFilterMasterToggleTest {
    private val normalA = DynamicFilterRule("normal-a", enabled = true,
        minimumRupees = 110f, maxPickupKm = 1f, maxDropKm = 8f)
    private val normalB = DynamicFilterRule("normal-b", enabled = false,
        minimumRupees = 70f, maxPickupKm = 0.6f, maxDropKm = 2f)
    private val extraA = DynamicFilterRule("extra-a", enabled = true,
        minimumRupees = 20f, maxPickupKm = 1f, maxDropKm = 8f)
    private val extraB = DynamicFilterRule("extra-b", enabled = false,
        minimumRupees = 5f, maxPickupKm = 0.6f, maxDropKm = 2f)
    private val ride = RideRuleInput(
        platform = RidePlatform.RAPIDO, fareInRupees = 120f,
        pickupDistanceKm = 0.5f, dropDistanceKm = 3f,
        pickupArea = "Start", dropArea = "End", extraAmountInRupees = 25f
    )

    @Test fun newMasterTogglesDefaultOnForExistingUsers() {
        val config = RideFilterConfig()
        assertTrue(config.multipleFiltersMasterEnabled)
        assertTrue(config.extraFiltersMasterEnabled)
        assertTrue(UserSettingsBackupDto().multipleFiltersMasterEnabled)
        assertTrue(UserSettingsBackupDto().extraFiltersMasterEnabled)
    }

    @Test fun multipleMasterOffIgnoresOnlyNormalCandidatesAndOnRestoresAllOriginalSwitches() {
        val config = RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = listOf(normalA, normalB),
            extraAmountFilters = emptyList()
        )
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(ride, config).decision)
        val paused = config.copy(multipleFiltersMasterEnabled = false)
        assertEquals(RuleDecision.IGNORE, RideRuleEngine().evaluateRide(ride, paused).decision)
        assertEquals(listOf(normalA, normalB), paused.effectiveNormalFilters())
        assertEquals(listOf(true, false), paused.effectiveNormalFilters().map { it.enabled })
        assertEquals(listOf("normal-a", "normal-b"), paused.effectiveNormalFilters().map { it.id })
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(
            ride, paused.copy(multipleFiltersMasterEnabled = true)).decision)
    }

    @Test fun extraMasterOffIgnoresOnlyExtraCandidatesAndOnRestoresOriginalSwitches() {
        val config = RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = emptyList(),
            extraAmountFilters = listOf(extraA, extraB)
        )
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(ride, config).decision)
        val paused = config.copy(extraFiltersMasterEnabled = false)
        assertEquals(RuleDecision.IGNORE, RideRuleEngine().evaluateRide(ride, paused).decision)
        assertEquals(listOf(extraA, extraB), paused.extraAmountFilters)
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(
            ride, paused.copy(extraFiltersMasterEnabled = true)).decision)
    }

    @Test fun normalAndExtraMasterStatesAreIndependentAndMainFilterKeepsWorking() {
        val config = RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = listOf(normalA, normalB),
            extraAmountFilters = listOf(extraA, extraB)
        )
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(
            ride, config.copy(multipleFiltersMasterEnabled = false)).decision)
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(
            ride, config.copy(extraFiltersMasterEnabled = false)).decision)
        assertEquals(RuleDecision.IGNORE, RideRuleEngine().evaluateRide(
            ride, config.copy(multipleFiltersMasterEnabled = false,
                extraFiltersMasterEnabled = false)).decision)
        val mainOnly = config.copy(isMainFilterEnabled = true,
            multipleFiltersMasterEnabled = false, extraFiltersMasterEnabled = false)
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(
            ride.copy(fareInRupees = 100f, pickupDistanceKm = 0.5f, dropDistanceKm = 3f),
            mainOnly).decision)
    }

    @Test fun masterOffOnNeverResetsValuesOrderingOrIndividualEnableStates() {
        val before = RideFilterConfig(
            additionalNormalFilters = listOf(normalB, normalA),
            extraAmountFilters = listOf(extraB, extraA)
        )
        val paused = before.copy(multipleFiltersMasterEnabled = false,
            extraFiltersMasterEnabled = false)
        val resumed = paused.copy(multipleFiltersMasterEnabled = true,
            extraFiltersMasterEnabled = true)
        assertEquals(before.additionalNormalFilters, resumed.additionalNormalFilters)
        assertEquals(before.extraAmountFilters, resumed.extraAmountFilters)
        assertEquals(before.fareFilterConfig, resumed.fareFilterConfig)
        assertEquals(before.distanceFilterConfig, resumed.distanceFilterConfig)
        assertEquals(before.isMainFilterEnabled, resumed.isMainFilterEnabled)
    }

    @Test fun masterStatesSurvivePreferenceReloadAndCloudBackupRestore() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        repo.updateFilterConfig(
            RideFilterConfig(isMainFilterEnabled = true,
                additionalNormalFilters = listOf(normalA, normalB),
                extraAmountFilters = listOf(extraA, extraB),
                multipleFiltersMasterEnabled = false, extraFiltersMasterEnabled = false)
        )
        val loaded = RidePreferencesRepository(context).filterConfig.first()
        assertFalse(loaded.multipleFiltersMasterEnabled)
        assertFalse(loaded.extraFiltersMasterEnabled)
        assertEquals(listOf(normalA, normalB), loaded.additionalNormalFilters)
        assertEquals(listOf(extraA, extraB), loaded.extraAmountFilters)

        val backup = repo.createBackupSnapshot()
        assertFalse(backup.multipleFiltersMasterEnabled)
        assertFalse(backup.extraFiltersMasterEnabled)
        repo.restoreBackupSnapshot(UserSettingsBackupDto())
        repo.restoreBackupSnapshot(backup)
        val restored = RidePreferencesRepository(context).filterConfig.first()
        assertFalse(restored.multipleFiltersMasterEnabled)
        assertFalse(restored.extraFiltersMasterEnabled)
        assertEquals(listOf(normalA, normalB), restored.additionalNormalFilters)
        assertEquals(listOf(extraA, extraB), restored.extraAmountFilters)
    }

    @Test fun oldBackupWithoutMasterKeysRestoresBothMastersOn() = runBlocking {
        val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
            .adapter(UserSettingsBackupDto::class.java)
        val oldBackup = adapter.fromJson("""{"mainFilterEnabled":true}""")
            ?: error("Could not parse old backup")
        assertTrue(oldBackup.multipleFiltersMasterEnabled)
        assertTrue(oldBackup.extraFiltersMasterEnabled)
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = RidePreferencesRepository(context)
        repo.restoreBackupSnapshot(oldBackup)
        val restored = repo.filterConfig.first()
        assertTrue(restored.multipleFiltersMasterEnabled)
        assertTrue(restored.extraFiltersMasterEnabled)
    }

    @Test fun actionsStackAt360dpAndAtLargerFontScaleWithoutShorteningLabels() {
        assertTrue(stackDynamicFilterActions(360f, 1f))
        assertTrue(stackDynamicFilterActions(320f, 1.15f))
        assertTrue(stackDynamicFilterActions(600f, 1.3f))
        assertFalse(stackDynamicFilterActions(600f, 1f))
    }
}
