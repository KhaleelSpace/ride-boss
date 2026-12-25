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
import com.example.repository.AreaRepository
import com.example.repository.AuthRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import com.example.service.RideAccessibilityService
import com.example.service.RideOverlayManager
import com.example.service.RideProcessingCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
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
class LiveRidePipelineTest {

    private lateinit var context: Context
    private lateinit var database: RideBossDatabase
    private lateinit var historyRepository: RideHistoryRepository
    private lateinit var preferencesRepository: RidePreferencesRepository
    private lateinit var areaRepository: AreaRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var overlayManager: RideOverlayManager
    private lateinit var coordinator: RideProcessingCoordinator

    private val authorizedUser = UserProfile(
        userId = "driver_123",
        displayName = "Pro Driver",
        email = "driver@rideboss.pro",
        membershipStatus = MembershipStatus.ACTIVE,
        currentPlanId = "plan_pro",
        currentPlanName = "Pro Plan",
        accountStatus = AccountStatus.ACTIVE,
        isDeviceAuthorized = true,
        isAuthenticated = true,
        expiryDate = System.currentTimeMillis() + 864000000L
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
        authRepository.setUserForTesting(authorizedUser)

        overlayManager = RideOverlayManager()
        RidePreferencesRepository.isRideBossRunningFast = true
        coordinator = RideProcessingCoordinator(
            ruleEngine = RideRuleEngine(),
            offerDetector = RideOfferDetector(),
            preferencesRepository = preferencesRepository,
            areaRepository = areaRepository,
            historyRepository = historyRepository,
            authRepository = authRepository,
            overlayManager = overlayManager
        )
    }

    @After
    fun tearDown() {
        RidePreferencesRepository.isRideBossRunningFast = false
        overlayManager.dismissPopup()
        database.close()
    }

    @Test
    fun testLiveOfferDetectionToRuleEngineConnection() = runTest {
        val detector = RideOfferDetector()
        val rapidoTexts = listOf(
            "Rapido Captain",
            "₹350",
            "1.2 km",
            "8.0 km",
            "Indiranagar 100ft Rd",
            "Koramangala 5th Block",
            "Accept"
        )
        val detectedOffer = detector.detectOffer("com.rapido.rider", rapidoTexts)
        assertNotNull(detectedOffer)
        assertEquals(RidePlatform.RAPIDO, detectedOffer?.platform)
        assertEquals(350f, detectedOffer?.fareInRupees ?: 0f, 0.1f)
    }

    @Test
    fun testFareFilterConnectedWithBadRideAlert() = runTest {
        // Enable Bad Ride Alert only: it displays the IGNORE recommendation without enabling Auto Reject.
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(
                    minFareRupees = 200f,
                    maxFareRupees = 1000f
                ),
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 1.5f,
                    maxDropDistanceKm = 5f
                ),
                isAutoRejectBadOrdersEnabled = true,
                isAutoDeclineBadRidesEnabled = false
            )
        )

        val lowFareOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 120f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 4.0f,
            dropArea = "Malleshwaram",
            bookingId = "RP_LOW_FARE"
        )

        val result = coordinator.processOffer(lowFareOffer, overrideUser = authorizedUser)
        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertTrue(result.ruleResult.reason.contains("below minimum ₹200"))
        assertEquals("Ignored", overlayManager.lastBadRideAlert?.first)

        // Check history
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals(120f, history[0].fare, 0.1f)
        assertEquals("IGNORED", history[0].decision)

        overlayManager.dismissPopup()
    }

    @Test
    fun testDistanceRulesConnectedWithDecimals() = runTest {
        // Enable distance filter with decimal max pickup 0.7 km and max drop 5.5 km
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.DISTANCE,
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 0.7f,
                    maxDropDistanceKm = 5.5f
                ),
                isAutoRejectBadOrdersEnabled = false
            )
        )

        val farPickupOffer = RideRuleInput(
            platform = RidePlatform.OLA,
            fareInRupees = 300f,
            pickupDistanceKm = 1.2f, // exceeds 0.7 km
            pickupArea = "Hebbal",
            dropDistanceKm = 4.0f,
            dropArea = "MG Road",
            bookingId = "OLA_FAR_PICKUP"
        )

        val result = coordinator.processOffer(farPickupOffer, overrideUser = authorizedUser, overrideBossRunning = true)
        // Since AutoReject is OFF, decision must be IGNORE
        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertTrue(result.ruleResult.reason.contains("exceeds maximum 0.7 km"))

        overlayManager.dismissPopup()
    }

    @Test
    fun testFastestModeAcceptsFirstOffer() = runTest {
        // Configure strict fare filter that would normally reject, but enable Fastest Mode
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 500f),
                isFastestModeEnabled = true
            )
        )

        val lowFareOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 60f,
            pickupDistanceKm = 1.2f,
            pickupArea = "Station",
            dropDistanceKm = null,
            dropArea = "Market",
            bookingId = "RP_FAST_1"
        )

        val result = coordinator.processOffer(lowFareOffer, overrideUser = authorizedUser)
        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals("FASTEST_MODE_RULE", result.ruleResult.appliedRule)

        overlayManager.dismissPopup()
    }

    @Test
    fun testAreasConnected() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 1.5f,
                    maxDropDistanceKm = 20f
                ),
                isAutoRejectBadOrdersEnabled = true,
                isAutoDeclineBadRidesEnabled = false
            )
        )

        // Add a NO GO area
        areaRepository.addNoGoArea(
            com.example.model.NoGoArea(
                id = "nogo_silk_board",
                name = "Silk Board",
                isEnabled = true
            )
        )

        val noGoOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 500f,
            pickupDistanceKm = 1.0f,
            pickupArea = "BTM",
            dropDistanceKm = 3.0f,
            dropArea = "Silk Board",
            bookingId = "RP_NOGO"
        )

        val result = coordinator.processOffer(noGoOffer, overrideUser = authorizedUser)
        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("NO_GO_AREA_RULE", result.ruleResult.appliedRule)
        assertFalse(result.actionExecuted)
        assertTrue(result.ruleResult.reason.contains("Silk Board"))
        assertEquals("Reject Suggested", overlayManager.lastBadRideAlert?.first)
        // Add a GO TO group
        areaRepository.addGoToGroup(
            com.example.model.GoToGroup(
                id = "goto_airport",
                name = "Airport Trips",
                areas = listOf("Kempegowda International Airport", "Devanahalli"),
                isEnabled = true
            )
        )

        val goToOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 800f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Yelahanka",
            dropDistanceKm = 15.0f,
            dropArea = "Kempegowda International Airport",
            bookingId = "RP_GOTO"
        )

        val goToResult = coordinator.processOffer(goToOffer, overrideUser = authorizedUser)
        assertEquals(RuleDecision.ACCEPT, goToResult.ruleResult.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", goToResult.ruleResult.appliedRule)

        overlayManager.dismissPopup()
    }

    @Test
    fun testDuplicateProtection() {
        val service = RideAccessibilityService()
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 250f,
            pickupDistanceKm = 1.5f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 5.0f,
            dropArea = "Koramangala",
            bookingId = "RP_DUP_TEST"
        )

        val t0 = 100000L
        // First occurrence: not a duplicate
        assertFalse(service.isDuplicateOffer(offer, now = t0))

        // Second occurrence within cooldown (e.g. 500ms later): IS a duplicate
        assertTrue(service.isDuplicateOffer(offer, now = t0 + 500L))

        // Third occurrence within cooldown (e.g. 7000ms later): IS a duplicate
        assertTrue(service.isDuplicateOffer(offer, now = t0 + 7000L))

        // After cooldown (e.g. 9000ms later): NOT a duplicate (cooldown is 8000ms)
        assertFalse(service.isDuplicateOffer(offer, now = t0 + 9000L))

        // A changed fare on the same booking remains the same visible card.
        val sameCardUpdatedFare = offer.copy(fareInRupees = 300f)
        assertTrue(service.isDuplicateOffer(sameCardUpdatedFare, now = t0 + 9500L))

        // A different booking ID is a different visible card.
        val differentOffer = offer.copy(fareInRupees = 300f, bookingId = "RP_DUP_TEST_2")
        assertFalse(service.isDuplicateOffer(differentOffer, now = t0 + 9600L))
    }

    @Test
    fun testFakeActionSuccessRemoved() = runTest {
        val rapido = RapidoAdapter()
        val ola = OlaAdapter()

        // Adapters must not report fake success
        assertFalse(rapido.performAccept("RP_1"))
        assertFalse(rapido.performReject("RP_1"))
        assertFalse(rapido.performSkip("RP_1"))

        assertFalse(ola.performAccept("OLA_1"))
        assertFalse(ola.performReject("OLA_1"))
        assertFalse(ola.performSkip("OLA_1"))

        // When coordinator processes an offer, actionExecuted should be false
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 150f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Area A",
            dropDistanceKm = 5.0f,
            dropArea = "Area B",
            bookingId = "RP_TEST"
        )
        val result = coordinator.processOffer(offer, overrideUser = authorizedUser)
        assertFalse(result.actionExecuted)

        overlayManager.dismissPopup()
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun testFiveMinutePopupTimeout() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
                isFastestModeEnabled = true
            )
        )

        val testOverlayManager = RideOverlayManager(scope = this)
        val testCoordinator = RideProcessingCoordinator(
            ruleEngine = RideRuleEngine(),
            offerDetector = RideOfferDetector(),
            preferencesRepository = preferencesRepository,
            areaRepository = areaRepository,
            historyRepository = historyRepository,
            authRepository = authRepository,
            overlayManager = testOverlayManager
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 400f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 5.0f,
            dropArea = "Koramangala",
            bookingId = "RP_TIMEOUT_TEST"
        )

        val result = testCoordinator.processOffer(offer, overrideUser = authorizedUser, overrideBossRunning = true)
        assertTrue(result.isAccessAllowed)
        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertTrue(testOverlayManager.isOverlayShowing)
        assertEquals(300, testOverlayManager.activePopup.value?.autoDismissSeconds)

        // Advance virtual time by 5 minutes (300 seconds) instantly using test dispatcher
        advanceTimeBy(300_000L)
        advanceUntilIdle()

        // Verify popup is automatically dismissed after 5 minutes without real-time delay
        assertFalse(testOverlayManager.isOverlayShowing)
        assertNull(testOverlayManager.activePopup.value)
    }
}
