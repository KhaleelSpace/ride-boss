package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.DEFAULT_MEMBERSHIP_PLANS
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.network.model.LiveMembershipDto
import com.example.repository.AuthRepository
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MembershipPlanNameSyncTest {

    private fun repository(): AuthRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sessionManager = SessionManager(context)
        return AuthRepository(sessionManager, NetworkClient.getApiService(sessionManager))
    }

    private fun baseUser() = UserProfile(
        userId = "driver",
        displayName = "Driver",
        email = "driver@example.com",
        accountStatus = AccountStatus.ACTIVE,
        membershipStatus = MembershipStatus.ACTIVE,
        isDeviceAuthorized = true,
        isAuthenticated = true
    )

    @Test
    fun `fallback membership catalog matches the approved five plan prices and order`() {
        assertEquals(
            listOf(
                "1 Day Access" to 29,
                "3 Days Access" to 59,
                "7 Days Access" to 99,
                "15 Days Access" to 149,
                "30 Days Access" to 249
            ),
            DEFAULT_MEMBERSHIP_PLANS.map { it.name to it.priceInRupees }
        )
        assertEquals(
            listOf(1, 2, 3, 4, 5),
            DEFAULT_MEMBERSHIP_PLANS.map { it.displayOrder }
        )
    }

    @Test
    fun `paid plan names come from authoritative backend membership data`() {
        val repo = repository()
        val expiry = "2026-10-30T02:29:03Z"

        listOf(
            3 to "3 Days Access",
            15 to "15 Days Access",
            30 to "30 Days Access"
        ).forEach { (days, planName) ->
            val updated = repo.applyLiveMembership(
                baseUser(),
                LiveMembershipDto(
                    status = "ACTIVE",
                    isActive = true,
                    startDate = "2026-09-30T02:29:03Z",
                    expiryDate = expiry,
                    remainingDays = days,
                    source = "PAYMENT",
                    planName = planName,
                    accountStatus = "ACTIVE",
                    isDeviceAuthorized = true
                )
            )
            assertEquals(planName, updated.currentPlanName)
        }
    }

    @Test
    fun `free trial and lifetime labels remain unchanged`() {
        val repo = repository()

        val trial = repo.applyLiveMembership(
            baseUser(),
            LiveMembershipDto(
                status = "ACTIVE",
                isActive = true,
                startDate = "2026-09-30T02:29:03Z",
                expiryDate = "2026-10-01T02:29:03Z",
                remainingDays = 1,
                source = "FREE_TRIAL",
                planName = "1 Day Free Trial",
                accountStatus = "ACTIVE",
                isDeviceAuthorized = true
            )
        )
        assertEquals("1 Day Free Trial", trial.currentPlanName)

        val lifetime = repo.applyLiveMembership(
            baseUser(),
            LiveMembershipDto(
                status = "ACTIVE",
                isActive = true,
                isLifetime = true,
                startDate = "2026-09-30T02:29:03Z",
                expiryDate = null,
                remainingDays = 99999,
                source = "ADMIN_LIFETIME_FREE",
                planName = "Free User",
                accountStatus = "ACTIVE",
                isDeviceAuthorized = true
            )
        )
        assertEquals("Free User", lifetime.currentPlanName)
    }
}
