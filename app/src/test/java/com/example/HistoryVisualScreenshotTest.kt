package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onRoot
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.luminance
import com.example.database.RideHistoryEntity
import com.example.model.WeeklySummaryData
import com.example.model.RideHistoryOutcome
import com.example.ui.screens.history.RideHistoryScreen
import com.example.ui.screens.history.historyOutcomeBackgroundColor
import com.example.ui.screens.history.historyOutcomeForegroundColor
import com.example.ui.theme.RideBossTheme
import com.example.viewmodel.HistoryFilterChip
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class HistoryVisualScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()



    @Test
    fun compactHistoryTabs_wrapAndRemainVisibleInLightMode() {
        composeTestRule.setContent {
            RideBossTheme(darkTheme = false) {
                Box(modifier = Modifier.width(320.dp).height(760.dp)) {
                    RideHistoryScreen(
                        weeklySummary = WeeklySummaryData(),
                        historyList = emptyList(),
                        selectedChip = HistoryFilterChip.ALL,
                        onSelectChip = {}
                    )
                }
            }
        }
        assertAllHistoryTabsFitWithin320Dp()
        composeTestRule.onNodeWithText("No ride orders yet").assertIsDisplayed()
    }

    @Test
    fun compactHistoryTabs_wrapAndRemainVisibleInDarkMode() {
        composeTestRule.setContent {
            RideBossTheme(darkTheme = true) {
                Box(modifier = Modifier.width(320.dp).height(760.dp)) {
                    RideHistoryScreen(
                        weeklySummary = WeeklySummaryData(),
                        historyList = emptyList(),
                        selectedChip = HistoryFilterChip.ALL,
                        onSelectChip = {}
                    )
                }
            }
        }
        assertAllHistoryTabsFitWithin320Dp()
        composeTestRule.onNodeWithText("No ride orders yet").assertIsDisplayed()
    }

    private fun assertAllHistoryTabsFitWithin320Dp() {
        composeTestRule.onNodeWithTag("history_filter_chips").assertIsDisplayed()
        val contentWidthPx = with(composeTestRule.density) { 320.dp.toPx() }
        val tabTopPositions = mutableListOf<Float>()
        val expectedTabs = listOf(
            "all" to "All",
            "accepted" to "Accepted",
            "filtered" to "Filtered",
            "not_confirmed" to "Not Confirmed",
            "skipped" to "Skipped",
            "rapido" to "Rapido",
            "uber" to "Uber",
            "ola" to "Ola"
        )

        expectedTabs.forEach { (tag, label) ->
            val chip = composeTestRule.onNodeWithTag("history_chip_$tag")
            chip.assertIsDisplayed()
            val chipBounds = chip.fetchSemanticsNode().boundsInRoot
            assertTrue("$label chip has no visible width: $chipBounds", chipBounds.width > 0f)
            assertTrue("$label chip is clipped at the left edge: $chipBounds", chipBounds.left >= 0f)
            assertTrue(
                "$label chip extends beyond the 320dp content width: $chipBounds",
                chipBounds.right <= contentWidthPx + 0.5f
            )

            val labelNode = composeTestRule.onNodeWithTag(
                "history_chip_label_$tag",
                useUnmergedTree = true
            )
            labelNode.assertIsDisplayed()
            val labelBounds = labelNode.fetchSemanticsNode().boundsInRoot
            assertTrue("$label text is clipped at the left edge: $labelBounds", labelBounds.left >= 0f)
            assertTrue("$label text extends beyond 320dp: $labelBounds", labelBounds.right <= contentWidthPx + 0.5f)
            assertTrue("$label text has no visible width: $labelBounds", labelBounds.width > 0f)
            tabTopPositions += chipBounds.top
        }

        assertTrue(
            "History tabs did not wrap into multiple rows at 320dp",
            tabTopPositions.distinct().size > 1
        )
    }

    @Test
    fun historyOutcomeForegroundsMeetWcagContrastInBothThemes() {
        listOf(false, true).forEach { dark ->
            listOf(
                RideHistoryOutcome.ACCEPTED,
                RideHistoryOutcome.FILTERED,
                RideHistoryOutcome.NOT_CONFIRMED,
                RideHistoryOutcome.SKIPPED
            ).forEach { outcome ->
                val foreground = historyOutcomeForegroundColor(outcome, dark)
                val background = historyOutcomeBackgroundColor(outcome, dark)
                val ratio = contrastRatio(foreground, background)
                assertTrue("${outcome.name} dark=$dark contrast $ratio:1 is below 4.5:1", ratio >= 4.5)
            }
        }
    }

    private fun contrastRatio(
        foreground: androidx.compose.ui.graphics.Color,
        background: androidx.compose.ui.graphics.Color
    ): Double {
        val first = foreground.luminance().toDouble()
        val second = background.luminance().toDouble()
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
    }


    @Test
    fun mockAcceptedHistory_rendersDarkThemeVisualHighlights() {
        val mockAccepted = RideHistoryEntity(
            id = "RH_MOCK-DARK-VISUAL",
            platform = "Rapido",
            dateString = "21 Sep 2026",
            timeString = "11:24 pm",
            fare = 123f,
            pickupDistance = 0.8f,
            pickupArea = "Test Pickup",
            dropDistance = 5.0f,
            dropArea = "Charminar",
            decision = "SUCCESS-ACCEPTED",
            decisionReason = "[MOCK SIMULATION] Matched preferred GO TO Group: 'My Favourites' • Filter Settings: Main Filter • Base ₹74 + Tip ₹49",
            processingTimeMs = 4L,
            screenshotRef = null,
            timestamp = 0L
        )

        composeTestRule.setContent {
            RideBossTheme(darkTheme = true) {
                RideHistoryScreen(
                    weeklySummary = WeeklySummaryData(),
                    historyList = listOf(mockAccepted),
                    selectedChip = HistoryFilterChip.ALL,
                    onSelectChip = {}
                )
            }
        }

        composeTestRule.onNodeWithText("ACCEPTED").assertIsDisplayed()
        composeTestRule.onNodeWithText("₹123").assertIsDisplayed()
        composeTestRule.onNodeWithText("Base ₹74 + Tip ₹49").assertIsDisplayed()
        composeTestRule.onNodeWithText("Matched preferred GO TO Group: 'My Favourites' • Filter Settings: Main Filter").assertIsDisplayed()

        val screenshotFile = java.io.File(
            System.getProperty("user.dir"),
            "build/outputs/roborazzi/history_visual_dark.png"
        )
        screenshotFile.parentFile.mkdirs()
        composeTestRule.onRoot().captureRoboImage(filePath = screenshotFile.absolutePath)
    }

    @Test
    fun mockAcceptedHistory_rendersVisualHighlights() {
        val mockAccepted = RideHistoryEntity(
            id = "RH_MOCK-VISUAL",
            platform = "Rapido",
            dateString = "21 Sep 2026",
            timeString = "11:24 pm",
            fare = 123f,
            pickupDistance = 0.8f,
            pickupArea = "Test Pickup",
            dropDistance = 5.0f,
            dropArea = "Charminar",
            decision = "SUCCESS-ACCEPTED",
            decisionReason = "[MOCK SIMULATION] Matched preferred GO TO Group: 'My Favourites' • Filter Settings: Main Filter • Base ₹74 + Tip ₹49",
            processingTimeMs = 4L,
            screenshotRef = null,
            timestamp = 0L
        )

        composeTestRule.setContent {
            RideBossTheme(darkTheme = false) {
                RideHistoryScreen(
                    weeklySummary = WeeklySummaryData(),
                    historyList = listOf(mockAccepted),
                    selectedChip = HistoryFilterChip.ALL,
                    onSelectChip = {}
                )
            }
        }

        composeTestRule.onNodeWithText("RAPIDO").fetchSemanticsNode()
        composeTestRule.onNodeWithText("MOCK").fetchSemanticsNode()
        composeTestRule.onNodeWithText("ACCEPTED").fetchSemanticsNode()
        composeTestRule.onNodeWithText("₹123").fetchSemanticsNode()
        composeTestRule.onNodeWithText("Base ₹74 + Tip ₹49").fetchSemanticsNode()
        composeTestRule.onNodeWithText("Charminar").fetchSemanticsNode()
        composeTestRule.onNodeWithText("Matched preferred GO TO Group: 'My Favourites' • Filter Settings: Main Filter").fetchSemanticsNode()

        val screenshotFile = java.io.File(
            System.getProperty("user.dir"),
            "build/outputs/roborazzi/history_visual.png"
        )
        screenshotFile.parentFile.mkdirs()
        composeTestRule.onRoot().captureRoboImage(filePath = screenshotFile.absolutePath)
        // In the normal unit-test suite Roborazzi record mode is off, so capture can be a no-op.
        // The dedicated History visual validation workflow enables record mode and separately
        // verifies that history_visual.png was emitted.
    }
}
