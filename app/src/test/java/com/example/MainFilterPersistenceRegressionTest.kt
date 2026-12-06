package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
import com.example.repository.RidePreferencesRepository
import com.example.ui.components.isCompletedMainFilterNumberDraft
import com.example.viewmodel.persistedDirectNumeric
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Main Filter writes, verified values and Home numeric-input contracts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainFilterPersistenceRegressionTest {
    private fun repository(): RidePreferencesRepository =
        RidePreferencesRepository(ApplicationProvider.getApplicationContext<Context>())

    @Test fun mainFare78To80PersistsAcrossRepositoryRecreation() = runBlocking {
        val repo = repository()
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 78f)
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 80f)
        assertEquals(80f, persistedDirectNumeric(repository().filterConfig.first(), DirectNumericField.MAIN_FARE))
    }

    @Test fun mainPickupPointSevenToPointEightPersistsAcrossRecreation() = runBlocking {
        val repo = repository()
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.7f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.8f)
        assertEquals(0.8f, persistedDirectNumeric(repository().filterConfig.first(), DirectNumericField.MAIN_PICKUP))
    }

    @Test fun mainDropThreePointFiveToFourPersistsAcrossRecreation() = runBlocking {
        val repo = repository()
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 3.5f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 4f)
        assertEquals(4f, persistedDirectNumeric(repository().filterConfig.first(), DirectNumericField.MAIN_DROP))
    }

    @Test fun rapidSequentialEditsKeepLastCommittedMainValue() = runBlocking {
        val repo = repository()
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 78f)
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 79f)
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 80f)
        assertEquals(80f, repository().filterConfig.first().fareFilterConfig.minFareRupees)
    }

    @Test fun completedDecimalDraftValidationRejectsTemporaryText() {
        listOf("", ".", "0.", "1..2", "  ").forEach {
            assertFalse("Invalid draft should not auto-save: '$it'", isCompletedMainFilterNumberDraft(it))
        }
        listOf("78", "80", "0.7", "0.8", "3.5", "4.0").forEach {
            assertTrue("Valid completed draft should save: '$it'", isCompletedMainFilterNumberDraft(it))
        }
    }

    @Test fun numericVerificationIdentifiesCorrectFieldAndRejectsMismatchedValue() = runBlocking {
        val repo = repository()
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 80f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.8f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 4f)
        repo.setDirectNumeric(DirectNumericField.QUICK_PICKUP, 1.3f)
        val saved = repository().filterConfig.first()
        assertEquals(80f, persistedDirectNumeric(saved, DirectNumericField.MAIN_FARE))
        assertEquals(0.8f, persistedDirectNumeric(saved, DirectNumericField.MAIN_PICKUP))
        assertEquals(4f, persistedDirectNumeric(saved, DirectNumericField.MAIN_DROP))
        assertEquals(1.3f, persistedDirectNumeric(saved, DirectNumericField.QUICK_PICKUP))
        assertFalse(persistedDirectNumeric(saved, DirectNumericField.MAIN_PICKUP) == 0.7f)
    }

    @Test fun duplicateMainCriteriaStillBlocked() {
        val before = DynamicFilterRule("main-filter", true, 78f, 0.7f, 3.5f)
        val after = before.copy(minimumRupees = 80f)
        val filter2 = DynamicFilterRule("filter-two", true, 80f, 0.7f, 3.5f)
        assertTrue(DynamicFilterRules.mainEditIntroducesDuplicate(before, after, listOf(filter2)))
        assertFalse(DynamicFilterRules.mainEditIntroducesDuplicate(before, before, listOf(filter2)))
    }

    @Test fun mainSwitchOffAndBackOnDoesNotChangeNumericValues() = runBlocking {
        val repo = repository()
        repo.setDirectNumeric(DirectNumericField.MAIN_FARE, 80f)
        repo.setDirectNumeric(DirectNumericField.MAIN_PICKUP, 0.8f)
        repo.setDirectNumeric(DirectNumericField.MAIN_DROP, 4f)
        repo.setDirectToggle(DirectFilterToggle.MAIN, false)
        assertFalse(repo.filterConfig.first().isMainFilterEnabled)
        repo.setDirectToggle(DirectFilterToggle.MAIN, true)
        val saved = repository().filterConfig.first()
        assertTrue(saved.isMainFilterEnabled)
        assertEquals(80f, saved.fareFilterConfig.minFareRupees)
        assertEquals(0.8f, saved.distanceFilterConfig.maxPickupDistanceKm)
        assertEquals(4f, saved.distanceFilterConfig.maxDropDistanceKm)
    }

    @Test fun mainInputDebounceFocusLifecycleDisposalAndLatestDraftContracts() {
        val common = source("ui/components/CommonComponents.kt")
        val home = source("ui/screens/home/HomeScreen.kt")
        assertTrue(common.contains("LaunchedEffect(value, hadFocus)"))
        assertTrue(common.contains("delay(600)"))
        assertTrue(common.contains("if (hadFocus && !state.isFocused) commitCompletedDraft()"))
        assertTrue(common.contains("Lifecycle.Event.ON_STOP && hadFocus"))
        assertTrue(common.contains("onDispose {"))
        assertTrue(common.contains("if (hadFocus) commitCompletedDraft()"))
        assertTrue(common.contains("isCompletedMainFilterNumberDraft(currentValue.value)"))
        assertTrue(home.contains("var mainFareEdited by remember"))
        assertTrue(home.contains("var mainPickupEdited by remember"))
        assertTrue(home.contains("var mainDropEdited by remember"))
        assertFalse(home.contains("remember(config.fareFilterConfig.minFareRupees)"))
        assertFalse(home.contains("remember(config.distanceFilterConfig.maxPickupDistanceKm)"))
        assertTrue(home.contains("onMinFareChange = { mainMinFare = it; mainFareEdited = true }"))
        assertTrue(home.contains("onMaxPickupChange = { mainMaxPickup = it; mainPickupEdited = true }"))
        assertTrue(home.contains("onMaxDropChange = { mainMaxDrop = it; mainDropEdited = true }"))
    }

    @Test fun verifiedOnlySuccessSnackbarAndNoOpSaveContracts() {
        val vm = source("viewmodel/FiltersViewModel.kt")
        val numeric = vm.substringAfter("fun setDirectNumeric(")
            .substringBefore("fun setDirectDynamicRules(")
        assertTrue(numeric.contains("if (persistedDirectNumeric(current, field) == value) return@commit false"))
        assertTrue(numeric.contains("preferencesRepository.setDirectNumeric(field, value)"))
        assertTrue(numeric.contains("val persisted = preferencesRepository.filterConfig.first()"))
        assertTrue(numeric.contains("if (persistedDirectNumeric(persisted, field) != value)"))
        assertTrue(numeric.contains("Filter save was not confirmed. Please retry."))
        assertTrue(numeric.contains("DynamicFilterRules.mainEditIntroducesDuplicate"))
        assertTrue(vm.contains("} else if (result.first) {"))
        assertTrue(vm.contains("_uiToastEvent.emit(message)"))
    }

    @Test fun existingMultipleExtraAndGoToStateFlowContractsUnchanged() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val areas = source("ui/screens/areas/AreasScreen.kt")
        assertTrue(home.contains("DynamicFilterSection("))
        assertTrue(home.contains("onPersistDynamic(false, updated, message, before)"))
        assertTrue(main.contains("val filterConfig by filtersViewModel.filterConfig.collectAsState()"))
        assertTrue(main.contains("AreasScreen(") && main.contains("filterConfig = filterConfig,"))
        assertTrue(areas.contains("goToNormalFilterSummaries(filterConfig)"))
        assertTrue(areas.contains("minFare = config.fareFilterConfig.minFareRupees"))
        assertTrue(areas.contains("maxPickupKm = config.distanceFilterConfig.maxPickupDistanceKm"))
        assertTrue(areas.contains("maxDropKm = config.distanceFilterConfig.maxDropDistanceKm"))
    }

    @Test
    fun quietModeAndRecentAppsPrivacyPersistSeparatelyFromSoundAlerts() = runBlocking {
        val repo = repository()
        repo.setSoundAlertsEnabled(true)
        repo.setQuietModeEnabled(false)
        repo.setHideRecentsPreviewEnabled(false)

        repo.setQuietModeEnabled(true)
        repo.setHideRecentsPreviewEnabled(true)

        val restored = repository()
        assertTrue(restored.soundAlertsEnabled.first())
        assertTrue(restored.quietModeEnabled.first())
        assertTrue(restored.hideRecentsPreviewEnabled.first())

        restored.setQuietModeEnabled(false)
        restored.setHideRecentsPreviewEnabled(false)
        assertTrue(restored.soundAlertsEnabled.first())
    }

    private fun source(relative: String): String {
        val path = "src/main/java/com/example/$relative"
        return listOf(File(path), File("app/$path")).first { it.isFile }.readText()
    }
}
