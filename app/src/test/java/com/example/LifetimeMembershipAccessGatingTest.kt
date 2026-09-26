package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.network.model.DeviceDto
import com.example.network.model.MembershipDto
import com.example.network.model.UserProfileDto
import com.example.repository.AuthRepository
import com.example.rules.AccessManager
import com.example.service.PermissionUtils
import com.example.service.RideAccessibilityService
import com.example.service.RideBossForegroundService
import com.example.viewmodel.RideBossViewModel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LifetimeMembershipAccessGatingTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var viewModel: RideBossViewModel

    private fun awaitForegroundServiceState(expected: Boolean, timeoutMs: Long = 2_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        do {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (RideBossForegroundService.isRunning == expected) return
            Thread.sleep(10L)
        } while (System.currentTimeMillis() < deadline)
    }

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        // Keep Robolectric lifecycle state deterministic across test methods.
        kotlinx.coroutines.runBlocking {
            com.example.repository.RidePreferencesRepository(context).setRideBossRunning(false)
        }
        RideAccessibilityService.setServiceConnectedForTesting(true)
        RideBossForegroundService.setRunningForTesting(false)
        ShadowSettings.setCanDrawOverlays(true)
        viewModel = RideBossViewModel(app)
        viewModel.setAppConfigForTesting(com.example.network.model.AppConfigDto(engineEnabled = true))
    }

    @After
    fun tearDown() {
        kotlinx.coroutines.runBlocking {
            com.example.repository.RidePreferencesRepository(context).setRideBossRunning(false)
        }
        RideAccessibilityService.setServiceConnectedForTesting(false)
        RideBossForegroundService.setRunningForTesting(false)
    }

    @Test
    fun testLifetimeFreeUserUnlocksPremiumAccessAndStartRideBoss() = runTest {
        // Lifetime Free user granted by Admin
        val lifetimeUser = UserProfile(
            userId = "usr_lifetime_admin",
            displayName = "Admin VIP Driver",
            email = "vipdriver@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = null
        )

        // 1. AccessManager check
        val isAllowed = AccessManager.isPremiumAccessAllowed(lifetimeUser)
        assertTrue("AccessManager MUST allow premium access for Lifetime Free user", isAllowed)
        assertFalse("Lifetime user should never be considered expired", AccessManager.isMembershipExpired(lifetimeUser))
        assertFalse("Lifetime user should never be considered payment pending", AccessManager.isPaymentPending(lifetimeUser))
        assertEquals(99999, lifetimeUser.remainingDays)

        // 2. Set user in ViewModel and START Ride Boss
        viewModel.setUserForTesting(lifetimeUser)

        var missingPermissionReported = false
        val startResult = viewModel.startRideBossService(context) {
            missingPermissionReported = true
        }
        testScheduler.runCurrent()
        awaitForegroundServiceState(true)

        assertTrue("START Ride Boss must succeed for Lifetime Free user", startResult)
        assertFalse(missingPermissionReported)
        assertTrue("Foreground service must be running", RideBossForegroundService.isRunning)
    }

    @Test
    fun testLifetimeFreeActiveAuthorizedDevicePremiumAccessTrue() = runTest {
        val user = UserProfile(
            userId = "usr_lifetime_auth_device",
            displayName = "Lifetime Free Driver",
            email = "lifetime.auth@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = null,
            currentPlanId = "plan_lifetime_free",
            currentPlanName = "Free User"
        )

        // Lifetime Free + ACTIVE + authorized device => premium access true
        val premiumAccessAllowed = AccessManager.isPremiumAccessAllowed(user)
        assertTrue("Lifetime Free + ACTIVE + authorized device MUST evaluate premiumAccessAllowed = true", premiumAccessAllowed)
        assertFalse("Must not be expired", AccessManager.isMembershipExpired(user))

        viewModel.setUserForTesting(user)
        val startResult = viewModel.startRideBossService(context) {}
        testScheduler.runCurrent()
        awaitForegroundServiceState(true)
        assertTrue("START Ride Boss must be enabled and runnable", startResult)
        assertTrue(RideBossForegroundService.isRunning)
    }

    @Test
    fun testLifetimeFreeActiveUnauthorizedDevicePremiumAccessFalse() = runTest {
        val user = UserProfile(
            userId = "usr_lifetime_unauth_device",
            displayName = "Lifetime Free Driver Unauthorized Device",
            email = "lifetime.unauth@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            isDeviceAuthorized = false,
            isAuthenticated = true,
            expiryDate = null,
            currentPlanId = "plan_lifetime_free",
            currentPlanName = "Free User"
        )

        // Lifetime Free + ACTIVE + unauthorized device => premium access false
        val premiumAccessAllowed = AccessManager.isPremiumAccessAllowed(user)
        assertFalse("Lifetime Free + ACTIVE + unauthorized device MUST evaluate premiumAccessAllowed = false", premiumAccessAllowed)
        val reason = AccessManager.getAccessDenialReason(user)
        assertTrue("Denial reason must explain device authorization error", reason.contains("Device authorization error", ignoreCase = true))

        viewModel.setUserForTesting(user)
        val startResult = viewModel.startRideBossService(context) {}
        assertFalse("START Ride Boss must be BLOCKED when device is unauthorized", startResult)
        assertFalse(RideBossForegroundService.isRunning)
    }

    @Test
    fun testLifetimeFreeActiveMissingDeviceAuthorizationPremiumAccessFalse() = runTest {
        // Constructing without specifying isDeviceAuthorized uses the default (missing/unconfirmed => false)
        val user = UserProfile(
            userId = "usr_lifetime_missing_device",
            displayName = "Lifetime Free Missing Device Auth",
            email = "lifetime.missing@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            isAuthenticated = true,
            expiryDate = null
        )

        // Lifetime Free + ACTIVE + missing device authorization => premium access false
        assertFalse("Default isDeviceAuthorized must be false", user.isDeviceAuthorized)
        val premiumAccessAllowed = AccessManager.isPremiumAccessAllowed(user)
        assertFalse("Lifetime Free + ACTIVE + missing device authorization MUST evaluate premiumAccessAllowed = false", premiumAccessAllowed)
    }

    @Test
    fun testLifetimeFreeActiveAuthorizedDeviceHomeDoesNotShowMembershipRequiredAndStartIsEnabled() = runTest {
        val user = UserProfile(
            userId = "usr_lifetime_home_access",
            displayName = "Lifetime Free Driver",
            email = "lifetime.driver@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = null,
            currentPlanId = "plan_lifetime_free",
            currentPlanName = "Free User"
        )

        // 1. Authoritative Access Decision: premiumAccessAllowed MUST be true
        val premiumAccessAllowed = AccessManager.isPremiumAccessAllowed(user)
        assertTrue("Lifetime Free + ACTIVE + authorized device => premiumAccessAllowed must be true", premiumAccessAllowed)
        assertFalse("Must not be expired (no Membership Required card)", AccessManager.isMembershipExpired(user))
        assertFalse("Must not be payment pending", AccessManager.isPaymentPending(user))

        // 2. START Ride Boss must be enabled and runnable
        viewModel.setUserForTesting(user)
        var missingPermissionReported = false
        val startResult = viewModel.startRideBossService(context) {
            missingPermissionReported = true
        }
        testScheduler.runCurrent()
        awaitForegroundServiceState(true)
        assertTrue("START Ride Boss must be enabled and successfully start for Lifetime Free user", startResult)
        assertFalse(missingPermissionReported)
        assertTrue("Ride Boss service is running", RideBossForegroundService.isRunning)
    }

    @Test
    fun testStatusLifetimeFreeTreatedAsActivePremium() {
        val user = UserProfile(
            userId = "usr_lifetime_status",
            displayName = "Lifetime Driver",
            email = "driver@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.NONE, // Even if raw enum is NONE or ACTIVE
            isLifetimeFree = true,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertTrue(AccessManager.isPremiumAccessAllowed(user))
    }

    @Test
    fun testExpiredPaidPlanIsDenied() = runTest {
        val expiredUser = UserProfile(
            userId = "usr_expired",
            displayName = "Expired Driver",
            email = "expired@example.com",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            isLifetimeFree = false,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = System.currentTimeMillis() - 10000
        )

        assertFalse(AccessManager.isPremiumAccessAllowed(expiredUser))
        assertTrue(AccessManager.isMembershipExpired(expiredUser))

        viewModel.setUserForTesting(expiredUser)
        val startResult = viewModel.startRideBossService(context) {}
        assertFalse("Expired paid user should NOT be able to start Ride Boss", startResult)
        assertFalse(RideBossForegroundService.isRunning)
    }

    @Test
    fun testActivePaidPlanIsAllowed() = runTest {
        val activePaidUser = UserProfile(
            userId = "usr_paid_active",
            displayName = "Paid Driver",
            email = "paid@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = false,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = System.currentTimeMillis() + (30L * 24 * 60 * 60 * 1000)
        )

        assertTrue(AccessManager.isPremiumAccessAllowed(activePaidUser))
        assertFalse(AccessManager.isMembershipExpired(activePaidUser))

        viewModel.setUserForTesting(activePaidUser)
        val startResult = viewModel.startRideBossService(context) {}
        testScheduler.runCurrent()
        awaitForegroundServiceState(true)
        assertTrue("Active paid user should be able to start Ride Boss", startResult)
        assertTrue(RideBossForegroundService.isRunning)
    }

    @Test
    fun testNavigationAccessGatingForDifferentMembershipStates() {
        // 1. Brand new user with no membership
        val noMembershipUser = UserProfile(
            userId = "usr_new",
            displayName = "New Driver",
            email = "new@example.com",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.NONE,
            isLifetimeFree = false,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )
        assertFalse("Brand new user with no membership must have premium access locked", AccessManager.isPremiumAccessAllowed(noMembershipUser))

        // 2. Expired user
        val expiredUser = UserProfile(
            userId = "usr_exp",
            displayName = "Expired Driver",
            email = "exp@example.com",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            isLifetimeFree = false,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = System.currentTimeMillis() - 5000
        )
        assertFalse("Expired user must have premium access locked", AccessManager.isPremiumAccessAllowed(expiredUser))

        // 3. Payment Pending user
        val pendingUser = UserProfile(
            userId = "usr_pending",
            displayName = "Pending Driver",
            email = "pending@example.com",
            accountStatus = AccountStatus.PAYMENT_PENDING,
            membershipStatus = MembershipStatus.PENDING_VERIFICATION,
            isLifetimeFree = false,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )
        assertFalse("Payment pending user must have premium access locked", AccessManager.isPremiumAccessAllowed(pendingUser))

        // 4. Lifetime Free user
        val freeUser = UserProfile(
            userId = "usr_free",
            displayName = "Free Driver",
            email = "free@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )
        assertTrue("Free / lifetime user must have premium access unlocked", AccessManager.isPremiumAccessAllowed(freeUser))

        // 5. Active Paid user
        val paidUser = UserProfile(
            userId = "usr_paid",
            displayName = "Paid Driver",
            email = "paid@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = false,
            isDeviceAuthorized = true,
            isAuthenticated = true,
            expiryDate = System.currentTimeMillis() + 86400000
        )
        assertTrue("Active paid user must have premium access unlocked", AccessManager.isPremiumAccessAllowed(paidUser))
    }
}
