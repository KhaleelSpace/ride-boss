package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DirectFilterToggle
import com.example.model.DynamicFilterRule
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import com.example.ui.components.stackDynamicFilterActions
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
    private fun normal(n: Int) = DynamicFilterRule("normal-$n", enabled = n % 2 == 0,
        minimumRupees = (60 + n).toFloat(), maxPickupKm = 1f, maxDropKm = 8f)
    private fun extra(n: Int) = DynamicFilterRule("extra-$n", enabled = n % 2 == 0,
        minimumRupees = n.toFloat(), maxPickupKm = 1f, maxDropKm = 8f)

    private fun repository() = RidePreferencesRepository(
        ApplicationProvider.getApplicationContext<Context>())

    private suspend fun seeded(repo: RidePreferencesRepository) {
        repo.updateFilterConfig(RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = (1..20).map(::normal),
            extraAmountFilters = (1..20).map(::extra)))
    }

    @Test fun tenMultipleFiltersPersistThroughBackupAndTheTenthRuleCanQualify() = runBlocking {
        val repo = repository()
        val tenRules = (1..10).map { index ->
            DynamicFilterRule(
                id = "ten-normal-$index",
                enabled = index == 10,
                minimumRupees = if (index == 10) 100f else 200f + index,
                maxPickupKm = 0.6f,
                maxDropKm = 5f
            )
        }
        repo.updateFilterConfig(RideFilterConfig(
            isMainFilterEnabled = false,
            additionalNormalFilters = tenRules
        ))
        assertEquals(tenRules, repo.filterConfig.first().effectiveNormalFilters())

        val backup = repo.createBackupSnapshot()
        repo.restoreBackupSnapshot(backup)
        val restored = repository().filterConfig.first()
        assertEquals(10, restored.effectiveNormalFilters().size)
        assertEquals(tenRules, restored.effectiveNormalFilters())

        val ride = RideRuleInput(
            RidePlatform.RAPIDO,
            fareInRupees = 150f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Abids",
            dropDistanceKm = 4f,
            dropArea = "Koti"
        )
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(ride, restored).decision)
    }

    @Test fun multipleAllOnUpdatesEveryExistingIndividualSwitch() = runBlocking {
        val repo = repository()
        seeded(repo)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, true)
        val updated = repo.filterConfig.first()
        assertEquals(20, updated.effectiveNormalFilters().count { it.enabled })
        assertTrue(updated.multipleFiltersMasterEnabled)
        assertEquals((1..20).map { "normal-$it" }, updated.effectiveNormalFilters().map { it.id })
        assertEquals((1..20).map(::normal).map { it.minimumRupees },
            updated.effectiveNormalFilters().map { it.minimumRupees })
    }

    @Test fun multipleAllOffDisablesEverySwitchAndPersistsAfterRepositoryReload() = runBlocking {
        val repo = repository()
        seeded(repo)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, false)
        val updated = repository().filterConfig.first()
        assertEquals(0, updated.effectiveNormalFilters().count { it.enabled })
        assertFalse(updated.multipleFiltersMasterEnabled)
        assertEquals(20, updated.effectiveNormalFilters().size)
    }

    @Test fun extraAllOnUpdatesAllSwitchesWithoutChangingNormalRules() = runBlocking {
        val repo = repository()
        seeded(repo)
        val initialNormal = repo.filterConfig.first().effectiveNormalFilters()
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, true)
        val updated = repo.filterConfig.first()
        assertEquals(20, updated.extraAmountFilters.count { it.enabled })
        assertTrue(updated.extraFiltersMasterEnabled)
        assertEquals(initialNormal, updated.effectiveNormalFilters())
        assertEquals((1..20).map(::extra).map { it.maxDropKm },
            updated.extraAmountFilters.map { it.maxDropKm })
    }

    @Test fun extraAllOffDisablesEverySwitchAndPersistsAfterRepositoryReload() = runBlocking {
        val repo = repository()
        seeded(repo)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, false)
        val updated = repository().filterConfig.first()
        assertEquals(0, updated.extraAmountFilters.count { it.enabled })
        assertFalse(updated.extraFiltersMasterEnabled)
        assertEquals(20, updated.extraAmountFilters.size)
    }

    @Test fun mixedIndividualRulesTurnMasterVisuallyOffButStillParticipateInOr() = runBlocking {
        val repo = repository()
        seeded(repo)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, true)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, true)
        val all = repo.filterConfig.first()
        repo.setDirectDynamicRules(false, all.effectiveNormalFilters().mapIndexed { idx, it ->
            if (idx == 0) it.copy(enabled = false) else it
        })
        repo.setDirectDynamicRules(true, all.extraAmountFilters.mapIndexed { idx, it ->
            if (idx == 0) it.copy(enabled = false) else it
        })
        val mixed = repository().filterConfig.first()
        assertFalse(mixed.multipleFiltersMasterEnabled)
        assertFalse(mixed.extraFiltersMasterEnabled)
        assertEquals(19, mixed.effectiveNormalFilters().count { it.enabled })
        assertEquals(19, mixed.extraAmountFilters.count { it.enabled })

        val ride = RideRuleInput(RidePlatform.RAPIDO, fareInRupees = 100f,
            pickupDistanceKm = 0.5f, pickupArea = "Abids",
            dropDistanceKm = 3f, dropArea = "Koti", extraAmountInRupees = 25f)
        // Normal candidate #2 is ON and passes despite master appearing OFF.
        assertEquals(RuleDecision.ACCEPT, RideRuleEngine().evaluateRide(ride, mixed).decision)
    }

    @Test fun bulkOnOffChangesOnlyEnablementAndNotCriteriaOrOrdering() = runBlocking {
        val repo = repository()
        seeded(repo)
        val before = repo.filterConfig.first()
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, false)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, false)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, true)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, true)
        val after = repository().filterConfig.first()
        assertEquals(before.effectiveNormalFilters().map { it.copy(enabled = true) },
            after.effectiveNormalFilters())
        assertEquals(before.extraAmountFilters.map { it.copy(enabled = true) },
            after.extraAmountFilters)
    }

    @Test fun disabledNormalFiltersDoNotPassAndLegacyExtraRulesAreIgnored() = runBlocking {
        val repo = repository()
        seeded(repo)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, false)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, true)
        val config = repository().filterConfig.first()
        val ride = RideRuleInput(RidePlatform.RAPIDO, fareInRupees = 80f,
            pickupDistanceKm = 0.5f, pickupArea = "Abids", dropDistanceKm = 3f,
            dropArea = "Koti", extraAmountInRupees = 25f)
        assertEquals(RuleDecision.IGNORE, RideRuleEngine().evaluateRide(ride, config).decision)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, false)
        assertEquals(RuleDecision.IGNORE,
            RideRuleEngine().evaluateRide(ride, repo.filterConfig.first()).decision)
    }

    @Test fun backupRestoreUsesSavedIndividualStatesNotLegacyPausedMaster() = runBlocking {
        val repo = repository()
        seeded(repo)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, false)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, true)
        val snapshot = repo.createBackupSnapshot()
        repo.restoreBackupSnapshot(snapshot)
        val reloaded = repository().filterConfig.first()
        assertFalse(reloaded.multipleFiltersMasterEnabled)
        assertTrue(reloaded.extraFiltersMasterEnabled)
        assertEquals(0, reloaded.effectiveNormalFilters().count { it.enabled })
        assertEquals(20, reloaded.extraAmountFilters.count { it.enabled })
    }

    @Test fun actionsStackAt360dpAndLargerFontScaleWithoutShorteningLabels() {
        assertTrue(stackDynamicFilterActions(360f, 1f))
        assertTrue(stackDynamicFilterActions(320f, 1.15f))
        assertTrue(stackDynamicFilterActions(600f, 1.3f))
        assertFalse(stackDynamicFilterActions(600f, 1f))
    }
    @Test fun bulkMasterHelperTextExplainsActualIndividualChanges() {
        val file = listOf(
            java.io.File("src/main/java/com/example/ui/components/DynamicFilterSection.kt"),
            java.io.File("app/src/main/java/com/example/ui/components/DynamicFilterSection.kt")
        ).first { it.isFile }
        val source = file.readText()
        assertTrue(source.contains("Turn all Multiple Filters ON or OFF."))
        assertTrue(source.contains("val enabledCount = rules.count { it.enabled }"))
        assertTrue(source.contains("\$enabledCount active"))
        assertFalse(source.contains("Pause/resume all additional filters"))
        assertFalse(source.contains("Pause/resume all Extra filters"))
    }

}
