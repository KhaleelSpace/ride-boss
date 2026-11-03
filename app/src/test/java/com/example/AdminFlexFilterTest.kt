package com.example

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

    @Test fun failingAdminFlexNeverFallsBackToMainMultipleExtraQuickRandomOrGoTo() {
        for ((order, expectedRule) in listOf(
            ride(fare = 99f) to "ADMIN_FLEX_MIN_FARE",
            ride(pickup = 1.01f) to "ADMIN_FLEX_MAX_PICKUP",
            ride(drop = 8.01f) to "ADMIN_FLEX_MAX_DROP"
        )) {
            val result = engine.evaluateRide(order, flex.copy(isMainFilterEnabled = true), blockedArea, mismatchGoTo)
            assertEquals(RuleDecision.IGNORE, result.decision)
            assertEquals(expectedRule, result.appliedRule)
            assertFalse(result.appliedRule.contains("GO_TO"))
        }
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

    @Test fun autoRejectAndBadRideAlertDetermineFailedDecisionWithoutFallback() {
        assertEquals(RuleDecision.IGNORE, engine.evaluateRide(ride(fare = 80f), flex).decision)
        assertEquals(RuleDecision.REJECT,
            engine.evaluateRide(ride(fare = 80f), flex.copy(isAutoDeclineBadRidesEnabled = true)).decision)
        assertEquals(RuleDecision.REJECT,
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
        assertTrue(nav.contains("onSaveAdminFlex = { fare, pickup, drop ->"))
        assertTrue(prefs.contains("suspend fun setAdminFlexCriteria(minFare: Float, maxPickup: Float, maxDrop: Float)"))
        assertTrue(backup.contains("adminFlexFilterEnabled"))
        assertTrue(coordinator.contains("val latestConfig = latestRules.config"))
        assertTrue(coordinator.contains(".withAdminOnlyPickupGuard(authRepository.currentUserValue)"))
        assertTrue(coordinator.contains("!filterConfig.adminFlexFilterEnabled"))
    }
}
