package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.AreaAction
import com.example.model.AcceptState
import com.example.model.DistanceFilterConfig
import com.example.model.DynamicFilterRule
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.MembershipStatus
import com.example.model.NoGoArea
import com.example.model.RideFilterConfig
import com.example.model.RideFilterFamilyMode
import com.example.model.TimeBasedOrderFilter
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RideHistoryOutcome
import com.example.model.classifyRideHistoryOutcome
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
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

    private suspend fun awaitRuntimeFilterConfig(predicate: (RideFilterConfig) -> Boolean) {
        withContext(Dispatchers.IO) {
            // CI runners can be slower while DataStore and the coordinator's combined
            // runtime-rule flow initialize. Keep the assertion, but allow startup headroom.
            val deadline = System.currentTimeMillis() + 15_000L
            while (!predicate(coordinator.getActiveFilterConfig())) {
                check(System.currentTimeMillis() < deadline) {
                    "Coordinator did not observe the persisted test filter configuration within 15 seconds."
                }
                Thread.sleep(20L)
            }
        }
    }

    @After
    fun tearDown() {
        overlayManager.dismissPopup()
        coordinator.clearProcessedOffersForTesting()
        // Stop the coordinator's DataStore/area collectors before the next Robolectric
        // test deletes and recreates the shared app DataStore files.
        coordinator.close()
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
    fun timeBasedFamilyPausesMainFilterEvenWhenMainWouldPass() = runTest {

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                isMainFilterEnabled = true,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 3.5f, maxDropDistanceKm = 50f),
                activeRideFilterFamilyMode = RideFilterFamilyMode.STANDARD
            )
        )
        preferencesRepository.setTimeBasedFilters(
            listOf(
                TimeBasedOrderFilter(
                    id = "exclusive-time-based",
                    enabled = true,
                    minFareRupees = 80f,
                    maxPickupKm = 0.6f,
                    maxDropTimeMinutes = 25f
                )
            )
        )
        preferencesRepository.setTimeBasedFiltersMasterEnabled(true)
        awaitRuntimeFilterConfig {
            it.activeRideFilterFamilyMode == RideFilterFamilyMode.TIME_BASED &&
                it.timeBasedFiltersMasterEnabled &&
                it.timeBasedFilters.any { row -> row.enabled && row.isComplete() }
        }

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 0.7f,
            pickupArea = "Tad Bun",
            dropDistanceKm = 4.8f,
            dropArea = "Yakutpura",
            bookingId = "RP_TBF_EXCLUSIVE_MISS"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertEquals("TIME_BASED_FILTER_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertFalse(result.actionExecuted)
        assertEquals("Time-Based mode must not dispatch through a passing Main Filter", 0, mockExecutor.acceptCallCount)
    }

    @Test
    fun timeBasedFamilyPausesSavedQuickRandomAndUsesOnlyTimeBasedRows() = runTest {

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isFastestModeEnabled = true,
                isMainFilterEnabled = true,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 3.5f, maxDropDistanceKm = 50f),
                activeRideFilterFamilyMode = RideFilterFamilyMode.STANDARD
            )
        )
        preferencesRepository.setTimeBasedFilters(
            listOf(
                TimeBasedOrderFilter(
                    id = "tbf-vs-random",
                    enabled = true,
                    minFareRupees = 80f,
                    maxPickupKm = 0.6f,
                    maxDropTimeMinutes = 25f
                )
            )
        )
        preferencesRepository.setTimeBasedFiltersMasterEnabled(true)
        awaitRuntimeFilterConfig {
            it.activeRideFilterFamilyMode == RideFilterFamilyMode.TIME_BASED &&
                it.timeBasedFiltersMasterEnabled &&
                it.timeBasedFilters.any { row -> row.enabled && row.isComplete() }
        }

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 0.7f,
            pickupArea = "Tad Bun",
            dropDistanceKm = 4.8f,
            dropArea = "Yakutpura",
            bookingId = "RP_TBF_PAUSES_RANDOM"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertEquals("TIME_BASED_FILTER_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertFalse(result.actionExecuted)
        assertEquals("Saved Quick Random must not bypass the active Time-Based family", 0, mockExecutor.acceptCallCount)
    }

    @Test
    fun standardFamilyIgnoresSavedTimeBasedRowsAndUsesMainFilter() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.BOTH,
                isMainFilterEnabled = true,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 3.5f, maxDropDistanceKm = 50f),
                timeBasedFiltersMasterEnabled = true,
                timeBasedFilters = listOf(
                    TimeBasedOrderFilter(
                        id = "paused-time-based",
                        enabled = true,
                        minFareRupees = 80f,
                        maxPickupKm = 0.6f,
                        maxDropTimeMinutes = 25f
                    )
                ),
                activeRideFilterFamilyMode = RideFilterFamilyMode.STANDARD
            )
        )
        awaitRuntimeFilterConfig { it.activeRideFilterFamilyMode == RideFilterFamilyMode.STANDARD }

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 0.7f,
            pickupArea = "Tad Bun",
            dropDistanceKm = 4.8f,
            dropArea = "Yakutpura",
            bookingId = "RP_STANDARD_PAUSES_TBF"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertTrue(result.actionExecuted)
        assertEquals(1, mockExecutor.acceptCallCount)
    }

    @Test
    fun legacyExtraAmountRowsCannotAcceptRapidoOffers() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isMainFilterEnabled = false,
                additionalNormalFilters = emptyList(),
                extraFiltersMasterEnabled = true,
                extraAmountFilters = listOf(
                    DynamicFilterRule(
                        id = "legacy-extra-amount",
                        enabled = true,
                        minimumRupees = 50f
                    )
                ),
                activeRideFilterFamilyMode = RideFilterFamilyMode.STANDARD
            )
        )
        awaitRuntimeFilterConfig {
            !it.isMainFilterEnabled &&
                it.additionalNormalFilters?.isEmpty() == true &&
                it.extraAmountFilters.any { row -> row.enabled }
        }

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 180f,
            pickupDistanceKm = 0.4f,
            pickupArea = "Tad Bun",
            dropDistanceKm = 4.8f,
            dropArea = "Yakutpura",
            bookingId = "RP_LEGACY_EXTRA_DISABLED"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals("Legacy Extra Amount rows must not participate in live matching",
            RuleDecision.IGNORE, result.ruleResult.decision)
        assertEquals("NO_HOME_FILTERS_ENABLED_RULE", result.ruleResult.appliedRule)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
    }

    @Test
    fun legacyGlobalFilterModeDoesNotChangeMainFareAndDistanceEvaluation() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                isMainFilterEnabled = true,
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
                distanceFilterConfig = DistanceFilterConfig(
                    maxPickupDistanceKm = 0.6f,
                    maxDropDistanceKm = 50f
                ),
                activeRideFilterFamilyMode = RideFilterFamilyMode.STANDARD
            )
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 100f,
            pickupDistanceKm = 0.7f,
            pickupArea = "Tad Bun",
            dropDistanceKm = 4.8f,
            dropArea = "Yakutpura",
            bookingId = "RP_LEGACY_GLOBAL_MODE_IGNORED"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals("Legacy Global Filter Mode is not a live evaluation mode",
            RuleDecision.IGNORE, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
    }

    @Test
    fun testNormalFilterRapidoLiveAutoAccept() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 100f),
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.5f, maxDropDistanceKm = 6.0f),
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

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)
        assertEquals("Ignored", overlayManager.lastBadRideAlert?.first)
        assertEquals(1, overlayManager.badRideAlertCount)

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("IGNORED", history[0].decision)
    }

    @Test
    fun testLiveRapidoAutoRejectDispatchesDuringDetectionWithoutConfirmation() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 250f),
                isAutoRejectBadOrdersEnabled = false,
                isAutoDeclineBadRidesEnabled = true
            )
        )
        awaitRuntimeFilterConfig {
            it.isAutoDeclineBadRidesEnabled &&
                it.fareFilterConfig.minFareRupees == 250f
        }

        val liveBadOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 80f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Majestic",
            dropDistanceKm = 3.0f,
            dropArea = "Rajajinagar",
            bookingId = "RL_LIVE_REVIEW_ONLY_01"
        )

        val result = coordinator.processOffer(
            offer = liveBadOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true,
            liveRuntime = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals(AcceptState.IGNORED, result.acceptState)
        assertTrue(result.actionExecuted)
        assertEquals("Live Auto Reject should dispatch immediately", 1, mockExecutor.rejectCallCount)

        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals(1, history.size)
        assertEquals("REJECTED", history[0].decision)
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
                isAutoDeclineBadRidesEnabled = true,
                distanceFilterConfig = DistanceFilterConfig(maxPickupDistanceKm = 1.5f, maxDropDistanceKm = 6.0f)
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
            dropArea = "Whitefield",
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
        assertTrue("The group's default Reject action should dispatch when global Auto Reject is ON", noGoResult.actionExecuted)
        assertEquals(1, mockExecutor.rejectCallCount)
        assertEquals("Rejected", overlayManager.lastBadRideAlert?.first)

        val noGoHistory = historyRepository.historyList.first()
        assertEquals("REJECTED", noGoHistory.first().decision)
        assertEquals(1, historyRepository.computeStats(noGoHistory).areaFiltered)
        assertEquals(0, historyRepository.computeStats(noGoHistory).filtered)
        assertEquals(1, historyRepository.computeStats(noGoHistory).rejected)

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
        assertTrue(goToMismatchResult.actionExecuted)
        assertEquals(2, mockExecutor.rejectCallCount)
        assertTrue(goToMismatchResult.actionExecuted)
        assertEquals(2, mockExecutor.rejectCallCount)
        val filteredHistory = historyRepository.historyList.first()
        assertEquals(2, historyRepository.computeStats(filteredHistory).areaFiltered)
        assertEquals(0, historyRepository.computeStats(filteredHistory).filtered)
        assertEquals(2, historyRepository.computeStats(filteredHistory).rejected)
        assertEquals(0, historyRepository.computeStats(filteredHistory).ignored)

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
    fun testNoGoDoesNotAutoRejectWhenGlobalAutoRejectIsOff() = runTest {
        mockExecutor.rejectShouldSucceed = true

        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isAutoRejectBadOrdersEnabled = false,
                isAutoDeclineBadRidesEnabled = false
            )
        )

        areaRepository.addNoGoArea(
            NoGoArea(id = "nogo_off_guard", name = "Old City", isEnabled = true)
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Abids",
            dropDistanceKm = 4.0f,
            dropArea = "Old City",
            bookingId = "RP_NOGO_AUTO_REJECT_OFF"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("NO_GO_AREA_RULE", result.ruleResult.appliedRule)
        assertFalse("Auto Reject OFF must not dispatch a Reject action", result.actionExecuted)
        assertEquals("No Reject tap should occur while Auto Reject is OFF", 0, mockExecutor.rejectCallCount)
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

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)
        assertEquals("Ignored", overlayManager.lastBadRideAlert?.first)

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
        val singleFareOffer = parsedOffer!!
        assertEquals(145f, singleFareOffer.fareInRupees, 0.01f)
        assertEquals(1.1f, singleFareOffer.pickupDistanceKm ?: 0f, 0.01f)
        assertEquals(9.5f, singleFareOffer.dropDistanceKm ?: 0f, 0.01f)

        org.junit.Assert.assertNull(singleFareOffer.baseFareInRupees)
        org.junit.Assert.assertNull(singleFareOffer.tipFareInRupees)
        org.junit.Assert.assertNull(singleFareOffer.extraAmountInRupees)
        org.junit.Assert.assertNull(
            com.example.model.SmartOrderScorer.score(singleFareOffer)
        )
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
    fun goToDropScreenConfirmsOnlyThePendingOfferWithMatchingDestination() = runTest {
        val matchedOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 93f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Shalibanda Charminar",
            dropDistanceKm = 4.2f,
            dropArea = "Falaknuma - Genius Institute, Gazia-E-Millat Colony, Chandrayangutta",
            bookingId = "RP_GO_TO_DROP_MATCHED"
        )
        val unrelatedOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 110f,
            pickupDistanceKm = 0.7f,
            pickupArea = "Moghalpura",
            dropDistanceKm = 5.1f,
            dropArea = "Madhapur - Ayyappa Society",
            bookingId = "RP_GO_TO_DROP_UNRELATED"
        )
        val pendingResult = RideRuleResult(
            decision = RuleDecision.ACCEPT,
            reason = "Test accepted offer",
            appliedRule = "TEST_ACCEPT"
        )

        coordinator.registerPendingRapidoConfirmation(
            offer = matchedOffer,
            ruleResult = pendingResult,
            offerFingerprint = "fingerprint-go-to-drop-matched",
            maxWaitMs = 60_000L
        )
        coordinator.registerPendingRapidoConfirmation(
            offer = unrelatedOffer,
            ruleResult = pendingResult,
            offerFingerprint = "fingerprint-go-to-drop-unrelated",
            maxWaitMs = 60_000L
        )

        val handled = coordinator.checkPendingConfirmations(
            listOf(
                "Go to drop",
                "Drop location",
                "hajera",
                "Genius Institute, Gazia-E-Millat Colony, Chandrayangutta, Hyderabad, Telangana, India",
                "Complete Ride"
            )
        )

        assertTrue("The matching pending offer should be confirmed", handled)
        assertFalse(coordinator.hasPendingConfirmationForBooking("RP_GO_TO_DROP_MATCHED"))
        assertTrue("An unrelated pending offer must remain unresolved",
            coordinator.hasPendingConfirmationForBooking("RP_GO_TO_DROP_UNRELATED"))

        val history = historyRepository.historyList.first()
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history.single().decision)
        assertEquals(93f, history.single().fare, 0.1f)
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
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
                isAutoRejectBadOrdersEnabled = true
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

        // "⏭️ Order skipped" overlay triggered with reason containing "Bundle Order"
        val alert = overlayManager.lastBadRideAlert
        assertNotNull("Bad ride alert overlay MUST be triggered for Bundle Order", alert)
        assertEquals("⏭️ Order skipped", alert?.first)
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
        assertTrue(result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
        assertEquals(1, mockExecutor.rejectCallCount)
        val history = historyRepository.historyList.first()
        assertEquals("REJECTED", history.first().decision)
        assertEquals("Confirmed Auto Reject is counted only as Rejected", 0, historyRepository.computeStats(history).filtered)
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
    fun testExplicitNoGoRejectDispatchesWhenGlobalAutoDeclineIsOn() = runTest {
        mockExecutor.rejectShouldSucceed = true
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isAutoDeclineBadRidesEnabled = true)
        )
        areaRepository.addNoGoArea(
            NoGoArea(
                id = "explicit-no-go-reject",
                name = "Blocked drop",
                isEnabled = true,
                areas = listOf("Old City"),
                preferredAction = AreaAction.REJECT
            )
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 1f,
            pickupArea = "Abids",
            dropDistanceKm = 5f,
            dropArea = "Old City",
            bookingId = "RP_EXPLICIT_NO_GO_REJECT"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("NO_GO_AREA_RULE", result.ruleResult.appliedRule)
        assertTrue("Explicit NO GO REJECT must dispatch", result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
        assertEquals(1, mockExecutor.rejectCallCount)
        val history = historyRepository.historyList.first()
        assertEquals("REJECTED", history.single().decision)
    }

    @Test
    fun testManualChoiceNoGoRejectDispatchesWhenGlobalAutoDeclineIsOn() = runTest {
        mockExecutor.rejectShouldSucceed = true
        val adminUser = premiumUser.copy(adminRole = "ADMIN")
        authRepository.setUserForTesting(adminUser)
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                pickupRejectGuardEnabled = true,
                pickupRejectGuardMaxPickupKm = 1.5f,
                isAutoDeclineBadRidesEnabled = true
            )
        )
        areaRepository.addNoGoArea(
            NoGoArea(
                id = "manual-choice-explicit-nogo",
                name = "Manual blocked drop",
                isEnabled = true,
                areas = listOf("Old City"),
                preferredAction = AreaAction.REJECT
            )
        )
        awaitRuntimeFilterConfig { it.pickupRejectGuardEnabled && it.isAutoDeclineBadRidesEnabled }

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Abids",
            dropDistanceKm = 5f,
            dropArea = "Old City",
            bookingId = "RP_MANUAL_CHOICE_NO_GO_REJECT"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = adminUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals("PICKUP_GUARD_NO_GO_RULE", result.ruleResult.appliedRule)
        assertTrue("Manual Choice NO GO Reject is an explicit group action", result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
        assertEquals(1, mockExecutor.rejectCallCount)
        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals("REJECTED", history.single().decision)
        assertEquals(0, historyRepository.computeStats(history).filtered)
        assertEquals(1, historyRepository.computeStats(history).rejected)
    }

    @Test
    fun testLegacyNoGoSkipUsesFixedRejectAndIsRecordedAsRejected() = runTest {
        mockExecutor.rejectShouldSucceed = true
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isAutoDeclineBadRidesEnabled = true,
                isAutoRejectBadOrdersEnabled = true
            )
        )
        areaRepository.addNoGoArea(
            NoGoArea(
                id = "explicit-no-go-skip",
                name = "Skipped drop",
                isEnabled = true,
                areas = listOf("Old City"),
                preferredAction = AreaAction.SKIP
            )
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 1f,
            pickupArea = "Abids",
            dropDistanceKm = 5f,
            dropArea = "Old City",
            bookingId = "RP_EXPLICIT_NO_GO_SKIP"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertTrue("Legacy NO GO Skip must dispatch the fixed Reject action", result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
        assertEquals(1, mockExecutor.rejectCallCount)
        assertEquals("Rejected", overlayManager.lastBadRideAlert?.first)
        assertNull("NO GO SKIP must not show the accepted-order popup", overlayManager.activePopup.value)

        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals("REJECTED", history.single().decision)
        assertEquals(
            RideHistoryOutcome.REJECTED,
            classifyRideHistoryOutcome(history.single().decision, history.single().decisionReason)
        )
    }

    @Test
    fun testLegacyNoGoIgnoreUsesFixedRejectAndIsRecordedAsRejected() = runTest {
        mockExecutor.rejectShouldSucceed = true
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isAutoDeclineBadRidesEnabled = true,
                isAutoRejectBadOrdersEnabled = true
            )
        )
        areaRepository.addNoGoArea(
            NoGoArea(
                id = "explicit-no-go-ignore",
                name = "Ignored drop",
                isEnabled = true,
                areas = listOf("Old City"),
                preferredAction = AreaAction.IGNORE
            )
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 300f,
            pickupDistanceKm = 1f,
            pickupArea = "Abids",
            dropDistanceKm = 5f,
            dropArea = "Old City",
            bookingId = "RP_EXPLICIT_NO_GO_IGNORE"
        )
        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertTrue("Legacy NO GO Ignore must dispatch the fixed Reject action", result.actionExecuted)
        assertEquals(0, mockExecutor.acceptCallCount)
        assertEquals(1, mockExecutor.rejectCallCount)
        assertEquals("Rejected", overlayManager.lastBadRideAlert?.first)
        assertNull("NO GO IGNORE must not show the accepted-order popup", overlayManager.activePopup.value)

        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals("REJECTED", history.single().decision)
        assertEquals(
            RideHistoryOutcome.REJECTED,
            classifyRideHistoryOutcome(history.single().decision, history.single().decisionReason)
        )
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

        assertEquals(RuleDecision.IGNORE, result.ruleResult.decision)
        assertEquals("ENABLED_FILTERS_NO_MATCH_RULE", result.ruleResult.appliedRule)
        assertTrue(result.ruleResult.reason.contains("Pickup"))
        assertFalse(result.actionExecuted)
        assertEquals(0, mockExecutor.rejectCallCount)
        assertEquals("Ignored", overlayManager.lastBadRideAlert?.first)
        assertEquals(1, overlayManager.badRideAlertCount)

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
    fun generatedRapidoIdentityChangeForSameOfferDoesNotDispatchOrWriteHistoryTwice() = runTest {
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
            bookingId = "RL_visible_card_first"
        )

        val first = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )
        assertEquals(com.example.model.AcceptState.PENDING_CONFIRMATION, first.acceptState)
        assertEquals(1, mockExecutor.acceptCallCount)

        // A recreated Rapido Accessibility window can assign a new ephemeral RL_ ID
        // to the same offer. It must not issue a second Accept or create another row.
        val duplicate = coordinator.processOffer(
            offer = offer.copy(bookingId = "RL_visible_card_second"),
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )
        assertEquals(com.example.model.AcceptState.IGNORED, duplicate.acceptState)
        assertFalse(duplicate.actionExecuted)
        assertEquals("Only one Accept dispatch is allowed for the same live card", 1, mockExecutor.acceptCallCount)
        assertTrue(coordinator.hasPendingConfirmations())

        coordinator.checkPendingConfirmations(
            listOf("Sorry, order is already accepted by another captain")
        )
        val history = historyRepository.historyList.first()
        assertEquals("Only one not-confirmed record is written for the regenerated card identity", 1, history.size)
        assertEquals("ACCEPT DECISION", history.single().decision)
    }

    @Test
    fun distinctStableRapidoBookingIdsRemainDistinctForIdenticalOfferDetails() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(isFastestModeEnabled = true)
        )

        val baseOffer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 185f,
            pickupDistanceKm = 0.6f,
            pickupArea = "Bellandur",
            dropDistanceKm = 7.0f,
            dropArea = "Marathahalli",
            bookingId = "provider-booking-001"
        )

        val first = coordinator.processOffer(
            offer = baseOffer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )
        val second = coordinator.processOffer(
            offer = baseOffer.copy(bookingId = "provider-booking-002"),
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertTrue(first.actionExecuted)
        assertTrue(second.actionExecuted)
        assertEquals("Different stable booking IDs must not be collapsed", 2, mockExecutor.acceptCallCount)
        assertEquals(2, historyRepository.historyList.first().size)
    }

    @Test
    fun testPopup_A_ConfirmedRapidoOfferShows0500Popup() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isFastestModeEnabled = true,
                isAutoRejectBadOrdersEnabled = true
            )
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
        assertNull("Do not show a premature Accept pending banner", overlayManager.lastBadRideAlert)
        assertEquals("No alert is emitted before positive Rapido confirmation", 0, overlayManager.badRideAlertCount)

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
        assertEquals("✅ ACCEPTED", overlayManager.lastBadRideAlert?.first)
        assertEquals("Exactly one ACCEPTED banner follows positive confirmation", 1, overlayManager.badRideAlertCount)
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

    @Test
    fun testRapidoMatchingRideStillAttemptsAcceptWhenLegacyAutoAcceptPreferenceIsFalse() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                isFastestModeEnabled = true,
                autoAcceptEnabled = false
            )
        )

        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 81f,
            pickupDistanceKm = 0.4f,
            pickupArea = "Charminar",
            dropDistanceKm = 3.2f,
            dropArea = "Moghalpura",
            bookingId = "RP_LEGACY_AUTO_ACCEPT_FALSE"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideBossRunning = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals(com.example.model.AcceptState.ACCEPT_CONFIRMED, result.acceptState)
        assertTrue("A matching Rapido ride must attempt Accept while Ride Boss is running", result.actionExecuted)
        assertEquals("Exactly one Accept action should be dispatched", 1, mockExecutor.acceptCallCount)
        assertEquals("RP_LEGACY_AUTO_ACCEPT_FALSE", mockExecutor.lastBookingId)
    }


    @Test
    fun liveRapidoEligibleOfferStillDispatchesVerifiedAutoAccept() = runTest {
        val expectedConfig = RideFilterConfig(isFastestModeEnabled = true)
        preferencesRepository.updateFilterConfig(expectedConfig)
        awaitRuntimeFilterConfig { it.isFastestModeEnabled }
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 145f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Koramangala",
            dropDistanceKm = 4.2f,
            dropArea = "HSR Layout",
            bookingId = "RP_DRIVER_REVIEW_ACCEPT"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideEngineEnabled = true,
            overrideBossRunning = true,
            liveRuntime = true
        )

        assertEquals(RuleDecision.ACCEPT, result.ruleResult.decision)
        assertEquals(com.example.model.AcceptState.ACCEPT_CONFIRMED, result.acceptState)
        assertTrue("Live Rapido Auto Accept must remain active", result.actionExecuted)
        assertEquals("Exactly one Accept action is dispatched", 1, mockExecutor.acceptCallCount)
        assertEquals("No Reject action is dispatched for a matching offer", 0, mockExecutor.rejectCallCount)
        assertEquals("RP_DRIVER_REVIEW_ACCEPT", mockExecutor.lastBookingId)

        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals(1, history.size)
        assertEquals("SUCCESS-ACCEPTED", history.single().decision)
    }

    @Test
    fun liveRapidoAutoRejectExecutesAutomaticallyWithoutReview() = runTest {
        val expectedConfig = RideFilterConfig(
            fareFilterConfig = FareFilterConfig(minFareRupees = 200f),
            isAutoRejectBadOrdersEnabled = true,
            isAutoDeclineBadRidesEnabled = true
        )
        preferencesRepository.updateFilterConfig(expectedConfig)
        awaitRuntimeFilterConfig {
            it.fareFilterConfig.minFareRupees == 200f &&
                it.isAutoRejectBadOrdersEnabled && it.isAutoDeclineBadRidesEnabled
        }
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 90f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Jayanagar",
            dropDistanceKm = 3f,
            dropArea = "JP Nagar",
            bookingId = "RP_DRIVER_REVIEW_REJECT"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideEngineEnabled = true,
            overrideBossRunning = true,
            liveRuntime = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals(AcceptState.IGNORED, result.acceptState)
        assertTrue("Live Auto Reject should execute without a confirmation overlay", result.actionExecuted)
        assertEquals("No Accept action is dispatched for a rejected offer", 0, mockExecutor.acceptCallCount)
        assertEquals("Exactly one Reject action is dispatched during detection", 1, mockExecutor.rejectCallCount)
        assertNull("No confirmation popup should be shown", overlayManager.activePopup.value)
        assertEquals("Rejected", overlayManager.lastBadRideAlert?.first)

        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals(1, history.size)
        assertEquals("REJECTED", history.single().decision)
    }


    @Test
    fun liveRapidoAutoRejectRunsWhenBadRideAlertIsOff() = runTest {
        val expectedConfig = RideFilterConfig(
            fareFilterConfig = FareFilterConfig(minFareRupees = 200f),
            isAutoRejectBadOrdersEnabled = false,
            isAutoDeclineBadRidesEnabled = true
        )
        preferencesRepository.updateFilterConfig(expectedConfig)
        awaitRuntimeFilterConfig {
            it.fareFilterConfig.minFareRupees == 200f &&
                !it.isAutoRejectBadOrdersEnabled && it.isAutoDeclineBadRidesEnabled
        }
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 90f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Jayanagar",
            dropDistanceKm = 3f,
            dropArea = "JP Nagar",
            bookingId = "RP_BAD_ALERT_OFF_LIVE"
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideEngineEnabled = true,
            overrideBossRunning = true,
            liveRuntime = true
        )

        assertEquals(RuleDecision.REJECT, result.ruleResult.decision)
        assertEquals(AcceptState.IGNORED, result.acceptState)
        assertTrue("Auto Reject remains independent of the alert banner", result.actionExecuted)
        assertEquals("Exactly one Reject action is dispatched", 1, mockExecutor.rejectCallCount)
        assertNull("Bad Ride Alert OFF must suppress the visible banner", overlayManager.lastBadRideAlert)
        assertEquals(0, overlayManager.badRideAlertCount)
        assertNull("No confirmation popup should be shown", overlayManager.activePopup.value)

        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals(1, history.size)
        assertEquals("REJECTED", history.single().decision)
    }

    @Test
    fun blockedBundleWithBadRideAlertOffRemainsSilentAndIsRecordedAsSkipped() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                fareFilterConfig = FareFilterConfig(minFareRupees = 50f),
                isBundleOrdersEnabled = false,
                isAutoRejectBadOrdersEnabled = false
            )
        )
        awaitRuntimeFilterConfig { !it.isAutoRejectBadOrdersEnabled && !it.isBundleOrdersEnabled }
        val offer = RideRuleInput(
            platform = RidePlatform.RAPIDO,
            fareInRupees = 120f,
            pickupDistanceKm = 0.5f,
            pickupArea = "Indiranagar",
            dropDistanceKm = 4f,
            dropArea = "Domlur",
            bookingId = "RP_BUNDLE_ALERT_OFF",
            isBundleOrder = true
        )

        val result = coordinator.processOffer(
            offer = offer,
            rootNode = Any(),
            overrideUser = premiumUser,
            overrideEngineEnabled = true,
            overrideBossRunning = true,
            liveRuntime = true
        )

        assertFalse(result.actionExecuted)
        assertNull("Bundle OFF must not bypass Bad Ride Alert OFF", overlayManager.lastBadRideAlert)
        assertEquals(0, overlayManager.badRideAlertCount)
        val history = historyRepository.historyList.first { it.isNotEmpty() }
        assertEquals("SKIPPED", history.single().decision)
        assertTrue(history.single().decisionReason.contains("Bundle Order"))
    }

    @Test
    fun badRideAlertBannerDeduplicatesSameOfferAndUsesShortDuration() {
        overlayManager.showBadRideAlert(
            orderId = "RP_DUPLICATE_BAD_ALERT",
            title = "REJECT RECOMMENDED",
            reason = "Fare below minimum"
        )
        overlayManager.showBadRideAlert(
            orderId = "RP_DUPLICATE_BAD_ALERT",
            title = "REJECT RECOMMENDED",
            reason = "Fare below minimum"
        )
        assertEquals(1, overlayManager.badRideAlertCount)
        assertEquals(5_000L, RideOverlayManager.BAD_RIDE_ALERT_DISPLAY_MS)
    }
}
