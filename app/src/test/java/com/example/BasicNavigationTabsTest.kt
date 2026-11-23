package com.example

import android.app.Application
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.MembershipPlan
import com.example.model.UserProfile
import com.example.network.model.AppConfigDto
import com.example.repository.AuthRepository
import com.example.repository.RidePreferencesRepository
import com.example.service.RideBossForegroundService
import com.example.ui.screens.main.MainScreen
import com.example.ui.theme.RideBossTheme
import com.example.viewmodel.AreasViewModel
import com.example.viewmodel.FiltersViewModel
import com.example.viewmodel.HistoryViewModel
import com.example.viewmodel.RideBossViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class BasicNavigationTabsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var appViewModel: RideBossViewModel
    private lateinit var filtersViewModel: FiltersViewModel
    private lateinit var areasViewModel: AreasViewModel
    private lateinit var historyViewModel: HistoryViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        AuthRepository.setInstanceForTesting(null)
        runBlocking {
            RidePreferencesRepository(application).setRideBossRunning(false)
        }

        appViewModel = RideBossViewModel(application)
        appViewModel.setAppConfigForTesting(AppConfigDto(engineEnabled = true))
        filtersViewModel = FiltersViewModel(
            appViewModel.preferencesRepository,
            appViewModel.userDataSyncRepository
        )
        areasViewModel = AreasViewModel(
            appViewModel.areaRepository,
            application,
            appViewModel.userDataSyncRepository
        )
        historyViewModel = HistoryViewModel(appViewModel.historyRepository)
    }

    @After
    fun tearDown() {
        runBlocking {
            RidePreferencesRepository(application).setRideBossRunning(false)
        }
        RideBossForegroundService.setRunningForTesting(false)
        AuthRepository.setInstanceForTesting(null)
    }

    private fun customer(
        id: String,
        accountStatus: AccountStatus,
        membershipStatus: MembershipStatus,
        membershipSource: String? = null,
        expiryDate: Long? = null,
        isLifetimeFree: Boolean = false,
        isAuthenticated: Boolean = true,
        isDeviceAuthorized: Boolean = true
    ) = UserProfile(
        userId = id,
        displayName = "Test Driver",
        email = "$id@example.com",
        mobileNumber = "9876543210",
        state = "Telangana",
        accountStatus = accountStatus,
        membershipStatus = membershipStatus,
        membershipSource = membershipSource,
        expiryDate = expiryDate,
        isLifetimeFree = isLifetimeFree,
        isAuthenticated = isAuthenticated,
        isDeviceAuthorized = isDeviceAuthorized
    )

    private fun render(user: UserProfile) {
        appViewModel.setUserForTesting(user)
        composeTestRule.setContent {
            RideBossTheme {
                MainScreen(
                    appViewModel = appViewModel,
                    filtersViewModel = filtersViewModel,
                    areasViewModel = areasViewModel,
                    historyViewModel = historyViewModel,
                    onNavigateToMembership = {},
                    onNavigateToPayment = { _: MembershipPlan -> },
                    onNavigateToPaymentHistory = {},
                    onNavigateToAccount = {},
                    onNavigateToSettings = {},
                    onNavigateToAdminSettings = {},
                    onNavigateToContact = {},
                    onNavigateToTutorial = {},
                    onNavigateToNativeInfo = {}
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun setUser(user: UserProfile) {
        composeTestRule.runOnIdle { appViewModel.setUserForTesting(user) }
        composeTestRule.waitForIdle()
    }

    private fun openFiltersAndAssertAvailable() {
        composeTestRule.onNodeWithTag("bottom_nav_filters").performClick()
        composeTestRule.onNodeWithText("Ride Filters").assertExists()
        composeTestRule.onNodeWithContentDescription("Locked").assertDoesNotExist()
    }

    @Test
    fun allThreeTabsOpenWithoutMembershipAndShowNoRedLockBadgeAcrossMembershipStates() {
        val activePaid = customer(
            "active-paid",
            AccountStatus.ACTIVE,
            MembershipStatus.ACTIVE,
            membershipSource = "PAYMENT",
            expiryDate = System.currentTimeMillis() + 86_400_000L
        )
        render(activePaid)

        openFiltersAndAssertAvailable()

        // Expiry while viewing Filters must not redirect the customer to Home.
        setUser(
            customer(
                "expired-paid",
                AccountStatus.EXPIRED,
                MembershipStatus.EXPIRED,
                membershipSource = "PAYMENT",
                expiryDate = System.currentTimeMillis() - 1_000L
            )
        )
        composeTestRule.onNodeWithText("Ride Filters").assertExists()

        val membershipCases = listOf(
            customer("no-membership", AccountStatus.NO_MEMBERSHIP, MembershipStatus.NONE),
            customer(
                "expired-paid-tabs",
                AccountStatus.EXPIRED,
                MembershipStatus.EXPIRED,
                membershipSource = "PAYMENT",
                expiryDate = System.currentTimeMillis() - 1_000L
            ),
            customer(
                "expired-trial-tabs",
                AccountStatus.EXPIRED,
                MembershipStatus.EXPIRED,
                membershipSource = "FREE_TRIAL"
            ),
            customer("new-customer", AccountStatus.PENDING, MembershipStatus.NONE),
            customer(
                "lifetime",
                AccountStatus.ACTIVE,
                MembershipStatus.ACTIVE,
                isLifetimeFree = true
            )
        )

        membershipCases.forEach { user ->
            setUser(user)
            openFiltersAndAssertAvailable()

            composeTestRule.onNodeWithTag("bottom_nav_areas").performClick()
            composeTestRule.onNodeWithText("Area Preferences").assertExists()
            composeTestRule.onNodeWithContentDescription("Locked").assertDoesNotExist()

            composeTestRule.onNodeWithTag("bottom_nav_history").performClick()
            composeTestRule.onNodeWithText("Ride History").assertExists()
            composeTestRule.onNodeWithContentDescription("Locked").assertDoesNotExist()
        }
    }

    @Test
    fun inactiveMembershipHomeShortcutsOpenFiltersAndAreas() {
        render(
            customer(
                "shortcut-customer",
                AccountStatus.NO_MEMBERSHIP,
                MembershipStatus.NONE
            )
        )

        composeTestRule.onNodeWithTag("home_shortcut_filters").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Ride Filters").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.onNodeWithTag("home_shortcut_areas").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Area Preferences").assertExists()
    }

    @Test
    fun unauthenticatedUnauthorizedLockedAndDisabledAccountsCannotOpenBasicTabs() {
        val securityCases = listOf(
            customer(
                "unauthenticated",
                AccountStatus.ACTIVE,
                MembershipStatus.NONE,
                isAuthenticated = false
            ),
            customer(
                "unauthorized-device",
                AccountStatus.ACTIVE,
                MembershipStatus.NONE,
                isDeviceAuthorized = false
            ),
            customer(
                "locked-account",
                AccountStatus.LOCKED,
                MembershipStatus.NONE
            ),
            customer(
                "disabled-account",
                AccountStatus.DISABLED,
                MembershipStatus.NONE
            )
        )

        render(securityCases.first())
        securityCases.forEach { user ->
            setUser(user)
            composeTestRule.onNodeWithTag("bottom_nav_filters").performClick()
            composeTestRule.onNodeWithText("Ride Filters").assertDoesNotExist()
        }
    }
}
