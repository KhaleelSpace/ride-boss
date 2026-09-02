package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.DistanceFilterConfig
import com.example.model.MembershipStatus
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.platform.OlaAdapter
import com.example.platform.RapidoAdapter
import com.example.platform.RideOfferDetector
import com.example.platform.UberAdapter
import com.example.repository.AreaRepository
import com.example.repository.AuthRepository
import com.example.repository.RideHistoryRepository
import com.example.repository.RidePreferencesRepository
import com.example.rules.RideRuleEngine
import com.example.service.DefaultScreenshotAuditHook
import com.example.service.RideHistoryHook
import com.example.service.RideOverlayManager
import com.example.service.RideProcessingCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
class Phase4RideProcessingTest {

    private lateinit var context: Context
    private lateinit var database: RideBossDatabase
    private lateinit var historyRepository: RideHistoryRepository
    private lateinit var preferencesRepository: RidePreferencesRepository
    private lateinit var areaRepository: AreaRepository
    private lateinit var authRepository: AuthRepository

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
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun testUberOfferParsing() {
        val adapter = UberAdapter()
        assertTrue(adapter.isMatchingPackage("com.ubercab.driver"))

        val nodeTexts = listOf(
            "Uber Driver",
            "₹245",
            "1.8 km away",
            "Trip 9.2 km",
            "Indiranagar 100ft Rd",
            "Koramangala 5th Block",
            "ACCEPT"
        )
        val offer = adapter.parseNodeTexts(nodeTexts)
        assertNotNull(offer)
        assertEquals(RidePlatform.UBER, offer?.platform)
        assertEquals(245f, offer?.fareInRupees ?: 0f, 0.1f)
        assertEquals(1.8f, offer?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(9.2f, offer?.dropDistanceKm ?: 0f, 0.1f)
        assertEquals("Indiranagar 100ft Rd", offer?.pickupArea)
        assertEquals("Koramangala 5th Block", offer?.dropArea)
    }

    @Test
    fun testRapidoOfferParsing() {
        val adapter = RapidoAdapter()
        assertTrue(adapter.isMatchingPackage("com.rapido.rider"))

        val nodeTexts = listOf(
            "Rapido Captain",
            "Rs. 130",
            "0.8 km",
            "4.5 km",
            "MG Road Metro",
            "Whitefield Main Rd"
        )
        val offer = adapter.parseNodeTexts(nodeTexts)
        assertNotNull(offer)
        assertEquals(RidePlatform.RAPIDO, offer?.platform)
        assertEquals(130f, offer?.fareInRupees ?: 0f, 0.1f)
        assertEquals(0.8f, offer?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(4.5f, offer?.dropDistanceKm ?: 0f, 0.1f)
        assertEquals("MG Road Metro", offer?.pickupArea)
        assertEquals("Whitefield Main Rd", offer?.dropArea)
    }

    @Test
    fun testOlaOfferParsing() {
        val adapter = OlaAdapter()
        assertTrue(adapter.isMatchingPackage("com.olacabs.partner"))

        val nodeTexts = listOf(
            "Ola Partner",
            "₹190.50",
            "2.1 km",
            "7.8 km",
            "HSR Layout",
            "Electronic City"
        )
        val offer = adapter.parseNodeTexts(nodeTexts)
        assertNotNull(offer)
        assertEquals(RidePlatform.OLA, offer?.platform)
        assertEquals(190.5f, offer?.fareInRupees ?: 0f, 0.1f)
        assertEquals(2.1f, offer?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(7.8f, offer?.dropDistanceKm ?: 0f, 0.1f)
    }

    @Test
    fun testRideOfferDetector() {
        val detector = RideOfferDetector()
        val detected = detector.detectOffer(
            "com.ubercab.driver",
            listOf("₹300", "1.5 km", "Indiranagar", "Airport")
        )
        assertNotNull(detected)
        assertEquals(RidePlatform.UBER, detected?.platform)
        assertEquals(300f, detected?.fareInRupees ?: 0f, 0.1f)

        val unhandled = detector.detectOffer("com.unrelated.app", listOf("₹300"))
        assertNull(unhandled)
    }

    @Test
    fun testRideOverlayManager() {
        val overlayManager = RideOverlayManager()
        assertFalse(overlayManager.isOverlayShowing)

        val input = RideRuleInput(
            platform = RidePlatform.UBER,
            fareInRupees = 350f,
            pickupDistanceKm = 2.0f,
            pickupArea = "Hebbal",
            dropDistanceKm = 10.0f,
            dropArea = "Airport",
            bookingId = "UB_TEST_001"
        )
        val result = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Matches high-fare criteria",
            appliedRule = "ACCEPT_HIGH_FARE"
        )

        overlayManager.showOfferPopup(input, result, autoDismissSeconds = 30)
        assertTrue(overlayManager.isOverlayShowing)

        val popup = overlayManager.activePopup.value
        assertNotNull(popup)
        assertEquals("UB_TEST_001", popup?.bookingId)
        assertEquals(350f, popup?.fareInRupees ?: 0f, 0.1f)
        assertEquals(12.0f, popup?.totalDistanceKm ?: 0f, 0.1f)
        // Fare per km = 350 / 12 = ~29.16
        assertEquals(350f / 12f, popup?.farePerKm ?: 0f, 0.2f)

        overlayManager.dismissPopup()
        assertFalse(overlayManager.isOverlayShowing)
        assertNull(overlayManager.activePopup.value)
    }

    @Test
    fun testRideHistoryAndScreenshotHook() = runTest {
        val hook = RideHistoryHook(historyRepository, DefaultScreenshotAuditHook())
        val input = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 120f,
            pickupDistanceKm = 1.0f,
            pickupArea = "BTM Layout",
            dropDistanceKm = 4.0f,
            dropArea = "Koramangala",
            bookingId = "RP_9999"
        )
        val result = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Fast short trip",
            appliedRule = "SHORT_TRIP_RULE"
        )

        val entity = hook.recordEvaluatedRide(input, result)
        assertNotNull(entity)
        assertEquals(120f, entity.fare, 0.1f)
        assertEquals("ACCEPT DECISION", entity.decision)
        assertTrue(entity.screenshotRef?.startsWith("snap_rapido_RP_9999_") == true)

        val savedRecords = historyRepository.historyList.first()
        assertEquals(1, savedRecords.size)
        assertEquals("Rapido", savedRecords[0].platform)
        assertEquals(120f, savedRecords[0].fare, 0.1f)
    }

    @Test
    fun testRideProcessingCoordinatorAccessGating() = runTest {
        val overlayManager = RideOverlayManager()
        val coordinator = RideProcessingCoordinator(
            ruleEngine = RideRuleEngine(),
            preferencesRepository = preferencesRepository,
            areaRepository = areaRepository,
            historyRepository = historyRepository,
            authRepository = authRepository,
            overlayManager = overlayManager
        )

        // Mock unauthorized / expired user
        val expiredUser = UserProfile(
            userId = "user_expired",
            email = "driver@test.com",
            displayName = "Expired Driver",
            membershipStatus = MembershipStatus.EXPIRED,
            accountStatus = AccountStatus.ACTIVE,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        val offer = RideRuleInput(
            platform = RidePlatform.UBER,
            fareInRupees = 400f,
            pickupDistanceKm = 1.5f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 8.0f,
            dropArea = "Marathahalli",
            bookingId = "UB_EXP_1"
        )

        val outcome = coordinator.processOffer(offer, overrideUser = expiredUser)
        assertFalse(outcome.isAccessAllowed)
        assertEquals(RuleDecision.IGNORE, outcome.ruleResult.decision)
        assertEquals("ACCESS_GATE_LOCKED_RULE", outcome.ruleResult.appliedRule)
        assertFalse(overlayManager.isOverlayShowing)

        // Now test with active premium user
        val activeUser = UserProfile(
            userId = "user_active",
            email = "active@test.com",
            displayName = "Active Driver",
            membershipStatus = MembershipStatus.ACTIVE,
            currentPlanId = "plan_pro_30",
            currentPlanName = "Pro 30-Day",
            accountStatus = AccountStatus.ACTIVE,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = System.currentTimeMillis() + 86400000L
        )

        val activeOffer = offer.copy(bookingId = "UB_ACTIVE_1")
        val activeOutcome = coordinator.processOffer(activeOffer, overrideUser = activeUser, overrideBossRunning = true)
        assertTrue(activeOutcome.isAccessAllowed)
        assertEquals(RuleDecision.ACCEPT, activeOutcome.ruleResult.decision)
        assertTrue(overlayManager.isOverlayShowing)
        assertEquals("Indiranagar", overlayManager.activePopup.value?.pickupArea)
        overlayManager.dismissPopup()
    }
}
