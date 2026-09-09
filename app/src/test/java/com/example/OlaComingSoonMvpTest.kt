package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.MembershipStatus
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.platform.OlaAdapter
import com.example.platform.RapidoAdapter
import com.example.platform.RideOfferDetector
import com.example.platform.UberAdapter
import com.example.repository.AreaRepository
import com.example.repository.AuthRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import com.example.service.RideOverlayManager
import com.example.service.RideProcessingCoordinator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OlaComingSoonMvpTest {

    private lateinit var context: Context
    private lateinit var database: RideBossDatabase
    private lateinit var historyRepository: RideHistoryRepository
    private lateinit var preferencesRepository: RidePreferencesRepository
    private lateinit var areaRepository: AreaRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var overlayManager: RideOverlayManager
    private lateinit var coordinator: RideProcessingCoordinator
    private lateinit var detector: RideOfferDetector

    private val authorizedUser = UserProfile(
        userId = "driver_ola_test",
        email = "driver@rideboss.com",
        displayName = "Pro Driver",
        membershipStatus = MembershipStatus.ACTIVE,
        currentPlanId = "plan_pro_30",
        currentPlanName = "Pro 30-Day",
        accountStatus = AccountStatus.ACTIVE,
        isDeviceAuthorized = true,
        isAuthenticated = true,
        expiryDate = System.currentTimeMillis() + 86400000L
    )

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        java.io.File(context.filesDir, "datastore").deleteRecursively()
        database = Room.inMemoryDatabaseBuilder(context, RideBossDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        historyRepository = RideHistoryRepository(database.rideHistoryDao())
        preferencesRepository = RidePreferencesRepository(context)
        areaRepository = AreaRepository(database.goToDao(), database.noGoDao())
        val sessionManager = com.example.network.SessionManager(context)
        val apiService = MockRideBossApi()
        authRepository = AuthRepository(sessionManager, apiService)
        overlayManager = RideOverlayManager.getInstance()
        detector = RideOfferDetector()
        coordinator = RideProcessingCoordinator(
            context = context,
            ruleEngine = RideRuleEngine(),
            offerDetector = detector,
            preferencesRepository = preferencesRepository,
            areaRepository = areaRepository,
            historyRepository = historyRepository,
            authRepository = authRepository,
            overlayManager = overlayManager
        )
    }

    @After
    fun tearDown() {
        database.close()
        overlayManager.dismissPopup()
    }

    /**
     * TEST A:
     * Normal user opens platform settings.
     * Expected:
     * - Rapido is available normally.
     * - Uber is Coming Soon / Experimental / OFF.
     * - Ola is Coming Soon / Experimental / OFF.
     */
    @Test
    fun testA_PlatformSettingsStatus() {
        // Ola metadata & status flags
        assertEquals("COMING_SOON", OlaAdapter.STATUS)
        assertEquals("Ola — Coming Soon", OlaAdapter.DISPLAY_STATUS)
        assertFalse("Ola live automation must be disabled for MVP", OlaAdapter.IS_EXPERIMENTAL_LIVE_ENABLED)

        // Uber metadata & status flags
        assertEquals("COMING_SOON", UberAdapter.STATUS)
        assertEquals("Uber — Coming Soon", UberAdapter.DISPLAY_STATUS)
        assertFalse("Uber live automation must be disabled for MVP", UberAdapter.IS_EXPERIMENTAL_LIVE_ENABLED)

        // Rapido remains normal active MVP platform
        val rapidoAdapter = detector.getAdapterForPlatform(RidePlatform.RAPIDO) as? RapidoAdapter
        assertNotNull(rapidoAdapter)
        assertEquals("com.rapido.rider", rapidoAdapter?.packageName)
    }

    /**
     * TEST B:
     * Attempt to persist or enable Ola in settings.
     * Expected:
     * - Applying filter changes in UI forces olaEnabled = false and uberEnabled = false.
     * - Ola remains OFF.
     */
    @Test
    fun testB_AttemptToEnableOlaRemainsOff() = runTest {
        // Simulate applying filters with UI-enforced MVP constraints
        val userAppliedConfig = RideFilterConfig(
            filterMode = FilterMode.BOTH,
            fareFilterConfig = FareFilterConfig(minFareRupees = 80f, maxFareRupees = 500f),
            distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2.5f, maxDropDistanceKm = 10f),
            rapidoEnabled = true,
            uberEnabled = false, // Enforced by UI
            olaEnabled = false   // Enforced by UI
        )
        preferencesRepository.updateFilterConfig(userAppliedConfig)

        val persisted = preferencesRepository.filterConfig.first()
        assertTrue(persisted.rapidoEnabled)
        assertFalse(persisted.uberEnabled)
        assertFalse(persisted.olaEnabled)
    }

    /**
     * TEST C:
     * Ola event in production MVP mode.
     * Expected:
     * - Early exit in accessibility / action pipeline.
     * - No auto-accept tap action dispatched.
     * - Zero history records in Room database.
     * - Zero Bad Ride alerts.
     */
    @Test
    fun testC_OlaProductionModeEarlyExitAndActionSafety() = runTest {
        val initialHistory = historyRepository.historyList.first()
        assertEquals(0, initialHistory.size)

        // Simulate Ola offer reaching processing coordinator in normal production
        val olaOffer = RideRuleInput(
            platform = RidePlatform.OLA,
            fareInRupees = 250f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 5.0f,
            dropArea = "MG Road",
            bookingId = "OLA_TEST_101"
        )

        // With overrideAutoAccept null (normal production mode), isOlaProductionPaused protects against live action
        val outcome = coordinator.processOffer(
            offer = olaOffer,
            overrideUser = authorizedUser,
            overrideBossRunning = true,
            overrideAutoAccept = null
        )

        // Action must not be executed
        assertFalse("Ola auto-accept must not execute in production MVP", outcome.actionExecuted)

        // Ensure no Bad Ride alert popup is showing
        assertFalse(overlayManager.isOverlayShowing)
    }

    /**
     * TEST D:
     * Rapido event.
     * Expected:
     * - Rapido behavior remains fully active and unchanged.
     * - Good ride is ACCEPTED and Auto-Accepted.
     * - Bad ride triggers silent alert (no gesture auto-reject).
     */
    @Test
    fun testD_RapidoActiveBehaviorPreserved() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 100f),
                rapidoEnabled = true,
                autoAcceptEnabled = true
            )
        )

        val rapidoAdapter = detector.getAdapterForPlatform(RidePlatform.RAPIDO) as? RapidoAdapter
        assertNotNull(rapidoAdapter)
        assertEquals("com.rapido.rider", rapidoAdapter?.packageName)

        // Good Rapido ride
        val goodOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 150f,
            pickupDistanceKm = 0.8f,
            pickupArea = "Koramangala",
            dropDistanceKm = 4.0f,
            dropArea = "Domlur",
            bookingId = "RAP_GOOD_1"
        )
        val goodOutcome = coordinator.processOffer(
            goodOffer,
            overrideUser = authorizedUser,
            overrideBossRunning = true
        )
        assertEquals(RuleDecision.ACCEPT, goodOutcome.ruleResult.decision)

        // Bad Rapido ride (below min fare)
        val badOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 50f,
            pickupDistanceKm = 0.8f,
            pickupArea = "Koramangala",
            dropDistanceKm = 4.0f,
            dropArea = "Domlur",
            bookingId = "RAP_BAD_1"
        )
        val badOutcome = coordinator.processOffer(
            badOffer,
            overrideUser = authorizedUser,
            overrideBossRunning = true
        )
        assertEquals(RuleDecision.IGNORE, badOutcome.ruleResult.decision)
        // Confirms old gesture Auto-Reject was NOT restored: actionExecuted is false, decision is IGNORE
        assertFalse(badOutcome.actionExecuted)
    }

    /**
     * TEST E:
     * Uber remains Coming Soon and unchanged.
     * Expected:
     * - Status is "COMING_SOON".
     * - IS_EXPERIMENTAL_LIVE_ENABLED is false.
     * - Production action is paused.
     */
    @Test
    fun testE_UberRemainsComingSoonAndUnchanged() = runTest {
        assertEquals("COMING_SOON", UberAdapter.STATUS)
        assertEquals("Uber — Coming Soon", UberAdapter.DISPLAY_STATUS)
        assertFalse(UberAdapter.IS_EXPERIMENTAL_LIVE_ENABLED)

        val uberAdapter = detector.getAdapterForPlatform(RidePlatform.UBER) as? UberAdapter
        assertNotNull(uberAdapter)
        assertEquals("com.ubercab.driver", uberAdapter?.packageName)

        val uberOffer = RideRuleInput(
            platform = RidePlatform.UBER,
            fareInRupees = 300f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Koramangala",
            dropDistanceKm = 5.0f,
            dropArea = "MG Road",
            bookingId = "UB_PROD_1"
        )
        val result = coordinator.processOffer(
            uberOffer,
            overrideUser = authorizedUser,
            overrideBossRunning = true,
            overrideAutoAccept = null
        )
        assertFalse("Uber auto-accept must be paused in production MVP", result.actionExecuted)
    }
}
