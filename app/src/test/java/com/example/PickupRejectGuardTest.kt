package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.model.withAdminOnlyPickupGuard
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PickupRejectGuardTest {
    private val engine = RideRuleEngine()
    private val config = RideFilterConfig(
        pickupRejectGuardEnabled = true,
        pickupRejectGuardMaxPickupKm = 0.6f,
        isMainFilterEnabled = true,
        fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
        distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 0.2f, maxDropDistanceKm = 1f),
        isAutoDeclineBadRidesEnabled = true,
        isFastestModeEnabled = true,
        fastestModeMaxPickupDistanceKm = 5f
    )
    private fun ride(pickup: Float?, drop: String = "Koti") = RideRuleInput(
        platform = RidePlatform.RAPIDO, fareInRupees = 52f,
        pickupDistanceKm = pickup, pickupArea = "Abids",
        dropDistanceKm = 10f, dropArea = drop
    )
    private fun evaluate(pickup: Float?, inputConfig: RideFilterConfig = config,
                         noGo: List<NoGoGroup> = emptyList(),
                         drop: String = "Koti") =
        engine.evaluatePickupRejectGuard(ride(pickup, drop), inputConfig, noGo)

    @Test fun boundaryEqualityAndNearbyRemainUntouchedDespiteFailingNormalCriteria() {
        for (km in listOf(0.1f, 0.4f, 0.6f)) {
            val result = evaluate(km)
            assertEquals(RuleDecision.SKIP, result.decision)
            assertEquals("PICKUP_GUARD_MANUAL_CHOICE_RULE", result.appliedRule)
            assertTrue(result.reason.contains("Manual Choice"))
        }
    }

    @Test fun fartherPickupRejectsAtStrictGreaterThanBoundary() {
        for (km in listOf(0.7f, 1.5f)) {
            val result = evaluate(km)
            assertEquals(RuleDecision.REJECT, result.decision)
            assertEquals("PICKUP_GUARD_MAX_PICKUP_RULE", result.appliedRule)
        }
        assertEquals(RuleDecision.SKIP, evaluate(0.6f).decision)
    }

    @Test fun noGoOverridesGuardAndUsesCompleteDropSegmentMatching() {
        val noGo = listOf(NoGoGroup("no-go", "Danger", areas = listOf("Tank Bund")))
        assertEquals("PICKUP_GUARD_NO_GO_RULE",
            evaluate(0.1f, noGo = noGo, drop = "Tank Bund, Hyderabad").appliedRule)
        assertEquals(RuleDecision.REJECT,
            evaluate(0.1f, noGo = noGo, drop = "Tank Bund, Hyderabad").decision)
        // The saved shorter name must not match a different longer locality.
        assertEquals(RuleDecision.SKIP,
            evaluate(0.4f, noGo = noGo, drop = "Lower Tank Bund, Hyderabad").decision)
        assertEquals(RuleDecision.SKIP,
            evaluate(0.1f, config.copy(noGoGroupsMasterEnabled = false),
                noGo, "Tank Bund, Hyderabad").decision)
    }

    @Test fun bundleAndMultiStopRespectRideControlsWithGuardOn() {
        for (offer in listOf(
            ride(0.6f).copy(isBundleOrder = true),
            ride(0.6f).copy(isMultiStopOrder = true),
            ride(0.6f).copy(isBundleOrder = true, isMultiStopOrder = true)
        )) {
            assertEquals(RuleDecision.IGNORE,
                engine.evaluatePickupRejectGuard(offer, config, emptyList()).decision)
            val allowed = config.copy(isBundleOrdersEnabled = true, isMultiStopOrdersEnabled = true)
            assertEquals(RuleDecision.SKIP,
                engine.evaluatePickupRejectGuard(offer, allowed, emptyList()).decision)
            assertEquals(RuleDecision.REJECT,
                engine.evaluatePickupRejectGuard(offer.copy(pickupDistanceKm = 0.7f),
                    allowed, emptyList()).decision)
        }
    }

    @Test fun missingOrInvalidPickupFailsClosedWithoutAcceptOrReject() {
        assertEquals(RuleDecision.IGNORE, evaluate(null).decision)
        assertEquals(RuleDecision.IGNORE, evaluate(Float.NaN).decision)
        assertEquals(RuleDecision.IGNORE, evaluate(0.7f,
            config.copy(pickupRejectGuardMaxPickupKm = Float.NaN)).decision)
    }

    @Test fun quickRandomAndOtherAutoAcceptSettingsStayUnchangedInSavedConfig() = runBlocking {
        val repo = RidePreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val original = RideFilterConfig(
            isFastestModeEnabled = true,
            isMainFilterEnabled = true,
            isAutoDeclineBadRidesEnabled = true,
            pickupRejectGuardEnabled = false
        )
        repo.updateFilterConfig(original)
        repo.setDirectToggle(DirectFilterToggle.PICKUP_REJECT_GUARD, true)
        repo.setDirectNumeric(DirectNumericField.PICKUP_GUARD_MAX, 0.6f)
        val active = RidePreferencesRepository(
            ApplicationProvider.getApplicationContext<Context>()).filterConfig.first()
        assertTrue(active.pickupRejectGuardEnabled)
        assertEquals(0.6f, active.pickupRejectGuardMaxPickupKm)
        assertTrue(active.isFastestModeEnabled)
        assertTrue(active.isMainFilterEnabled)
        assertTrue(active.isAutoDeclineBadRidesEnabled)
        repo.setDirectToggle(DirectFilterToggle.PICKUP_REJECT_GUARD, false)
        val restored = repo.filterConfig.first()
        assertFalse(restored.pickupRejectGuardEnabled)
        assertTrue(restored.isFastestModeEnabled)
        assertTrue(restored.isMainFilterEnabled)
        assertTrue(restored.isAutoDeclineBadRidesEnabled)
    }

    @Test fun backupRoundTripAndLegacyDefaultsPreserveGuardSettings() = runBlocking {
        val repo = RidePreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        repo.updateFilterConfig(config)
        val snapshot = repo.createBackupSnapshot()
        assertTrue(snapshot.pickupRejectGuardEnabled)
        assertEquals(0.6f, snapshot.pickupRejectGuardMaxPickupKm)
        repo.restoreBackupSnapshot(snapshot)
        val restored = RidePreferencesRepository(
            ApplicationProvider.getApplicationContext<Context>()).filterConfig.first()
        assertTrue(restored.pickupRejectGuardEnabled)
        assertEquals(0.6f, restored.pickupRejectGuardMaxPickupKm)
        assertFalse(com.example.network.model.UserSettingsBackupDto().pickupRejectGuardEnabled)
    }

    @Test fun coordinatorGuardPrecedesMainQuickRandomAndAutoReject() {
        fun source(relative: String): String {
            val path = "src/main/java/com/example/" + relative
            return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
        }
        val coordinator = source("service/RideProcessingCoordinator.kt")
        val start = coordinator.indexOf("val ruleResult = blockedPickup ?: if (offer.platform == RidePlatform.RAPIDO")
        val accept = coordinator.indexOf("if (ruleResult.decision == RuleDecision.ACCEPT)", start)
        assertTrue(start >= 0 && accept > start)
        assertTrue(coordinator.contains("ruleEngine.evaluatePickupRejectGuard(offer, filterConfig, noGoAreas, goToGroups)"))
        assertTrue(coordinator.contains("performRejectForExactCard("))
        assertTrue(coordinator.contains("val isGuardReject ="))
        val engine = source("rules/RideRuleEngine.kt")
        assertTrue(engine.contains("findMatchedNoGoArea(segments, noGoAreas)"))
        assertTrue(engine.contains("if (pickup > maximum)"))
        assertFalse(engine.contains("if (pickup >= maximum)"))
    }


    @Test fun onlyActiveAdminRoleCanExecuteSavedPickupGuardWithoutErasingPreference() {
        fun profile(role: String?) = UserProfile(
            userId = "profile-${role ?: "customer"}",
            displayName = "Test Driver",
            email = "driver@example.com",
            adminRole = role
        )
        val saved = config
        for (role in listOf("ADMIN", "SUPER_ADMIN", " admin ")) {
            val effective = saved.withAdminOnlyPickupGuard(profile(role))
            assertTrue(effective.pickupRejectGuardEnabled)
            assertEquals(RuleDecision.REJECT,
                engine.evaluatePickupRejectGuard(ride(1.5f), effective, emptyList()).decision)
        }
        for (role in listOf<String?>(null, "SUPPORT", "DRIVER", "")) {
            val effective = saved.withAdminOnlyPickupGuard(profile(role))
            assertFalse(effective.pickupRejectGuardEnabled)
            assertEquals(saved.pickupRejectGuardMaxPickupKm, effective.pickupRejectGuardMaxPickupKm)
            // The normal Quick Random path is restored for this customer.
            assertEquals(RuleDecision.ACCEPT,
                engine.evaluateRide(ride(1.5f), effective).decision)
        }
        assertFalse(saved.withAdminOnlyPickupGuard(null).pickupRejectGuardEnabled)
        assertTrue(saved.pickupRejectGuardEnabled)
        assertEquals(saved, saved.withAdminOnlyPickupGuard(profile("ADMIN")))
        assertEquals(saved, saved.withAdminOnlyPickupGuard(profile("SUPER_ADMIN")))
    }

    @Test fun settingsAndLiveProcessingBothGateGuardOnActiveAdminRole() {
        fun source(relative: String): String {
            val path = "src/main/java/com/example/" + relative
            return listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
        }
        val home = source("ui/screens/home/HomeScreen.kt")
        val settings = source("ui/screens/settings/AdminSettingsScreen.kt")
        val navigation = source("ui/navigation/RideBossNavGraph.kt")
        assertFalse(home.contains("pickup_reject_guard_card"))
        assertTrue(settings.contains("if (!isAdmin) return"))
        assertTrue(settings.contains("pickup_reject_guard_card"))
        assertTrue(settings.contains("pickup_reject_guard_toggle"))
        assertTrue(settings.contains("colors = rideBossSwitchColors()"))
        assertTrue(settings.contains("enabled = guardPickupEdited"))
        assertTrue(settings.contains("pickup_reject_guard_save"))
        assertTrue(navigation.contains("isAdmin = user?.isAdminAccount() == true"))
        assertTrue(navigation.contains("DirectFilterToggle.PICKUP_REJECT_GUARD"))
        assertTrue(navigation.contains("DirectNumericField.PICKUP_GUARD_MAX"))

        val coordinator = source("service/RideProcessingCoordinator.kt")
        assertTrue(coordinator.contains("val filterConfig = rules.config.withAdminOnlyPickupGuard(currentUser)"))
        assertTrue(coordinator.contains(".withAdminOnlyPickupGuard(authRepository.currentUserValue)"))
        assertTrue(coordinator.contains("latestGuardConfig.pickupRejectGuardEnabled"))
        val service = source("service/RideAccessibilityService.kt")
        assertTrue(service.contains("val filterConfig = coordinator.getActiveFilterConfig()"))
        assertTrue(service.contains("isLiveOfferIncomplete(it.offer, filterConfig)"))
    }

    @Test fun adminPickupGuardIsIndependentFromMainAndMultipleFilterValues() {
        val path = "src/main/java/com/example/ui/screens/home/HomeScreen.kt"
        val home = listOf(File(path), File("app/" + path)).first { it.isFile }.readText()
        val settingsPath = "src/main/java/com/example/ui/screens/settings/AdminSettingsScreen.kt"
        val settings = listOf(File(settingsPath), File("app/" + settingsPath))
            .first { it.isFile }.readText()
        assertTrue(home.contains("title = \"Main Filter\""))
        assertTrue(home.contains("title = \"Multiple Ride Filters\""))
        assertFalse(home.contains("\"PICKUP GUARD\""))
        assertTrue(settings.contains("\"PICKUP GUARD\""))
        assertTrue(settings.contains("onSaveMaxPickup(guardPickupDraft)"))
        assertTrue(settings.contains("onSetEnabled(enabled)"))
        assertTrue(settings.contains("guardPickupEdited"))
        assertTrue(settings.contains("Manual Choice Mode"))
        assertTrue(settings.contains("Rejects rides beyond your pickup limit. Nearby rides stay visible for manual selection."))
        assertTrue(settings.contains("val palette = rideBossCardColors(8)"))
        assertTrue(settings.contains("palette.background"))
    }

}
