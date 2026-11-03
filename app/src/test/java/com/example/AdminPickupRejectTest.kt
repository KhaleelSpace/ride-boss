package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.AdminPickupLocations
import com.example.model.DirectFilterToggle
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.model.withAdminOnlyPickupGuard
import com.example.network.model.UserSettingsBackupDto
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Two independent Admin-only rejection modes must coexist and respect active area switches. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminPickupRejectTest {
    private val engine = RideRuleEngine()
    private val base = RideFilterConfig(
        pickupRejectGuardEnabled = true,
        pickupRejectGuardMaxPickupKm = 0.6f,
        adminPickupRejectEnabled = true,
        adminPickupBlockedLocations = listOf("Tank Bund", "Nampally Railway Station"),
        goToGroupsMasterEnabled = true,
        noGoGroupsMasterEnabled = true,
        isMainFilterEnabled = false,
        isFastestModeEnabled = true,
        fastestModeMaxPickupDistanceKm = 5f
    )
    private val goTo = listOf(GoToGroup("safe", "Safe Destinations", areas = listOf("Koti")))
    private val noGo = listOf(NoGoGroup("danger", "Avoid Destinations", areas = listOf("Charminar")))
    private fun ride(pickupKm: Float? = 0.4f, pickup: String = "Abids, Hyderabad",
                     drop: String = "Koti, Hyderabad") = RideRuleInput(
        platform = RidePlatform.RAPIDO,
        fareInRupees = 110f,
        pickupDistanceKm = pickupKm,
        dropDistanceKm = 4f,
        pickupArea = pickup,
        dropArea = drop
    )

    private fun combined(offer: RideRuleInput, config: RideFilterConfig = base) =
        engine.evaluateAdminPickupReject(offer, config)
            ?: engine.evaluatePickupRejectGuard(offer, config, noGo, goTo)

    @Test fun adminPickupGuardGreaterThanZeroPointSixAutoRejectsEvenWhenAutoRejectRideControlOff() {
        for (km in listOf(0.61f, 0.7f, 2f)) {
            val result = combined(ride(pickupKm = km), base.copy(isAutoDeclineBadRidesEnabled = false))
            assertEquals("PICKUP_GUARD_MAX_PICKUP_RULE", result.appliedRule)
            assertEquals(RuleDecision.REJECT, result.decision)
        }
        val boundary = combined(ride(pickupKm = 0.6f))
        assertEquals(RuleDecision.SKIP, boundary.decision)
        assertEquals("PICKUP_GUARD_MANUAL_CHOICE_RULE", boundary.appliedRule)
    }

    @Test fun adminPickupGuardMustNotLoseDistanceRejectionToGoToMismatch() {
        assertEquals("PICKUP_GUARD_MAX_PICKUP_RULE",
            combined(ride(pickupKm = 0.7f, drop = "Outside GO TO, Hyderabad")).appliedRule)
        assertEquals(RuleDecision.REJECT,
            combined(ride(pickupKm = 0.7f, drop = "Outside GO TO, Hyderabad")).decision)
        assertEquals("PICKUP_GUARD_GO_TO_MISMATCH_RULE",
            combined(ride(pickupKm = 0.4f, drop = "Outside GO TO, Hyderabad")).appliedRule)
        assertEquals(RuleDecision.IGNORE,
            combined(ride(pickupKm = 0.4f, drop = "Outside GO TO, Hyderabad")).decision)
        assertEquals(RuleDecision.REJECT,
            combined(ride(pickupKm = 0.4f, drop = "Outside GO TO, Hyderabad"),
                base.copy(isAutoDeclineBadRidesEnabled = true)).decision)
    }

    @Test fun activeNoGoOverridesNearbyGuardAndDisabledNoGoDoesNot() {
        val blocked = ride(pickupKm = 0.2f, drop = "Charminar, Hyderabad")
        assertEquals("PICKUP_GUARD_NO_GO_RULE", combined(blocked).appliedRule)
        assertEquals(RuleDecision.REJECT, combined(blocked).decision)
        val disabled = base.copy(noGoGroupsMasterEnabled = false, goToGroupsMasterEnabled = false)
        assertEquals(RuleDecision.SKIP, combined(blocked, disabled).decision)
    }

    @Test fun savedBlockedPickupRejectsEvenWhenNearbyAndGoToAllowed() {
        val offer = ride(0.2f, "Tank Bund, Hyderabad")
        val result = combined(offer)
        assertEquals("ADMIN_PICKUP_BLOCK_RULE", result.appliedRule)
        assertEquals(RuleDecision.REJECT, result.decision)
        assertTrue(result.reason.contains("Tank Bund"))
    }

    @Test fun exactPickupSegmentsNeverMatchLongerDifferentLocality() {
        assertNull(engine.evaluateAdminPickupReject(ride(0.4f, "Lower Tank Bund, Hyderabad"), base))
        assertEquals("ADMIN_PICKUP_BLOCK_RULE",
            engine.evaluateAdminPickupReject(ride(0.4f, "Near Tank Bund, Hyderabad"), base)?.appliedRule)
        assertEquals("ADMIN_PICKUP_BLOCK_RULE",
            engine.evaluateAdminPickupReject(
                ride(0.4f, "Railway Station Road, Nampally Railway Station, Hyderabad"), base
            )?.appliedRule)
        assertNull(engine.evaluateAdminPickupReject(ride(0.4f, "Abids, Hyderabad"),
            base.copy(adminPickupRejectEnabled = false)))
    }

    @Test fun savedFullPickupAddressRequiresAllSegmentsRatherThanSubstring() {
        val full = base.copy(adminPickupBlockedLocations = listOf("Tank Bund, Hyderabad"))
        assertNull(engine.evaluateAdminPickupReject(ride(0.3f, "Tank Bund, Secunderabad"), full))
        assertEquals("ADMIN_PICKUP_BLOCK_RULE",
            engine.evaluateAdminPickupReject(ride(0.3f, "Tank Bund, Hyderabad"), full)?.appliedRule)
    }

    @Test fun bothModesHonorBundleAndMultiStopRideControls() {
        val bundle = ride(0.8f, "Tank Bund, Hyderabad").copy(isBundleOrder = true)
        val multi = ride(0.8f, "Tank Bund, Hyderabad").copy(isMultiStopOrder = true)
        assertEquals("RAPIDO_BUNDLE_IGNORED", combined(bundle).appliedRule)
        assertEquals("RAPIDO_MULTI_STOP_IGNORED", combined(multi).appliedRule)
        val enabled = base.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = true)
        assertEquals(RuleDecision.REJECT, combined(bundle, enabled).decision)
        assertEquals(RuleDecision.REJECT, combined(multi, enabled).decision)
    }

    @Test fun blockPickupStillVetoesAdminFlexButDoesNotChangeItsSavedCriteria() {
        val flex = base.copy(adminFlexFilterEnabled = true, adminFlexMinFareRupees = 10f,
            adminFlexMaxPickupKm = 4f, adminFlexMaxDropKm = 10f)
        assertEquals("ADMIN_PICKUP_BLOCK_RULE",
            engine.evaluateRide(ride(0.2f, "Tank Bund, Hyderabad"), flex, noGo, goTo).appliedRule)
        assertEquals(10f, flex.adminFlexMinFareRupees)
        assertEquals(0.6f, flex.pickupRejectGuardMaxPickupKm)
    }

    @Test fun missingPickupTextPreventsPhysicalAcceptanceOrLocationBasedReject() {
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(ride(pickup = ""), base))
        assertEquals("ADMIN_PICKUP_ADDRESS_UNKNOWN_RULE",
            engine.evaluateAdminPickupReject(ride(pickup = ""), base)?.appliedRule)
    }

    @Test fun blockedPickupMayRejectEvenWhenPickupDistanceIsUnknown() {
        val blocked = ride(pickupKm = null, pickup = "Tank Bund, Hyderabad")
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(blocked, base))
        assertEquals("ADMIN_PICKUP_BLOCK_RULE",
            engine.evaluateAdminPickupReject(blocked, base)?.appliedRule)
        assertEquals(RuleDecision.REJECT, combined(blocked).decision)
    }

    @Test fun knownDistantPickupStillRejectsWhenPickupAddressIsMissing() {
        val far = ride(pickupKm = 0.8f, pickup = "")
        assertFalse(RideRuleEngine.isLiveOfferIncomplete(far, base))
        assertNull(engine.evaluateAdminPickupReject(far, base))
        val result = combined(far)
        assertEquals("PICKUP_GUARD_MAX_PICKUP_RULE", result.appliedRule)
        assertEquals(RuleDecision.REJECT, result.decision)
        // Unknown pickup and nearby distance remain incomplete: never auto-accept.
        assertTrue(RideRuleEngine.isLiveOfferIncomplete(
            ride(pickupKm = 0.3f, pickup = ""), base))
    }

    @Test fun onlyAdminRoleMayUseSavedBothTogglesAndNormalUsersRemainUnaffected() {
        val admin = UserProfile("admin", "Admin", "admin@example.invalid", adminRole = "ADMIN")
        val normal = UserProfile("driver", "Driver", "driver@example.invalid", adminRole = "DRIVER")
        assertTrue(base.withAdminOnlyPickupGuard(admin).adminPickupRejectEnabled)
        assertTrue(base.withAdminOnlyPickupGuard(admin).pickupRejectGuardEnabled)
        val effective = base.withAdminOnlyPickupGuard(normal)
        assertFalse(effective.adminPickupRejectEnabled)
        assertFalse(effective.pickupRejectGuardEnabled)
        assertFalse(effective.adminFlexFilterEnabled)
        assertEquals(base.adminPickupBlockedLocations, effective.adminPickupBlockedLocations)
    }

    @Test fun pickupListValidationAndBackupRoundTripKeepOtherSettings() = runBlocking {
        val repo = RidePreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        repo.restoreBackupSnapshot(UserSettingsBackupDto())
        assertFalse(repo.filterConfig.first().adminPickupRejectEnabled)
        repo.setAdminPickupBlockedLocations(AdminPickupLocations.parse(
            "Tank Bund\nTank Bund\nNampally Railway Station"
        ))
        repo.setDirectToggle(DirectFilterToggle.PICKUP_REJECT_GUARD, true)
        repo.setDirectToggle(DirectFilterToggle.ADMIN_PICKUP_REJECT, true)
        val saved = RidePreferencesRepository(
            ApplicationProvider.getApplicationContext<Context>()).filterConfig.first()
        assertTrue(saved.adminPickupRejectEnabled)
        assertTrue(saved.pickupRejectGuardEnabled)
        assertEquals(listOf("Tank Bund", "Nampally Railway Station"), saved.adminPickupBlockedLocations)
        val backup = repo.createBackupSnapshot()
        repo.restoreBackupSnapshot(UserSettingsBackupDto())
        assertFalse(repo.filterConfig.first().adminPickupRejectEnabled)
        repo.restoreBackupSnapshot(backup)
        assertTrue(repo.filterConfig.first().adminPickupRejectEnabled)
        assertEquals(saved.adminPickupBlockedLocations, repo.filterConfig.first().adminPickupBlockedLocations)
        repo.setAdminPickupBlockedLocations(emptyList())
        assertFalse(repo.filterConfig.first().adminPickupRejectEnabled)
    }

    @Test fun adminFlexValuesAreEditableRepeatedlyWithoutOverwritingOtherSettings() = runBlocking {
        val repo = RidePreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        repo.restoreBackupSnapshot(UserSettingsBackupDto())
        repo.setDirectToggle(DirectFilterToggle.ADMIN_FLEX, true)
        repo.setDirectToggle(DirectFilterToggle.PICKUP_REJECT_GUARD, true)
        for ((fare, pickup, drop) in listOf(
            Triple(200f, 1.2f, 20f),
            Triple(250f, 1.5f, 25f),
            Triple(175f, 0.8f, 12f)
        )) {
            repo.setAdminFlexCriteria(fare, pickup, drop)
            val saved = repo.filterConfig.first()
            assertEquals(fare, saved.adminFlexMinFareRupees)
            assertEquals(pickup, saved.adminFlexMaxPickupKm)
            assertEquals(drop, saved.adminFlexMaxDropKm)
            assertTrue(saved.adminFlexFilterEnabled)
            assertTrue(saved.pickupRejectGuardEnabled)
        }
        val restored = RidePreferencesRepository(
            ApplicationProvider.getApplicationContext<Context>()
        ).filterConfig.first()
        assertEquals(175f, restored.adminFlexMinFareRupees)
        assertEquals(0.8f, restored.adminFlexMaxPickupKm)
        assertEquals(12f, restored.adminFlexMaxDropKm)
        repo.restoreBackupSnapshot(UserSettingsBackupDto())
    }

    @Test fun adminPickupSettingsUIAndPhysicalRecheckStayRoleGated() {
        fun source(path: String) = listOf(
            File("src/main/java/com/example/$path"), File("app/src/main/java/com/example/$path")
        ).first { it.isFile }.readText()
        val adminUi = source("ui/screens/settings/AdminSettingsScreen.kt")
        val regularSettings = source("ui/screens/settings/SettingsScreen.kt")
        val more = source("ui/screens/more/MoreScreen.kt")
        val nav = source("ui/navigation/RideBossNavGraph.kt")
        val co = source("service/RideProcessingCoordinator.kt")
        assertTrue(adminUi.contains("Color(0xFFFFF0DE)"))
        assertTrue(adminUi.contains("admin_pickup_reject_toggle"))
        assertTrue(adminUi.contains("admin_pickup_reject_locations"))
        assertTrue(adminUi.contains("admin_pickup_reject_save"))
        assertTrue(adminUi.contains("if (!isAdmin) return"))
        assertFalse(regularSettings.contains("AUTO REJECT PICKUP ORDERS"))
        assertTrue(more.contains("if (isAdmin)"))
        assertTrue(nav.contains("DirectFilterToggle.ADMIN_PICKUP_REJECT"))
        assertTrue(co.contains("val blockedPickup = ruleEngine.evaluateAdminPickupReject(offer, filterConfig)"))
        assertTrue(co.contains("val pickupBlockStillRejects ="))
        assertTrue(co.contains("performRejectForExactCard("))
    }
}
