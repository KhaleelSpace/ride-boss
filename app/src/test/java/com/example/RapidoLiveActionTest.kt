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
    var lastBookingId: String? = null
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
        coordinator.clearExecutedActionsForTesting()
    }

    @After
    fun tearDown() {
        overlayManager.dismissPopup()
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
        assertEquals("ACCEPTED", history[0].decision)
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
        assertEquals("ACCEPTED", history[0].decision)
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
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)
        assertEquals("RP_BAD_ORDER_01", mockExecutor.lastBookingId)

        // History reflects REJECTED
        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("REJECTED", history[0].decision)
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
        assertEquals("REJECT DECISION", history[0].decision)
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
        assertTrue(noGoResult.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)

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
}
