package com.example

import com.example.model.UserProfile
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.rules.AccessManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminProfileAccessRuleTest {

    @Test
    fun superAdminCanEnterWithoutMobileOrState() {
        val admin = UserProfile(
            userId = "admin",
            displayName = "Ride Boss Admin",
            email = "admin@example.com",
            mobileNumber = null,
            state = null,
            adminRole = "SUPER_ADMIN"
        )

        assertTrue(admin.canEnterRideBossMain())
        assertFalse(admin.requiresDriverProfileCompletion())
    }

    @Test
    fun normalCustomerStillRequiresMandatoryProfileFields() {
        val customer = UserProfile(
            userId = "customer",
            displayName = "Customer",
            email = "customer@example.com",
            mobileNumber = null,
            state = null,
            adminRole = null
        )

        assertFalse(customer.canEnterRideBossMain())
        assertTrue(customer.requiresDriverProfileCompletion())
    }

    @Test
    fun superAdminHasPermanentPremiumAccessWithoutMembership() {
        val admin = UserProfile(
            userId = "admin-premium",
            displayName = "Ride Boss Admin",
            email = "admin@example.com",
            mobileNumber = null,
            state = null,
            adminRole = "SUPER_ADMIN",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            isLifetimeFree = false,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertTrue(AccessManager.isPremiumAccessAllowed(admin))
        assertFalse(AccessManager.isMembershipExpired(admin))
        assertFalse(AccessManager.isPaymentPending(admin))
    }


    @Test
    fun backendAdminRoleAlsoGetsPermanentPremiumAccess() {
        val admin = UserProfile(
            userId = "admin-role",
            displayName = "Ride Boss Admin",
            email = "admin@example.com",
            adminRole = "ADMIN",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertTrue(admin.canEnterRideBossMain())
        assertFalse(admin.requiresDriverProfileCompletion())
        assertTrue(AccessManager.isPremiumAccessAllowed(admin))
        assertFalse(AccessManager.isMembershipExpired(admin))
        assertFalse(AccessManager.isPaymentPending(admin))
    }

    @Test
    fun supportRoleDoesNotGetAdminBypass() {
        val support = UserProfile(
            userId = "support-role",
            displayName = "Ride Boss Support",
            email = "support@example.com",
            adminRole = "SUPPORT",
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        assertFalse(support.isAdminAccount())
        assertFalse(support.canEnterRideBossMain())
        assertTrue(support.requiresDriverProfileCompletion())
        assertFalse(AccessManager.isPremiumAccessAllowed(support))
    }

    @Test
    fun superAdminStillRequiresAuthorizedDevice() {
        val admin = UserProfile(
            userId = "admin-unauthorized",
            displayName = "Ride Boss Admin",
            email = "admin@example.com",
            adminRole = "SUPER_ADMIN",
            isDeviceAuthorized = false,
            isAuthenticated = true
        )

        assertFalse(AccessManager.isPremiumAccessAllowed(admin))
    }

    @Test
    fun completedNormalCustomerCanEnter() {
        val customer = UserProfile(
            userId = "customer-complete",
            displayName = "Customer",
            email = "customer@example.com",
            mobileNumber = "9876543210",
            state = "Telangana",
            adminRole = null
        )

        assertTrue(customer.canEnterRideBossMain())
        assertFalse(customer.requiresDriverProfileCompletion())
    }
}
