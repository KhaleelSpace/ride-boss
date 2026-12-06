package com.example

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Static UI regression guards for the small direct-save controls refactor. */
class DirectSaveUiContractsTest {
    private fun source(file: String): String {
        val relative = "src/main/java/com/example/$file"
        return listOf(File(relative), File("app/$relative"))
            .firstOrNull { it.isFile }?.readText()
            ?: error("Cannot find Android source: $file")
    }

    @Test fun manualFilterSaveButtonsAreRemovedAndComplexAreaSavesRemain() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val areas = source("ui/screens/areas/AreasScreen.kt")
        assertFalse(home.contains("SAVE MAIN FILTER"))
        assertFalse(filters.contains("SAVE RIDE ACTIONS"))
        assertFalse(dynamic.contains("SAVE FILTERS"))
        assertFalse(dynamic.contains("SAVE EXTRA FILTERS"))
        assertTrue(dynamic.contains("ADD FILTER RULE"))
        assertTrue(dynamic.contains("ADD EXTRA FILTER"))
        assertTrue(areas.contains("Save Group"))
    }

    @Test fun bothDynamicSectionsStayCollapsedAndRenderFeedbackAboveNavigation() {
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        assertTrue(dynamic.contains("var expanded by remember { mutableStateOf(false) }"))
        assertFalse(dynamic.contains("mutableStateOf(!extra)"))
        assertTrue(main.contains("snackbarHost = {"))
        assertTrue(main.contains("SnackbarHost(hostState = actionSnackbarHost)"))
        assertTrue(main.contains("NavigationBar("))
        assertTrue(main.contains("AREAS_VALIDATION_NOTICE_MS"))
        assertTrue(main.contains("1_800L"))
    }
    @Test fun filterAndAreaConfirmationsHaveOneInAppSnackbarConsumer() {
        val navigation = source("ui/navigation/RideBossNavGraph.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val settings = source("ui/screens/settings/AdminSettingsScreen.kt")
        // The internal uiToastEvent name is fine: UI feedback must not use system Toast.
        assertFalse(navigation.contains("filtersViewModel.uiToastEvent.collectLatest"))
        assertFalse(navigation.contains("areasViewModel.uiToastEvent.collectLatest"))
        assertTrue(main.contains("filtersViewModel.uiToastEvent.collect"))
        assertTrue(main.contains("areasViewModel.uiToastEvent.collect"))
        assertTrue(main.contains("Snackbar(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))"))
        // Admin controls now live on Home, where the shared MainScreen snackbar consumes their feedback.
        assertFalse(settings.contains("SharedFlow<String>?"))
        assertFalse(settings.contains("delay(1800)"))
        assertTrue(main.contains(".padding(horizontal = 12.dp, vertical = 8.dp)"))
        assertTrue(main.contains("AREAS_VALIDATION_NOTICE_MS"))
        assertTrue(main.contains("1_800L"))
    }

    @Test fun dynamicNumericDraftsFlushAndSuccessFollowsVerifiedPersistence() {
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val viewModel = source("viewmodel/FiltersViewModel.kt")
        val sync = source("repository/UserDataSyncRepository.kt")
        // Numeric drafts must be committed on idle, leaving focus, or app background.
        assertTrue(dynamic.contains("delay(600)"))
        assertTrue(dynamic.contains("Lifecycle.Event.ON_STOP"))
        assertTrue(dynamic.contains("if (hadFocus && !state.isFocused) currentOnCommit()"))
        assertTrue(dynamic.contains("if (hadFocus) currentOnCommit()"))
        // No success confirmation for a stale/no-op dynamic merge.
        assertTrue(viewModel.contains("if (updated == saved) return@commit false"))
        assertTrue(viewModel.contains("preferencesRepository.setDirectDynamicRules(extra, updated)"))
        assertTrue(viewModel.contains("check(persisted == updated)"))
        val mutexStart = viewModel.indexOf("val result = commitMutex.withLock")
        val mutexEnd = viewModel.indexOf("if (result.second != null)", mutexStart)
        assertTrue(mutexStart >= 0 && mutexEnd > mutexStart)
        assertFalse(viewModel.substring(mutexStart, mutexEnd).contains("_uiToastEvent.emit"))
        // Foreground sync must detect account-owner changes and concurrent local edits
        // while the remote snapshot is being fetched before applying that snapshot.
        assertTrue(sync.contains("val localOwner = syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null)"))
        assertTrue(sync.contains("val localRevisionBeforeFetch = syncPrefs.getLong(KEY_LOCAL_REVISION, 0L)"))
        assertTrue(sync.contains("syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != localOwner"))
        assertTrue(sync.contains("syncPrefs.getLong(KEY_LOCAL_REVISION, 0L) != localRevisionBeforeFetch"))
    }

}
