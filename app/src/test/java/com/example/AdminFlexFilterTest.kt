package com.example

import com.example.model.DynamicFilterRule
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.GoToGroup
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.model.withAdminOnlyPickupGuard
import com.example.rules.RideRuleEngine
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Independent Admin filter must not interfere with ordinary customers or Rapido action safety. */
class AdminFlexFilterTest {
    private val engine = RideRuleEngine()
    private val blockedArea = listOf(NoGoArea(id = "blocked", name = "Blocked Area", areas = listOf("Blocked Area")))
    private val mismatchGoTo = listOf(GoToGroup(id = "only", name = "Allowed Area", areas = listOf("Allowed Area")))
    private val flex = RideFilterConfig(
        adminFlexFilterEnabled = true,
        adminFlexMinFareRupees = 100f,
        adminFlexMaxPickupKm = 1.0f,
        adminFlexMaxDropKm = 8.0f,
        isMainFilterEnabled = false,
        isFastestModeEnabled = true,
        fastestModeMaxPickupDistanceKm = 0.1f,
        pickupRejectGuardEnabled = true
    )
    private fun ride(
        fare: Float = 125f, pickup: Float? = 0.7f, drop: Float? = 6.0f,
        bundle: Boolean = false, multi: Boolean = false
    ) = RideRuleInput(
        platform = RidePlatform.RAPIDO,
        fareInRupees = fare,
        pickupDistanceKm = pickup,
        dropDistanceKm = drop,
        pickupArea = "Anywhere",
        dropArea = "Blocked Area",
        isBundleOrder = bundle,
        isMultiStopOrder = multi
    )

    @Test fun adminFlexAcceptsOwnThreeCriteriaEvenInNoGoAndOutsideGoToAndWithOtherFiltersOff() {
        val result = engine.evaluateRide(ride(), flex, blockedArea, mismatchGoTo)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("ADMIN_FLEX_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Admin Flex"))
    }

    /** Admin Flex and the existing filters are alternative acceptance paths. */
    @Test fun lowerFareFallsBackToMainFilterRatherThanBeingFilteredByAdminFlex() {
        val config = flex.copy(
            adminFlexMinFareRupees = 200f,
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 100f),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 1.2f, maxDropDistanceKm = 20f
            ),
            // This old pickup-only mode must not hijack the normal fallback.
            isFastestModeEnabled = true,
            fastestModeMaxPickupDistanceKm = 0.1f
        )
        val offer = ride(fare = 150f, pickup = 0.8f, drop = 5f)
        val result = engine.evaluateRide(offer, config)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Admin Flex fallback"))
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(offer, config))
    }

    @Test fun lowerFareFallsBackToAdditionalNormalFilterIfMainDoesNotMatch() {
        val config = flex.copy(
            adminFlexMinFareRupees = 200f,
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 300f),
            additionalNormalFilters = listOf(
                DynamicFilterRule("additional-2", enabled = true,
                    minimumRupees = 110f, maxPickupKm = 1f, maxDropKm = 8f)
            )
        )
        val result = engine.evaluateRide(ride(fare = 125f), config)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("FILTER_2_ACCEPT_RULE", result.appliedRule)
    }

    @Test fun lowerFareFallsBackToVerifiedGreenExtraAmountNotTotalFare() {
        val config = flex.copy(
            adminFlexMinFareRupees = 200f,
            isMainFilterEnabled = false,
            additionalNormalFilters = emptyList(),
            extraAmountFilters = listOf(
                DynamicFilterRule("extra-1", enabled = true,
                    minimumRupees = 35f, maxPickupKm = 1f, maxDropKm = 8f)
            )
        )
        val withTip = ride(fare = 120f).copy(extraAmountInRupees = 40f)
        val result = engine.evaluateRide(withTip, config)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("EXTRA_FILTER_1_ACCEPT_RULE", result.appliedRule)
        assertTrue(result.reason.contains("Header +₹40"))
        assertNotEquals(RuleDecision.ACCEPT,
            engine.evaluateRide(withTip.copy(extraAmountInRupees = null), config).decision)
        assertNotEquals(RuleDecision.ACCEPT,
            engine.evaluateRide(withTip.copy(extraAmountInRupees = 20f), config).decision)
    }

    @Test fun highFareMatchSkipsAreasAndUsesItsOwnPickupAndDropLimits() {
        val config = flex.copy(adminFlexMinFareRupees = 200f,
            adminFlexMaxPickupKm = 1.2f, adminFlexMaxDropKm = 20f)
        val offer = ride(fare = 200f, pickup = 1.2f, drop = 20f)
        val result = engine.evaluateRide(offer, config, blockedArea, mismatchGoTo)
        assertEquals(RuleDecision.ACCEPT, result.decision)
        assertEquals("ADMIN_FLEX_ACCEPT_RULE", result.appliedRule)
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(offer, config))
    }

    @Test fun failedAdminFlexPickupOrDropStillTriesNormalFilters() {
        val config = flex.copy(adminFlexMinFareRupees = 200f,
            adminFlexMaxPickupKm = 1.2f, adminFlexMaxDropKm = 20f,
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 80f),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 3f, maxDropDistanceKm = 30f
            ))
        for (offer in listOf(
            ride(fare = 220f, pickup = 1.5f, drop = 10f),
            ride(fare = 220f, pickup = 0.8f, drop = 22f)
        )) {
            val result = engine.evaluateRide(offer, config)
            assertEquals(RuleDecision.ACCEPT, result.decision)
            assertEquals("STANDARD_ACCEPT_RULE", result.appliedRule)
        }
    }

    @Test fun fallbackPreservesNoGoAndGoToAndAutoReject() {
        val config = flex.copy(adminFlexMinFareRupees = 200f,
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 90f),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f
            ))
        val offer = ride(fare = 150f)
        assertEquals("NO_GO_AREA_RULE",
            engine.evaluateRide(offer, config, blockedArea).appliedRule)
        assertEquals("GO_TO_AREA_MISMATCH_RULE",
            engine.evaluateRide(offer.copy(dropArea = "Elsewhere"), config,
                emptyList(), mismatchGoTo).appliedRule)
        assertEquals(RuleDecision.REJECT,
            engine.evaluateRide(offer, config.copy(isAutoDeclineBadRidesEnabled = true),
                blockedArea).decision)
        // Incomplete location data on fallback must never produce a live accept.
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            offer.copy(dropArea = ""), config))
    }

    @Test fun disabledPlatformAndBundleControlsDoNotBecomeEligibleViaFallback() {
        val config = flex.copy(adminFlexMinFareRupees = 200f,
            isMainFilterEnabled = true,
            fareFilterConfig = FareFilterConfig(minFareRupees = 80f),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = 2f, maxDropDistanceKm = 20f
            ))
        assertEquals("RAPIDO_BUNDLE_IGNORED",
            engine.evaluateRide(ride(fare = 150f, bundle = true), config).appliedRule)
        assertEquals("RAPIDO_MULTI_STOP_IGNORED",
            engine.evaluateRide(ride(fare = 150f, multi = true), config).appliedRule)
        assertEquals("PLATFORM_DISABLED_RULE",
            engine.evaluateRide(ride(fare = 150f), config.copy(rapidoEnabled = false)).appliedRule)
    }

    @Test fun inclusiveLimitsMatchAndMissingDistancesNeverAccept() {
        assertEquals(RuleDecision.ACCEPT,
            engine.evaluateRide(ride(fare = 100f, pickup = 1f, drop = 8f), flex).decision)
        assertEquals("ADMIN_FLEX_MISSING_PICKUP",
            engine.evaluateRide(ride(pickup = null), flex).appliedRule)
        assertEquals("ADMIN_FLEX_MISSING_DROP",
            engine.evaluateRide(ride(drop = null), flex).appliedRule)
        assertEquals("ADMIN_FLEX_MISSING_FARE",
            engine.evaluateRide(ride(fare = 0f), flex).appliedRule)
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(ride(pickup = null), flex))
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(ride(drop = null), flex))
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(ride(), flex))
    }

    @Test fun rideControlsRespectBundleAndMultiStopSwitches() {
        assertEquals("RAPIDO_BUNDLE_IGNORED", engine.evaluateRide(ride(bundle = true), flex).appliedRule)
        assertEquals("RAPIDO_MULTI_STOP_IGNORED", engine.evaluateRide(ride(multi = true), flex).appliedRule)
        val enabled = flex.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = true)
        assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(ride(bundle = true), enabled).decision)
        assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(ride(multi = true), enabled).decision)
    }

    @Test fun badRideAlertIsDisplayOnlyAndAutoRejectAloneDeterminesFailedDecision() {
        assertEquals(RuleDecision.IGNORE, engine.evaluateRide(ride(fare = 80f), flex).decision)
        assertEquals(RuleDecision.REJECT,
            engine.evaluateRide(ride(fare = 80f), flex.copy(isAutoDeclineBadRidesEnabled = true)).decision)
        assertEquals(RuleDecision.IGNORE,
            engine.evaluateRide(ride(fare = 80f), flex.copy(isAutoRejectBadOrdersEnabled = true)).decision)
    }

    @Test fun onlyAuthoritativeAdminRoleMayActivateSavedFlexAndNormalUsersRetainOwnRules() {
        fun user(role: String?) = UserProfile(
            userId = "role-test", displayName = "Test", email = "test@example.invalid", adminRole = role
        )
        for (role in listOf("ADMIN", "SUPER_ADMIN")) {
            val effective = flex.withAdminOnlyPickupGuard(user(role))
            assertTrue(effective.adminFlexFilterEnabled)
            assertEquals(RuleDecision.ACCEPT, engine.evaluateRide(ride(), effective, blockedArea, mismatchGoTo).decision)
        }
        for (role in listOf<String?>(null, "DRIVER", "SUPPORT", "")) {
            val effective = flex.withAdminOnlyPickupGuard(user(role))
            assertFalse(effective.adminFlexFilterEnabled)
            assertFalse(effective.pickupRejectGuardEnabled)
            assertNotEquals(RuleDecision.ACCEPT,
                engine.evaluateRide(ride(), effective, blockedArea, mismatchGoTo).decision)
        }
        assertFalse(flex.withAdminOnlyPickupGuard(null).adminFlexFilterEnabled)
        assertTrue(flex.adminFlexFilterEnabled) // Original saved preference left untouched
    }

    private fun source(relative: String): String {
        val path = "src/main/java/com/example/" + relative
        return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
    }

    @Test fun adminSettingsRouteAndUniqueColorsAndPickupGuardMoveAreSourceEnforced() {
        val more = source("ui/screens/more/MoreScreen.kt")
        val settings = source("ui/screens/settings/SettingsScreen.kt")
        val admin = source("ui/screens/settings/AdminSettingsScreen.kt")
        val home = source("ui/screens/home/HomeScreen.kt")
        val main = source("ui/screens/main/MainScreen.kt")
        val nav = source("ui/navigation/RideBossNavGraph.kt")
        val prefs = source("repository/RidePreferencesRepository.kt")
        val backup = source("network/model/UserDataBackupModels.kt")
        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(more.contains("if (isAdmin) {"))
        assertTrue(more.contains("Admin Settings"))
        assertTrue(more.contains("Color(0xFFDFEDF5)")) // Icy blue-grey
        assertTrue(admin.contains("Color(0xFFE2F3DA)")) // Lime-sage
        assertTrue(admin.contains("Color(0xFFF3E3F5)")) // Light orchid
        assertTrue(admin.contains("admin_flex_filter_toggle"))
        assertTrue(admin.contains("admin_flex_min_fare"))
        assertTrue(admin.contains("admin_flex_max_pickup"))
        assertTrue(admin.contains("admin_flex_max_drop"))
        assertTrue(admin.contains("admin_flex_save"))
        assertTrue(admin.contains("pickup_reject_guard_card"))
        assertFalse(settings.contains("pickup_reject_guard_card"))
        assertTrue(nav.contains("if (adminAuthorized) {"))
        assertTrue(nav.contains("AdminSettingsScreen(\\n                    isAdmin = true,\\n                    onBack ="))
        assertTrue(home.contains("AdminHomeFeatureControls("))
        assertTrue(home.contains("if (isAdmin)"))
        assertTrue(main.contains("onSaveAdminFlex = filtersViewModel::saveAdminFlexCriteria"))
        assertTrue(main.contains("onSaveAdminPickupBlockedLocations = filtersViewModel::saveAdminPickupBlockedLocations"))
        assertTrue(admin.contains("RapidoStageOneAdminCard()"))
        assertTrue(prefs.contains("suspend fun setAdminFlexCriteria(minFare: Float, maxPickup: Float, maxDrop: Float)"))
        assertTrue(backup.contains("adminFlexFilterEnabled"))
        assertTrue(coordinator.contains("val latestConfig = latestRules.config"))
        assertTrue(coordinator.contains(".withAdminOnlyPickupGuard(authRepository.currentUserValue)"))
        assertTrue(coordinator.contains("!filterConfig.adminFlexFilterEnabled"))
    }
}
