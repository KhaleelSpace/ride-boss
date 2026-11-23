package com.example.rules

import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.UserProfile

object AccessManager {

    /**
     * Helper to detect whether a user profile represents a Lifetime Free account.
     */
    fun isLifetimeUser(user: UserProfile): Boolean {
        if (user.membershipSource.equals("FREE_TRIAL", ignoreCase = true)) {
            return false
        }

        return user.isLifetimeFree ||
                user.currentPlanName?.contains("Lifetime", ignoreCase = true) == true ||
                user.currentPlanId?.contains("lifetime", ignoreCase = true) == true ||
                (user.membershipStatus == MembershipStatus.ACTIVE && user.expiryDate == null)
    }

    /**
     * Basic navigation access for authenticated customers.
     *
     * Filters, Areas and History are configuration/viewing screens and do not
     * require a paid plan. Authentication, device authorization and hard
     * account-security restrictions still apply. Membership, trial and
     * account-expiry states are intentionally not evaluated here.
     */
    fun isBasicNavigationAccessAllowed(user: UserProfile): Boolean {
        return user.isAuthenticated &&
                user.isDeviceAuthorized &&
                !isAccountLocked(user) &&
                !isAccountDisabled(user)
    }

    /**
     * Centralized Single Source of Truth for Premium Feature Access.
     * Premium ride processing, active dashboard controls, and automated filter rules
     * are strictly locked unless all required conditions evaluate to true.
     */
    fun isPremiumAccessAllowed(user: UserProfile): Boolean {
        if (!user.isAuthenticated || !user.isDeviceAuthorized) {
            return false
        }
        if (isAccountLocked(user) || isAccountDisabled(user)) {
            return false
        }

        // Super Admin is an authenticated owner/admin entitlement, not a customer membership.
        // It must never be blocked by paid-plan expiry, while still requiring this authorized device.
        if (user.isAdminAccount()) {
            return true
        }

        // Lifetime Free Membership grants permanent active premium access with no expiry.
        if (isLifetimeUser(user)) {
            return true
        }

        val isAccountActive = user.accountStatus == AccountStatus.ACTIVE
        val isMembershipActive = user.membershipStatus == MembershipStatus.ACTIVE

        // Free Trial access never trusts the Android wall clock. It requires a server-synced
        // remaining duration anchored to monotonic elapsed realtime in this running process.
        // After a cold offline restart the trusted anchor is intentionally absent, so access
        // remains locked until an online entitlement refresh succeeds.
        if (user.membershipSource.equals("FREE_TRIAL", ignoreCase = true)) {
            val trustedRemaining = user.trustedTrialRemainingSeconds() ?: return false
            return isAccountActive && isMembershipActive && trustedRemaining > 0L
        }

        val now = System.currentTimeMillis()
        val isExpiryValid = user.expiryDate != null && user.expiryDate > now
        return isAccountActive && isMembershipActive && isExpiryValid
    }

    fun isAccountLocked(user: UserProfile): Boolean {
        return user.accountStatus == AccountStatus.LOCKED
    }

    fun isAccountDisabled(user: UserProfile): Boolean {
        return user.accountStatus == AccountStatus.DISABLED
    }

    fun isMembershipExpired(user: UserProfile): Boolean {
        if (user.isAdminAccount()) return false
        if (isLifetimeUser(user)) return false
        if (user.membershipSource.equals("FREE_TRIAL", ignoreCase = true)) {
            val trustedRemaining = user.trustedTrialRemainingSeconds()
            return user.membershipStatus == MembershipStatus.EXPIRED ||
                    user.accountStatus == AccountStatus.EXPIRED ||
                    (trustedRemaining != null && trustedRemaining <= 0L)
        }
        val now = System.currentTimeMillis()
        return user.membershipStatus == MembershipStatus.EXPIRED ||
                user.accountStatus == AccountStatus.EXPIRED ||
                (user.expiryDate != null && user.expiryDate <= now && user.membershipStatus != MembershipStatus.NONE)
    }

    fun isPaymentPending(user: UserProfile): Boolean {
        if (user.isAdminAccount()) return false
        if (isLifetimeUser(user)) return false
        return user.accountStatus == AccountStatus.PAYMENT_PENDING ||
                user.membershipStatus == MembershipStatus.PENDING_VERIFICATION
    }

    fun getAccessDenialReason(user: UserProfile): String {
        return when {
            !user.isAuthenticated -> "Sign in with Google to continue."
            user.accountStatus == AccountStatus.LOCKED -> "Your account is locked by administrator. Contact Ride Boss support."
            user.accountStatus == AccountStatus.DISABLED -> "Your account has been disabled. Contact Ride Boss support."
            !user.isDeviceAuthorized -> "Device authorization error. One Google account is tied to one authorized device."
            user.membershipSource.equals("FREE_TRIAL", ignoreCase = true) &&
                    user.trustedTrialRemainingSeconds() == null ->
                "Connect to the internet to verify your Free Trial access."
            isMembershipExpired(user) -> "Your membership has expired. Renew your plan to continue."
            isPaymentPending(user) -> "Your payment is currently being verified. Membership will activate upon confirmation."
            !isLifetimeUser(user) && user.membershipStatus != MembershipStatus.ACTIVE -> "Active membership required to start Ride Boss."
            else -> "Access restricted."
        }
    }
}
