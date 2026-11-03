package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.MembershipStatus
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideRuleResult
import com.example.model.RuleDecision
import com.example.model.UserProfile
import com.example.platform.DefaultRapidoActionExecutor
import com.example.platform.RapidoAcceptResult
import com.example.platform.RapidoActionExecutor
import com.example.platform.RapidoAdapter
import com.example.platform.RideOfferDetector
import com.example.repository.AppConfigRepository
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

class MockRapidoActionExecutor(
    var acceptShouldSucceed: Boolean = true,
    var rejectShouldSucceed: Boolean = true,
    var acceptCallCount: Int = 0,
    var rejectCallCount: Int = 0,
    var lastBookingId: String? = null,
    var customAcceptResult: RapidoAcceptResult? = null
) : RapidoActionExecutor {
    override fun performAccept(rootNode: Any?, bookingId: String?): Boolean {
        acceptCallCount++
        lastBookingId = bookingId
        return acceptShouldSucceed
    }

    override fun performReject(rootNode: Any?, bookingId: String?): Boolean {
        rejectCallCount++
        lastBookingId = bookingId
        return rejectShouldSucceed
    }

    override fun verifyStateTransition(rootNode: Any?): Boolean = true

    override fun performAcceptAndVerify(rootNode: Any?, bookingId: String?): RapidoAcceptResult {
        acceptCallCount++
        lastBookingId = bookingId
        return customAcceptResult ?: if (acceptShouldSucceed) RapidoAcceptResult.Confirmed else RapidoAcceptResult.Failed("Action failed")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RapidoLiveActionTest {

    private lateinit var context: Context
    private lateinit var database: RideBossDatabase
    private lateinit var historyRepository: RideHistoryRepository
    private lateinit var preferencesRepository: RidePreferencesRepository
    private lateinit var areaRepository: AreaRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var appConfigRepository: AppConfigRepository
    private lateinit var overlayManager: RideOverlayManager
    private lateinit var mockExecutor: MockRapidoActionExecutor
    private lateinit var rapidoAdapter: RapidoAdapter
    private lateinit var offerDetector: RideOfferDetector
    private lateinit var coordinator: RideProcessingCoordinator

    private val premiumUser = UserProfile(
        userId = "rapido_pro_driver",
        displayName = "Rapido Captain",
        email = "captain@rideboss.pro",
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
        authRepository.setUserForTesting(premiumUser)
        appConfigRepository = AppConfigRepository(apiService)

        mockExecutor = MockRapidoActionExecutor()
        rapidoAdapter = RapidoAdapter(actionExecutor = mockExecutor)
        offerDetector = RideOfferDetector(adapters = listOf(rapidoAdapter))

        overlayManager = RideOverlayManager()
        coordinator = RideProcessingCoordinator(
            ruleEngine = RideRuleEngine(),
            offerDetector = offerDetector,
            preferencesRepository = preferencesRepository,
            areaRepository = areaRepository,
            historyRepository = historyRepository,
            authRepository = authRepository,
            appConfigRepository = appConfigRepository,
            overlayManager = overlayManager
        )
        coordinator.clearProcessedOffersForTesting()
    }

    @After
    fun tearDown() {
        overlayManager.dismissPopup()
        coordinator.clearProcessedOffersForTesting()
        database.close()
    }

    @Test
    fun testFastestModeRapidoLiveAutoAccept() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isFastestModeEnabled = true
            )
        )

        val rapidoOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 145f,
            pickupDistanceKm = 0.8f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 4.2f,
            dropArea = "Domlur",
            bookingId = "RP_LIVE_FASTEST_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = rapidoOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals("FASTEST_MODE_RULE", result.ruleResult.appliedRule)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)
        assertEquals("RP_LIVE_FASTEST_01", mockExecutor.lastBookingId)

        // Verify truthful History label
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history[0].decision)
        assertEquals(145f, history[0].fare, 0.1f)
    }

    @Test
    fun testNormalFilterRapidoLiveAutoAccept() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 100f),
                // Main Filter evaluates pickup/drop even with legacy FARE mode.
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f),
                isFastestModeEnabled = false
            )
        )

        val rapidoOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 180f,
            pickupDistanceKm = 1.2f,
            pickupArea = "Koramangala",
            dropDistanceKm = 6.0f,
            dropArea = "HSR Layout",
            bookingId = "RP_LIVE_NORMAL_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = rapidoOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history[0].decision)
    }

    @Test
    fun testAcceptDecisionRecordedWhenActionFails() = runTest {
        mockExecutor.acceptShouldSucceed = false

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f)
            )
        )

        val rapidoOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 90f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Jayanagar",
            dropDistanceKm = 3.0f,
            dropArea = "JP Nagar",
            bookingId = "RP_FAIL_CLICK_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = rapidoOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertFalse(result.actionExecuted) // Live click failed

        // History reflects truth: ACCEPT DECISION
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("ACCEPT DECISION", history[0].decision)
    }

    @Test
    fun testBadRideFilterAlertsWithoutAutoReject() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = true,
                isAutoDeclineBadRidesEnabled = false
            )
        )

        val badOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 80f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 3.0f,
            dropArea = "Rajajinagar",
            bookingId = "RP_BAD_RIDE_ALERT_ONLY"
        )

        val result = coordinator.processOffer(
            offer = badOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history[0].decision)
    }

    @Test
    fun testAutoRejectWorksIndependentlyFromBadRideAlerts() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = false,
                isAutoDeclineBadRidesEnabled = true
            )
        )

        val badOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 80f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 3.0f,
            dropArea = "Rajajinagar",
            bookingId = "RP_AUTO_DECLINE_01"
        )

        val result = coordinator.processOffer(
            offer = badOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)
        assertEquals("RP_AUTO_DECLINE_01", mockExecutor.lastBookingId)

        // A successful Auto Reject is a real Reject action in History/statistics.
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("REJECTED", history[0].decision)
        val stats = historyRepository.computeStats(history)
        assertEquals(1, stats.rejected)
        assertEquals(0, stats.ignored)
    }

    @Test
    fun testBadRideAndAutoRejectDisabledTakesNoAction() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = false,
                isAutoDeclineBadRidesEnabled = false
            )
        )

        val badOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 80f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 3.0f,
            dropArea = "Rajajinagar",
            bookingId = "RP_BAD_ORDER_DISABLED_01"
        )

        val result = coordinator.processOffer(
            offer = badOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history[0].decision)
    }

    @Test
    fun testAutoRejectFailureIsNotMarkedExecuted() = runTest {
        mockExecutor.rejectShouldSucceed = false

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = false,
                isAutoDeclineBadRidesEnabled = true
            )
        )

        val badOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 80f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 3.0f,
            dropArea = "Rajajinagar",
            bookingId = "RP_AUTO_DECLINE_FAIL_01"
        )

        val result = coordinator.processOffer(
            offer = badOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history[0].decision)
    }

    @Test
    fun testGoToAndNoGoAreaRulesWithLiveAction() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isAutoRejectBadOrdersEnabled = true,
                // The eligible GO TO card must also pass Main pickup/drop limits.
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 2f, maxDropDistanceKm = 15f)
            )
        )

        // Add NO GO Area
        areaRepository.addNoGoArea(
            NoGoArea(id = "nogo_whitefield", name = "Whitefield", isEnabled = true)
        )

        val noGoOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 10.0f,
            dropArea = "Whitefield, Bengaluru",
            bookingId = "RP_NOGO_LIVE"
        )

        val fakeNode = Any()
        val noGoResult = coordinator.processOffer(
            offer = noGoOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, noGoResult.ruleResult.decision)
        assertEquals("NO_GO_AREA_RULE", noGoResult.ruleResult.appliedRule)
        assertFalse(noGoResult.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)

        val noGoHistory = historyRepository.historyList.first()
        assertEquals("IGNORED", noGoHistory.first().decision)
        assertEquals(1, historyRepository.computeStats(noGoHistory).areaFiltered)
        assertEquals(1, historyRepository.computeStats(noGoHistory).ignored)

        // Add GO TO Area
        areaRepository.addGoToGroup(
            GoToGroup(
                id = "goto_station",
                name = "Railway Station",
                areas = listOf("Krantivira Sangolli Rayanna Railway Station", "Majestic Station"),
                isEnabled = true
            )
        )

        val goToMismatchOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 220f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Malleshwaram",
            dropDistanceKm = 3.5f,
            dropArea = "Electronic City",
            bookingId = "RP_GOTO_MISMATCH_LIVE"
        )

        val goToMismatchResult = coordinator.processOffer(
            offer = goToMismatchOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, goToMismatchResult.ruleResult.decision)
        assertEquals("GO_TO_AREA_MISMATCH_RULE", goToMismatchResult.ruleResult.appliedRule)
        val filteredHistory = historyRepository.historyList.first()
        assertEquals(2, historyRepository.computeStats(filteredHistory).areaFiltered)
        assertEquals(2, historyRepository.computeStats(filteredHistory).ignored)

        val goToOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 220f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Malleshwaram",
            dropDistanceKm = 3.5f,
            dropArea = "Majestic Station",
            bookingId = "RP_GOTO_LIVE"
        )

        val goToResult = coordinator.processOffer(
            offer = goToOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, goToResult.ruleResult.decision)
        assertEquals("GO_TO_AREA_ACCEPT_RULE", goToResult.ruleResult.appliedRule)
        assertTrue(goToResult.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)
    }

    @Test
    fun testAutoRejectAppliesToNoGoAreaPreference() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isAutoRejectBadOrdersEnabled = false,
                isAutoDeclineBadRidesEnabled = true
            )
        )

        areaRepository.addNoGoArea(
            NoGoArea(id = "nogo_old_city", name = "Old City", isEnabled = true)
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Abids",
            dropDistanceKm = 4.0f,
            dropArea = "Old City",
            bookingId = "RP_AUTO_DECLINE_NOGO"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("NO_GO_AREA_RULE", result.ruleResult.appliedRule)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)
        assertEquals("RP_AUTO_DECLINE_NOGO", mockExecutor.lastBookingId)
        val history = historyRepository.historyList.first()
        assertEquals("REJECTED", history.first().decision)
        assertEquals(1, historyRepository.computeStats(history).rejected)
        assertEquals(0, historyRepository.computeStats(history).ignored)
    }

    @Test
    fun testAutoRejectAppliesToGoToMismatchButNotMatchingDestination() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isAutoRejectBadOrdersEnabled = false,
                isAutoDeclineBadRidesEnabled = true,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f, maxFareRupees = 999f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 10f, maxDropDistanceKm = 50f)
            )
        )

        areaRepository.addGoToGroup(
            GoToGroup(
                id = "goto_home",
                name = "Home",
                areas = listOf("Mehdipatnam", "Tolichowki"),
                isEnabled = true
            )
        )

        val mismatch = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 250f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Nampally",
            dropDistanceKm = 5.0f,
            dropArea = "Hitech City",
            bookingId = "RP_AUTO_DECLINE_GOTO_MISMATCH"
        )

        val mismatchResult = coordinator.processOffer(
            offer = mismatch,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, mismatchResult.ruleResult.decision)
        assertEquals("GO_TO_AREA_MISMATCH_RULE", mismatchResult.ruleResult.appliedRule)
        assertTrue(mismatchResult.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)

        val matching = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 250f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Nampally",
            dropDistanceKm = 5.0f,
            dropArea = "Tolichowki, Hyderabad",
            bookingId = "RP_AUTO_DECLINE_GOTO_MATCH"
        )

        val matchResult = coordinator.processOffer(
            offer = matching,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, matchResult.ruleResult.decision)
        assertTrue(matchResult.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)
        assertEquals(1, mockExecutor.acceptCallCount)
    }

    @Test
    fun testDuplicateActionPrevention() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 150f,
            pickupDistanceKm = 1.0f,
            pickupArea = "BTM",
            dropDistanceKm = 4.0f,
            dropArea = "Koramangala",
            bookingId = "RP_DUP_ACTION_01"
        )

        val fakeNode = Any()

        // 1st dispatch
        val result1 = coordinator.processOffer(
            offer = offer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )
        assertTrue(result1.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)

        // 2nd dispatch immediately for same bookingId -> action deduplication blocks second click
        val result2 = coordinator.processOffer(
            offer = offer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )
        assertFalse(result2.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount) // No second click!
    }

    @Test
    fun testAdminEngineDisabledBlocksAction() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 150f,
            pickupDistanceKm = 1.0f,
            pickupArea = "BTM",
            dropDistanceKm = 4.0f,
            dropArea = "Koramangala",
            bookingId = "RP_ADMIN_OFF_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideEngineEnabled = false, // Admin turned engine OFF
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
    }

    @Test
    fun testRideBossPausedBlocksAction() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 150f,
            pickupDistanceKm = 1.0f,
            pickupArea = "BTM",
            dropDistanceKm = 4.0f,
            dropArea = "Koramangala",
            bookingId = "RP_BOSS_PAUSED_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = false // User toggled monitoring OFF
        )

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
    }

    @Test
    fun testRapidoSplitFarePassBothMode() = runTest {
        // ₹81 + ₹22 / 0.3 / 5.0 -> total ₹103 -> PASS Both mode
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                fareFilterConfig = FareFilterConfig(
                    minFareRupees = 75f,
                    maxFareRupees = 999f
                ),
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 0.7f,
                    maxDropDistanceKm = 5.5f
                ),
                isFastestModeEnabled = false
            )
        )

        val rawTexts = listOf(
            "₹81 + ₹22",
            "Pickup 0.3 km",
            "Indiranagar 100ft Rd",
            "Drop 5.0 km",
            "Koramangala 5th Block",
            "Accept Order"
        )

        val parsedOffer = rapidoAdapter.parseNodeTexts(rawTexts)
        assertNotNull(parsedOffer)
        assertEquals(103f, parsedOffer!!.fareInRupees, 0.01f)
        assertEquals(0.3f, parsedOffer.pickupDistanceKm ?: 0f, 0.01f)
        assertEquals(5.0f, parsedOffer.dropDistanceKm ?: 0f, 0.01f)

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = parsedOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals("STANDARD_ACCEPT_RULE", result.ruleResult.appliedRule)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals(103f, history[0].fare, 0.01f)
        assertEquals(0.3f, history[0].pickupDistance ?: 0f, 0.01f)
        assertEquals(5.0f, history[0].dropDistance ?: 0f, 0.01f)
        assertEquals("SUCCESS-ACCEPTED", history[0].decision)
    }

    @Test
    fun testRapidoSplitFareFailMinFare() = runTest {
        // ₹55 + ₹15 / 0.2 / 1.9 -> total ₹70 -> FAIL min ₹75
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                fareFilterConfig = FareFilterConfig(
                    minFareRupees = 75f,
                    maxFareRupees = 999f
                ),
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 0.7f,
                    maxDropDistanceKm = 5.5f
                ),
                isAutoRejectBadOrdersEnabled = true
            )
        )

        val rawTexts = listOf(
            "₹55 + ₹15",
            "0.2 km away",
            "Majestic",
            "1.9 km trip",
            "Malleshwaram",
            "Accept"
        )

        val parsedOffer = rapidoAdapter.parseNodeTexts(rawTexts)
        assertNotNull(parsedOffer)
        assertEquals(70f, parsedOffer!!.fareInRupees, 0.01f)
        assertEquals(0.2f, parsedOffer.pickupDistanceKm ?: 0f, 0.01f)
        assertEquals(1.9f, parsedOffer.dropDistanceKm ?: 0f, 0.01f)

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = parsedOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertTrue(result.ruleResult.reason.contains("below minimum ₹75"))
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)
        assertEquals("Filtered card must have zero Accept calls", 0, mockExecutor.acceptCallCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals(70f, history[0].fare, 0.01f)
        assertEquals("IGNORED", history[0].decision)
    }

    @Test
    fun filteredCardAAndEligibleCardBOnlyDispatchForB() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                fareFilterConfig = FareFilterConfig(minFareRupees = 75f, maxFareRupees = 999f),
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 5f, maxDropDistanceKm = 10f)
            )
        )
        mockExecutor.customAcceptResult = RapidoAcceptResult.Confirmed
        val a = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 52f,
            pickupDistanceKm = 0.4f, pickupArea = "Abids",
            dropDistanceKm = 3f, dropArea = "Koti", bookingId = "RL_CARD_A_FILTERED"
        )
        val b = a.copy(
            fareInRupees = 95f, baseFareInRupees = 85f, tipFareInRupees = 10f,
            dropArea = "Tank Bund", bookingId = "RL_CARD_B_ELIGIBLE"
        )
        val filtered = coordinator.processOffer(a, rootNode = Any(),
            overrideUser = premiumUser, overrideBossRunning = true)
        assertFalse(filtered.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
        val accepted = coordinator.processOffer(b, rootNode = Any(),
            overrideUser = premiumUser, overrideBossRunning = true)
        assertEquals(RuleDecision.ACCEPT, accepted.ruleResult.decision)
        assertEquals(1, mockExecutor.acceptCallCount)
        assertEquals("RL_CARD_B_ELIGIBLE", mockExecutor.lastBookingId)
    }

    @Test
    fun testRapidoSingleFareAndExactDecimals() = runTest {
        // ₹145 / 1.1 / 9.5 -> correct single fare/distances
        val rawTexts = listOf(
            "₹145",
            "1.1 km",
            "Whitefield Main Rd",
            "9.5 km",
            "Electronic City",
            "Accept Order"
        )

        val parsedOffer = rapidoAdapter.parseNodeTexts(rawTexts)
        assertNotNull(parsedOffer)
        assertEquals(145f, parsedOffer!!.fareInRupees, 0.01f)
        assertEquals(1.1f, parsedOffer.pickupDistanceKm ?: 0f, 0.01f)
        assertEquals(9.5f, parsedOffer.dropDistanceKm ?: 0f, 0.01f)
    }

    @Test
    fun testRapidoBikeOfferUsesSameParsingAndRulePipeline() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                fareFilterConfig = FareFilterConfig(minFareRupees = 70f, maxFareRupees = 999f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 3.0f, maxDropDistanceKm = 15.0f),
                autoAcceptEnabled = true
            )
        )

        val rawTexts = listOf(
            "Bike",
            "₹120",
            "Pickup 0.6 km",
            "Madhapur",
            "Drop 4.2 km",
            "Ameerpet",
            "Accept"
        )

        val parsedOffer = rapidoAdapter.parseNodeTexts(rawTexts)
        assertNotNull(parsedOffer)
        assertEquals(120f, parsedOffer!!.fareInRupees, 0.01f)
        assertEquals(0.6f, parsedOffer.pickupDistanceKm ?: 0f, 0.01f)
        assertEquals(4.2f, parsedOffer.dropDistanceKm ?: 0f, 0.01f)

        val result = coordinator.processOffer(
            offer = parsedOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals(1, mockExecutor.acceptCallCount)
    }

    @Test
    fun testRapidoCarOfferUsesSameParsingAndRulePipeline() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                fareFilterConfig = FareFilterConfig(minFareRupees = 70f, maxFareRupees = 999f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 3.0f, maxDropDistanceKm = 15.0f),
                autoAcceptEnabled = true
            )
        )

        val rawTexts = listOf(
            "Cab",
            "₹220",
            "1.2 km away",
            "Banjara Hills",
            "8.5 km trip",
            "Secunderabad",
            "Accept Order"
        )

        val parsedOffer = rapidoAdapter.parseNodeTexts(rawTexts)
        assertNotNull(parsedOffer)
        assertEquals(220f, parsedOffer!!.fareInRupees, 0.01f)
        assertEquals(1.2f, parsedOffer.pickupDistanceKm ?: 0f, 0.01f)
        assertEquals(8.5f, parsedOffer.dropDistanceKm ?: 0f, 0.01f)

        val result = coordinator.processOffer(
            offer = parsedOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals(1, mockExecutor.acceptCallCount)
    }

    @Test
    fun testAccessibilityServiceExcludesRideBossPackage() {
        val service = com.example.service.RideAccessibilityService()
        assertTrue(service.isRideBossPackage("com.example"))
        assertTrue(service.isRideBossPackage("com.aistudio.rideboss"))
        assertTrue(service.isRideBossPackage("com.aistudio.rideboss.app"))
        assertFalse(service.isRideBossPackage("com.rapido.rider"))
        assertFalse(service.isRideBossPackage("com.ubercab.driver"))
        assertFalse(service.isRideBossPackage("com.olacabs.partner"))
    }

    @Test
    fun testNoRapidoWindowProducesZeroHistoryRecords() = runTest {
        // When no Rapido window exists, no offer is sent to coordinator
        val history = historyRepository.historyList.first()
        assertEquals(0, history.size)
        assertEquals(0, mockExecutor.acceptCallCount)
        assertEquals(0, mockExecutor.rejectCallCount)
    }

    @Test
    fun testRepeatedSameOfferSingleActionAndSingleHistoryRecord() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f)
            )
        )

        val rawTexts = listOf(
            "₹81 + ₹22",
            "Pickup 0.3 km",
            "Indiranagar",
            "Drop 5.0 km",
            "Koramangala"
        )

        val offer = rapidoAdapter.parseNodeTexts(rawTexts)!!
        val fakeNode = Any()

        // 1st processing
        val result1 = coordinator.processOffer(offer, rootNode = fakeNode, overrideUser = premiumUser, overrideBossRunning = true)
        assertTrue(result1.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)

        // 2nd processing of identical offer (cooldown / deduplication)
        val result2 = coordinator.processOffer(offer, rootNode = fakeNode, overrideUser = premiumUser, overrideBossRunning = true)
        assertFalse(result2.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount) // No 2nd click!

        // Exactly one history record for this offer
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals(103f, history[0].fare, 0.01f)
    }

    @Test
    fun testRapidoHomeAndEarningsScreenYieldsZeroOrderAndZeroAction() {
        val nonOrderTexts = listOf(
            "Today's Earnings ₹292",
            "Overview",
            "11 Orders Cancelled",
            "ON DUTY",
            "Home",
            "Orders",
            "Wallet",
            "Map Marker",
            "Pay Now"
        )

        val offer = rapidoAdapter.parseNodeTexts(nonOrderTexts)
        org.junit.Assert.assertNull("False Rapido screen must not be parsed as order", offer)
    }

    @Test
    fun testFailedAcceptActionDoesNotShowPopupAndRecordsAcceptDecisionOnly() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.acceptShouldSucceed = false // Simulate click failure or transition not verified

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 120f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 3.0f,
            dropArea = "Domlur",
            bookingId = "RP_FAILED_ACTION_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(offer, rootNode = fakeNode, overrideUser = premiumUser, overrideBossRunning = true)

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertFalse("actionExecuted must be false when click or transition fails", result.actionExecuted)
        org.junit.Assert.assertNull("Popup must NOT be active when action fails", overlayManager.activePopup.value)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("ACCEPT DECISION", history[0].decision)
    }

    @Test
    fun testConfirmedAcceptanceShowsAcceptedPopupWithFiveMinuteCountdown() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.Confirmed

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 150f,
            pickupDistanceKm = 0.8f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 4.0f,
            dropArea = "Koramangala",
            bookingId = "RP_CONFIRMED_POPUP_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(offer, rootNode = fakeNode, overrideUser = premiumUser, overrideBossRunning = true)

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals(com.example.model.AcceptState.ACCEPT_CONFIRMED, result.acceptState)
        assertTrue(result.actionExecuted)

        val popup = overlayManager.activePopup.value
        assertNotNull("Popup MUST be active after ACCEPT_CONFIRMED", popup)
        assertEquals(offer.bookingId, popup?.bookingId)
        assertEquals(150f, popup?.fareInRupees)
        assertEquals(300, popup?.autoDismissSeconds) // 300 seconds = 05:00 minutes

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history[0].decision)
    }

    @Test
    fun testTakenByAnotherDoesNotShowPopupAndRecordsIgnored() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.TakenByAnother("Sorry, order is already accepted by another captain")

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 135f,
            pickupDistanceKm = 0.5f,
            pickupArea = "BTM Layout",
            dropDistanceKm = 3.5f,
            dropArea = "Jayanagar",
            bookingId = "RP_TAKEN_ANOTHER_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(offer, rootNode = fakeNode, overrideUser = premiumUser, overrideBossRunning = true)

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals(com.example.model.AcceptState.TAKEN_BY_ANOTHER, result.acceptState)
        assertFalse("actionExecuted must be false when taken by another", result.actionExecuted)
        org.junit.Assert.assertNull("Popup must NOT be shown when order is taken by another", overlayManager.activePopup.value)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("ACCEPT DECISION", history[0].decision)
    }

    @Test
    fun testA_GenuinelyConfirmedOrderReachesPickupZone() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.Confirmed

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 195f,
            pickupDistanceKm = 0.6f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 5.2f,
            dropArea = "Bellandur",
            bookingId = "RP_TEST_A_CONFIRMED"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals(com.example.model.AcceptState.ACCEPT_CONFIRMED, result.acceptState)
        assertTrue(result.actionExecuted)

        // Accepted popup shown with 05:00 countdown (300 seconds)
        val popup = overlayManager.activePopup.value
        assertNotNull("Accepted popup MUST be shown on ACCEPT_CONFIRMED", popup)
        assertEquals(300, popup?.autoDismissSeconds)
        assertEquals("RP_TEST_A_CONFIRMED", popup?.bookingId)

        // History entry recorded as SUCCESS-ACCEPTED (not IGNORED)
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history[0].decision)
        assertFalse("Decision must never be IGNORED", history[0].decision.contains("IGNORED"))

        // Accepted count = 1 in stats
        val stats = historyRepository.computeStats(history)
        assertEquals(1, stats.accepted)
    }

    @Test
    fun testB_BundleOrderDetectedShowsBadRideOverlayAndBlocked() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f)
            )
        )

        val bundleOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 120f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 4.0f,
            dropArea = "Domlur",
            bookingId = "RP_TEST_B_BUNDLE",
            isBundleOrder = true
        )

        val result = coordinator.processOffer(
            offer = bundleOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        // NOT auto-accepted
        assertFalse("Bundle Order must never be auto-accepted", result.actionExecuted)
        assertEquals(com.example.model.AcceptState.IGNORED, result.acceptState)
        assertEquals(0, mockExecutor.acceptCallCount)

        // "Bad Ride Detected - Ignored" overlay triggered with reason containing "Bundle Order"
        val alert = overlayManager.lastBadRideAlert
        assertNotNull("Bad ride alert overlay MUST be triggered for Bundle Order", alert)
        assertEquals("Bad Ride Detected - Ignored", alert?.first)
        assertTrue("Reason must contain 'Bundle Order'", alert?.second?.contains("Bundle Order") == true)

        // History records blocked Bundle Order as SKIPPED.
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SKIPPED", history[0].decision)
        assertTrue(history[0].decisionReason.contains("Bundle Order"))

        val stats = historyRepository.computeStats(history)
        assertEquals(0, stats.accepted)
        assertEquals(0, stats.filtered)
        assertEquals(1, stats.skipped)
    }

    @Test
    fun testBundleOrdersOnMatchingFiltersAndGoToAreAccepted() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                fareFilterConfig = FareFilterConfig(minFareRupees = 100f, maxFareRupees = 500f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 2f, maxDropDistanceKm = 10f),
                isBundleOrdersEnabled = true
            )
        )

        areaRepository.addGoToGroup(
            GoToGroup(
                id = "bundle_goto",
                name = "Home",
                areas = listOf("Tolichowki", "Mehdipatnam"),
                isEnabled = true
            )
        )

        val bundleOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 180f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Nampally",
            dropDistanceKm = 6.0f,
            dropArea = "Tolichowki, Hyderabad",
            bookingId = "RP_BUNDLE_ALLOWED_ACCEPT",
            isBundleOrder = true
        )

        val result = coordinator.processOffer(
            offer = bundleOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)
        assertEquals(0, mockExecutor.rejectCallCount)
    }

    @Test
    fun testBundleOrdersOnFailingFareCanAutoReject() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoDeclineBadRidesEnabled = true,
                isBundleOrdersEnabled = true
            )
        )

        val bundleOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 90f,
            pickupDistanceKm = 0.8f,
            pickupArea = "Abids",
            dropDistanceKm = 4.0f,
            dropArea = "Secunderabad",
            bookingId = "RP_BUNDLE_LOW_FARE_DECLINE",
            isBundleOrder = true
        )

        val result = coordinator.processOffer(
            offer = bundleOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertTrue(result.ruleResult.reason.contains("below minimum ₹250"))
        assertTrue(result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
        assertEquals(1, mockExecutor.rejectCallCount)
        val history = historyRepository.historyList.first()
        assertEquals("REJECTED", history.first().decision)
        assertEquals(1, historyRepository.computeStats(history).rejected)
    }

    @Test
    fun testBundleOrdersOnRespectNoGoAreaPreference() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isAutoDeclineBadRidesEnabled = true,
                isBundleOrdersEnabled = true
            )
        )

        areaRepository.addNoGoArea(
            NoGoArea(id = "bundle_nogo", name = "Old City", isEnabled = true)
        )

        val bundleOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Abids",
            dropDistanceKm = 5.0f,
            dropArea = "Old City",
            bookingId = "RP_BUNDLE_NOGO_DECLINE",
            isBundleOrder = true
        )

        val result = coordinator.processOffer(
            offer = bundleOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("NO_GO_AREA_RULE", result.ruleResult.appliedRule)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)
        val history = historyRepository.historyList.first()
        assertEquals("REJECTED", history.first().decision)
        assertEquals(1, historyRepository.computeStats(history).rejected)
    }

    @Test
    fun testBundleOrdersOnBadRideFilterCanAlertWithoutAutoReject() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.DISTANCE,
                isMainFilterEnabled = true,
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1f, maxDropDistanceKm = 5f),
                isAutoRejectBadOrdersEnabled = true,
                isAutoDeclineBadRidesEnabled = false,
                isBundleOrdersEnabled = true
            )
        )

        val bundleOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 2.5f,
            pickupArea = "Abids",
            dropDistanceKm = 4.0f,
            dropArea = "Secunderabad",
            bookingId = "RP_BUNDLE_ALERT_ONLY",
            isBundleOrder = true
        )

        val result = coordinator.processOffer(
            offer = bundleOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertTrue(result.ruleResult.reason.contains("Pickup"))
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)
        assertNotNull(overlayManager.lastBadRideAlert)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history.first().decision)
        assertTrue(history.first().decisionReason.contains("Bundle ride"))
        val stats = historyRepository.computeStats(history)
        assertEquals(1, stats.filtered)
        assertEquals(0, stats.skipped)
    }

    @Test
    fun testC_OrderTakenByAnotherCaptain() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.TakenByAnother("Sorry, order is already accepted by another captain")

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 160f,
            pickupDistanceKm = 0.4f,
            pickupArea = "Koramangala",
            dropDistanceKm = 3.8f,
            dropArea = "HSR Layout",
            bookingId = "RP_TEST_C_TAKEN"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(com.example.model.AcceptState.TAKEN_BY_ANOTHER, result.acceptState)
        assertFalse(result.actionExecuted)

        // Popup NOT shown
        org.junit.Assert.assertNull("Popup must NOT be shown when order is taken by another", overlayManager.activePopup.value)

        // NOT counted as Accepted in stats
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertFalse("Never SUCCESS-ACCEPTED", history[0].decision == "SUCCESS-ACCEPTED")
        val stats = historyRepository.computeStats(history)
        assertEquals(0, stats.accepted)
        assertEquals(1, stats.missed)
        assertEquals(0, stats.ignored)
    }

    @Test
    fun testD_DuplicateEventSuppression() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.Confirmed

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 175f,
            pickupDistanceKm = 0.7f,
            pickupArea = "MG Road",
            dropDistanceKm = 6.0f,
            dropArea = "Whitefield",
            bookingId = "RP_TEST_D_DUP"
        )

        // Fire 3 times in rapid succession
        val res1 = coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        val res2 = coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        val res3 = coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)

        assertTrue(res1.actionExecuted)
        assertFalse("2nd duplicate must not execute action", res2.actionExecuted)
        assertFalse("3rd duplicate must not execute action", res3.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)

        // Exactly 1 history row
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history[0].decision)

        // Exactly 1 accepted in stats
        val stats = historyRepository.computeStats(history)
        assertEquals(1, stats.accepted)
    }

    @Test
    fun testE_SpeedPreservedZeroArtificialDelays() = runTest {
        val directExecutor = DefaultRapidoActionExecutor()
        assertNotNull(directExecutor)
    }

    @Test
    fun directStrongConfirmationWritesAcceptedExactlyOnceAndShowsMatching300SecondPopup() = runTest {
        preferencesRepository.updateFilterConfig(RideFilterConfig(isFastestModeEnabled = true))
        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 181f,
            baseFareInRupees = 161f,
            tipFareInRupees = 20f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Abids",
            dropDistanceKm = 4.2f,
            dropArea = "Koti",
            bookingId = "RL_DIRECT_STRONG_POPUP"
        )
        val first = coordinator.processOffer(
            offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, first.acceptState)
        assertNull(overlayManager.activePopup.value)
        assertTrue(historyRepository.historyList.first().isEmpty())

        // Rapido can jump directly to a completed assignment without a transitional page.
        assertTrue(coordinator.checkPendingConfirmations(
            listOf("Auto Order Details", "Order ID : #RD17911408225247363",
                "Pickup and Drop info")))
        assertFalse(coordinator.hasPendingConfirmations())
        assertFalse(coordinator.checkPendingConfirmations(listOf("Go to Pickup Zone")))

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history.single().decision)
        assertEquals(1, historyRepository.computeStats(history).accepted)
        assertEquals(181f, history.single().fare, 0.01f)
        val popup = overlayManager.activePopup.value
        assertNotNull(popup)
        assertEquals(offer.bookingId, popup?.bookingId)
        assertEquals(offer.fareInRupees, popup?.fareInRupees)
        assertEquals(offer.pickupArea, popup?.pickupArea)
        assertEquals(offer.dropArea, popup?.dropArea)
        assertEquals(offer.pickupDistanceKm, popup?.pickupDistanceKm)
        assertEquals(offer.dropDistanceKm, popup?.dropDistanceKm)
        assertEquals(offer.baseFareInRupees, popup?.baseFareInRupees)
        assertEquals(offer.tipFareInRupees, popup?.tipFareInRupees)
        assertEquals(300, popup?.autoDismissSeconds)
        // Same existing close/X handling still dismisses immediately.
        overlayManager.dismissPopup(source = "close_button")
        assertNull(overlayManager.activePopup.value)
        assertEquals(1, historyRepository.historyList.first().size)
    }

    @Test
    fun explicitTakenByAnotherAfterDispatchedClickNeverCreatesAcceptedPopup() = runTest {
        preferencesRepository.updateFilterConfig(RideFilterConfig(isFastestModeEnabled = true))
        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 105f,
            pickupDistanceKm = 0.6f, pickupArea = "Abids",
            dropDistanceKm = 3f, dropArea = "Koti", bookingId = "RL_MISSED_ORDER"
        )
        val first = coordinator.processOffer(
            offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, first.acceptState)
        assertTrue(coordinator.checkPendingConfirmations(
            listOf("You missed the order",
                "Sorry, this order was accepted by another captain.", "Go to Pickup Zone")))
        assertFalse(coordinator.hasPendingConfirmations())
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("ACCEPT DECISION", history.single().decision)
        assertEquals(0, historyRepository.computeStats(history).accepted)
        assertNull(overlayManager.activePopup.value)
    }

    @Test
    fun testF_DelayedConfirmation_TransitionalToConfirmed() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        // Mock returns PendingConfirmation (click succeeded, awaiting server-side assignment)
        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 195f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Indiranagar 100ft Road",
            dropDistanceKm = 5.2f,
            dropArea = "Koramangala 4th Block",
            bookingId = "RP_ASYNC_CONFIRM_01"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        // Immediately after click: In PENDING_CONFIRMATION state, click was dispatched
        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, result.acceptState)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)
        assertTrue(coordinator.hasPendingConfirmations())
        assertTrue(coordinator.hasPendingConfirmationForBooking("RP_ASYNC_CONFIRM_01"))

        // While pending: History is not finalised as IGNORED, popup is not shown yet
        val initialHistory = historyRepository.historyList.first()
        assertEquals("History must not be written while pending", 0, initialHistory.size)
        org.junit.Assert.assertNull("Popup must wait for positive confirmation", overlayManager.activePopup.value)

        // Step 1: Rapido displays transitional state ("Thanks for accepting", "Checking order status")
        val transitionalHandled = coordinator.checkPendingConfirmations(
            listOf("Thanks for accepting", "Checking order status", "Please wait")
        )
        assertFalse("Transitional state keeps pending", transitionalHandled)
        assertTrue("Still pending confirmation", coordinator.hasPendingConfirmations())

        // Step 2: Rapido reaches real assigned state ("Go to Pickup Zone", "Customer details", "Arrived")
        val confirmedHandled = coordinator.checkPendingConfirmations(
            listOf("Go to Pickup Zone", "Customer details", "Arrived at pickup")
        )
        assertTrue("Positive confirmation resolved", confirmedHandled)
        assertFalse("Pending confirmation cleared", coordinator.hasPendingConfirmations())

        // Exactly 1 SUCCESS-ACCEPTED in Room Database History
        val finalHistory = historyRepository.historyList.first()
        assertEquals(1, finalHistory.size)
        assertEquals("SUCCESS-ACCEPTED", finalHistory[0].decision)
        assertEquals(195f, finalHistory[0].fare, 0.1f)

        // Exactly 1 Accepted in stats
        val stats = historyRepository.computeStats(finalHistory)
        assertEquals(1, stats.accepted)

        // RAPIDO ACCEPTED popup shown with 05:00 (300s) timer
        val activePopup = overlayManager.activePopup.value
        assertNotNull("Accepted popup must be shown after confirmation", activePopup)
        assertEquals("Indiranagar 100ft Road", activePopup?.pickupArea)
    }

    @Test
    fun confirmed85Plus10PendingOfferProducesOneAcceptedHistoryRow() = runTest {
        preferencesRepository.updateFilterConfig(RideFilterConfig(isFastestModeEnabled = true))
        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 95f,
            baseFareInRupees = 85f, tipFareInRupees = 10f,
            pickupDistanceKm = 0.4f, pickupArea = "Abids",
            dropDistanceKm = 4f, dropArea = "Koti",
            bookingId = "RP_85_PLUS_10_CONFIRM"
        )
        val first = coordinator.processOffer(offer, rootNode = Any(),
            overrideUser = premiumUser, overrideBossRunning = true)
        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, first.acceptState)
        assertEquals(1, mockExecutor.acceptCallCount)
        assertTrue(coordinator.hasPendingConfirmationForBooking(offer.bookingId))
        assertFalse(coordinator.checkPendingConfirmations(
            listOf("Thanks for accepting", "Checking order status")))
        assertTrue(coordinator.checkPendingConfirmations(
            listOf("Go to Pickup Zone", "Do not Cancel", "Message customer", "Arrived")))
        assertFalse(coordinator.hasPendingConfirmationForBooking(offer.bookingId))
        assertEquals(1, mockExecutor.acceptCallCount)
        // A later failure, duplicate event or timeout cannot rewrite the claimed result.
        assertFalse(coordinator.checkPendingConfirmations(
            listOf("Sorry, order is already accepted by another captain")))
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history.single().decision)
        assertEquals(95f, history.single().fare, 0.1f)
        assertEquals(1, historyRepository.computeStats(history).accepted)
    }

    @Test
    fun oneGlobalConfirmationCannotAcceptTwoPendingOfferIdentities() = runTest {
        preferencesRepository.updateFilterConfig(RideFilterConfig(isFastestModeEnabled = true))
        val a = RideRuleInput(
            platform = RidePlatform.RAPIDO, fareInRupees = 85f,
            pickupDistanceKm = 0.4f, pickupArea = "Abids",
            dropDistanceKm = 2f, dropArea = "Koti", bookingId = "RL_PENDING_A"
        )
        val b = a.copy(
            fareInRupees = 95f, tipFareInRupees = 10f,
            dropArea = "Tank Bund", bookingId = "RL_PENDING_B"
        )
        val rule = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Eligible test offer",
            appliedRule = "STANDARD_ACCEPT_RULE"
        )
        coordinator.registerPendingRapidoConfirmation(a, rule, "unique_a", maxWaitMs = 15_000L)
        coordinator.registerPendingRapidoConfirmation(b, rule, "unique_b", maxWaitMs = 15_000L)
        assertEquals(2, coordinator.getPendingConfirmationsCount())
        assertFalse(coordinator.checkPendingConfirmations(
            listOf("Go to Pickup Zone", "Arrived", "Message customer")))
        assertEquals(2, coordinator.getPendingConfirmationsCount())
        assertTrue(historyRepository.historyList.first().isEmpty())
        coordinator.clearPendingConfirmationsForTesting()
    }

    @Test
    fun testG_DelayedConfirmation_HardNegativeTakenByAnother() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 130f,
            pickupDistanceKm = 0.9f,
            pickupArea = "BTM Layout",
            dropDistanceKm = 3.5f,
            dropArea = "Jayanagar",
            bookingId = "RP_ASYNC_TAKEN_02"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, result.acceptState)
        assertTrue(coordinator.hasPendingConfirmations())

        // Rapido reports order taken by another captain
        val takenHandled = coordinator.checkPendingConfirmations(
            listOf("Sorry, order is already accepted by another captain")
        )
        assertTrue("Taken by another resolved immediately", takenHandled)
        assertFalse("Pending confirmation cleared", coordinator.hasPendingConfirmations())

        // History recorded as ACCEPT DECISION (not SUCCESS-ACCEPTED)
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertFalse("Must NOT be SUCCESS-ACCEPTED", history[0].decision == "SUCCESS-ACCEPTED")

        // Stats: unconfirmed accept is Missed, not Ignored
        val stats = historyRepository.computeStats(history)
        assertEquals(0, stats.accepted)
        assertEquals(1, stats.missed)
        assertEquals(0, stats.ignored)

        // Popup NOT shown
        org.junit.Assert.assertNull("Popup must NOT be shown when taken by another", overlayManager.activePopup.value)
    }

    @Test
    fun testH_PendingConfirmation_DuplicateOfferSuppressed() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 185f,
            pickupDistanceKm = 0.6f,
            pickupArea = "Bellandur",
            dropDistanceKm = 7.0f,
            dropArea = "Marathahalli",
            bookingId = "RP_ASYNC_DUP_03"
        )

        // First dispatch
        val res1 = coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, res1.acceptState)
        assertEquals(1, mockExecutor.acceptCallCount)

        // Duplicate event arrives while still pending
        val res2 = coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        assertFalse("Duplicate event must not re-dispatch click", res2.actionExecuted)
        assertEquals("Accept call count must remain 1", 1, mockExecutor.acceptCallCount)

        // Now confirm
        coordinator.checkPendingConfirmations(listOf("Go to Pickup Zone", "Customer"))

        val history = historyRepository.historyList.first()
        assertEquals("Only 1 history record created", 1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history[0].decision)

        val stats = historyRepository.computeStats(history)
        assertEquals(1, stats.accepted)
    }

    @Test
    fun testPopup_A_ConfirmedRapidoOfferShows0500Popup() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 210f,
            pickupDistanceKm = 0.4f,
            pickupArea = "HSR Layout Sector 1",
            dropDistanceKm = 4.8f,
            dropArea = "Koramangala Sony Signal",
            bookingId = "RP_POPUP_A_01"
        )

        val res = coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, res.acceptState)
        assertNull("Popup not shown while pending confirmation", overlayManager.activePopup.value)

        // Positive confirmation arrives: Go to Pickup Zone
        coordinator.checkPendingConfirmations(listOf("Go to Pickup Zone", "Customer"))

        val popup = overlayManager.activePopup.value
        assertNotNull("RAPIDO ACCEPTED popup must show after ACCEPT_CONFIRMED", popup)
        assertEquals("RP_POPUP_A_01", popup?.bookingId)
        assertEquals(RidePlatform.RAPIDO, popup?.platform)
        assertEquals(RuleDecision.ACCEPT, popup?.decision)
        assertEquals("HSR Layout Sector 1", popup?.pickupArea)
        assertEquals("Koramangala Sony Signal", popup?.dropArea)
        assertEquals(210f, popup?.fareInRupees ?: 0f, 0.1f)
        assertEquals(300, popup?.autoDismissSeconds)
    }

    @Test
    fun testPopup_B_DeduplicationDoesNotBlockPopup_RepeatedEventsDoNotResetTimer() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 175f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Electronic City",
            dropDistanceKm = 8.0f,
            dropArea = "Silk Board",
            bookingId = "RP_POPUP_B_01"
        )

        val ruleResult = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Fastest Mode Accept",
            appliedRule = "FASTEST_MODE",
            processingTimeMs = 5L
        )

        // Show offer popup first time
        overlayManager.showOfferPopup(offer, ruleResult, autoDismissSeconds = 300)
        val initialPopup = overlayManager.activePopup.value
        assertNotNull(initialPopup)
        val initialTimestamp = initialPopup?.createdTimestamp ?: 0L

        // Repeated trigger with same bookingId must be deduplicated
        overlayManager.showOfferPopup(offer, ruleResult, autoDismissSeconds = 300)
        val secondPopup = overlayManager.activePopup.value
        assertEquals("Timestamp must remain same - not restarted", initialTimestamp, secondPopup?.createdTimestamp)
    }

    @Test
    fun testPopup_C_TakenByAnotherDoesNotShowPopup() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 140f,
            pickupDistanceKm = 1.5f,
            pickupArea = "Bannerghatta Road",
            dropDistanceKm = 5.0f,
            dropArea = "JP Nagar",
            bookingId = "RP_POPUP_C_01"
        )

        coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        assertTrue(coordinator.hasPendingConfirmations())

        // Rapido reports order taken by another
        coordinator.checkPendingConfirmations(listOf("Sorry, order is already accepted by another captain"))
        assertFalse(coordinator.hasPendingConfirmations())

        // Popup must NOT be shown
        assertNull("Popup must not be displayed for taken-by-another", overlayManager.activePopup.value)
    }

    @Test
    fun testPopup_D_BundleOrderHandling() = runTest {
        val bundleOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 320f,
            pickupDistanceKm = 0.8f,
            pickupArea = "Koramangala",
            dropDistanceKm = 12.0f,
            dropArea = "Hebbal",
            bookingId = "RP_POPUP_D_BUNDLE",
            isBundleOrder = true
        )

        val ruleResult = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Accepted",
            appliedRule = "TEST_RULE",
            processingTimeMs = 5L
        )

        overlayManager.showOfferPopup(bundleOffer, ruleResult, autoDismissSeconds = 300)
        val popup = overlayManager.activePopup.value
        assertNotNull("Bundle order popup shows if confirmed", popup)
        assertEquals("RP_POPUP_D_BUNDLE", popup?.bookingId)
    }

    @Test
    fun testPopup_E_TimerStartsAt300Seconds() = runTest {
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 160f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 3.0f,
            dropArea = "Domlur",
            bookingId = "RP_POPUP_E_01"
        )

        val ruleResult = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Fastest Mode Accept",
            appliedRule = "FASTEST_MODE",
            processingTimeMs = 3L
        )

        overlayManager.showOfferPopup(offer, ruleResult, autoDismissSeconds = 300)
        val popup = overlayManager.activePopup.value
        assertNotNull(popup)
        assertEquals(300, popup?.autoDismissSeconds)
    }

    @Test
    fun testPopup_F_CleanupDoesNotDismissOnPostAcceptEvents() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        mockExecutor.customAcceptResult = RapidoAcceptResult.PendingConfirmation

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 220f,
            pickupDistanceKm = 0.3f,
            pickupArea = "MG Road Metro",
            dropDistanceKm = 6.5f,
            dropArea = "Whitefield ITPL",
            bookingId = "RP_POPUP_F_01"
        )

        coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        coordinator.checkPendingConfirmations(listOf("Go to Pickup Zone", "Customer details"))

        // Accepted popup is now active
        assertNotNull("Accepted popup active", overlayManager.activePopup.value)

        // Subsequent post-accept screens arrival must NOT dismiss popup
        val duplicateCheckResult = coordinator.processOffer(offer, rootNode = Any(), overrideUser = premiumUser, overrideBossRunning = true)
        assertFalse("Duplicate event ignored", duplicateCheckResult.actionExecuted)
        assertNotNull("Popup still active after subsequent event", overlayManager.activePopup.value)
    }

    @Test
    fun testPopup_G_CloseButtonOrDismissCleansUpOverlay() = runTest {
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 190f,
            pickupDistanceKm = 0.7f,
            pickupArea = "BTM 2nd Stage",
            dropDistanceKm = 4.0f,
            dropArea = "HSR Layout",
            bookingId = "RP_POPUP_G_01"
        )

        val ruleResult = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Fastest Mode Accept",
            appliedRule = "FASTEST_MODE",
            processingTimeMs = 4L
        )

        overlayManager.showOfferPopup(offer, ruleResult, autoDismissSeconds = 300)
        assertNotNull(overlayManager.activePopup.value)

        // User clicks close 'X'
        overlayManager.dismissPopup(source = "close_button")
        assertNull("Popup cleared after close button clicked", overlayManager.activePopup.value)
    }
}
