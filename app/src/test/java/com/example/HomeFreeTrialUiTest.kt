package com.example

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.model.AccountStatus
import com.example.model.DEFAULT_MEMBERSHIP_PLANS
import com.example.model.MembershipPlan
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.network.model.FreeTrialStatusDto
import com.example.ui.screens.home.HomeScreen
import com.example.ui.theme.RideBossTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeFreeTrialUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun inactiveUser(
        adminRole: String? = null
    ) = UserProfile(
        userId = "inactive-user",
        displayName = "Inactive Driver",
        email = "inactive@example.com",
        adminRole = adminRole,
        accountStatus = AccountStatus.NO_MEMBERSHIP,
        membershipStatus = MembershipStatus.NONE,
        isDeviceAuthorized = true,
        isAuthenticated = true
    )

    private fun activePaidUser() = UserProfile(
        userId = "paid-user",
        displayName = "Paid Driver",
        email = "paid@example.com",
        accountStatus = AccountStatus.ACTIVE,
        membershipStatus = MembershipStatus.ACTIVE,
        membershipSource = "PAYMENT",
        currentPlanName = "3 Days Access",
        expiryDate = System.currentTimeMillis() + 24L * 60L * 60L * 1000L,
        isDeviceAuthorized = true,
        isAuthenticated = true
    )

    private val eligibleTrial = FreeTrialStatusDto(
        eligible = true,
        claimed = false,
        active = false,
        reasonCode = "ELIGIBLE"
    )

    private fun setHome(
        user: UserProfile,
        status: FreeTrialStatusDto?,
        onStartTrial: () -> Unit = {},
        onPlanSelected: (MembershipPlan) -> Unit = {}
    ) {
        composeRule.setContent {
            RideBossTheme {
                HomeScreen(
                    user = user,
                    plans = DEFAULT_MEMBERSHIP_PLANS,
                    isRideBossRunning = false,
                    onToggleRideBoss = {},
                    onNavigateToPlans = {},
                    onNavigateToFilters = {},
                    onNavigateToAreas = {},
                    onNavigateToContact = {},
                    onNavigateToSettings = {},
                    onNavigateToNativeInfo = {},
                    onSelectPlanForPayment = onPlanSelected,
                    freeTrialStatus = status,
                    freeTrialStarting = false,
                    onStartFreeTrial = onStartTrial
                )
            }
        }
    }

    @Test
    fun `eligible inactive customer sees free trial before paid membership options`() {
        setHome(inactiveUser(), eligibleTrial)

        composeRule.onNodeWithTag("home_free_trial_card").assertExists()
        composeRule.onNodeWithText("1 Day Free Trial").assertExists()
        composeRule.onNodeWithText("₹0").assertExists()
        composeRule.onNodeWithText("START FREE TRIAL").assertExists()

        composeRule.onNodeWithText("3 Days Access").assertExists()
        composeRule.onNodeWithText("₹79").assertExists()
        composeRule.onNodeWithText("15 Days Access").assertExists()
        composeRule.onNodeWithText("₹199").assertExists()
        composeRule.onNodeWithText("POPULAR").assertExists()
        composeRule.onNodeWithText("30 Days Access").assertExists()
        composeRule.onNodeWithText("₹349").assertExists()
    }

    @Test
    fun `Home free trial CTA uses confirmation before shared activation callback`() {
        var starts = 0
        setHome(
            user = inactiveUser(),
            status = eligibleTrial,
            onStartTrial = { starts += 1 }
        )

        composeRule.onNodeWithTag("home_start_free_trial_button")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithText("Start your 1-Day Free Trial?").assertExists()
        composeRule.onNodeWithText("Get full Ride Boss access for the next 24 hours.").assertExists()
        composeRule.onNodeWithText(
            "No payment required. One free trial per eligible account/device."
        ).assertExists()
        assertEquals(0, starts)

        composeRule.onNodeWithTag("home_free_trial_confirm_button").performClick()
        assertEquals(1, starts)
    }

    @Test
    fun `used or expired trial is not restartable from Home`() {
        setHome(
            inactiveUser(),
            FreeTrialStatusDto(
                eligible = false,
                claimed = true,
                active = false,
                reasonCode = "ALREADY_USED"
            )
        )

        composeRule.onNodeWithTag("home_free_trial_card").assertDoesNotExist()
        composeRule.onNodeWithTag("home_start_free_trial_button").assertDoesNotExist()
        composeRule.onNodeWithText("3 Days Access").assertExists()
    }

    @Test
    fun `active paid customer does not receive Home free trial offer`() {
        setHome(activePaidUser(), eligibleTrial)

        composeRule.onNodeWithTag("home_free_trial_card").assertDoesNotExist()
        composeRule.onNodeWithTag("home_start_free_trial_button").assertDoesNotExist()
    }

    @Test
    fun `admin account cannot receive Home free trial offer`() {
        setHome(
            inactiveUser(adminRole = "OWNER_ADMIN"),
            eligibleTrial
        )

        composeRule.onNodeWithTag("home_free_trial_card").assertDoesNotExist()
        composeRule.onNodeWithTag("home_start_free_trial_button").assertDoesNotExist()
    }

    @Test
    fun `existing paid plan callback remains unchanged`() {
        var selectedPlanId: String? = null
        setHome(
            user = inactiveUser(),
            status = eligibleTrial,
            onPlanSelected = { selectedPlanId = it.id }
        )

        composeRule.onNodeWithTag("select_plan_btn_plan_3_days")
            .performScrollTo()
            .performClick()

        assertEquals("plan_3_days", selectedPlanId)
    }
}
