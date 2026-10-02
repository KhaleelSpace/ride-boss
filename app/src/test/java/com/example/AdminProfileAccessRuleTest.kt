package com.example

import com.example.model.UserProfile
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
