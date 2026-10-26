package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.UserProfile
import com.example.model.VehicleType
import com.example.network.SessionManager
import com.example.ui.screens.account.ReadOnlyProfileScreen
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
class ProfileSignOutTest {
    @get:Rule val composeRule = createComposeRule()
    private lateinit var session: SessionManager

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        session = SessionManager(context)
        session.clearSession()
    }

    private fun profile(admin: Boolean) = UserProfile(
        userId = if (admin) "admin-test" else "customer-test",
        displayName = if (admin) "Admin Driver" else "Customer Driver",
        email = if (admin) "admin@example.com" else "customer@example.com",
        adminRole = if (admin) "ADMIN" else null,
        isAuthenticated = true
    )

    private fun display(user: UserProfile?, onSignOut: () -> Unit) {
        composeRule.setContent {
            RideBossTheme {
                ReadOnlyProfileScreen(
                    user = user,
                    onSaveProfile = { _: String, _: String, _: VehicleType -> },
                    onSignOut = onSignOut,
                    onBack = {}
                )
            }
        }
    }

    @Test fun customerMustConfirmSignOutAndCanCancel() {
        var calls = 0
        display(profile(admin = false)) { calls++ }
        composeRule.onNodeWithTag("profile_sign_out_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("profile_sign_out_cancel_btn").performClick()
        composeRule.runOnIdle { assertEquals(0, calls) }
        composeRule.onNodeWithTag("profile_sign_out_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("profile_sign_out_confirm_btn").performClick()
        composeRule.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun adminHasTheSameSignOutControlWithoutAnAdminTestDeviceFlag() {
        var calls = 0
        display(profile(admin = true).copy(isAdminTestDevice = false)) { calls++ }
        composeRule.onNodeWithTag("profile_sign_out_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("profile_sign_out_confirm_btn").performClick()
        composeRule.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun noAuthenticatedProfileHasNoSignOutControl() {
        display(null) { error("No user must never sign out") }
        assertTrue(composeRule.onAllNodesWithTag("profile_sign_out_btn").fetchSemanticsNodes().isEmpty())
    }

    @Test fun logoutSessionClearDoesNotDeleteInstallationIdentity() {
        val installationId = session.getInstallationUuid()
        session.saveTokens(
            accessToken = "token", refreshToken = "refresh",
            userId = "customer-test", email = "customer@example.com"
        )
        assertTrue(session.isLoggedIn())
        session.clearSession()
        assertFalse(session.isLoggedIn())
        assertEquals(installationId, session.getInstallationUuid())
    }
}
