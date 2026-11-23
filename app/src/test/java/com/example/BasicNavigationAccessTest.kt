package com.example

import android.os.SystemClock
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.rules.AccessManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BasicNavigationAccessTest {

    private fun customer(
        id: String,
        accountStatus: AccountStatus = AccountStatus.ACTIVE,
        membershipStatus: MembershipStatus = MembershipStatus.NONE,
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
        trialClaimed = membershipSource.equals("FREE_TRIAL", ignoreCase = true),
        trialRemainingSecondsAtSync = if (membershipSource.equals("FREE_TRIAL", ignoreCase = true)) 60L else null,
        trialElapsedRealtimeAtSync = if (membershipSource.equals("FREE_TRIAL", ignoreCase = true)) {
            SystemClock.elapsedRealtime() - 120_000L
        } else null,
        isAuthenticated = isAuthenticated,
        isDeviceAuthorized = isDeviceAuthorized
    )

    @Test
    fun basicTabsAreAllowedForEveryMembershipState() {
        val cases = listOf(
            customer(
                id = "active-paid",
                accountStatus = AccountStatus.ACTIVE,
                membershipStatus = MembershipStatus.ACTIVE,
                membershipSource = "PAYMENT",
                expiryDate = System.currentTimeMillis() + 86_400_000L
            ),
            customer(
                id = "no-membership",
                accountStatus = AccountStatus.NO_MEMBERSHIP,
                membershipStatus = MembershipStatus.NONE
            ),
            customer(
                id = "expired-paid",
                accountStatus = AccountStatus.EXPIRED,
                membershipStatus = MembershipStatus.EXPIRED,
                membershipSource = "PAYMENT",
                expiryDate = System.currentTimeMillis() - 86_400_000L
            ),
            customer(
                id = "expired-free-trial",
                accountStatus = AccountStatus.EXPIRED,
                membershipStatus = MembershipStatus.EXPIRED,
                membershipSource = "FREE_TRIAL"
            ),
            customer(
                id = "new-customer",
                accountStatus = AccountStatus.PENDING,
                membershipStatus = MembershipStatus.NONE
            ),
            customer(
                id = "lifetime",
                accountStatus = AccountStatus.ACTIVE,
                membershipStatus = MembershipStatus.ACTIVE,
                isLifetimeFree = true
            ),
            customer(
                id = "payment-pending",
                accountStatus = AccountStatus.PAYMENT_PENDING,
                membershipStatus = MembershipStatus.PENDING_VERIFICATION
            )
        )

        cases.forEach { user ->
            assertTrue(
                "Basic navigation should ignore membership state for " + user.userId,
                AccessManager.isBasicNavigationAccessAllowed(user)
            )
        }
    }

    @Test
    fun basicNavigationStillRequiresAuthenticationAndAuthorizedDevice() {
        val authorized = customer("security-baseline")

        assertFalse(
            AccessManager.isBasicNavigationAccessAllowed(
                authorized.copy(isAuthenticated = false)
            )
        )
        assertFalse(
            AccessManager.isBasicNavigationAccessAllowed(
                authorized.copy(isDeviceAuthorized = false)
            )
        )
    }

    @Test
    fun lockedAndDisabledAccountsRemainBlockedFromBasicNavigation() {
        val authorized = customer("account-security")

        assertFalse(
            AccessManager.isBasicNavigationAccessAllowed(
                authorized.copy(accountStatus = AccountStatus.LOCKED)
            )
        )
        assertFalse(
            AccessManager.isBasicNavigationAccessAllowed(
                authorized.copy(accountStatus = AccountStatus.DISABLED)
            )
        )
    }

    @Test
    fun premiumGateStillRejectsExpiredAndUnsubscribedCustomers() {
        val noMembership = customer(
            id = "premium-no-membership",
            accountStatus = AccountStatus.NO_MEMBERSHIP,
            membershipStatus = MembershipStatus.NONE
        )
        val expiredPaid = customer(
            id = "premium-expired-paid",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            membershipSource = "PAYMENT",
            expiryDate = System.currentTimeMillis() - 1_000L
        )
        val expiredTrial = customer(
            id = "premium-expired-trial",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            membershipSource = "FREE_TRIAL"
        )
        val activePaid = customer(
            id = "premium-active-paid",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            membershipSource = "PAYMENT",
            expiryDate = System.currentTimeMillis() + 86_400_000L
        )
        val lifetime = customer(
            id = "premium-lifetime",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true
        )

        assertTrue(AccessManager.isBasicNavigationAccessAllowed(noMembership))
        assertFalse(AccessManager.isPremiumAccessAllowed(noMembership))
        assertTrue(AccessManager.isBasicNavigationAccessAllowed(expiredPaid))
        assertFalse(AccessManager.isPremiumAccessAllowed(expiredPaid))
        assertTrue(AccessManager.isBasicNavigationAccessAllowed(expiredTrial))
        assertFalse(AccessManager.isPremiumAccessAllowed(expiredTrial))
        assertTrue(AccessManager.isPremiumAccessAllowed(activePaid))
        assertTrue(AccessManager.isPremiumAccessAllowed(lifetime))
    }
}
