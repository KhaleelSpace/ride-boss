package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsProperties
import com.example.model.UserProfile
import com.example.ui.screens.account.AccountScreen
import com.example.ui.screens.welcome.WelcomeScreen
import com.example.ui.theme.RideBossTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DriverProfileOnboardingUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun nullProfileShowsLoadingAndSignInRecoveryInsteadOfBlankAccountScreen() {
        var retryCount = 0
        composeRule.setContent {
            RideBossTheme {
                AccountScreen(
                    user = null,
                    onSignOut = { error("Retry must not sign out the driver") },
                    onRetryProfile = { retryCount++ },
                    onSetAccountStateForTesting = {},
                    onBack = {}
                )
            }
        }

        assertTrue(composeRule.onAllNodesWithTag("account_profile_loading").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("account_profile_retry").performClick()
        composeRule.runOnIdle { assertEquals(1, retryCount) }
    }

    @Test
    fun savingProfileDisablesSaveButtonAndShowsBackendErrorWithoutRemovingForm() {
        val incompleteCustomer = UserProfile(
            userId = "onboarding-test",
            displayName = "Test Driver",
            email = "driver@example.com",
            mobileNumber = null,
            state = null
        )
        composeRule.setContent {
            RideBossTheme {
                AccountScreen(
                    user = incompleteCustomer,
                    isSavingProfile = true,
                    profileSaveError = "Could not save your driver profile. Try again.",
                    onSignOut = {},
                    onSetAccountStateForTesting = {},
                    onBack = {}
                )
            }
        }

        val saveButton = composeRule.onNodeWithTag("save_driver_profile_btn").performScrollTo().fetchSemanticsNode()
        assertTrue(saveButton.config.contains(SemanticsProperties.Disabled))
        composeRule.onNodeWithTag("profile_save_error").performScrollTo()
        assertTrue(composeRule.onAllNodesWithTag("profile_save_error").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun googleSignInFailureIsVisibleAndButtonCanBeRetriedWithoutRestartingApp() {
        var attempts = 0
        composeRule.setContent {
            RideBossTheme {
                WelcomeScreen(
                    plans = emptyList(),
                    onContinueWithGoogle = { attempts++ },
                    onSelectPlanBeforeLogin = {},
                    onContactClick = {},
                    signInErrorMessage = "Couldn't connect. Please try again."
                )
            }
        }

        assertTrue(composeRule.onAllNodesWithTag("welcome_signin_error").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("welcome_google_signin_btn")
            .performScrollTo()
            .performClick()
        composeRule.runOnIdle { assertEquals(1, attempts) }
    }

    @Test
    fun googleSignInButtonIsDisabledWhileCredentialFlowIsRunning() {
        var attempts = 0
        composeRule.setContent {
            RideBossTheme {
                WelcomeScreen(
                    plans = emptyList(),
                    onContinueWithGoogle = { attempts++ },
                    onSelectPlanBeforeLogin = {},
                    onContactClick = {},
                    isSigningIn = true
                )
            }
        }

        val googleButton = composeRule.onNodeWithTag("welcome_google_signin_btn").fetchSemanticsNode()
        assertTrue(googleButton.config.contains(SemanticsProperties.Disabled))
        composeRule.runOnIdle { assertEquals(0, attempts) }
    }
}
