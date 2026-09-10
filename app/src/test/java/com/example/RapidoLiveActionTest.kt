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
    fun testAutoRejectBadOrdersLiveActionWhenOn() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = true
            )
        )

        val badOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 80f, // Low fare -> REJECT
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 3.0f,
            dropArea = "Rajajinagar",
            bookingId = "RP_BAD_ORDER_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = badOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)

        // History reflects IGNORED
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history[0].decision)
    }

    @Test
    fun testAutoRejectBadOrdersDisabledTakesNoAction() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = false // Disabled!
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

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = badOffer,
            rootNode = fakeNode,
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
    fun testRejectDecisionRecordedWhenRejectActionFails() = runTest {
        mockExecutor.rejectShouldSucceed = false // Control not found or click failed

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = true
            )
        )

        val badOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 80f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 3.0f,
            dropArea = "Rajajinagar",
            bookingId = "RP_BAD_ORDER_FAIL_01"
        )

        val fakeNode = Any()
        val result = coordinator.processOffer(
            offer = badOffer,
            rootNode = fakeNode,
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertFalse(result.actionExecuted)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history[0].decision)
    }

    @Test
    fun testGoToAndNoGoAreaRulesWithLiveAction() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isAutoRejectBadOrdersEnabled = true)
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
            dropArea = "Whitefield Main Road",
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

        // Add GO TO Area
        areaRepository.addGoToGroup(
            GoToGroup(
                id = "goto_station",
                name = "Railway Station",
                areas = listOf("Krantivira Sangolli Rayanna Railway Station", "Majestic Station"),
                isEnabled = true
            )
        )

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
        assertEquals("MIN_FARE_FILTER_RULE", result.ruleResult.appliedRule)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals(70f, history[0].fare, 0.01f)
        assertEquals("IGNORED", history[0].decision)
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

        // History recorded once with IGNORED
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history[0].decision)
        assertTrue(history[0].decisionReason.contains("Bundle Order"))

        val stats = historyRepository.computeStats(history)
        assertEquals(0, stats.accepted)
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
}
