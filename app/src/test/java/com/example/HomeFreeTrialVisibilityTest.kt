package com.example

import com.example.model.UserProfile
import com.example.network.model.FreeTrialStatusDto
import com.example.ui.screens.home.shouldShowHomeFreeTrialOffer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFreeTrialVisibilityTest {

    private fun customer() = UserProfile(
        userId = "test-customer",
        displayName = "Test Driver",
        email = "test-driver@example.com"
    )

    @Test
    fun eligibleUnclaimedTrialAppearsOnHome() {
        assertTrue(
            shouldShowHomeFreeTrialOffer(
                customer(),
                FreeTrialStatusDto(eligible = true, claimed = false, active = false)
            )
        )
    }

    @Test
    fun claimedTrialDisappearsFromHomeEvenIfEligibilityFlagIsStale() {
        assertFalse(
            shouldShowHomeFreeTrialOffer(
                customer(),
                FreeTrialStatusDto(eligible = true, claimed = true, active = false)
            )
        )
    }

    @Test
    fun activeTrialDoesNotShowTheStartOfferAgain() {
        assertFalse(
            shouldShowHomeFreeTrialOffer(
                customer(),
                FreeTrialStatusDto(eligible = true, claimed = true, active = true)
            )
        )
    }

    @Test
    fun ineligibleCustomerDoesNotSeeTheTrialOffer() {
        assertFalse(
            shouldShowHomeFreeTrialOffer(
                customer(),
                FreeTrialStatusDto(eligible = false, claimed = false, active = false)
            )
        )
    }

    @Test
    fun adminDoesNotSeeCustomerTrialOffer() {
        val admin = customer().copy(adminRole = "SUPER_ADMIN")
        assertFalse(
            shouldShowHomeFreeTrialOffer(
                admin,
                FreeTrialStatusDto(eligible = true, claimed = false, active = false)
            )
        )
    }
}
