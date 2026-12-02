package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
        assertTrue(home.indexOf("home_automation_card") < home.indexOf("CompactHomeFilters("))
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

        assertTrue(summary.contains("containerColor = MaterialTheme.colorScheme.primaryContainer"))
        // Automation uses an independently tuned semantic palette for each theme.
        assertTrue(automation.contains("val uiPalette = rideBossSemanticPalette()"))
        assertTrue(automation.contains("uiPalette.automationSurface"))
        assertTrue(automation.contains("uiPalette.automationBorder"))
        assertTrue(automation.contains("uiPalette.automationTitle"))
        assertTrue(automation.contains("uiPalette.automationBody"))
        assertTrue(automation.contains("uiPalette.automationOff"))
        assertTrue(automation.contains("uiPalette.automationOn"))
        assertTrue(automation.contains("uiPalette.automationWaiting"))
        assertTrue(automation.contains("color = automationStatusColor"))
        assertTrue(automation.contains("containerColor = if (requestedRunning) MaterialTheme.colorScheme.error else Color.Transparent"))
        assertTrue(automation.contains("if (requestedRunning) Modifier"))
        assertTrue(source.contains("home_traffic_safety_badge"))
        assertTrue(source.contains("imageVector = Icons.Default.Warning"))
        assertTrue(source.contains("Color(0xFFFFA627)"))
        assertTrue(source.contains("Color(0xFFFFD452)"))
        assertTrue(automation.contains("Brush.horizontalGradient("))
        assertTrue(automation.contains("uiPalette.startButtonTop"))
        assertTrue(automation.contains("uiPalette.startButtonMiddle"))
        assertTrue(automation.contains("uiPalette.startButtonBottom"))
        assertTrue(automation.contains("Color(0xFFD6FFE0).copy(alpha = 0.82f)"))
        assertTrue(automation.contains(".height(52.dp)"))
        assertTrue(automation.contains("shape = RoundedCornerShape(12.dp)"))
        assertTrue(automation.contains("Icons.Default.Pause else Icons.Default.PlayArrow"))
        assertTrue(automation.contains("contentColor = if (requestedRunning) MaterialTheme.colorScheme.onError else uiPalette.startButtonText"))
        assertTrue(automation.contains("fontWeight = FontWeight.Bold"))
        assertTrue(automation.contains("onClick = onToggleRideBoss"))
        assertTrue(automation.contains("onClick = onReconnectAccessibility"))
        assertTrue(source.contains("home_safety_reminder"))
        assertTrue(source.contains("Set your Ride Boss preferences before starting your trip. Do not change settings while driving."))
    }


    @Test
    fun globalTheme_supportsSystemManualModesAndSharedScreenTokens() {
        val activity = source("MainActivity.kt")
        val theme = source("ui/theme/Theme.kt")
        val colors = source("ui/theme/Color.kt")
        val soft = source("ui/theme/SoftEmeraldColors.kt")
        val cards = source("ui/theme/RideCardPalette.kt")
        val common = source("ui/components/CommonComponents.kt")
        val dynamic = source("ui/components/DynamicFilterSection.kt")
        val filters = source("ui/screens/filters/RideFiltersScreen.kt")
        val home = source("ui/screens/home/HomeScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val history = source("ui/screens/history/RideHistoryScreen.kt")
        val areas = source("ui/screens/areas/AreasScreen.kt")
        val more = source("ui/screens/more/MoreScreen.kt")

        assertTrue(activity.contains("isSystemInDarkTheme()"))
        assertTrue(activity.contains("isAppearanceLightStatusBars = !darkTheme"))
        assertTrue(activity.contains("isAppearanceLightNavigationBars = !darkTheme"))
        assertTrue(theme.contains("darkColorScheme("))
        assertTrue(theme.contains("lightColorScheme("))
        assertTrue(colors.contains("RideBossLightSemanticPalette"))
        assertTrue(colors.contains("RideBossDarkSemanticPalette"))
        assertTrue(soft.contains("RideSoftMintDark"))
        assertTrue(cards.contains("MaterialTheme.colorScheme.onSurface"))
        assertTrue(common.contains("rideBossOutlinedTextFieldColors()"))
        assertTrue(dynamic.contains("rideBossOutlinedTextFieldColors()"))
        assertTrue(filters.contains("rideBossOutlinedTextFieldColors()"))
        assertTrue(home.contains("themeMode == \"SYSTEM\""))
        assertTrue(home.contains("themeMode == \"LIGHT\""))
        assertTrue(home.contains("themeMode == \"DARK\""))
        assertTrue(home.contains("rideBossSemanticPalette()"))
        assertTrue(home.contains("bottom = 36.dp"))
        assertTrue(main.contains(".consumeWindowInsets(innerPadding)"))
        assertTrue(history.contains("FlowRow("))
        assertTrue(areas.contains("MaterialTheme.colorScheme.primary"))
        assertTrue(more.contains("rideBossSemanticPalette().featureSurface"))
    }

    @Test
    fun lightAndDarkSemanticPalettesMeetWcagContrastTargets() {
        val palettes = listOf(
            "Light" to com.example.ui.theme.RideBossLightSemanticPalette,
            "Dark" to com.example.ui.theme.RideBossDarkSemanticPalette
        )
        palettes.forEach { (name, palette) ->
            val textPairs = listOf(
                "Accepted" to (palette.acceptedForeground to palette.acceptedSurface),
                "Filtered" to (palette.filteredForeground to palette.filteredSurface),
                "Not Confirmed" to (palette.notConfirmedForeground to palette.notConfirmedSurface),
                "Skipped" to (palette.skippedForeground to palette.skippedSurface),
                "Automation title" to (palette.automationTitle to palette.automationSurface),
                "Automation body" to (palette.automationBody to palette.automationSurface),
                "Automation OFF" to (palette.automationOff to palette.automationSurface),
                "Automation ON" to (palette.automationOn to palette.automationSurface),
                "Automation waiting" to (palette.automationWaiting to palette.automationSurface),
                "Feature card" to (palette.featureForeground to palette.featureSurface),
                "GO TO" to (palette.goToForeground to palette.goToSurface),
                "NO GO" to (palette.noGoForeground to palette.noGoSurface)
            )
            textPairs.forEach { (label, pair) ->
                val ratio = contrastRatio(pair.first, pair.second)
                assertTrue("$name $label contrast $ratio:1 is below 4.5:1", ratio >= 4.5)
            }

            for ((label, border, surface) in listOf(
                Triple("Field", palette.fieldBorder, palette.fieldSurface),
                Triple("Feature", palette.featureBorder, palette.featureSurface),
                Triple("Automation", palette.automationBorder, palette.automationSurface)
            )) {
                val ratio = contrastRatio(border, surface)
                assertTrue("$name $label border contrast $ratio:1 is below 3:1", ratio >= 3.0)
            }

            listOf(
                palette.startButtonTop,
                palette.startButtonMiddle,
                palette.startButtonBottom
            ).forEach { surface ->
                assertTrue(
                    "$name START button text contrast below 4.5:1",
                    contrastRatio(palette.startButtonText, surface) >= 4.5
                )
            }
        }
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val first = foreground.luminance().toDouble()
        val second = background.luminance().toDouble()
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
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
        assertTrue(main.contains("indicatorColor = MaterialTheme.colorScheme.primaryContainer"))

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
        assertTrue(dynamic.contains("rideBossCardColors(if (extra) index + 10 else index)"))
        assertTrue(dynamic.contains("containerColor = palette.background"))
        assertTrue(common.contains("SolidColor(palette.border)"))
        assertTrue(dynamic.contains("color = palette.border"))
        assertTrue(common.contains("rideBossSwitchColors()"))
        assertTrue(dynamic.contains("rideBossSwitchColors()"))
        assertTrue(theme.contains("rideBossSemanticPalette().goToSurface"))
        assertTrue(theme.contains("MaterialTheme.colorScheme.surfaceVariant"))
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
    fun errorActionButtons_useOnErrorForEveryLightAndDarkTheme() {
        val areas = source("ui/screens/areas/AreasScreen.kt")
        val home = source("ui/screens/home/HomeScreen.kt")
        val history = source("ui/screens/history/RideHistoryScreen.kt")

        assertTrue(areas.contains("containerColor = MaterialTheme.colorScheme.error"))
        assertTrue(areas.contains("contentColor = MaterialTheme.colorScheme.onError"))
        assertTrue(areas.contains("Text(\"Add\", color = MaterialTheme.colorScheme.onError)"))
        assertTrue(areas.contains("Text(\"Save Group\", color = MaterialTheme.colorScheme.onError)"))
        assertTrue(areas.contains("Text(\"Save\", color = MaterialTheme.colorScheme.onError)"))
        assertTrue(areas.contains("Text(\"Delete\", color = MaterialTheme.colorScheme.onError)"))
        assertTrue(home.contains("contentColor = MaterialTheme.colorScheme.onError"))
        assertTrue(history.contains("contentColor = MaterialTheme.colorScheme.onError"))
        assertTrue(history.contains("Text(\"Clear All\", color = MaterialTheme.colorScheme.onError)"))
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
    fun adminPickupGuard_isInAdminSettingsNotHome_andReusesSavedDirectControls() {
        val home = source("ui/screens/home/HomeScreen.kt")
        val settings = source("ui/screens/settings/AdminSettingsScreen.kt")
        val navigation = source("ui/navigation/RideBossNavGraph.kt")
        val preferences = source("repository/RidePreferencesRepository.kt")
        assertFalse(home.contains("pickup_reject_guard_card"))
        assertFalse(home.contains("pickup_reject_guard_toggle"))
        assertTrue(settings.contains("if (!isAdmin) return"))
        for (tag in listOf("pickup_reject_guard_card", "pickup_reject_guard_toggle",
            "pickup_reject_guard_max_km", "pickup_reject_guard_save")) {
            assertTrue(settings.contains(tag))
        }
        assertTrue(settings.contains("Save Max Pickup before turning Manual Choice ON."))
        assertTrue(settings.contains("Rejects rides beyond your pickup limit."))
        assertTrue(settings.contains("colors = rideBossSwitchColors()"))
        assertTrue(navigation.contains("isAdmin = user?.isAdminAccount() == true"))
        assertTrue(navigation.contains("config = pickupGuardConfig"))
        assertTrue(navigation.contains("filtersViewModel.setDirectToggle(DirectFilterToggle.PICKUP_REJECT_GUARD, enabled)"))
        assertTrue(navigation.contains("filtersViewModel.setDirectNumeric(DirectNumericField.PICKUP_GUARD_MAX, raw)"))
        assertTrue(navigation.contains("feedback = filtersViewModel.uiToastEvent"))
        assertTrue(preferences.contains("DirectFilterToggle.PICKUP_REJECT_GUARD -> Keys.PICKUP_REJECT_GUARD"))
        assertTrue(preferences.contains("DirectNumericField.PICKUP_GUARD_MAX -> Keys.PICKUP_GUARD_MAX_KM"))
    }

    private fun source(relative: String): String {
        val direct = File("src/main/java/com/example/$relative")
        return if (direct.exists()) direct.readText()
        else File("app/src/main/java/com/example/$relative").readText()
    }
}
