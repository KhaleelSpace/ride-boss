package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.example.database.RideHistoryEntity
import com.example.model.WeeklySummaryData
import com.example.ui.screens.history.RideHistoryScreen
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
    fun mockAcceptedHistory_rendersVisualHighlights() {
        val mockAccepted = RideHistoryEntity(
            id = "RH_MOCK-VISUAL",
            platform = "Rapido",
            dateString = "21 Sep 2026",
            timeString = "11:24 pm",
            fare = 199f,
            pickupDistance = 0.8f,
            pickupArea = "Nehru Zoological Park, 19-2-197/A/27/1, Salar Nagar, Hyderabad 500064",
            dropDistance = 5.0f,
            dropArea = "Osmania General Hospital, Afzalgunj, Hyderabad, Telangana 500012",
            decision = "SUCCESS-ACCEPTED",
            decisionReason = "[MOCK SIMULATION] Ride meets Main Filter • PURE FILTER MATCHED: Main Filter MATCHED | Fare ₹199/₹180 PASS | Pickup 0.8/1 km PASS | Drop 5/6 km PASS • TB F1 MATCHED | Fare 199/180 PASS | Pickup 0.8/1 km PASS | Drop 23/25 min PASS • Matched GO TO Area 'My Favourites' • Base ₹180 + Tip ₹19",
            processingTimeMs = 4L,
            screenshotRef = null,
            timestamp = System.currentTimeMillis()
        )

        composeTestRule.setContent {
            RideBossTheme {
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
        composeTestRule.onNodeWithText("₹199").fetchSemanticsNode()
        composeTestRule.onNodeWithText("Time-Based Filter 1", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Main Filter ·", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_reason_panel").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel Record").assertIsDisplayed()
        val reasonPanelTop = composeTestRule.onNodeWithTag("history_reason_panel")
            .fetchSemanticsNode().boundsInRoot.top
        val totalFareTop = composeTestRule.onNodeWithTag("history_total_fare")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Accepted-order match details must appear above Total Fare",
            reasonPanelTop < totalFareTop
        )
        composeTestRule.onNodeWithText("Base ₹180 + Tip ₹19").fetchSemanticsNode()
        composeTestRule.onNodeWithText("Osmania General Hospital", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_period_selector").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("history_compact_stats").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("history_stat_accepted").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("history_stat_accepted_fare").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("history_stat_total_logged").assertCountEquals(0)
        composeTestRule.onNodeWithTag("history_status_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_status_accepted").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_status_skipped").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_status_rejected").assertExists()
        composeTestRule.onNodeWithTag("history_status_not_confirmed").assertExists()
        composeTestRule.onAllNodesWithTag("history_status_observed").assertCountEquals(0)
        composeTestRule.onNodeWithTag("history_title_select_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_outcome_filters").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_records_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_pickup_address").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_drop_address").assertIsDisplayed()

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
