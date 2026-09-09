package com.example

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.MembershipStatus
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RideRuleInput
import com.example.model.RuleDecision
import com.example.model.UserProfile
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
class UberRealOfferAutoAcceptTest {

    private lateinit var context: Context
    private lateinit var database: RideBossDatabase
    private lateinit var historyRepository: RideHistoryRepository
    private lateinit var preferencesRepository: RidePreferencesRepository
    private lateinit var areaRepository: AreaRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var overlayManager: RideOverlayManager
    private lateinit var coordinator: RideProcessingCoordinator
    private val uberAdapter = UberAdapter()
    private val rapidoAdapter = RapidoAdapter()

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

    // TEST A: REAL UBER OFFER 1
    @Test
    fun testRealUberOffer1_parsing() {
        val texts = listOf(
            "Auto",
            "₹52",
            "Cash payment",
            "6 min (1.3 km)",
            "The Progress Degree College For Women,",
            "Risala, Falaknuma,",
            "Hyderabad, 500053",
            "5 mins (1.2 km)",
            "Zaheer KGS, Ameena Nagar,",
            "Vattepally, Hyderabad, 500053",
            "Match"
        )

        val offer = uberAdapter.parseNodeTexts(texts)
        assertNotNull("Uber offer 1 must be parsed", offer)
        assertEquals(RidePlatform.UBER, offer?.platform)
        assertEquals(52.0f, offer?.fareInRupees ?: 0f, 0.1f)
        assertEquals(1.3f, offer?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(1.2f, offer?.dropDistanceKm ?: 0f, 0.1f)

        assertTrue(
            "Pickup area should contain Progress Degree College",
            offer?.pickupArea?.contains("The Progress Degree College For Women", ignoreCase = true) == true
        )
        assertTrue(
            "Drop area should contain Zaheer KGS",
            offer?.dropArea?.contains("Zaheer KGS", ignoreCase = true) == true
        )
        assertFalse(offer?.pickupArea?.contains("Cash payment") == true)
        assertFalse(offer?.pickupArea?.contains("Auto") == true)
    }

    // TEST B: REAL UBER OFFER 2
    @Test
    fun testRealUberOffer2_parsing() {
        val texts = listOf(
            "Auto",
            "₹54.80",
            "Cash payment",
            "8 min (1.4 km)",
            "Aliabad North, Aliabad, Hyderabad, 500065",
            "8 mins (2.1 km)",
            "Red Rose Mart, Madina Colony, Falaknuma, Hyderabad, 500053",
            "Match"
        )

        val offer = uberAdapter.parseNodeTexts(texts)
        assertNotNull("Uber offer 2 must be parsed", offer)
        assertEquals(RidePlatform.UBER, offer?.platform)
        assertEquals(54.80f, offer?.fareInRupees ?: 0f, 0.1f)
        assertEquals(1.4f, offer?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(2.1f, offer?.dropDistanceKm ?: 0f, 0.1f)
        assertTrue(offer?.pickupArea?.contains("Aliabad North", ignoreCase = true) == true)
        assertTrue(offer?.dropArea?.contains("Red Rose Mart", ignoreCase = true) == true)
    }

    // TEST C: REAL UBER OFFER 3
    @Test
    fun testRealUberOffer3_parsing() {
        val texts = listOf(
            "Auto",
            "₹52",
            "Cash payment",
            "5 min (0.7 km)",
            "TAQI MANZIL, Kalapather, Ramnas Pura, Hyderabad, 500053",
            "4 mins (1.0 km)",
            "Men's Hair Dot Com, Phoolbagh, Ramnas Pura, Hyderabad, 500065",
            "Match"
        )

        val offer = uberAdapter.parseNodeTexts(texts)
        assertNotNull("Uber offer 3 must be parsed", offer)
        assertEquals(RidePlatform.UBER, offer?.platform)
        assertEquals(52.0f, offer?.fareInRupees ?: 0f, 0.1f)
        assertEquals(0.7f, offer?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(1.0f, offer?.dropDistanceKm ?: 0f, 0.1f)
        assertTrue(offer?.pickupArea?.contains("TAQI MANZIL", ignoreCase = true) == true)
        assertTrue(offer?.dropArea?.contains("Men's Hair Dot Com", ignoreCase = true) == true)
    }

    // TEST D: ACCESSIBILITY NODE HIERARCHY MATCH & ACTION_CLICK
    @Test
    fun testUberAccessibilityHierarchyWithMatchNode() {
        val root = AccessibilityNodeInfo.obtain()
        root.className = "android.widget.FrameLayout"

        val cardNode = AccessibilityNodeInfo.obtain()
        cardNode.className = "com.ubercab.event_card_v2.CardJobOfferViewV2"

        val fareNode = AccessibilityNodeInfo.obtain()
        fareNode.text = "₹52"

        val pDistNode = AccessibilityNodeInfo.obtain()
        pDistNode.text = "6 min (1.3 km)"

        val pAddrNode = AccessibilityNodeInfo.obtain()
        pAddrNode.text = "The Progress Degree College, Risala, Hyderabad"

        val dDistNode = AccessibilityNodeInfo.obtain()
        dDistNode.text = "5 mins (1.2 km)"

        val dAddrNode = AccessibilityNodeInfo.obtain()
        dAddrNode.text = "Zaheer KGS, Ameena Nagar, Hyderabad"

        val matchNode = AccessibilityNodeInfo.obtain()
        matchNode.text = "Match"
        matchNode.isClickable = true

        val shadowCard = org.robolectric.Shadows.shadowOf(cardNode)
        shadowCard.addChild(fareNode)
        shadowCard.addChild(pDistNode)
        shadowCard.addChild(pAddrNode)
        shadowCard.addChild(dDistNode)
        shadowCard.addChild(dAddrNode)
        shadowCard.addChild(matchNode)

        val shadowRoot = org.robolectric.Shadows.shadowOf(root)
        shadowRoot.addChild(cardNode)

        val parsed = uberAdapter.parseNodeHierarchy(root)
        assertNotNull("Hierarchy with CardJobOfferViewV2 and Match CTA must parse", parsed)
        assertEquals(52.0f, parsed?.fareInRupees ?: 0f, 0.1f)
        assertEquals(1.3f, parsed?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(1.2f, parsed?.dropDistanceKm ?: 0f, 0.1f)

        // Perform accept with node
        val clickDispatched = uberAdapter.performAcceptWithNode(root, parsed?.bookingId)
        assertTrue("performAcceptWithNode should dispatch ACTION_CLICK to Match node", clickDispatched)
    }

    // TEST E: AUTO-ACCEPT ENABLED VS DISABLED
    @Test
    fun testAutoAcceptEnabledVsDisabled() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 40f, maxFareRupees = 500f),
                uberEnabled = true,
                autoAcceptEnabled = true
            )
        )

        val offer = RideRuleInput(
            platform = RidePlatform.UBER,
            fareInRupees = 52f,
            pickupDistanceKm = 1.3f,
            pickupArea = "The Progress Degree College",
            dropDistanceKm = 1.2f,
            dropArea = "Zaheer KGS",
            bookingId = "UBER_AUTO_ACCEPT_TEST"
        )

        // With Auto-Accept ENABLED (default)
        val resultEnabled = coordinator.processOffer(
            offer = offer,
            overrideUser = authorizedUser,
            overrideAutoAccept = true
        )
        assertEquals(RuleDecision.ACCEPT, resultEnabled.ruleResult.decision)
        val history1 = historyRepository.historyList.first()
        assertEquals(1, history1.size)
        assertEquals("Uber", history1[0].platform)
        assertEquals(52f, history1[0].fare, 0.1f)

        // Clear history & popup pause for second test
        database.rideHistoryDao().clearAllHistory()
        coordinator.clearPopupPause()

        // With Auto-Accept DISABLED
        val offer2 = RideRuleInput(
            platform = RidePlatform.UBER,
            fareInRupees = 60f,
            pickupDistanceKm = 1.0f,
            pickupArea = "Aliabad",
            dropDistanceKm = 2.0f,
            dropArea = "Red Rose",
            bookingId = "UBER_AUTO_ACCEPT_OFF_TEST"
        )

        val resultDisabled = coordinator.processOffer(
            offer = offer2,
            overrideUser = authorizedUser,
            overrideAutoAccept = false
        )
        assertEquals(RuleDecision.ACCEPT, resultDisabled.ruleResult.decision)
        val history2 = historyRepository.historyList.first()
        assertEquals(1, history2.size)
        assertEquals("Uber", history2[0].platform)
        assertEquals("ACCEPT DECISION", history2[0].decision)
    }

    // TEST F: DEDUPLICATION (STABLE BOOKING ID)
    @Test
    fun testUberOfferDeduplication() = runTest {
        preferencesRepository.updateFilterConfig(
            RideFilterConfig(
                filterMode = FilterMode.FARE,
                fareFilterConfig = FareFilterConfig(minFareRupees = 40f, maxFareRupees = 500f),
                uberEnabled = true,
                autoAcceptEnabled = true
            )
        )

        val texts = listOf(
            "Auto",
            "₹52",
            "Cash payment",
            "6 min (1.3 km)",
            "The Progress Degree College For Women,",
            "Risala, Falaknuma,",
            "Hyderabad, 500053",
            "5 mins (1.2 km)",
            "Zaheer KGS, Ameena Nagar,",
            "Vattepally, Hyderabad, 500053",
            "Match"
        )

        val offer1 = uberAdapter.parseNodeTexts(texts)
        assertNotNull(offer1)

        val res1 = coordinator.processOffer(offer1!!, overrideUser = authorizedUser)
        assertEquals(RuleDecision.ACCEPT, res1.ruleResult.decision)

        // Second time same offer arrives
        val offer2 = uberAdapter.parseNodeTexts(texts)
        assertNotNull(offer2)
        assertEquals("Booking IDs must be identical for identical offer", offer1.bookingId, offer2?.bookingId)

        val res2 = coordinator.processOffer(offer2!!, overrideUser = authorizedUser)
        // History should still only have 1 entry because res2 is deduplicated
        val history = historyRepository.historyList.first()
        assertEquals("Deduplicated offer should not create duplicate history", 1, history.size)
    }

    // TEST G: FALSE POSITIVE DEFENSE PRESERVED
    @Test
    fun testUberFalsePositiveScreensIgnored() {
        val homeScreenOffline = listOf(
            "Uber Driver",
            "You're offline",
            "Search for places",
            "See driving time",
            "Upcoming promotions",
            "₹350" // random earnings or promo
        )
        assertNull("Offline screen must be rejected", uberAdapter.parseNodeTexts(homeScreenOffline))

        val homeScreenOnline = listOf(
            "Uber Driver",
            "You're online",
            "Waybill",
            "Services",
            "Opportunities",
            "Weekly summary",
            "₹1,200"
        )
        assertNull("Online home screen must be rejected", uberAdapter.parseNodeTexts(homeScreenOnline))
    }

    // TEST H: RAPIDO BEHAVIOR PRESERVED
    @Test
    fun testRapidoBehaviorPreserved() {
        val rapidoOfferTexts = listOf(
            "Rapido Captain",
            "₹85",
            "1.2 km",
            "Indiranagar",
            "Koramangala",
            "Accept"
        )

        val rapidoOffer = rapidoAdapter.parseNodeTexts(rapidoOfferTexts)
        assertNotNull("Rapido offer with Accept must parse", rapidoOffer)
        assertEquals(RidePlatform.RAPIDO, rapidoOffer?.platform)
        assertEquals(85f, rapidoOffer?.fareInRupees ?: 0f, 0.1f)

        // Rapido does NOT use "Match"
        val rapidoWithMatch = listOf(
            "Rapido Captain",
            "₹85",
            "1.2 km",
            "Indiranagar",
            "Koramangala",
            "Match"
        )
        // Rapido adapter shouldn't match on "Match"
        val matchNode = AccessibilityNodeInfo.obtain()
        matchNode.text = "Match"
        assertFalse("Rapido adapter does not accept Match CTA", rapidoAdapter.performAcceptWithNode(matchNode, "RP_1"))
    }

    // TEST I: REAL SAMSUNG DEVICE HIERARCHY (NO CLASS NAMES, NO MATCH TEXT NODE)
    @Test
    fun testRealSamsungUberOfferWithoutClassNamesAndWithoutMatchTextNode() {
        val root = AccessibilityNodeInfo.obtain()
        root.className = "android.widget.FrameLayout"

        val container = AccessibilityNodeInfo.obtain()
        container.className = "android.view.ViewGroup" // Generic ViewGroup, NOT CardJobOfferViewV2

        val vehicleNode = AccessibilityNodeInfo.obtain()
        vehicleNode.text = "Auto"

        val fareNode = AccessibilityNodeInfo.obtain()
        fareNode.text = "₹52"

        val paymentNode = AccessibilityNodeInfo.obtain()
        paymentNode.text = "Cash payment"

        val pDistNode = AccessibilityNodeInfo.obtain()
        pDistNode.text = "6 min (1.3 km)"

        val pAddrNode = AccessibilityNodeInfo.obtain()
        pAddrNode.text = "The Progress Degree College For Women, Risala, Falaknuma, Hyderabad, 500053"

        val dDistNode = AccessibilityNodeInfo.obtain()
        dDistNode.text = "5 mins (1.2 km)"

        val dAddrNode = AccessibilityNodeInfo.obtain()
        dAddrNode.text = "Zaheer KGS, Ameena Nagar, Vattepally, Hyderabad, 500053"

        // Lower clickable button WITHOUT "Match" text exposed
        val actionButton = AccessibilityNodeInfo.obtain()
        actionButton.isClickable = true
        actionButton.isEnabled = true
        actionButton.viewIdResourceName = "com.ubercab.driver:id/bottom_action_area"

        val shadowContainer = org.robolectric.Shadows.shadowOf(container)
        shadowContainer.addChild(vehicleNode)
        shadowContainer.addChild(fareNode)
        shadowContainer.addChild(paymentNode)
        shadowContainer.addChild(pDistNode)
        shadowContainer.addChild(pAddrNode)
        shadowContainer.addChild(dDistNode)
        shadowContainer.addChild(dAddrNode)
        shadowContainer.addChild(actionButton)

        val shadowRoot = org.robolectric.Shadows.shadowOf(root)
        shadowRoot.addChild(container)

        // Validation must succeed purely on content signals
        val parsed = uberAdapter.parseNodeHierarchy(root)
        assertNotNull("Offer without CardJobOfferViewV2 or Match text MUST parse successfully", parsed)
        assertEquals(RidePlatform.UBER, parsed?.platform)
        assertEquals(52.0f, parsed?.fareInRupees ?: 0f, 0.1f)
        assertEquals(1.3f, parsed?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(1.2f, parsed?.dropDistanceKm ?: 0f, 0.1f)
        assertTrue(parsed?.pickupArea?.contains("The Progress Degree College For Women") == true)
        assertTrue(parsed?.dropArea?.contains("Zaheer KGS") == true)

        // Auto-accept click should fall back to the unambiguous action button in the lower area
        val clickSuccess = uberAdapter.performAcceptWithNode(root, parsed?.bookingId)
        assertTrue("performAcceptWithNode should successfully click fallback clickable button", clickSuccess)
    }

    // TEST J: REAL SAMSUNG DEVICE FLOATING-POINT FARE (₹54.80) WITHOUT CLASS NAMES
    @Test
    fun testRealSamsungUberOffer2_floatingFareWithoutClassNames() {
        val root = AccessibilityNodeInfo.obtain()
        root.className = "android.widget.FrameLayout"

        val container = AccessibilityNodeInfo.obtain()
        container.className = "android.widget.RelativeLayout"

        val vehicleNode = AccessibilityNodeInfo.obtain().apply { text = "Auto" }
        val fareNode = AccessibilityNodeInfo.obtain().apply { text = "₹54.80" }
        val paymentNode = AccessibilityNodeInfo.obtain().apply { text = "Cash payment" }
        val pDistNode = AccessibilityNodeInfo.obtain().apply { text = "8 min (1.4 km)" }
        val pAddrNode = AccessibilityNodeInfo.obtain().apply { text = "Aliabad North, Aliabad, Hyderabad, 500065" }
        val dDistNode = AccessibilityNodeInfo.obtain().apply { text = "8 mins (2.1 km)" }
        val dAddrNode = AccessibilityNodeInfo.obtain().apply { text = "Red Rose Mart, Madina Colony, Falaknuma, Hyderabad, 500053" }
        val actionButton = AccessibilityNodeInfo.obtain().apply {
            isClickable = true
            isEnabled = true
        }

        val shadowContainer = org.robolectric.Shadows.shadowOf(container)
        shadowContainer.addChild(vehicleNode)
        shadowContainer.addChild(fareNode)
        shadowContainer.addChild(paymentNode)
        shadowContainer.addChild(pDistNode)
        shadowContainer.addChild(pAddrNode)
        shadowContainer.addChild(dDistNode)
        shadowContainer.addChild(dAddrNode)
        shadowContainer.addChild(actionButton)

        val shadowRoot = org.robolectric.Shadows.shadowOf(root)
        shadowRoot.addChild(container)

        val parsed = uberAdapter.parseNodeHierarchy(root)
        assertNotNull("Offer with ₹54.80 fare without class names MUST parse", parsed)
        assertEquals(54.80f, parsed?.fareInRupees ?: 0f, 0.1f)
        assertEquals(1.4f, parsed?.pickupDistanceKm ?: 0f, 0.1f)
        assertEquals(2.1f, parsed?.dropDistanceKm ?: 0f, 0.1f)
        assertTrue(parsed?.pickupArea?.contains("Aliabad North") == true)
        assertTrue(parsed?.dropArea?.contains("Red Rose Mart") == true)
    }

    // TEST K: FALLBACK BUTTON SAFETY (AMBIGUOUS CANDIDATES DO NOT CLICK)
    @Test
    fun testFallbackButtonSafety_ambiguousCandidatesDoNotClick() {
        val root = AccessibilityNodeInfo.obtain()
        val btn1 = AccessibilityNodeInfo.obtain().apply { isClickable = true; isEnabled = true }
        val btn2 = AccessibilityNodeInfo.obtain().apply { isClickable = true; isEnabled = true }

        val shadowRoot = org.robolectric.Shadows.shadowOf(root)
        shadowRoot.addChild(btn1)
        shadowRoot.addChild(btn2)

        val clickResult = uberAdapter.performAcceptWithNode(root, "UBER_AMBIGUOUS_TEST")
        assertFalse("Ambiguous multiple clickable buttons must NOT trigger blind click", clickResult)
    }
}
