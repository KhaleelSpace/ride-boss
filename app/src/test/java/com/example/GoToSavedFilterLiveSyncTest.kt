package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DynamicFilterRule
import com.example.repository.RidePreferencesRepository
import com.example.ui.screens.areas.goToMultipleFiltersMasterStatus
import com.example.ui.screens.areas.goToNormalFilterSummaries
import com.example.ui.screens.areas.goToExtraFilterSummaries
import com.example.ui.screens.areas.goToExtraFiltersMasterStatus
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** GO TO reads authoritative Ride Preferences; there is no independent Area filter snapshot. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoToSavedFilterLiveSyncTest {
    private fun repository(): RidePreferencesRepository =
        RidePreferencesRepository(ApplicationProvider.getApplicationContext<Context>())

    private val filter2 = DynamicFilterRule(
        id = "goto-live-filter-2",
        enabled = true,
        minimumRupees = 100f,
        maxPickupKm = 0.8f,
        maxDropKm = 5.5f
    )

    @Test fun savedMainSettingsAreImmediatelyReadByGoToWithoutReopening() = runBlocking {
        val repo = repository()
        repo.setDirectToggle(DirectFilterToggle.MAIN, false)
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 96f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.7f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 5.5f)
        val main = goToNormalFilterSummaries(repo.filterConfig.first()).first()
        assertFalse(main.enabled)
        assertEquals(96f, main.minFare)
        assertEquals(0.7f, main.maxPickupKm)
        assertEquals(5.5f, main.maxDropKm)
        repo.setDirectToggle(DirectFilterToggle.MAIN, true)
        assertTrue(goToNormalFilterSummaries(repo.filterConfig.first()).first().enabled)
    }

    @Test fun mainFarePickupDropSavesEmitLiveGoToSummaryWithoutReopenOrRefresh() = runBlocking {
        val repo = repository()
        repo.setDirectToggle(DirectFilterToggle.MAIN, true)
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 78f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.7f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 3.5f)
        val initial = goToNormalFilterSummaries(repo.filterConfig.first()).first()
        assertEquals(78f, initial.minFare)
        assertEquals(0.7f, initial.maxPickupKm)
        assertEquals(3.5f, initial.maxDropKm)
        // Continuous subscription models an already visible GO TO USE FILTER SETTINGS.
        val observer = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5000) {
                repo.filterConfig.map(::goToNormalFilterSummaries).first { summaries ->
                    summaries.first().let {
                        it.enabled && it.minFare == 80f &&
                            it.maxPickupKm == 0.8f && it.maxDropKm == 4f
                    }
                }
            }
        }
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 80f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.8f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 4f)
        val observed = observer.await().first()
        assertEquals("Main Filter", observed.name)
        assertTrue(observed.enabled)
        assertEquals(80f, observed.minFare)
        assertEquals(0.8f, observed.maxPickupKm)
        assertEquals(4f, observed.maxDropKm)
        // A new repository reads the same authoritative committed DataStore values.
        val reopened = goToNormalFilterSummaries(repository().filterConfig.first()).first()
        assertEquals(observed, reopened)
    }

    @Test fun mainSwitchChangeStreamsIntoGoToWithoutChangingSavedNumbers() = runBlocking {
        val repo = repository()
        repo.setDirectToggle(DirectFilterToggle.MAIN, true)
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 80f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.8f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 4f)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5000) {
                repo.filterConfig.map(::goToNormalFilterSummaries)
                    .first { !it.first().enabled }
            }
        }
        repo.setDirectToggle(DirectFilterToggle.MAIN, false)
        val disabled = waiting.await().first()
        assertFalse(disabled.enabled)
        assertEquals(80f, disabled.minFare)
        assertEquals(0.8f, disabled.maxPickupKm)
        assertEquals(4f, disabled.maxDropKm)
        repo.setDirectToggle(DirectFilterToggle.MAIN, true)
        assertTrue(goToNormalFilterSummaries(repo.filterConfig.first()).first().enabled)
    }

    @Test fun extraValuesAndSwitchesFlowLiveToGoToWhileDialogIsOpen() = runBlocking {
        val repo = repository()
        val extra = DynamicFilterRule("extra-live", true, 40f, 0.7f, 5.5f)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, true)
        repo.setDirectDynamicRules(true, listOf(extra))
        assertEquals(40f, goToExtraFilterSummaries(repo.filterConfig.first()).single().minExtra)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5000) {
                repo.filterConfig.map(::goToExtraFilterSummaries).first {
                    it.singleOrNull()?.minExtra == 45f && it.single().enabled
                }
            }
        }
        repo.setDirectDynamicRules(true, listOf(extra.copy(minimumRupees = 45f)))
        assertEquals(45f, waiting.await().single().minExtra)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, false)
        val paused = repo.filterConfig.first()
        assertEquals("All Extra Filters · OFF (paused)", goToExtraFiltersMasterStatus(paused))
        assertTrue(goToExtraFilterSummaries(paused).single().enabled)
        repo.setDirectToggle(DirectFilterToggle.EXTRA_MASTER, true)
        assertEquals("All Extra Filters · ON", goToExtraFiltersMasterStatus(repo.filterConfig.first()))
        repo.setDirectDynamicRules(true, listOf(extra.copy(enabled = false, minimumRupees = 45f)))
        assertFalse(goToExtraFilterSummaries(repo.filterConfig.first()).single().enabled)
        assertEquals(45f, goToExtraFilterSummaries(repository().filterConfig.first()).single().minExtra)
    }

    @Test fun goToExtraSummarySharesDataStoreAndHasNoAreaOwnedSaveFields() {
        fun source(relative: String): String {
            val file = "src/main/java/com/example/$relative"
            return listOf(File(file), File("app/$file")).first { it.isFile }.readText()
        }
        val main = source("ui/screens/main/MainScreen.kt")
        val areas = source("ui/screens/areas/AreasScreen.kt")
        assertTrue(main.contains("val filterConfig by filtersViewModel.filterConfig.collectAsState()"))
        assertTrue(areas.contains("val configuredExtraFilters = goToExtraFilterSummaries(filterConfig)"))
        assertTrue(areas.contains("goToExtraFiltersMasterStatus(filterConfig)"))
        assertTrue(areas.contains("go_to_extra_filters_master_status"))
        assertTrue(areas.contains("Min Green +₹ Extra"))
        assertFalse(areas.contains("remember { goToExtraFilterSummaries("))
    }

    @Test fun filter2PointEightToPointSevenIsObservedFromDataStoreWithoutRestart() = runBlocking {
        val repo = repository()
        repo.setDirectDynamicRules(false, listOf(filter2))
        assertEquals(0.8f, goToNormalFilterSummaries(repo.filterConfig.first())[1].maxPickupKm)
        // Keep observing the same authoritative repository while the GO TO UI is open.
        val updated = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5000) {
                repo.filterConfig.map(::goToNormalFilterSummaries).first {
                    it[1].maxPickupKm == 0.7f
                }
            }
        }
        repo.setDirectDynamicRules(false, listOf(filter2.copy(maxPickupKm = 0.7f)))
        val shown = updated.await()[1]
        assertEquals("Filter 2", shown.name)
        assertTrue(shown.enabled)
        assertEquals(100f, shown.minFare)
        assertEquals(0.7f, shown.maxPickupKm)
        assertEquals(5.5f, shown.maxDropKm)
        assertEquals(0.7f, goToNormalFilterSummaries(repository().filterConfig.first())[1].maxPickupKm)
    }

    @Test fun filter2OffIsReadImmediatelyFromSavedNormalRules() = runBlocking {
        val repo = repository()
        repo.setDirectDynamicRules(false, listOf(filter2))
        repo.setDirectDynamicRules(false, listOf(filter2.copy(enabled = false)))
        assertFalse(goToNormalFilterSummaries(repo.filterConfig.first())[1].enabled)
    }

    @Test fun filter2OnIsReadImmediatelyFromSavedNormalRules() = runBlocking {
        val repo = repository()
        repo.setDirectDynamicRules(false, listOf(filter2.copy(enabled = false)))
        repo.setDirectDynamicRules(false, listOf(filter2))
        assertTrue(goToNormalFilterSummaries(repo.filterConfig.first())[1].enabled)
    }

    @Test fun masterPausedActiveLabelsTrackSavedMasterWithoutChangingIndividualSwitches() = runBlocking {
        val repo = repository()
        repo.setDirectDynamicRules(false, listOf(filter2))
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, false)
        val paused = repo.filterConfig.first()
        assertEquals("All Multiple Filters · OFF (paused)", goToMultipleFiltersMasterStatus(paused))
        assertTrue(goToNormalFilterSummaries(paused)[1].enabled)
        repo.setDirectToggle(DirectFilterToggle.MULTIPLE_MASTER, true)
        val active = repo.filterConfig.first()
        assertEquals("All Multiple Filters · ON", goToMultipleFiltersMasterStatus(active))
        assertTrue(goToNormalFilterSummaries(active)[1].enabled)
        assertEquals(filter2, active.effectiveNormalFilters()[0])
    }

    @Test fun addDeleteUndoAndReorderAreImmediatelyReadInGoToOrder() = runBlocking {
        val repo = repository()
        val third = DynamicFilterRule("goto-live-filter-3", false, 145f, 1.1f, 6f)
        repo.setDirectDynamicRules(false, listOf(filter2))
        assertEquals(listOf("Main Filter", "Filter 2"),
            goToNormalFilterSummaries(repo.filterConfig.first()).map { it.name })
        repo.setDirectDynamicRules(false, listOf(filter2, third))
        var summaries = goToNormalFilterSummaries(repo.filterConfig.first())
        assertEquals(listOf("Filter 2", "Filter 3"), summaries.drop(1).map { it.name })
        assertFalse(summaries[2].enabled)
        repo.setDirectDynamicRules(false, listOf(third))
        assertEquals(2, goToNormalFilterSummaries(repo.filterConfig.first()).size)
        // Undo the deletion, then change order without changing saved rule values or enabled flags.
        repo.setDirectDynamicRules(false, listOf(filter2, third))
        repo.setDirectDynamicRules(false, listOf(third, filter2))
        summaries = goToNormalFilterSummaries(repo.filterConfig.first())
        assertEquals(listOf(145f, 100f), summaries.drop(1).map { it.minFare })
        assertEquals(listOf(false, true), summaries.drop(1).map { it.enabled })
    }

    @Test fun goToDialogReopenAndBackgroundForegroundReadLatestPersistedConfig() = runBlocking {
        val repo = repository()
        repo.setDirectDynamicRules(false, listOf(filter2))
        val whenOpened = goToNormalFilterSummaries(repo.filterConfig.first())[1]
        assertEquals(0.8f, whenOpened.maxPickupKm)
        repo.setDirectDynamicRules(false, listOf(filter2.copy(maxPickupKm = 0.7f)))
        // Reconstructing the view/repository (tab reopen, foreground) must not reuse old UI state.
        val afterReopen = goToNormalFilterSummaries(repository().filterConfig.first())[1]
        assertEquals(0.7f, afterReopen.maxPickupKm)
        assertEquals(true, afterReopen.enabled)
    }

    @Test fun mainScreenAndGoToDialogUseOneReactiveConfigWithoutAreaLocalCache() {
        fun source(relative: String): String {
            val path = "src/main/java/com/example/$relative"
            return listOf(File(path), File("app/$path")).first { it.isFile }.readText()
        }
        val main = source("ui/screens/main/MainScreen.kt")
        val areas = source("ui/screens/areas/AreasScreen.kt")
        assertTrue(main.contains("val filterConfig by filtersViewModel.filterConfig.collectAsState()"))
        assertTrue(main.contains("AreasScreen(") && main.contains("filterConfig = filterConfig,"))
        assertTrue(areas.contains("GoToGroupDialog(") &&
            areas.contains("val configuredFilters = goToNormalFilterSummaries(filterConfig)"))
        assertTrue(areas.contains("goToMultipleFiltersMasterStatus(filterConfig)"))
        val dialog = areas.substringAfter("private fun GoToGroupDialog(")
            .substringBefore("private fun NoGoGroupDialog(")
        assertFalse(dialog.contains("remember(filterConfig)"))
        assertFalse(dialog.contains("remember { goToNormalFilterSummaries("))
        assertFalse(dialog.contains("mutableStateOf(filterConfig"))
    }
}
