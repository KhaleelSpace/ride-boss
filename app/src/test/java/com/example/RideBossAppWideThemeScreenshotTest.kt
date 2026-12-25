package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.database.RideHistoryEntity
import com.example.model.AccountStatus
import com.example.model.AreaAction
import com.example.model.ExclusiveSmartFilterMode
import com.example.model.GoToGroup
import com.example.model.KmEarningsSet
import com.example.model.MembershipStatus
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RideHistoryOutcome
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.model.WeeklySummaryData
import com.example.service.RideOverlayManager
import com.example.ui.screens.areas.AreasScreen
import com.example.ui.screens.filters.RideFiltersScreen
import com.example.ui.screens.history.RideHistoryScreen
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.more.MoreScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.theme.RideBossTheme
import com.example.viewmodel.HistoryFilterChip
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Visual regression captures for the five primary tabs in both branded theme modes.
 * Images are written as CI artifacts; these tests do not use or mutate production data.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class RideBossAppWideThemeScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val driver = UserProfile(
        userId = "visual-driver",
        displayName = "Ride Boss Driver",
        email = "visual-driver@example.invalid",
        mobileNumber = "9876543210",
        vehicleType = VehicleType.AUTO_RICKSHAW,
        state = "Telangana",
        accountStatus = AccountStatus.ACTIVE,
        membershipStatus = MembershipStatus.ACTIVE,
        currentPlanId = "visual-plan",
        currentPlanName = "Premium",
        expiryDate = System.currentTimeMillis() + 30L * 86_400_000L,
        isDeviceAuthorized = true,
        isAuthenticated = true
    )

    private val filterConfig = RideFilterConfig(
        exclusiveSmartFilterMode = ExclusiveSmartFilterMode.KM_EARNINGS,
        kmEarningsSets = listOf(
            KmEarningsSet("visual-1", true, 0.8f, 3f, 22f),
            KmEarningsSet("visual-2", false, 1.2f, 4f, 27f),
            KmEarningsSet("visual-3", false, 1.5f, 5f, 30f),
            KmEarningsSet("visual-4", false, 2f, 6f, 35f),
            KmEarningsSet("visual-5", false, 2.5f, 7f, 40f)
        )
    )

    private val goTo = listOf(
        GoToGroup(
            id = "visual-go",
            name = "Preferred destinations",
            areas = listOf("Charminar", "Abids", "Mecca Masjid", "Old City")
        )
    )

    private val noGo = listOf(
        NoGoGroup(
            id = "visual-no",
            name = "Avoid destinations",
            areas = listOf("Hitech City", "Gachibowli"),
            preferredAction = AreaAction.REJECT
        )
    )

    private val history = listOf(
        RideHistoryEntity(
            id = "RH_VISUAL_001",
            platform = "Rapido",
            dateString = "02 Dec 2026",
            timeString = "10:24 AM",
            fare = 199f,
            pickupDistance = 0.8f,
            pickupArea = "Abids",
            dropDistance = 5f,
            dropArea = "Charminar",
            decision = "SUCCESS-ACCEPTED",
            decisionReason = "Matched Preferred destinations",
            processingTimeMs = 42L
        )
    )

    private fun screenshotOutputFile(name: String): File {
        var candidate = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (!File(candidate, "app/build.gradle.kts").isFile && candidate.parentFile != null) {
            candidate = candidate.parentFile!!
        }
        val output = File(candidate, "app/build/outputs/roborazzi/app-wide/$name.png")
        output.parentFile?.mkdirs()
        return output
    }

    private fun capture(name: String, dark: Boolean, requiredTag: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        val selectedIndex = when (requiredTag) {
            "home_automation_card" -> 0
            "global_filter_mode_card" -> 1
            "areas_screen" -> 2
            "ride_history_screen" -> 3
            else -> 4 // More and Settings both retain More as the selected tab.
        }
        composeTestRule.setContent {
            RideBossTheme(darkTheme = dark) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        NavigationBar(
                            modifier = Modifier.clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
                            containerColor = if (dark) Color(0xFF17232B) else Color(0xFFF9FCFA),
                            tonalElevation = 8.dp
                        ) {
                            val tabs = listOf(
                                R.drawable.nav_premium_home to "Home",
                                R.drawable.nav_premium_filters to "Filters",
                                R.drawable.nav_premium_areas to "Areas",
                                R.drawable.nav_premium_history to "History",
                                R.drawable.nav_premium_more to "More"
                            )
                            tabs.forEachIndexed { index, (iconRes, label) ->
                                val selected = index == selectedIndex
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {},
                                    icon = {
                                        Icon(
                                            painter = painterResource(iconRes),
                                            contentDescription = label,
                                            tint = Color.Unspecified,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    },
                                    label = {
                                        androidx.compose.material3.Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = if (dark) Color(0xFF254834) else Color(0xFFD7EBDD),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Surface(
                        modifier = Modifier.fillMaxSize().padding(innerPadding),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        content()
                    }
                }
            }
        }
        composeTestRule.onNodeWithTag(requiredTag).fetchSemanticsNode()
        composeTestRule.waitForIdle()
        val output = screenshotOutputFile(name)
        composeTestRule.onRoot().captureRoboImage(filePath = output.absolutePath)
    }

    private fun captureBadRideAlert(
        name: String,
        dark: Boolean,
        title: String,
        reason: String
    ) {
        val overlayManager = RideOverlayManager()
        composeTestRule.setContent {
            RideBossTheme(darkTheme = dark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        AndroidView(
                            factory = { context ->
                                overlayManager.buildBadRideBannerView(context, title, reason)
                            },
                            modifier = Modifier.padding(16.dp).wrapContentSize()
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        val output = screenshotOutputFile(name)
        composeTestRule.onRoot().captureRoboImage(filePath = output.absolutePath)
    }

    private fun homeContent(): @androidx.compose.runtime.Composable () -> Unit = {
        HomeScreen(
            user = driver,
            plans = emptyList(),
            isRideBossRunning = false,
            requestedRunning = false,
            runtimeHealth = com.example.service.RuntimeHealth.STOPPED,
            filterConfig = filterConfig,
            onSetToggle = { _, _ -> },
            onCommitNumber = { _, _ -> },
            onPersistDynamic = { _, _, _, _ -> },
            onValidationError = {},
            actionSnackbarHost = SnackbarHostState(),
            dashboardStats = com.example.model.RideDashboardStats(),
            onToggleRideBoss = { _ -> },
            onNavigateToPlans = {},
            onNavigateToFilters = {},
            onNavigateToAreas = {},
            onNavigateToContact = {},
            onNavigateToSettings = {},
            onNavigateToNativeInfo = {},
            onSelectPlanForPayment = {}
        )
    }

    private fun filtersContent(): @androidx.compose.runtime.Composable () -> Unit = {
        RideFiltersScreen(
            config = filterConfig,
            onSetToggle = { _, _ -> },
            onCommitNumber = { _, _ -> },
            onPersistDynamic = { _, _, _, _ -> },
            onValidationError = {},
            actionSnackbarHost = SnackbarHostState(),
            goToGroups = goTo,
            noGoAreas = noGo,
            onSaveGlobalFilterMode = {}
        )
    }

    private fun areasContent(): @androidx.compose.runtime.Composable () -> Unit = {
        AreasScreen(
            goToGroups = goTo,
            noGoAreas = noGo,
            filterConfig = filterConfig,
            onCreateGoToGroup = { _, _, _, _, _, _, _, _, _, _ -> },
            onUpdateGoToGroup = {},
            onDeleteGoToGroup = {},
            onToggleGoToGroup = { _, _ -> },
            onReorderGoToGroups = {},
            onCreateNoGoGroup = { _, _, _ -> },
            onUpdateNoGoGroup = {},
            onDeleteNoGoGroup = {},
            onToggleNoGoGroup = { _, _ -> },
            onReorderNoGoGroups = {},
            onToggleGoToMaster = {},
            onToggleNoGoMaster = {},
            onCopyGroupToOpposite = { _, _, _ -> },
            onRemoveRepeatedSubArea = { _, _, _ -> },
            onValidationError = {}
        )
    }

    private fun historyContent(): @androidx.compose.runtime.Composable () -> Unit = {
        RideHistoryScreen(
            weeklySummary = WeeklySummaryData(),
            historyList = history,
            selectedChip = HistoryFilterChip.ALL,
            onSelectChip = {}
        )
    }

    private fun moreContent(): @androidx.compose.runtime.Composable () -> Unit = {
        MoreScreen(
            onNavigateToMembership = {},
            onNavigateToPaymentHistory = {},
            onNavigateToAccount = {},
            onNavigateToSettings = {},
            isAdmin = false,
            onNavigateToContact = {},
            onNavigateToTutorial = {},
            onNavigateToNativeInfo = {}
        )
    }

    private fun settingsContent(themeMode: String): @androidx.compose.runtime.Composable () -> Unit = {
        SettingsScreen(
            onRelaunchTutorial = {},
            onBack = {},
            isAdmin = false,
            isAdminTestDevice = false,
            themeMode = themeMode,
            onThemeModeChanged = {}
        )
    }

    @Test fun homeLight() {
        capture("home_light", false, "home_automation_card", homeContent())
        composeTestRule.onNodeWithTag("home_shortcut_filters").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_shortcut_areas").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_shortcut_history").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_shortcut_settings").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_todays_performance").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_profile_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_page_title").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_quick_access_heading").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_today_accepted_fare").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_today_accepted_count").fetchSemanticsNode()
    }

    @Test fun homeDark() {
        capture("home_dark", true, "home_automation_card", homeContent())
        composeTestRule.onNodeWithTag("home_shortcut_filters").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_shortcut_areas").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_shortcut_history").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_shortcut_settings").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_todays_performance").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_profile_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_page_title").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_quick_access_heading").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_today_accepted_fare").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("home_today_accepted_count").fetchSemanticsNode()
    }

    private fun assertGlobalFilterModeControls() {
        composeTestRule.onNodeWithTag("global_filter_mode_fare").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("global_filter_mode_distance").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("global_filter_mode_both").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("save_global_filter_mode").fetchSemanticsNode()
    }

    @Test fun filtersLight() {
        capture("filters_light", false, "global_filter_mode_card", filtersContent())
        assertGlobalFilterModeControls()
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("filters_page_title").fetchSemanticsNode()
    }

    @Test fun filtersDark() {
        capture("filters_dark", true, "global_filter_mode_card", filtersContent())
        assertGlobalFilterModeControls()
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("filters_page_title").fetchSemanticsNode()
    }

    @Test fun areasLight() {
        capture("areas_light", false, "areas_screen", areasContent())
        composeTestRule.onNodeWithTag("tab_goto").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("tab_nogo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("areas_page_title").fetchSemanticsNode()
    }

    @Test fun areasDark() {
        capture("areas_dark", true, "areas_screen", areasContent())
        composeTestRule.onNodeWithTag("tab_goto").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("tab_nogo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("areas_page_title").fetchSemanticsNode()
    }

    @Test fun historyLight() {
        capture("history_light", false, "ride_history_screen", historyContent())
        composeTestRule.onNodeWithTag("history_order_card").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("history_period_selector").fetchSemanticsNode()
    }

    @Test fun historyDark() {
        capture("history_dark", true, "ride_history_screen", historyContent())
        composeTestRule.onNodeWithTag("history_order_card").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("history_period_selector").fetchSemanticsNode()
    }

    @Test fun moreLight() {
        capture("more_light", false, "more_screen", moreContent())
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("more_page_title").fetchSemanticsNode()
    }
    @Test fun moreDark() {
        capture("more_dark", true, "more_screen", moreContent())
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("more_page_title").fetchSemanticsNode()
    }

    @Test fun settingsLight() {
        capture("settings_light", false, "settings_screen", settingsContent("LIGHT"))
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("settings_appearance_card").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("settings_theme_light").fetchSemanticsNode()
    }
    @Test fun settingsDark() {
        capture("settings_dark", true, "settings_screen", settingsContent("DARK"))
        composeTestRule.onNodeWithTag("ride_boss_brand_logo").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("settings_appearance_card").fetchSemanticsNode()
        composeTestRule.onNodeWithTag("settings_theme_dark").fetchSemanticsNode()
    }

    @Test fun settingsBackArrow_invokesTheProvidedBackAction() {
        var didGoBack = false
        composeTestRule.setContent {
            RideBossTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        onRelaunchTutorial = {},
                        onBack = { didGoBack = true },
                        themeMode = "SYSTEM"
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        assertTrue(didGoBack)
    }

    @Test fun badRideRejectAlertLightScreenshot() =
        captureBadRideAlert("bad_ride_reject_light", false, "REJECT RECOMMENDED", "Fare ₹90 is below the ₹200 minimum.")

    @Test fun badRideRejectAlertDarkScreenshot() =
        captureBadRideAlert("bad_ride_reject_dark", true, "REJECT RECOMMENDED", "Fare ₹90 is below the ₹200 minimum.")

    @Test fun badRideIgnoreAlertLightScreenshot() =
        captureBadRideAlert("bad_ride_ignore_light", false, "IGNORE RECOMMENDED", "Pickup distance is unavailable.")

    @Test fun badRideIgnoreAlertDarkScreenshot() =
        captureBadRideAlert("bad_ride_ignore_dark", true, "IGNORE RECOMMENDED", "Pickup distance is unavailable.")
}
