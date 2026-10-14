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
        assertTrue(main.contains("delay(1800)"))
    }
}
