package com.example

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.network.SessionManager
import com.example.rules.AccessManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FreeTrialAccessTest {

    private lateinit var context: Context
    private lateinit var sessionManager: SessionManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sessionManager = SessionManager(context)
        sessionManager.clearSession()
    }


    @Test
    fun `free trial active with null expiry is never lifetime`() {
        val user = UserProfile(
            userId = "trial_null_expiry",
            displayName = "Trial Driver",
            email = "trial.null.expiry@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            membershipSource = "FREE_TRIAL",
            trialClaimed = true,
            expiryDate = null,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertFalse(AccessManager.isLifetimeUser(user))
        assertFalse(AccessManager.isPremiumAccessAllowed(user))
    }

    @Test
    fun `valid lifetime free user remains allowed`() {
        val user = UserProfile(
            userId = "lifetime_free",
            displayName = "Lifetime Driver",
            email = "lifetime@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            expiryDate = null,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertTrue(AccessManager.isLifetimeUser(user))
        assertTrue(AccessManager.isPremiumAccessAllowed(user))
    }

    @Test
    fun `normal paid active membership remains allowed`() {
        val user = UserProfile(
            userId = "paid_active",
            displayName = "Paid Driver",
            email = "paid@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            membershipSource = "PAYMENT",
            expiryDate = System.currentTimeMillis() + 24L * 60 * 60 * 1000,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertFalse(AccessManager.isLifetimeUser(user))
        assertTrue(AccessManager.isPremiumAccessAllowed(user))
    }

    @Test
    fun `active free trial uses trusted server remaining time not Android wall clock`() {
        val anchor = SystemClock.elapsedRealtime()
        val user = UserProfile(
            userId = "trial_user",
            displayName = "Trial Driver",
            email = "trial@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            membershipSource = "FREE_TRIAL",
            trialClaimed = true,
            trialRemainingSecondsAtSync = 3600L,
            trialElapsedRealtimeAtSync = anchor,
            expiryDate = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertTrue(AccessManager.isPremiumAccessAllowed(user))
        assertFalse(AccessManager.isMembershipExpired(user))
    }

    @Test
    fun `free trial expires from monotonic elapsed time`() {
        val now = SystemClock.elapsedRealtime()
        val user = UserProfile(
            userId = "trial_expired",
            displayName = "Trial Driver",
            email = "expired@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            membershipSource = "FREE_TRIAL",
            trialClaimed = true,
            trialRemainingSecondsAtSync = 60L,
            trialElapsedRealtimeAtSync = now - 120_000L,
            expiryDate = System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertFalse(AccessManager.isPremiumAccessAllowed(user))
        assertTrue(AccessManager.isMembershipExpired(user))
    }

    @Test
    fun `cold offline restart drops trusted trial anchor until online refresh`() {
        val liveTrial = UserProfile(
            userId = "trial_cached",
            displayName = "Trial Driver",
            email = "cached@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            membershipSource = "FREE_TRIAL",
            trialClaimed = true,
            trialStartedAt = 1_000L,
            trialExpiresAt = 2_000L,
            trialRemainingSecondsAtSync = 1800L,
            trialElapsedRealtimeAtSync = SystemClock.elapsedRealtime(),
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        sessionManager.saveTokens(
            accessToken = "access",
            refreshToken = "refresh",
            userId = liveTrial.userId,
            email = liveTrial.email
        )
        sessionManager.saveCachedUserProfile(liveTrial)

        val restored = sessionManager.getCachedUserProfile()!!
        assertTrue(restored.membershipSource.equals("FREE_TRIAL", ignoreCase = true))
        assertTrue(restored.trialClaimed)
        assertNull(restored.trialRemainingSecondsAtSync)
        assertNull(restored.trialElapsedRealtimeAtSync)
        assertFalse(AccessManager.isPremiumAccessAllowed(restored))
        assertTrue(
            AccessManager.getAccessDenialReason(restored)
                .contains("internet", ignoreCase = true)
        )
    }
}
