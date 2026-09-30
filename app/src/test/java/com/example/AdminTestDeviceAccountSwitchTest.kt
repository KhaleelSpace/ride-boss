package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.UserProfile
import com.example.network.SessionManager
import com.example.ui.screens.account.AccountScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.theme.RideBossTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminTestDeviceAccountSwitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var sessionManager: SessionManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sessionManager = SessionManager(context)
        sessionManager.clearSession()
    }

    @Test
    fun `normal devices cannot see Switch Google Account control`() {
        composeRule.setContent {
            RideBossTheme {
                SettingsScreen(
                    onRelaunchTutorial = {},
                    onBack = {},
                    isAdmin = false,
                    isAdminTestDevice = false
                )
            }
        }

        assertTrue(
            composeRule.onAllNodesWithTag("switch_google_account_btn")
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun `trusted Admin Test Device shows Switch Google Account control for customer session`() {
        var clicked = 0
        composeRule.setContent {
            RideBossTheme {
                SettingsScreen(
                    onRelaunchTutorial = {},
                    onBack = {},
                    isAdmin = false,
                    isAdminTestDevice = true,
                    onSwitchGoogleAccount = { clicked += 1 }
                )
            }
        }

        composeRule.onNodeWithTag("switch_google_account_btn")
            .performScrollTo()
            .performClick()

        composeRule.runOnIdle {
            assertEquals(1, clicked)
        }
    }

    @Test
    fun `trusted device can switch accounts even before customer profile setup is complete`() {
        var clicked = 0
        val user = UserProfile(
            userId = "incomplete-customer",
            displayName = "Customer",
            email = "customer@example.com",
            mobileNumber = null,
            state = null,
            isAdminTestDevice = true,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        composeRule.setContent {
            RideBossTheme {
                AccountScreen(
                    user = user,
                    onSignOut = { clicked += 1 },
                    onSetAccountStateForTesting = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("profile_switch_google_account_btn")
            .performScrollTo()
            .performClick()

        composeRule.runOnIdle {
            assertEquals(1, clicked)
        }
    }

    @Test
    fun `account switch session cleanup preserves installation UUID and requests chooser`() {
        val installationUuid = sessionManager.getInstallationUuid()
        sessionManager.saveTokens(
            accessToken = "access",
            refreshToken = "refresh",
            userId = "customer",
            email = "customer@example.com"
        )

        sessionManager.requestGoogleAccountChooserOnNextSignIn()
        sessionManager.clearSession()

        assertFalse(sessionManager.isLoggedIn())
        assertEquals(installationUuid, sessionManager.getInstallationUuid())
        assertTrue(sessionManager.consumeGoogleAccountChooserRequest())
        assertFalse(sessionManager.consumeGoogleAccountChooserRequest())
    }
}
