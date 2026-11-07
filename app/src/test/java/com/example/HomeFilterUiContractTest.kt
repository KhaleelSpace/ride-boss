package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HomeFilterUiContractTest {

    @Test
    fun home_keepsCompactAutomation_filters1To3_andProfileLogo() {
        val source = source("ui/screens/home/HomeScreen.kt")

        assertFalse(source.contains("text = \"RIDE CONTROL\""))
        assertTrue(source.contains("home_safety_reminder"))
        assertTrue(source.contains("Set your Ride Boss preferences before starting your trip. Do not change settings while driving."))
        assertTrue(source.contains("home_automation_card"))
        assertTrue(source.contains("home_automation_status"))
        assertTrue(source.contains("toggle_ride_boss_btn"))
        assertTrue(source.indexOf("home_safety_reminder") < source.indexOf("home_automation_card"))
        assertTrue(source.indexOf("home_automation_card") < source.indexOf("CompactHomeFilters("))
        assertTrue(source.contains("Ride Boss Automation"))
        assertTrue(source.contains("START RIDE BOSS"))
        assertTrue(source.contains("SAVE FILTERS 1–3"))
        assertTrue(source.contains("imageVector = Icons.Default.Check"))
        assertTrue(source.contains("RIDE FILTERS"))
        assertTrue(source.contains("FILTER 1"))
        assertTrue(source.contains("Main Filter"))
        assertTrue(source.contains("FILTER 2"))
        assertTrue(source.contains("Filter 2"))
        assertTrue(source.contains("FILTER 3"))
        assertTrue(source.contains("Filter 3"))
        assertTrue(source.contains("home_profile_logo"))

        assertTrue(source.contains("isMainFilterEnabled"))
        assertTrue(source.contains("isFilter2Enabled"))
        assertTrue(source.contains("isFilter3Enabled"))
        assertFalse(source.contains("FILTER 4"))
        assertFalse(source.contains("FILTER 5"))
        assertFalse(source.contains("FILTER 6"))
        assertFalse(source.contains("Global Filter Mode"))
        assertFalse(source.contains("Fare Only"))
    }

    @Test
    fun homeAutomation_usesDriverProfileGreenWithReadableOnOffStates() {
        val source = source("ui/screens/home/HomeScreen.kt")
        val automation = source.substringAfter("// Single top Automation card:")
            .substringBefore("CompactHomeFilters(")
        val summary = source.substringAfter("private fun DriverProfileSummaryDialog(")
            .substringBefore("private fun DriverProfileSummaryValue(")

        assertTrue(summary.contains("containerColor = PrimaryForest"))
        assertTrue(automation.contains("containerColor = PrimaryForest"))
        assertTrue(automation.contains("color = Color.White"))
        assertTrue(automation.contains("color = Color.White.copy(alpha = 0.88f)"))
        assertTrue(automation.contains("!requestedRunning -> Color(0xFFFFB4AB)"))
        assertTrue(automation.contains("runtimeHealth == com.example.service.RuntimeHealth.HEALTHY -> Color(0xFFB8E6C8)"))
        assertTrue(automation.contains("containerColor = if (isRideBossRunning) CrimsonRed else Color.Transparent"))
        assertTrue(automation.contains("if (isRideBossRunning) Modifier"))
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
        assertTrue(automation.contains("contentColor = if (isRideBossRunning) Color.White else Color(0xFF093921)"))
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
        assertTrue(main.contains("indicatorColor = ForestSubtle"))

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
    fun homeAndFilters_useSameSharedFilterCardStyle() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val common = source("ui/components/CommonComponents.kt")

        assertTrue(home.contains("RideFilterSettingsCard("))
        assertTrue(filters.contains("RideFilterSettingsCard("))
        assertFalse(home.contains("private fun HomeFilterCard("))
        assertFalse(filters.contains("private fun SettingsFilterCard("))

        assertTrue(common.contains("fun RideFilterSettingsCard("))
        assertTrue(common.contains("containerColor = if (enabled) NaturalSageContainer else MaterialTheme.colorScheme.surface"))
        assertTrue(common.contains("SolidColor(if (enabled) PrimaryForest else Slate300)"))
        assertTrue(common.contains("width = if (enabled) 1.5.dp else 1.dp"))
        assertTrue(common.contains("text = if (enabled) \"ON\" else \"OFF\""))
        assertTrue(common.contains("checkedTrackColor = PrimaryForest"))
        assertTrue(common.contains("focusedBorderColor = PrimaryForest"))
    }

    @Test
    fun supportedPlatforms_liveAtBottomOfHome_andRemainIndependentOfFilterSaveButtons() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")

        assertTrue(home.contains("home_supported_platforms"))
        assertTrue(home.contains("Supported Platforms"))
        assertTrue(home.contains("name = \"Rapido\""))
        assertTrue(home.contains("name = \"Uber — Coming Soon\""))
        assertTrue(home.contains("name = \"Ola — Coming Soon\""))
        assertTrue(home.contains("statusBadge = \"Experimental\""))
        assertTrue(home.contains("isLocked = true"))
        assertTrue(home.contains("onApplyMainFilter(filterConfig.copy(rapidoEnabled = enabled))"))
        assertTrue(home.contains("val homeFilterDraftKey = config.copy(rapidoEnabled = false)"))
        assertTrue(home.contains("remember(homeFilterDraftKey)"))
        assertTrue(home.indexOf("SupportedPlatformsCard(\n            config = filterConfig") > home.indexOf("LimitedHomeDashboard("))
        assertFalse(filters.contains("Supported Platforms"))
        assertFalse(filters.contains("CompactPlatformItem("))
        assertFalse(filters.contains("rapidoEnabled = rapidoEnabled"))
        assertTrue(filters.contains("SAVE FILTERS 4–6"))
        assertTrue(home.contains("SAVE FILTERS 1–3"))
    }

    @Test
    fun autoRejectToggle_persistsImmediately_withoutDiscardingUnsavedFilterDrafts() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")

        // The toggle commits only the reject flag, even before SAVE FILTERS 4–6 is pressed.
        assertTrue(filters.contains("onApplyChanges(config.copy(isAutoDeclineBadRidesEnabled = enabled))"))
        assertTrue(filters.contains("onCheckedChange = { enabled ->"))
        assertTrue(filters.contains("val filterDraftKey = config.copy(isAutoDeclineBadRidesEnabled = false)"))
        assertTrue(filters.contains("remember(filterDraftKey)"))
        assertTrue(filters.contains("remember(config.isAutoDeclineBadRidesEnabled)"))
        assertTrue(filters.contains("isAutoDeclineBadRidesEnabled = isAutoDeclineBadRides"))
        assertTrue(filters.contains("toggle_auto_reject"))
    }

    @Test
    fun filtersPage_ownsIndependentFilters4To6() {
        val source = source("ui/screens/filters/RideFiltersScreen.kt")

        assertTrue(source.contains("FILTER 4"))
        assertTrue(source.contains("Filter 4"))
        assertTrue(source.contains("isFilter4Enabled"))
        assertTrue(source.contains("filter4FareFilterConfig = FareFilterConfig"))
        assertTrue(source.contains("filter4DistanceFilterConfig = DistanceFilterConfig"))

        assertTrue(source.contains("FILTER 5"))
        assertTrue(source.contains("Filter 5"))
        assertTrue(source.contains("isFilter5Enabled"))
        assertTrue(source.contains("filter5FareFilterConfig = FareFilterConfig"))
        assertTrue(source.contains("filter5DistanceFilterConfig = DistanceFilterConfig"))

        assertTrue(source.contains("FILTER 6"))
        assertTrue(source.contains("Filter 6"))
        assertTrue(source.contains("isFilter6Enabled"))
        assertTrue(source.contains("filter6FareFilterConfig = FareFilterConfig"))
        assertTrue(source.contains("filter6DistanceFilterConfig = DistanceFilterConfig"))

        assertTrue(source.contains("RideFilterSettingsCard("))
        assertTrue(source.contains("SAVE FILTERS 4–6"))
        assertTrue(source.contains("saveSettings()"))
        assertFalse(source.contains("badge = \"FILTER 1\""))
        assertFalse(source.contains("badge = \"FILTER 2\""))
        assertFalse(source.contains("badge = \"FILTER 3\""))
        assertFalse(source.contains("Global Filter Mode"))
    }

    @Test
    fun filtersPage_vehicleIllustrationsAppearOnlyBelowSaveButton() {
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        assertTrue(filters.contains("SAVE FILTERS 4–6"))
        assertTrue(filters.contains("Supported Vehicle Types"))
        assertTrue(filters.indexOf("Supported Vehicle Types") > filters.indexOf("SAVE FILTERS 4–6"))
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
        assertFalse(filters.contains(".height(148.dp)"))
        assertTrue(filters.contains("modifier = Modifier.fillMaxWidth().height(38.dp)"))

        for (name in listOf("auto", "car", "bike")) {
            val path = "src/main/res/drawable/vehicle_${name}_illustration.xml"
            val asset = File(path).takeIf { it.exists() }
                ?: File("app/$path")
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
    fun homeShowsActiveLifetimeFreePlanSummary() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val freePlanGate = home.substringAfter("// Keep Lifetime Free entitlement visible on Home")
            .substringBefore("// Check if user has active membership")

        assertTrue(freePlanGate.contains("user != null && !user.isAdminAccount()"))
        assertTrue(freePlanGate.contains("premiumAccessAllowed && AccessManager.isLifetimeUser(user)"))
        assertTrue(home.contains("home_free_plan_card"))
        assertTrue(home.contains("text = \"FREE PLAN\""))
        assertTrue(home.contains("Lifetime access • No expiry"))
        assertTrue(home.contains("text = \"ACTIVE\""))
    }

    @Test
    fun membershipCurrentStatusCardUsesStackedFullWidthReadableDetails() {
        val membership = source("ui/screens/membership/MembershipScreen.kt")
        val currentStatus = membership.substringAfter("membership_current_status_card")
            .substringBefore("val showTrialCard")
        val detailRows = currentStatus.substringAfter("if (hasActiveAccess && user != null)")
            .substringBefore("\n                    } else {")
        val expiryDetails = detailRows.substringAfter("text = \"Expires\"")

        assertTrue(membership.contains("membership_active_plan_value"))
        assertTrue(membership.contains("membership_remaining_value"))
        assertTrue(membership.contains("membership_expiry_value"))
        assertTrue(detailRows.contains("verticalArrangement = Arrangement.spacedBy(10.dp)"))
        assertTrue(detailRows.contains("text = \"Active Plan\""))
        assertTrue(detailRows.contains("text = \"Remaining\""))
        assertTrue(detailRows.contains("text = \"Expires\""))
        assertFalse(detailRows.contains("Row("))
        assertFalse(detailRows.contains("Modifier.weight(1f)"))
        assertTrue(detailRows.contains(".fillMaxWidth()"))
        assertTrue(detailRows.contains("maxLines = 1"))
        assertTrue(detailRows.contains("softWrap = false"))
        assertFalse(expiryDetails.contains("TextOverflow.Ellipsis"))
    }

    private fun source(relative: String): String {
        val direct = File("src/main/java/com/example/$relative")
        return if (direct.exists()) direct.readText()
        else File("app/src/main/java/com/example/$relative").readText()
    }
}
