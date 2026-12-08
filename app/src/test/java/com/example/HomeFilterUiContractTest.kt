package com.example

import com.example.service.shouldPlayRideDecisionChime
import com.example.database.RideHistoryEntity
import com.example.ui.screens.history.calculateHistorySnapshotTotals
import com.example.ui.screens.history.historyTimestampRange
import com.example.ui.screens.history.csvCell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HomeFilterUiContractTest {

    @Test
    fun home_keepsCompactAutomation_filters1To3_andProfileLogo() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        assertTrue(home.contains("home_safety_reminder"))
        assertTrue(home.contains("home_automation_card"))
        assertTrue(home.contains("toggle_ride_boss_btn"))
        assertTrue(home.indexOf("home_safety_reminder") < home.indexOf("home_automation_card"))
        assertTrue(home.contains("home_todays_performance"))
        assertTrue(home.contains("home_performance_outcomes"))
        assertFalse(home.contains("home_theme_selector"))
        assertFalse(home.contains("HomeBentoQuickAction"))
        for (tag in listOf("home_shortcut_filters", "home_shortcut_areas", "home_shortcut_history", "home_shortcut_settings")) {
            assertTrue("Missing Preview B Home shortcut: $tag", home.contains(tag))
        }
        assertTrue(home.indexOf("home_automation_card") < home.indexOf("home_todays_performance"))
        assertTrue(home.indexOf("home_todays_performance") < home.indexOf("CompactHomeFilters("))
        assertTrue(home.contains("ACCEPTED FARE"))
        assertTrue(home.contains("todayPerformance.totalAcceptedFareRupees"))

        val history = source("ui/screens/history/RideHistoryScreen.kt")
        assertTrue(history.contains("\"TODAY\" to \"Today\""))
        assertTrue(history.contains("\"YESTERDAY\" to \"Yesterday\""))
        assertTrue(history.contains("\"WEEK\" to \"Week\""))
        assertTrue(history.contains("Accepted Fare"))
        assertTrue(history.contains("historyTimestampRange"))

        val telemetry = source("service/RapidoStageOneTelemetry.kt")
        assertTrue(telemetry.contains("ARCHIVE_DAYS = 7"))
        assertTrue(telemetry.contains("getSharedPreferences"))
        assertTrue(telemetry.contains("reportForPeriod"))
        assertTrue(home.contains("START RIDE BOSS"))
        assertTrue(home.contains("RIDE FILTERS"))
        assertTrue(home.contains("badge = \"FILTER 1\""))
        assertTrue(home.contains("title = \"Main Filter\""))
        assertTrue(home.contains("title = \"Multiple Ride Filters\""))
        assertTrue(home.contains("config.effectiveNormalFilters()"))
        assertTrue(home.contains("DirectFilterToggle.MULTIPLE_MASTER"))
        assertTrue(dynamic.contains("MAX_RULES"))
        assertTrue(home.contains("home_profile_logo"))
        assertFalse(home.contains("SAVE FILTERS 1–3"))
        assertFalse(home.contains("pickup_reject_guard_card"))
    }

    @Test
    fun homeAutomation_usesDriverProfileGreenWithReadableOnOffStates() {
        val source = source("ui/screens/home/HomeScreen.kt")
        val automation = source.substringAfter("// Single top Automation card:")
            .substringBefore("CompactHomeFilters(")
        val summary = source.substringAfter("private fun DriverProfileSummaryDialog(")
            .substringBefore("private fun DriverProfileSummaryValue(")

        assertTrue(summary.contains("containerColor = MaterialTheme.colorScheme.primary"))
        // Soft Emerald card with readable semantic OFF/ON colors in light and dark themes.
        assertTrue(automation.contains("containerColor = rideBossSoftSurface(RideSoftMint, RideSoftMintDark)"))
        assertTrue(automation.contains("rideBossSoftSurface(Color(0xFF9AC9A9), Color(0xFF4E8666))"))
        assertTrue(automation.contains("rideBossSoftSurface(Color(0xFF1F4D32), Color(0xFFE8F4E9)"))
        assertTrue(automation.contains("rideBossSoftSurface(Color(0xFF42634B), Color(0xFFD1E3D6)"))
        assertTrue(automation.contains("!requestedRunning -> Color(0xFFC62828)"))
        assertTrue(automation.contains("runtimeHealth == com.example.service.RuntimeHealth.HEALTHY -> Color(0xFF18834B)"))
        assertTrue(automation.contains("else -> Color(0xFF8A5A00)"))
        assertTrue(automation.contains("color = automationStatusColor"))
        assertTrue(automation.contains("containerColor = if (requestedRunning) CrimsonRed else Color.Transparent"))
        assertTrue(automation.contains("if (requestedRunning) Modifier"))
        assertTrue(source.contains("home_traffic_safety_badge"))
        assertTrue(source.contains("imageVector = Icons.Default.Warning"))
        assertTrue(source.contains("Color(0xFFFFA627)"))
        assertTrue(source.contains("Color(0xFFFFD452)"))
        assertTrue(automation.contains("Brush.horizontalGradient("))
        assertTrue(automation.contains("Color(0xFFBFFFCB)"))
        assertTrue(automation.contains("Color(0xFFB0FBC0)"))
        assertTrue(automation.contains("Color(0xFFA4F0B9)"))
        assertTrue(automation.contains("Color(0xFFD6FFE0).copy(alpha = 0.82f)"))
        assertTrue(automation.contains(".height(52.dp)"))
        assertTrue(automation.contains("shape = RoundedCornerShape(12.dp)"))
        assertTrue(automation.contains("Icons.Default.Pause else Icons.Default.PlayArrow"))
        assertTrue(automation.contains("contentColor = if (requestedRunning) Color.White else Color(0xFF093921)"))
        assertTrue(automation.contains("fontWeight = FontWeight.Bold"))
        assertTrue(automation.contains("onClick = onToggleRideBoss"))
        assertTrue(automation.contains("onClick = onReconnectAccessibility"))
        assertTrue(source.contains("home_safety_reminder"))
        assertTrue(source.contains("Set your Ride Boss preferences before starting your trip. Do not change settings while driving."))
    }

    @Test
    fun bottomNavigation_usesPremiumDetailedIcons_withoutChangingTabsOrLocks() {
        val main = source("ui/screens/main/MainScreen.kt")

        assertTrue(main.contains("BottomTab.entries.forEach { tab ->"))
        assertTrue(main.contains("NavigationBarItem("))
        assertTrue(main.contains("selected = isSelected"))
        assertTrue(main.contains("if (isLocked)"))
        assertTrue(main.contains("Active membership required."))
        assertTrue(main.contains("navigateToTab(tab)"))
        assertTrue(main.contains("tabHistory"))
        // Every detailed vector must remain full-color, including inactive tabs.
        assertTrue(main.contains("tint = Color.Unspecified,"))
        assertFalse(main.contains("tint = if (isSelected) Color.Unspecified else if (isLocked) Slate400 else Slate500"))
        assertTrue(main.contains("indicatorColor = rideBossSoftSurface(Color(0xFFD7EBDD), Color(0xFF254834))"))

        val names = listOf("home", "filters", "areas", "history", "more")
        for (name in names) {
            assertTrue(main.contains("R.drawable.nav_premium_$name"))
            assertTrue(main.contains("bottom_nav_"))

            val relative = "src/main/res/drawable/nav_premium_$name.xml"
            val asset = File(relative).takeIf { it.exists() } ?: File("app/$relative")
            assertTrue("Missing premium navigation icon: $name", asset.exists())
            val xml = asset.readText()
            assertTrue(xml.contains("<vector"))
            assertTrue(xml.contains("android:viewportWidth=\"40\""))
            assertTrue(xml.contains("android:viewportHeight=\"40\""))
            assertTrue("Premium icon must have layered detail: $name", xml.split("<path ").size > 8)
        }

        for (label in listOf("Home", "Filters", "Areas", "History", "More")) {
            assertTrue(main.contains("\"$label\""))
        }
        assertTrue(main.contains("imageVector = Icons.Default.Lock"))
        assertTrue(main.contains("contentDescription = label"))
    }

    @Test
    fun homeLogo_opensReadOnlyDriverSummary_notEditableMyProfile() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val editableProfile = source("ui/screens/account/ReadOnlyProfileScreen.kt")

        assertTrue(home.contains("home_profile_logo"))
        assertTrue(home.contains(".clickable { showDriverProfileSummary = true }"))
        assertTrue(home.contains("DriverProfileSummaryDialog("))
        assertTrue(home.contains("home_driver_profile_summary"))
        // Keep the original safety message, and show the summary as a TOP-positioned dialog.
        assertTrue(home.contains("home_safety_reminder"))
        assertTrue(home.contains("Dialog(onDismissRequest = onDismiss)"))
        assertTrue(home.contains("setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)"))
        assertTrue(home.contains("DialogWindowProvider"))
        assertTrue(home.contains("user.displayName"))
        assertTrue(home.contains("user.email"))
        assertTrue(home.contains("user.currentPlanName"))
        assertTrue(home.contains("user.remainingDays"))
        assertTrue(home.contains("user.vehicleType.displayName"))
        assertTrue(home.contains("isAdmin = user.isAdminAccount()"))
        assertFalse(home.contains("onNavigateToProfile"))
        assertFalse(main.contains("onNavigateToProfile = onNavigateToAccount"))
        assertTrue(main.contains("onNavigateToAccount = onNavigateToAccount"))
        assertTrue(editableProfile.contains("Save Profile Changes"))
    }

    @Test
    fun homeAndFilters_useStableDeepCardsWithSharedReadableControls() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val common = source("ui/components/CommonComponents.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val theme = source("ui/theme/Theme.kt")
        assertTrue(home.contains("RideFilterSettingsCard("))
        assertTrue(home.contains("DynamicFilterSection("))
        assertTrue(filters.contains("DynamicFilterSection("))
        assertTrue(common.contains("fun RideFilterSettingsCard("))
        assertTrue(common.contains("val palette = rideBossMainFilterCardColors()"))
        assertTrue(common.contains("containerColor = palette.background"))
        assertTrue(dynamic.contains("rideBossDynamicFilterColors(index, extra)"))
        assertTrue(dynamic.contains("containerColor = palette.background"))
        assertTrue(common.contains("SolidColor(palette.border)"))
        assertTrue(dynamic.contains("color = palette.border"))
        assertTrue(common.contains("rideBossSwitchColors()"))
        assertTrue(dynamic.contains("rideBossSwitchColors()"))
        assertTrue(theme.contains("MaterialTheme.colorScheme.background == Slate900 && enabled -> DarkFilterCard"))
        assertFalse(home.contains("private fun HomeFilterCard("))
        assertFalse(filters.contains("private fun SettingsFilterCard("))
    }

    @Test
    fun supportedPlatforms_liveAtBottomOfHome_andRemainIndependentOfFilterSaveButtons() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val preferences = source("repository/RidePreferencesRepository.kt")
        assertTrue(home.contains("home_supported_platforms"))
        assertTrue(home.contains("Supported Platforms"))
        assertTrue(home.contains("name = \"Rapido\""))
        assertTrue(home.contains("onSetToggle(DirectFilterToggle.RAPIDO, enabled)"))
        assertTrue(home.indexOf("SupportedPlatformsCard(\n            config = filterConfig") >
            home.indexOf("LimitedHomeDashboard("))
        assertTrue(main.contains("onSetToggle = filtersViewModel::setDirectToggle"))
        assertTrue(preferences.contains("DirectFilterToggle.RAPIDO"))
        assertFalse(filters.contains("Supported Platforms"))
        assertFalse(filters.contains("CompactPlatformItem("))
        assertTrue(home.contains("DynamicFilterSection("))
        assertTrue(filters.contains("DynamicFilterSection("))
    }

    @Test
    fun autoRejectToggle_persistsImmediately_withoutDiscardingUnsavedFilterDrafts() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val preferences = source("repository/RidePreferencesRepository.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        assertTrue(filters.contains("checked = config.isAutoDeclineBadRidesEnabled"))
        assertTrue(filters.contains("onSetToggle(DirectFilterToggle.AUTO_REJECT, it)"))
        assertTrue(filters.contains("toggle_auto_reject"))
        assertTrue(preferences.contains("DirectFilterToggle.AUTO_REJECT -> Keys.AUTO_DECLINE_BAD_RIDES"))
        assertTrue(main.contains("onSetToggle = filtersViewModel::setDirectToggle"))
        assertTrue(filters.contains("onPersistDynamic(true, updated, message, before)"))
        assertFalse(filters.contains("SAVE FILTERS 4–6"))
    }

    @Test
    fun filtersPage_ownsIndependentFilters4To6() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        assertTrue(home.contains("title = \"Multiple Ride Filters\""))
        assertTrue(home.contains("rules = config.effectiveNormalFilters()"))
        assertTrue(filters.contains("config.extraAmountFilters"))
        assertTrue(filters.contains("extra = true"))
        assertTrue(filters.contains("filters_extra_amount_filters"))
        assertTrue(filters.contains("DirectFilterToggle.EXTRA_MASTER"))
        assertTrue(filters.contains("onPersistDynamic(true, updated, message, before)"))
        assertTrue(dynamic.contains("MAX_RULES"))
        assertTrue(dynamic.contains("onPersistRules"))
        assertFalse(filters.contains("SAVE FILTERS 4–6"))
        assertFalse(filters.contains("isFilter4Enabled"))
    }

    @Test
    fun filtersPage_vehicleIllustrationsAppearOnlyBelowSaveButton() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        assertTrue(filters.contains("Supported Vehicle Types"))
        assertTrue(filters.indexOf("Supported Vehicle Types") >
            filters.indexOf("filters_extra_amount_filters"))
        assertTrue(filters.contains("supported_vehicle_types"))
        assertTrue(filters.contains("vehicle_type_"))
        assertTrue(filters.contains("Auto Rickshaw"))
        assertTrue(filters.contains("Smart City Rides"))
        assertTrue(filters.contains("Comfortable Trips"))
        assertTrue(filters.contains("Quick City Trips"))
        assertTrue(filters.contains("R.drawable.vehicle_auto_illustration"))
        assertTrue(filters.contains("R.drawable.vehicle_car_illustration"))
        assertTrue(filters.contains("R.drawable.vehicle_bike_illustration"))
        assertTrue(filters.contains("private fun VehicleTypeInfoCard("))
        assertTrue(filters.contains("contentScale = ContentScale.Fit"))
        assertTrue(filters.contains(".height(84.dp)"))
        assertTrue(filters.contains("modifier = Modifier.fillMaxWidth().height(38.dp)"))
        for (name in listOf("auto", "car", "bike")) {
            val path = "src/main/res/drawable/vehicle_${name}_illustration.xml"
            val asset = File(path).takeIf { it.exists() } ?: File("app/$path")
            assertTrue("Missing vehicle illustration: $name", asset.exists())
            val xml = asset.readText()
            assertTrue(xml.contains("<vector"))
            assertTrue(xml.contains("android:viewportWidth=\"128\""))
            assertTrue(xml.contains("android:viewportHeight=\"80\""))
            assertTrue("Vehicle art should have layered details: $name", xml.split("<path ").size > 35)
        }
    }

    @Test
    fun filtersPage_showsQuickRandomModeWithPickupOnlyCriteria() {
        val source = source("ui/screens/filters/RideFiltersScreen.kt")

        assertTrue(source.contains("Quick Random Mode"))
        assertTrue(source.contains("Pickup Only Mode Criteria (km)"))
        assertFalse(source.contains("text = \"Fastest Mode Criteria (km)\""))
        assertTrue(source.contains("Maximum Pickup Distance (km)"))
        assertTrue(source.contains("fastestModeMaxPickupDistanceKm"))
        assertTrue(source.contains("input_fastest_max_pickup"))
    }

    @Test
    fun areaUi_usesFilterSettingsLanguage_withoutMaxFare() {
        val source = source("ui/screens/areas/AreasScreen.kt")

        assertTrue(source.contains("USE FILTER SETTINGS"))
        assertTrue(source.contains("CUSTOM AREA SETTINGS"))
        assertTrue(source.contains("Use your filter settings or set different rules for this area."))
        assertTrue(source.contains("Settings: Filters"))
        assertTrue(source.contains("Settings: Custom"))
        assertFalse(source.contains("label = { Text(\"Max Fare\""))

        assertFalse(source.contains("USE HOME SETTINGS"))
        assertFalse(source.contains("USE MAIN SETTINGS"))
        assertFalse(source.contains("SET AREA SETTINGS"))
    }

    @Test
    fun existingProfile_showsMembershipAndAdminInformation() {
        val source = source("ui/screens/account/ReadOnlyProfileScreen.kt")

        assertTrue(source.contains("Current Plan"))
        assertTrue(source.contains("Membership"))
        assertTrue(source.contains("Admin Role"))
    }

    @Test
    fun driverRideControls_moveUnderMultipleRideFiltersAndAreAvailableToAllAccounts() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val settings = source("ui/screens/settings/AdminSettingsScreen.kt")
        val navigation = source("ui/navigation/RideBossNavGraph.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val preferences = source("repository/RidePreferencesRepository.kt")

        val multipleFiltersPosition = home.indexOf("title = \"Multiple Ride Filters\"")
        val adminControlsPosition = home.lastIndexOf("HomeRideControlFeatures(")
        assertTrue(multipleFiltersPosition >= 0)
        assertTrue(adminControlsPosition > multipleFiltersPosition)
        assertFalse(home.contains("if (isAdmin)"))
        assertTrue(home.contains("home_ride_control_features"))
        val homeInvocation = main.substringAfter("HomeScreen(").substringBefore("plans = plans")
        assertFalse(homeInvocation.contains("isAdmin ="))

        assertTrue(settings.contains("fun HomeRideControlFeatures("))
        val homeControls = settings.substringAfter("fun HomeRideControlFeatures(")
            .substringBefore("private fun adminFlexNumber(")
        assertFalse(homeControls.contains("isAdmin"))
        assertFalse(homeControls.contains("if (!isAdmin) return"))
        assertTrue(settings.contains("if (!isAdmin) return"))
        for (tag in listOf(
            "admin_flex_filter_card", "admin_flex_filter_toggle",
            "pickup_reject_guard_card", "pickup_reject_guard_toggle",
            "admin_pickup_reject_card", "admin_pickup_reject_toggle"
        )) {
            assertTrue(settings.contains(tag))
        }

        val adminSettingsOnly = settings.substringBefore("/** These controls are available to every driver")
        assertTrue(adminSettingsOnly.contains("RapidoStageOneAdminCard()"))
        assertFalse(adminSettingsOnly.contains("AdminFlexFilterCard("))
        assertFalse(adminSettingsOnly.contains("AdminPickupGuardCard("))
        assertFalse(adminSettingsOnly.contains("AdminPickupRejectCard("))
        assertTrue(navigation.contains("if (adminAuthorized) {"))
        assertTrue(main.contains("onSetAdminFlexEnabled = { enabled ->"))
        assertTrue(main.contains("onSaveAdminFlex = filtersViewModel::saveAdminFlexCriteria"))
        assertTrue(main.contains("DirectFilterToggle.PICKUP_REJECT_GUARD"))
        assertTrue(main.contains("DirectNumericField.PICKUP_GUARD_MAX"))
        assertTrue(main.contains("DirectFilterToggle.ADMIN_PICKUP_REJECT"))
        assertTrue(preferences.contains("DirectFilterToggle.PICKUP_REJECT_GUARD -> Keys.PICKUP_REJECT_GUARD"))
        assertTrue(preferences.contains("DirectNumericField.PICKUP_GUARD_MAX -> Keys.PICKUP_GUARD_MAX_KM"))
    }

    @Test
    fun smartDrivoSafetyFeaturesKeepLocalAndPlatformBoundaries() {
        val activity = source("MainActivity.kt")
        val settings = source("ui/screens/settings/SettingsScreen.kt")
        val sync = source("repository/UserDataSyncRepository.kt")
        val backupModel = source("network/model/UserDataBackupModels.kt")
        val more = source("ui/screens/more/MoreScreen.kt")
        val home = source("ui/screens/home/HomeScreen.kt")
        val areas = source("ui/screens/areas/AreasScreen.kt")

        assertTrue(activity.contains("Build.VERSION_CODES.TIRAMISU"))
        assertTrue(activity.contains("setRecentsScreenshotEnabled(!hideRecentsPreview)"))
        assertFalse(activity.contains("FLAG_SECURE"))
        assertTrue(settings.contains("title = \"Hide Recent Apps Preview\""))
        assertTrue(settings.contains("Android may show the app window background instead"))
        assertTrue(settings.contains("Device-only Quiet Mode and Recent Apps preview privacy are not included."))

        val export = sync.substringAfter("suspend fun exportLocalBackupJson")
            .substringBefore("suspend fun markDirtyAndBackup")
        assertTrue(export.contains("sessionManager.getUserId() != userId"))
        assertTrue(export.contains("syncPrefs.getString(KEY_LOCAL_OWNER_USER_ID, null) != userId"))
        assertFalse(export.contains("api."))
        assertFalse(backupModel.contains("quiet_mode_enabled"))
        assertFalse(backupModel.contains("hide_recents_preview_enabled"))

        assertTrue(more.contains("DRIVER TOOLS"))
        assertTrue(more.contains("title = \"Driver Insights\""))
        assertTrue(more.contains("title = \"Service Diagnostics\""))
        assertTrue(home.contains("rideBossSoftSurface(RideSoftMint, RideSoftMintDark)"))
        assertTrue(areas.contains("if (selectedTabIndex == 0) RideSoftMint else RideSoftRose"))
        assertTrue(areas.contains("if (selectedTabIndex == 0) PrimaryForest else CrimsonRed"))
        assertTrue(areas.contains("go_to_master_switch"))
        assertTrue(areas.contains("no_go_master_switch"))
    }

    @Test
    fun quietModeAndCsvHelpersEnforceSafeLocalBehavior() {
        assertTrue(shouldPlayRideDecisionChime(soundAlertsEnabled = true, quietModeEnabled = false))
        assertFalse(shouldPlayRideDecisionChime(soundAlertsEnabled = true, quietModeEnabled = true))
        assertFalse(shouldPlayRideDecisionChime(soundAlertsEnabled = false, quietModeEnabled = false))
        assertFalse(shouldPlayRideDecisionChime(soundAlertsEnabled = false, quietModeEnabled = true))

        assertEquals("\"'=1+1\"", csvCell("=1+1"))
        assertEquals("\"'  =1+1\"", csvCell("  =1+1"))
        assertEquals("\"'\t+cmd\"", csvCell("\t+cmd"))
        assertEquals("\"'\uFEFF@SUM(A1)\"", csvCell("\uFEFF@SUM(A1)"))
        assertEquals("\"A \"\"B\"\"\"", csvCell("A \"B\""))
    }

    @Test
    fun globalFilterModeReplacesSmartDrivoModesAndSavesFromFiltersTab() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")

        assertTrue(filters.contains("GlobalFilterModeCard("))
        assertTrue(filters.contains("Global Filter Mode"))
        listOf("Fare Only", "Distance Only", "Both").forEach {
            assertTrue("Missing Global Filter Mode choice: $it", filters.contains(it))
        }
        assertTrue(filters.contains("SAVE SETTINGS"))
        assertTrue(filters.contains("Individual values stay unchanged."))
        assertFalse(filters.contains("SmartDrivoFilterModesSection("))
        assertTrue(main.contains("BottomTab.FILTERS ->"))
        assertTrue(main.contains("onSaveGlobalFilterMode = filtersViewModel::saveGlobalFilterMode"))
    }

    @Test
    fun historySnapshots_calculateAcceptedFareAndSevenCalendarDayRanges() {
        val records = listOf(
            snapshotRide("accepted-1", "SUCCESS-ACCEPTED", "Accepted", 141f),
            snapshotRide("filtered-1", "AREA_FILTERED", "Drop not in GO TO", 95f),
            snapshotRide("rejected-1", "SUCCESS-REJECTED", "Rejected by NO GO", 120f),
            snapshotRide("pending-1", "ACCEPT DECISION", "Accept not confirmed", 80f),
            snapshotRide("skipped-1", "SKIPPED", "NO GO • Skip", 70f),
            snapshotRide("RH_MOCK-accepted", "SUCCESS-ACCEPTED", "[MOCK SIMULATION] Accepted", 999f)
        )
        val totals = calculateHistorySnapshotTotals(records)
        assertEquals(5, totals.totalOrders)
        assertEquals(1, totals.accepted)
        assertEquals(2, totals.filtered)
        assertEquals(1, totals.notConfirmed)
        assertEquals(1, totals.skipped)
        assertEquals(141f, totals.acceptedFareRupees, 0f)

        val now = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 5, 15, 30, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val today = historyTimestampRange("TODAY", now)
        val yesterday = historyTimestampRange("YESTERDAY", now)
        val week = historyTimestampRange("WEEK", now)
        val oneDayMs = 24L * 60L * 60L * 1000L
        assertEquals(oneDayMs, today.last - today.first + 1L)
        assertEquals(oneDayMs, yesterday.last - yesterday.first + 1L)
        assertEquals(7L * oneDayMs, week.last - week.first + 1L)
        assertEquals(today.first - oneDayMs, yesterday.first)
        assertEquals(today.first - 6L * oneDayMs, week.first)
    }

    private fun snapshotRide(
        id: String,
        decision: String,
        reason: String,
        fare: Float
    ) = RideHistoryEntity(
        id = id,
        platform = "Rapido",
        dateString = "05 Dec 2026",
        timeString = "03:00 pm",
        fare = fare,
        pickupDistance = 0.5f,
        pickupArea = "Pickup",
        dropDistance = 5f,
        dropArea = "Drop",
        decision = decision,
        decisionReason = reason,
        processingTimeMs = 1L,
        timestamp = System.currentTimeMillis()
    )

    private fun source(relative: String): String {
        val direct = File("src/main/java/com/example/$relative")
        return if (direct.exists()) direct.readText()
        else File("app/src/main/java/com/example/$relative").readText()
    }

    @Test
    fun liveReviewOverlayNeverShowsAnEnabledActionWithoutARegisteredHandler() {
        val overlay = source("service/RideOverlayManager.kt")
        assertTrue(overlay.contains("Review this offer. No Reject action is sent until you tap CONFIRM & REJECT."))
        assertTrue(overlay.contains("val actionHandlerAvailable = driverReviewActionHandler != null"))
        assertTrue(overlay.contains("isEnabled = actionHandlerAvailable"))
        assertTrue(overlay.contains("LIVE ACTION NOT ENABLED"))
    }


    @Test
    fun liveRapidoReviewHandlerStaysNonDispatchingAndDismissalRemainsConnected() {
        val service = source("service/RideAccessibilityService.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val overlay = source("service/RideOverlayManager.kt")

        val binder = service.substringAfter("private fun bindDriverReviewActions(")
            .substringBefore("fun isDuplicateOffer(")
        assertTrue(binder.contains("onConfirm = { bookingId, requestedAction ->"))
        assertTrue(binder.contains("confirmDriverReviewedAction("))
        assertTrue(binder.contains("validateFreshRoot"))
        assertTrue(binder.contains("onDismiss = { bookingId ->"))
        assertTrue(binder.contains("dismissPendingDriverReview"))

        val confirm = coordinator.substringAfter("suspend fun confirmDriverReviewedAction(")
            .substringBefore("suspend fun processRawAccessibilityOffer(")
        assertTrue(confirm.contains("performRejectWithValidatedFreshRoot("))
        assertTrue(confirm.contains("isSameLiveRapidoOfferCard("))
        val executor = source("platform/PlatformAdapters.kt")
        val guardedReject = executor.substringAfter("fun performRejectWithValidatedFreshRoot(")
            .substringBefore("override fun performAcceptAndVerify(")
        assertTrue(guardedReject.contains("findReviewedAcceptNode(candidate, reviewedCardSelector)"))
        assertTrue(guardedReject.contains("countValidRejectTargets(candidate, it) == 1"))
        assertTrue(executor.contains("private fun findReviewedAcceptNode("))
        assertTrue(executor.contains("findRejectNode(searchRoot, acceptNode)"))
        assertTrue(confirm.contains("reviewedCard ->"))
        assertTrue(confirm.contains("REJECT_CONFIRMED"))
        assertTrue(confirm.contains("REJECT PENDING"))
        assertFalse(confirm.contains("performAcceptWithResult("))
        assertTrue(overlay.contains("isEnabled = actionHandlerAvailable"))
    }


    @Test
    fun multiStopBadRideAlertRespectsTheSameDisplayPreference() {
        val service = source("service/RideAccessibilityService.kt")
        val alertBranch = service.substringAfter("// Multi-Stop OFF has its own non-clicking skip rule")
            .substringBefore("// 2. Offload non-critical screenshot capture")
        assertTrue(alertBranch.contains("filterConfig.isAutoRejectBadOrdersEnabled"))
        assertTrue(alertBranch.contains("RAPIDO_MULTI_STOP_IGNORED"))
        assertTrue(alertBranch.contains("showBadRideAlert("))
    }
}
