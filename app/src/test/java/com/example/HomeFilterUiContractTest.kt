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
        assertTrue(home.indexOf("home_automation_card") < home.indexOf("home_todays_performance"))
        assertTrue(home.indexOf("home_todays_performance") < home.indexOf("CompactHomeFilters("))
        assertTrue(home.contains("ACCEPTED FARE"))
        assertTrue(home.contains("todayPerformance.totalAcceptedFareRupees"))

        val history = source("ui/screens/history/RideHistoryScreen.kt")
        assertTrue(history.contains("\"TODAY\" to \"Today\""))
        assertTrue(history.contains("\"YESTERDAY\" to \"Yesterday\""))
        assertTrue(history.contains("\"WEEK\" to \"Week\""))
        assertFalse(history.contains("item(key = \"history_compact_stats\")"))
        assertTrue(history.contains("historyTimestampRange"))

        val telemetry = source("service/RapidoStageOneTelemetry.kt")
        assertTrue(telemetry.contains("ARCHIVE_DAYS = 7"))
        assertTrue(telemetry.contains("getSharedPreferences"))
        assertTrue(telemetry.contains("reportForPeriod"))
        assertTrue(home.contains("START RIDE BOSS"))
        assertTrue(home.contains("RIDE FILTERS"))
        assertTrue(home.contains("badge = \"FILTER 1\""))
        assertTrue(home.contains("title = \"Main Filter\""))
        assertTrue(home.contains("title = \"Multiple Filters\""))
        assertTrue(home.contains("config.effectiveNormalFilters()"))
        assertTrue(home.contains("DirectFilterToggle.MULTIPLE_MASTER"))
        assertFalse(home.contains("EtaFilterCard("))
        assertFalse(home.contains("home_eta_filter_card"))
        assertTrue(dynamic.contains("MAX_NORMAL_RULES"))
        assertTrue(dynamic.contains("MAX_EXTRA_RULES"))
        val timeBased = source("ui/components/TimeBasedOrderFiltersCard.kt")
        assertTrue(timeBased.contains("Time-Based Filters (Max "))
        assertTrue(timeBased.contains("Turn all Time-Based Filters ON or OFF."))
        assertTrue(timeBased.contains("Save Time-Based Filters"))
        assertFalse(timeBased.contains("Activate Time-Based Filters"))
        assertTrue(home.contains("buttonLabel = \"Activate Time-Based Filters\""))
        assertTrue(dynamic.contains("MULTIPLE FILTER \$visibleNumber"))
        assertTrue(dynamic.contains("Multiple Filter \$visibleNumber"))
        assertFalse(dynamic.contains("\"FILTER \$visibleNumber\""))
        assertTrue(home.contains("home_profile_logo"))
        assertFalse(home.contains("SAVE FILTERS 1–3"))
        assertFalse(home.contains("pickup_reject_guard_card"))
    }

    @Test
    fun exclusiveFilterFamiliesShowFrozenCardsAndPreserveSavedSettings() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val common = source("ui/components/CommonComponents.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val timeBased = source("ui/components/TimeBasedOrderFiltersCard.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val repository = source("repository/RidePreferencesRepository.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")

        assertTrue(home.contains("config.activeRideFilterFamilyMode == RideFilterFamilyMode.TIME_BASED"))
        assertFalse(home.contains("title = \"Extra Amount Filters\""))
        assertFalse(home.contains("home_extra_amount_filters"))
        assertTrue(home.contains("FROZEN • Paused by Time-Based Filters • Saved settings preserved"))
        assertTrue(home.contains("FROZEN • Paused by Standard Filters • Saved settings preserved"))
        assertTrue(home.contains("Quick Random saved ON • Paused by Time-Based Filters"))
        assertTrue(home.contains("onActivateStandardFilterFamily"))
        assertTrue(home.contains("onActivateTimeBasedFilterFamily"))
        assertTrue(main.contains("filtersViewModel::activateStandardFilterFamily"))
        assertTrue(main.contains("filtersViewModel::activateTimeBasedFilterFamily"))
        assertTrue(common.contains("enabled = !paused"))
        assertTrue(dynamic.contains("enabled = !paused"))
        assertTrue(timeBased.contains("enabled = !paused"))
        assertTrue(filters.contains("quick_random_frozen_notice"))
        assertTrue(repository.contains("Keys.ACTIVE_RIDE_FILTER_FAMILY_MODE"))
        assertTrue(repository.contains("RideFilterFamilyMode.STANDARD.name"))
        assertTrue(repository.contains("RideFilterFamilyMode.TIME_BASED.name"))
        assertTrue(coordinator.contains("extraAmountFilters = emptyList()"))
        assertTrue(coordinator.contains("isFastestModeEnabled = false"))
    }

    @Test
    fun homeOmitsDuplicateQuickAccessAndKeepsBottomTabNavigation() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")

        assertFalse(home.contains("QUICK ACCESS"))
        assertFalse(home.contains("home_quick_access_"))
        assertFalse(home.contains("home_shortcut_"))
        assertFalse(home.contains("ShortcutListRow("))
        assertTrue(main.contains("BottomTab.FILTERS ->"))
        assertTrue(main.contains("BottomTab.AREAS ->"))
        assertTrue(main.contains("BottomTab.HISTORY ->"))
        assertTrue(main.contains("BottomTab.MORE ->"))
        assertTrue(home.contains("RideBossBrandHeader("))
        assertTrue(home.contains("home_page_title"))
        assertTrue(home.contains("logoTestTag = \"home_profile_logo\""))
        assertFalse(home.contains("HomeBentoQuickAction"))
        assertFalse(home.contains("home_quick_action_"))
        assertFalse(home.contains("Bento metrics"))
        // Current Home design intentionally keeps only Accepted Fare and Accepted count.
        assertFalse(home.contains("home_performance_outcomes"))
        assertFalse(home.contains("PerformanceMiniStat(\"Accepted\""))
        assertFalse(home.contains("PerformanceMiniStat(\"Filtered\""))
        assertFalse(home.contains("PerformanceMiniStat(\"Not Confirmed\""))
        assertFalse(home.contains("PerformanceMiniStat(\"Skipped\""))
        assertTrue(home.contains("home_today_accepted_fare"))
        assertTrue(home.contains("home_today_accepted_count"))
        assertTrue(home.indexOf("home_automation_card") < home.indexOf("home_todays_performance"))
        assertTrue(home.indexOf("home_todays_performance") < home.indexOf("CompactHomeFilters("))
        assertTrue(main.contains("onNavigateToHistory = {"))
        assertTrue(main.contains("navigateToTab(BottomTab.HISTORY)"))
        assertTrue(main.contains("if (isPremiumAllowed)"))
        assertFalse(filters.contains("GlobalFilterModeCard("))
        assertFalse(filters.contains("global_filter_mode_card"))
        assertFalse(filters.contains("onSaveGlobalFilterMode"))
        assertFalse(filters.contains("EXTRA AMOUNT FILTERS"))
        assertFalse(filters.contains("filters_extra_amount_filters"))
    }

    @Test
    fun homeAutomation_usesDriverProfileGreenWithReadableOnOffStates() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val palette = source("ui/theme/RideCardPalette.kt")
        val automation = home.substringAfter("// Single top Automation card:")
            .substringBefore("CompactHomeFilters(")
        val summary = home.substringAfter("private fun DriverProfileSummaryDialog(")
            .substringBefore("private fun DriverProfileSummaryValue(")

        assertTrue(summary.contains("containerColor = MaterialTheme.colorScheme.primary"))
        // Preview B uses the shared deep Emerald surface in both themes.
        assertTrue(automation.contains("containerColor = rideBossAutomationSurface()"))
        assertTrue(automation.contains("rideBossAutomationBorder()"))
        assertTrue(palette.contains("rideBossSoftSurface(Color(0xFF064E43), Color(0xFF0D3034))"))
        assertTrue(palette.contains("Color(0xFFF0FBF5)"))
        assertTrue(palette.contains("Color(0xFFC4DED2)"))

        // Runtime status remains readable and derived from the real requested/service state.
        assertTrue(automation.contains("!requestedRunning -> \"OFF\""))
        assertTrue(automation.contains("runtimeHealth == com.example.service.RuntimeHealth.HEALTHY -> \"ON\""))
        assertTrue(automation.contains("else -> runtimeHealth.label"))
        assertTrue(automation.contains("modifier = Modifier.testTag(\"home_automation_status\")"))
        assertTrue(automation.contains("rideBossSoftSurface(Color(0xFFC62828), Color(0xFFFF858D))"))
        assertTrue(automation.contains("rideBossSoftSurface(Color(0xFF167A49), Color(0xFF91E5B2))"))
        assertTrue(automation.contains("else -> rideBossSoftSurface(Color(0xFF8A5A00), Color(0xFFFFD17A))"))
        assertTrue(automation.contains("color = automationStatusColor"))
        assertTrue(automation.contains("text = if (requestedRunning) \"PAUSE RIDE BOSS\" else \"START RIDE BOSS\""))
        assertTrue(automation.contains("Icons.Default.Pause else Icons.Default.PlayArrow"))
        assertTrue(automation.contains("onClick = onToggleRideBoss"))
        assertTrue(automation.contains("if (requestedRunning) Modifier"))
        assertTrue(home.contains("onToggleRideBoss = {"))
        assertTrue(home.contains("onToggleRideBoss { missing ->"))
        assertTrue(home.contains("missingPermissionDialog = missing"))
        assertTrue(main.contains("onToggleRideBoss = { onMissingPermission ->"))
        assertTrue(main.contains("appViewModel.toggleRideBoss(context, onMissingPermission)"))
        assertTrue(automation.contains("onClick = onReconnectAccessibility"))
        assertTrue(home.contains("onOpenPermissionSettings(MissingPermissionType.ACCESSIBILITY)"))

        // Keep the existing traffic-safety reminder and START-button visual finish.
        assertTrue(home.contains("home_traffic_safety_badge"))
        assertTrue(home.contains("imageVector = Icons.Default.Warning"))
        assertTrue(home.contains("Color(0xFFFFA627)"))
        assertTrue(home.contains("Color(0xFFFFD452)"))
        assertTrue(automation.contains("Brush.horizontalGradient("))
        assertTrue(automation.contains("Color(0xFFBFFFCB)"))
        assertTrue(automation.contains("Color(0xFFB0FBC0)"))
        assertTrue(automation.contains("Color(0xFFA4F0B9)"))
        assertTrue(automation.contains("Color(0xFFD6FFE0).copy(alpha = 0.82f)"))
        assertTrue(automation.contains(".height(52.dp)"))
        assertTrue(automation.contains("shape = RoundedCornerShape(12.dp)"))
        assertTrue(automation.contains("containerColor = if (requestedRunning) CrimsonRed else Color.Transparent"))
        assertTrue(automation.contains("contentColor = if (requestedRunning) Color.White else Color(0xFF093921)"))
        assertTrue(automation.contains("fontWeight = FontWeight.Bold"))
        assertTrue(home.contains("home_safety_reminder"))
        assertTrue(home.contains("Set your Ride Boss preferences before starting your trip. Do not change settings while driving."))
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
        val common = source("ui/components/CommonComponents.kt")
        val editableProfile = source("ui/screens/account/ReadOnlyProfileScreen.kt")
        val summary = home.substringAfter("private fun DriverProfileSummaryDialog(")
            .substringBefore("private fun DriverProfileSummaryValue(")

        assertTrue(home.contains("home_profile_logo"))
        // The shared Preview B header owns click handling; Home supplies the summary callback.
        assertTrue(common.contains("fun RideBossBrandHeader("))
        assertTrue(common.contains(".then(if (onLogoClick != null) Modifier.clickable(onClick = onLogoClick) else Modifier)"))
        assertTrue(common.contains("painterResource(id = R.drawable.ride_boss_selected_icon)"))
        assertTrue(home.contains("onLogoClick = { showDriverProfileSummary = true }"))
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
        assertFalse(summary.contains("Save Profile Changes"))
        assertFalse(summary.contains("OutlinedTextField("))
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
        assertFalse(filters.contains("DynamicFilterSection("))
        assertTrue(common.contains("fun RideFilterSettingsCard("))
        assertTrue(common.contains("val palette = rideBossMainFilterCardColors()"))
        assertTrue(common.contains("containerColor = palette.background"))
        assertTrue(dynamic.contains("val accent = rideBossSoftSurface(Color(0xFF286A43), Color(0xFFA7DEC0))"))
        assertTrue(dynamic.contains("val palette = if (extra) {"))
        // Extra Amount Filters use their own Emerald shade; normal Multiple Filters use a separate sage shade.
        assertTrue(dynamic.contains("background = rideBossSoftSurface(Color(0xFFE8F6F0), Color(0xFF1E3A34))"))
        assertTrue(dynamic.contains("border = rideBossSoftSurface(Color(0xFFB8DCCB), Color(0xFF4D8873))"))
        assertTrue(dynamic.contains("background = rideBossSoftSurface(Color(0xFFEAF5EE), Color(0xFF203B2C))"))
        assertTrue(dynamic.contains("border = rideBossSoftSurface(Color(0xFFBBD7C2), Color(0xFF4D795C))"))
        assertTrue(dynamic.contains("containerColor = palette.background"))
        assertTrue(dynamic.contains("color = palette.border"))
        assertTrue(dynamic.contains("onMasterEnabledChange: (Boolean) -> Unit"))
        assertTrue(dynamic.contains("onCheckedChange = onMasterEnabledChange"))
        assertTrue(dynamic.contains("onPersistRules(updated, message, rules)"))
        assertTrue(dynamic.contains("validateAndPersist(updated, com.example.model.DirectSaveText.individualFilter("))
        assertTrue(dynamic.contains("onValueChange = { raw ->"))
        assertTrue(common.contains("SolidColor(palette.border)"))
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
        assertTrue(home.contains("home_supported_platforms"))
        assertTrue(home.contains("Supported Platforms"))
        assertTrue(home.contains("name = \"Rapido\""))
        assertTrue(home.contains("statusBadge = \"ALWAYS ON\""))
        assertTrue(home.contains("isLocked = true"))
        assertTrue(home.contains("onToggle = {}"))
        assertTrue(home.indexOf("SupportedPlatformsCard(") >
            home.indexOf("LimitedHomeDashboard("))
        assertFalse(filters.contains("Supported Platforms"))
        assertFalse(filters.contains("CompactPlatformItem("))
        assertTrue(home.contains("DynamicFilterSection("))
        assertFalse(filters.contains("DynamicFilterSection("))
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
        assertFalse(filters.contains("onPersistDynamic(true, updated, message, before)"))
        assertFalse(filters.contains("SAVE FILTERS 4–6"))
    }

    @Test
    fun homeOwnsMultipleRideFiltersAndFiltersTabHasNoExtraAmountSection() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        assertTrue(home.contains("title = \"Multiple Filters\""))
        assertTrue(home.contains("rules = config.effectiveNormalFilters()"))
        assertFalse(filters.contains("config.extraAmountFilters"))
        assertFalse(filters.contains("extra = true"))
        assertFalse(filters.contains("filters_extra_amount_filters"))
        assertFalse(filters.contains("DirectFilterToggle.EXTRA_MASTER"))
        assertFalse(filters.contains("DynamicFilterSection("))
        assertTrue(dynamic.contains("MAX_NORMAL_RULES"))
        assertTrue(dynamic.contains("MAX_EXTRA_RULES"))
        assertTrue(dynamic.contains("onPersistRules"))
        assertFalse(filters.contains("SAVE FILTERS 4–6"))
        assertFalse(filters.contains("isFilter4Enabled"))
    }

    @Test
    fun multipleFilterRowsAreNumberedOneThroughTenWithinTheirOwnSection() {
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val limits = source("model/DynamicFilterRule.kt")
        assertTrue(dynamic.contains("val visibleNumber = index + 1"))
        assertTrue(dynamic.contains("\"MULTIPLE FILTER \$visibleNumber\""))
        assertTrue(dynamic.contains("\"Multiple Filter \$visibleNumber\""))
        assertTrue(limits.contains("const val MAX_NORMAL_RULES = 10"))
        assertTrue(limits.contains("const val MAX_EXTRA_RULES = 5"))
        assertTrue(dynamic.contains("text = \"\$sectionDisplayTitle (Max \$maxRules)\""))
    }

    @Test
    fun homeSectionsDefaultCollapsedAndMultipleMasterStatusUsesCleanSeparator() {
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val timeBased = source("ui/components/TimeBasedOrderFiltersCard.kt")
        val settings = source("ui/screens/settings/AdminSettingsScreen.kt")
        val homeControls = settings.substringAfter("fun HomeRideControlFeatures(")
            .substringBefore("private fun adminFlexNumber(")

        // Match Multiple Filters: leaving Home and returning starts each section collapsed.
        assertTrue(dynamic.contains("var expanded by remember { mutableStateOf(false) }"))
        assertTrue(timeBased.contains("var expanded by remember { mutableStateOf(false) }"))
        assertTrue(homeControls.contains("var extraRideControlsExpanded by remember { mutableStateOf(false) }"))

        // The Multiple Filters master status must not contain mojibake separators.
        assertTrue(dynamic.contains("\$enabledCount active | Saved rows highlighted"))
        assertFalse(dynamic.contains("â€¢"))
    }

    @Test
    fun filtersPage_vehicleIllustrationsAppearOnlyBelowSaveButton() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        assertTrue(filters.contains("Supported Vehicle Types"))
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

        assertTrue(source.contains("DirectFilterToggle.QUICK_RANDOM"))
        assertTrue(source.contains("toggle_fastest_mode"))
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

        val multipleFiltersPosition = home.indexOf("title = \"Multiple Filters\"")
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
        assertTrue(homeControls.contains("extra_ride_controls_toggle"))
        assertTrue(homeControls.contains("if (extraRideControlsExpanded)"))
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
        val areaPalette = source("ui/theme/RideCardPalette.kt")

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
        assertTrue(home.contains("rideBossAutomationSurface()"))
        // GO TO cards use semantic green; NO GO cards use semantic red/rose in both themes.
        assertTrue(areas.contains("rideBossAreaGroupColors(noGo = false, paletteIndex = paletteIndex)"))
        assertTrue(areas.contains("rideBossAreaGroupColors(noGo = true, paletteIndex = paletteIndex)"))
        assertTrue(areaPalette.contains("Color(0xFFEEF7F0)"))
        assertTrue(areaPalette.contains("Color(0xFF20382B)"))
        assertTrue(areaPalette.contains("Color(0xFFFFF2F3)"))
        assertTrue(areaPalette.contains("Color(0xFF39272C)"))
        assertTrue(areas.contains("val masterColor = if (selectedGoTo) PrimaryForest else CrimsonRed"))
        assertTrue(areas.contains("val states = if (selectedGoTo) goToGroups.map { it.isEnabled }"))
        assertTrue(areas.contains("else noGoAreas.map { it.isEnabled }"))
        assertTrue(areas.contains("val masterOn = states.isNotEmpty() && states.all { it }"))
        assertTrue(areas.contains("checked = masterOn"))
        assertTrue(areas.contains("checkedTrackColor = masterColor"))
        assertTrue(areas.contains("checked = group.isEnabled"))
        assertTrue(areas.contains("onCheckedChange = onToggle"))
        assertTrue(areas.contains("if (selectedGoTo) onToggleGoToMaster(checked)"))
        assertTrue(areas.contains("else onToggleNoGoMaster(checked)"))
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
    fun globalFilterModeAndExtraAmountControlsAreRemovedFromFiltersTab() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")

        assertFalse(filters.contains("GlobalFilterModeCard("))
        assertFalse(filters.contains("Global Filter Mode"))
        assertFalse(filters.contains("Fare Only"))
        assertFalse(filters.contains("Distance Only"))
        assertFalse(filters.contains("onSaveGlobalFilterMode"))
        assertFalse(main.contains("onSaveGlobalFilterMode = filtersViewModel::saveGlobalFilterMode"))
        assertTrue(main.contains("BottomTab.FILTERS ->"))
    }


    @Test
    fun homeShowsOneStandardActivationAboveMainAndTimeBasedActivationBetweenMultipleAndTimeBased() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val timeBased = source("ui/components/TimeBasedOrderFiltersCard.kt")

        val standardActivation = home.indexOf("testTag = \"standard_filter_family_activation\"")
        val mainFilter = home.indexOf("title = \"Main Filter\"")
        val multipleFilters = home.indexOf("title = \"Multiple Filters\"")
        val timeBasedActivation = home.indexOf("testTag = \"time_based_filter_family_activation\"")
        val timeBasedCard = home.indexOf("TimeBasedOrderFiltersCard(")

        assertTrue("The single Standard activation must appear above Main Filter", standardActivation >= 0 && standardActivation < mainFilter)
        assertTrue("Time-Based activation must sit below Multiple Filters", multipleFilters >= 0 && multipleFilters < timeBasedActivation)
        assertTrue("Time-Based activation must sit above the Time-Based card", timeBasedActivation >= 0 && timeBasedActivation < timeBasedCard)
        assertEquals(1, Regex("""buttonLabel = "Activate Standard Filters"""").findAll(home).count())
        assertEquals(1, Regex("""buttonLabel = "Activate Time-Based Filters"""").findAll(home).count())
        assertEquals(1, Regex("onActivate = onActivateStandardFilterFamily").findAll(home).count())
        assertEquals(1, Regex("onActivate = onActivateTimeBasedFilterFamily").findAll(home).count())
        assertEquals("Main and Multiple Filters share the Standard-family pause state", 2,
            Regex("paused = timeBasedModeActive").findAll(home).count())

        val mainScreen = source("ui/screens/main/MainScreen.kt")
        val filtersViewModel = source("viewmodel/FiltersViewModel.kt")
        val standardActivationHandler = filtersViewModel.substringAfter("fun activateStandardFilterFamily()")
            .substringBefore("fun setDirectDynamicRules(")
        assertTrue(mainScreen.contains("onActivateStandardFilterFamily = filtersViewModel::activateStandardFilterFamily"))
        assertTrue(standardActivationHandler.contains("setActiveRideFilterFamilyMode(RideFilterFamilyMode.STANDARD)"))
        assertFalse(standardActivationHandler.contains("setDirectToggle("))
        assertTrue(home.contains("if (timeBasedModeActive)"))
        assertTrue(home.contains("if (!timeBasedModeActive)"))
        assertFalse(timeBased.contains("Text(\"Activate Time-Based Filters\")"))
    }

    @Test
    fun onlyFiveSupportedOrderFiltersRemainAndRetiredModesAreInert() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val preferences = source("repository/RidePreferencesRepository.kt")
        val rules = source("rules/RideRuleEngine.kt")
        val filterModel = source("model/RideFilter.kt")
        val dynamicRules = source("model/DynamicFilterRule.kt")
        val timeBasedCard = source("ui/components/TimeBasedOrderFiltersCard.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val common = source("ui/components/CommonComponents.kt")
        val adminSettings = source("ui/screens/settings/AdminSettingsScreen.kt")

        // The supported order-filter set is exactly these five components.
        assertTrue(home.contains("title = \"Main Filter\""))
        assertTrue(home.contains("title = \"Multiple Filters\""))
        assertTrue(home.contains("TimeBasedOrderFiltersCard("))
        assertTrue(home.contains("SmartOrderAcceptHomeCard("))
        assertTrue(timeBasedCard.contains("Time-Based Filters"))
        assertTrue(timeBasedCard.contains("Smart Order Accept"))
        assertTrue(timeBasedCard.contains("Icons.Default.Close"))
        assertTrue(timeBasedCard.contains("tint = CrimsonRed"))
        assertTrue(timeBasedCard.contains("time_based_delete_row_"))
        assertTrue(timeBasedCard.contains("time_based_delete_confirmation"))
        assertTrue(timeBasedCard.contains("time_based_delete_confirm"))
        assertTrue(timeBasedCard.contains("time_based_delete_cancel"))
        assertTrue(timeBasedCard.contains("Tap Save to apply the deletion"))
        assertTrue(timeBasedCard.contains("Text(\"Delete\")"))
        assertTrue(dynamic.contains("multiple_filter_delete_confirmation"))
        assertTrue(dynamic.contains("tint = CrimsonRed"))
        assertTrue(dynamic.contains("multiple_filter_delete_confirm"))
        assertTrue(dynamic.contains("multiple_filter_delete_cancel"))
        assertTrue(dynamic.contains("pendingDeleteDraft = draft"))
        assertTrue(dynamic.contains("Undo filter deletion"))
        assertTrue(dynamic.contains("placeholder = if (extra) \"\" else \"75\""))
        assertTrue(dynamic.contains("placeholder = if (extra) \"\" else \"1.2\""))
        assertTrue(dynamic.contains("placeholder = if (extra) \"\" else \"30.5\""))
        assertTrue(dynamic.contains("fontSize = 12.sp,\n                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)"))

        // Main Filter examples are UI placeholders only, never pre-filled saved values.
        assertTrue(home.contains("minFarePlaceholder = \"80\""))
        assertTrue(home.contains("maxPickupPlaceholder = \"1.0\""))
        assertTrue(home.contains("maxDropPlaceholder = \"15.0\""))
        assertTrue(common.contains("minFarePlaceholder: String = \"\""))
        assertTrue(common.contains("maxPickupPlaceholder: String = \"\""))
        assertTrue(common.contains("maxDropPlaceholder: String = \"\""))
        assertTrue(common.contains("placeholder = minFarePlaceholder"))
        assertTrue(common.contains("placeholder = maxPickupPlaceholder"))
        assertTrue(common.contains("placeholder = maxDropPlaceholder"))
        assertTrue(common.contains("onSurfaceVariant.copy(alpha = 0.42f)"))
        assertTrue(filters.contains("Quick Random"))
        assertFalse(home.contains("Extra Amount Filters"))
        assertFalse(filters.contains("Extra Amount Filters"))
        assertFalse(filters.contains("Global Filter Mode"))
        assertFalse(adminSettings.contains("Extra Amount Filters"))

        // Main and Multiple filters remain available on Home.
        assertTrue(home.contains("title = \"Main Filter\""))
        assertTrue(home.contains("title = \"Multiple Filters\""))
        assertTrue(home.contains("config.effectiveNormalFilters()"))

        // Retired controls are absent from the active Filters screen.
        assertFalse(filters.contains("GlobalFilterModeCard("))
        assertFalse(filters.contains("Global Filter Mode"))
        assertFalse(filters.contains("config.extraAmountFilters"))
        assertFalse(filters.contains("extra = true"))
        assertFalse(filters.contains("DirectFilterToggle.EXTRA_MASTER"))

        // All persisted filter families remain represented in the data and repository.
        assertTrue(preferences.contains("DirectFilterToggle.MULTIPLE_MASTER"))
        assertTrue(preferences.contains("DirectFilterToggle.EXTRA_MASTER"))
        assertTrue(preferences.contains("Keys.MULTIPLE_FILTERS_MASTER"))
        assertTrue(preferences.contains("Keys.EXTRA_FILTERS_MASTER"))
        assertTrue(filterModel.contains("filterMode"))
        assertTrue(filterModel.contains("additionalNormalFilters"))
        assertTrue(filterModel.contains("extraAmountFilters"))
        assertTrue(dynamicRules.contains("fromLegacy"))

        // Legacy fields remain persisted for backup compatibility, but engine ignores them.
        assertTrue(rules.contains("effectiveNormalFilters()"))
        assertFalse(rules.contains("filterConfig.extraAmountFilters"))
        assertTrue(rules.contains("FilterCandidate"))
        assertFalse(rules.contains("filterConfig.filterMode"))
        assertFalse(rules.contains("config.filterMode"))
    }

    @Test
    fun smartOrderAccept_runsOnlyAfterAreaFiltersAndTimeBasedGates() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val tracker = source("model/SmartOrderSkipTracker.kt")
        val scorer = source("model/SmartOrderScorer.kt")
        val rules = source("rules/RideRuleEngine.kt")
        val home = source("ui/screens/home/HomeScreen.kt")

        val configuredRules = coordinator.indexOf("var ruleResult = evaluateConfiguredRide()")
        val timeBasedGate = coordinator.indexOf("filterConfig.timeBasedFiltersMasterEnabled", configuredRules)
        val smartStage = coordinator.indexOf("smartOrderLiveSkipTracker.evaluateIfEligible", configuredRules)
        val liveAcceptAction = coordinator.indexOf(
            "if (ruleResult.decision == RuleDecision.ACCEPT)",
            smartStage
        )
        assertTrue(configuredRules >= 0)
        assertTrue("Time-Based gate must follow the normal Area/filter evaluation", timeBasedGate > configuredRules)
        assertTrue("Smart scoring must follow the optional Time-Based gate", smartStage > timeBasedGate)
        assertTrue("Live Accept dispatch must follow Smart scoring", liveAcceptAction > smartStage)

        assertTrue(tracker.contains("liveRuntime"))
        assertTrue(tracker.contains("offer.platform == RidePlatform.RAPIDO"))
        assertTrue(tracker.contains("filterConfig.isSmartOrderAcceptEnabled"))
        assertTrue(tracker.contains("autoAcceptEnabled"))
        assertTrue(tracker.contains("ruleResult.decision == RuleDecision.ACCEPT"))
        assertTrue(tracker.contains("!offer.isBundleOrder || filterConfig.isBundleOrdersEnabled"))
        assertTrue(tracker.contains("!offer.isMultiStopOrder || filterConfig.isMultiStopOrdersEnabled"))
        assertTrue(tracker.contains("hasExactGoToMatch = !ruleResult.matchedWord.isNullOrBlank()"))

        val noGo = rules.indexOf("val matchedNoGo =")
        val goTo = rules.indexOf("val enabledGoToGroups")
        val normalAndExtra = rules.indexOf("val candidates =")
        assertTrue("NO GO must be evaluated before GO TO", noGo >= 0 && noGo < goTo)
        assertTrue("GO TO must be evaluated before Main/Multiple filter candidates", goTo < normalAndExtra)

        assertTrue(scorer.contains("const val TARGET_SCORE = 80"))
        assertTrue(scorer.contains("const val SAFETY_FLOOR_SCORE = 50"))
        assertTrue(scorer.contains("SmartOrderDecision.SKIP_MISSING_DATA"))
        assertTrue(scorer.contains("safeScore >= TARGET_SCORE"))
        assertTrue("Missing Smart Order score data must fail closed", scorer.contains("score = null"))
        assertTrue("Smart Order UI switch must be wired to saved configuration", home.contains("enabled = config.isSmartOrderAcceptEnabled"))
        assertTrue(home.contains("DirectFilterToggle.SMART_ORDER_ACCEPT"))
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
        // Rejected and Filtered are separate outcomes; only AREA_FILTERED is filtered.
        assertEquals(1, totals.filtered)
        assertEquals(1, totals.rejected)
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
    fun multiStopBadRideAlertUsesSharedCoordinatorDisplayPath() {
        val service = source("service/RideAccessibilityService.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(!service.contains("showBadRideAlert("))
        assertTrue(coordinator.contains("RAPIDO_MULTI_STOP_IGNORED"))
        assertTrue(coordinator.contains("filterConfig.isAutoRejectBadOrdersEnabled"))
    }
    @Test
    fun timeBasedRuleSwitches_showCenteredStateAndSaveFeedback() {
        val card = source("ui/components/TimeBasedOrderFiltersCard.kt")
        val home = source("ui/screens/home/HomeScreen.kt")

        assertTrue(card.contains("actionSnackbarHost: SnackbarHostState"))
        assertTrue(card.contains("text = if (draft.enabled) \"ON\" else \"OFF\""))
        assertTrue(card.contains("textAlign = TextAlign.Center"))
        assertTrue(card.contains("actionSnackbarHost.showSnackbar("))
        assertTrue(card.contains("Tap Save to apply."))
        assertTrue(home.contains("actionSnackbarHost = actionSnackbarHost"))
        assertFalse(card.contains("Modifier.size(40.dp).testTag(\"time_based_row_switch_\$index\")"))
        assertTrue(card.contains("placeholder = { Text(\"₹100\""))
        assertTrue(card.contains("placeholder = { Text(\"0.8\""))
        assertTrue(card.contains("placeholder = { Text(\"35\""))
        assertEquals(3, Regex("copy\\(alpha = 0\\.42f\\)").findAll(card).count())
    }


    @Test
    fun acceptedOrderVoiceUsesBothPositiveRapidoConfirmationRoutes() {
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val service = source("service/RideAccessibilityService.kt")
        assertTrue(service.contains("val newCoordinator = RideProcessingCoordinator(\n            context = applicationContext,"))
        val immediate = coordinator.substringAfter(
            "is com.example.platform.RapidoAcceptResult.Confirmed -> {"
        ).substringBefore("is com.example.platform.RapidoAcceptResult.PendingConfirmation -> {")
        assertTrue(immediate.contains("immediateRapidoConfirmed = true"))
        assertTrue(coordinator.contains("if (immediateRapidoConfirmed && !alreadyProcessed)"))
        assertTrue(coordinator.contains("queueConfirmedRapidoVoice("))
        val pendingConfirmation = coordinator.substringAfter("suspend fun onRapidoConfirmed")
        assertTrue(pendingConfirmation.contains("queueConfirmedRapidoVoice("))
        assertTrue(coordinator.contains("private fun queueConfirmedRapidoVoice("))
    }


    @Test
    fun badRideAlertUsesReadableAmberTypographyWithoutRideBossIcon() {
        val overlay = source("service/RideOverlayManager.kt")
        val banner = overlay.substringAfter("internal fun buildBadRideBannerView")
            .substringBefore("private fun showBadRideBanner")
        assertTrue(banner.contains("setTextColor(0xFFFFFFFF.toInt())"))
        assertTrue(banner.contains("Typeface.create(\"sans-serif\", Typeface.BOLD)"))
        assertTrue(banner.contains("setTextColor(0xFFFFE8BF.toInt())"))
        assertTrue(banner.contains("setTextColor(0xFFFFC766.toInt())"))
        assertFalse(banner.contains("getApplicationIcon"))
        assertFalse(banner.contains("loadIcon"))
        assertFalse(banner.contains("ImageView"))
    }

}