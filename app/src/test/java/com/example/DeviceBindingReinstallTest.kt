package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.AccountStatus
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.network.RideBossApi
import com.example.network.SessionManager
import com.example.network.model.AnnouncementDto
import com.example.network.model.ApiResponse
import com.example.network.model.AppConfigDto
import com.example.network.model.AuthResponseDto
import com.example.network.model.CreateOrderRequest
import com.example.network.model.CreateOrderResponseDto
import com.example.network.model.DeviceDto
import com.example.network.model.GoogleLoginRequest
import com.example.network.model.LiveMembershipDto
import com.example.network.model.MembershipDto
import com.example.network.model.PaymentStatusDto
import com.example.network.model.PlanDto
import com.example.network.model.RefreshResponseDto
import com.example.network.model.RefreshTokenRequest
import com.example.network.model.SubmitUtrRequestDto
import com.example.network.model.UpdateProfileRequest
import com.example.network.model.UserDto
import com.example.network.model.UserProfileDto
import com.example.repository.AuthRepository
import com.example.repository.AuthState
import com.example.rules.AccessManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
// Device-binding behavior here is API-independent. SDK 34 avoids a Robolectric SDK 36
// native-runtime filesystem collision that can make the full suite fail before assertions run.
@Config(sdk = [34])
class DeviceBindingReinstallTest {

    private lateinit var context: Context
    private lateinit var sessionManager: SessionManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sessionManager = SessionManager(context)
        sessionManager.clearSession()
    }

    @Test
    fun `session manager generates stable sha256 device fingerprint`() {
        val fingerprint = sessionManager.getDeviceFingerprint()
        assertNotNull(fingerprint)
        assertEquals("Device fingerprint must be a 64-character hex string (SHA-256)", 64, fingerprint.length)
        assertTrue(fingerprint.matches(Regex("^[a-f0-9]{64}$")))
    }

    @Test
    fun `same device with new installation UUID after reinstall is allowed and rebound`() = runBlocking {
        val stableFingerprint = sessionManager.getDeviceFingerprint()

        var receivedRequest: GoogleLoginRequest? = null

        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                receivedRequest = request
                val authDto = AuthResponseDto(
                    accessToken = "jwt_rebound_access_token",
                    refreshToken = "jwt_rebound_refresh_token",
                    expiresIn = 3600,
                    user = UserDto(
                        id = "usr_reinstall_001",
                        name = "Ramesh Driver",
                        email = "ramesh@rideboss.app",
                        accountStatus = "ACTIVE"
                    ),
                    device = DeviceDto(
                        installationUuid = request.installationUuid,
                        deviceFingerprint = request.deviceFingerprint,
                        deviceModel = request.deviceModel,
                        status = "AUTHORIZED"
                    ),
                    membership = MembershipDto(
                        status = "ACTIVE",
                        startDate = "2026-08-27T00:00:00.000Z",
                        expiryDate = "2026-09-27T00:00:00.000Z",
                        isActive = true,
                        daysRemaining = 30
                    )
                )
                return Response.success(ApiResponse(success = true, data = authDto))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "token_reinstalled_driver")

        assertTrue(result.isSuccess)
        assertNotNull(receivedRequest)
        assertEquals(stableFingerprint, receivedRequest?.deviceFingerprint)
        assertTrue(sessionManager.isLoggedIn())
        assertEquals("jwt_rebound_access_token", sessionManager.getAccessToken())

        val state = authRepo.authState.first()
        assertTrue(state is AuthState.LoggedIn)
    }

    @Test
    fun `different device fingerprint requests explicit session takeover`() = runBlocking {
        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                val errorBody = """{"success":false,"error":{"code":"SESSION_TAKEOVER_REQUIRED","message":"Your account is active on another device. Continue here and sign out the previous device?","details":{"expectedActiveSessionIds":["session-old-123"],"expectedActiveDeviceIds":["device-old-123"]}}}"""
                return Response.error(409, errorBody.toResponseBody("application/json".toMediaType()))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "token_different_phone")

        assertTrue(result.isFailure)
        assertFalse(sessionManager.isLoggedIn())
        val state = authRepo.authState.first()
        assertTrue(state is AuthState.SessionTakeoverRequired)
        assertEquals(
            "Your account is active on another device. Continue here and sign out the previous device?",
            (state as AuthState.SessionTakeoverRequired).message
        )
    }

    @Test
    fun `confirmed session takeover sends the exact challenge IDs and preserves installation identity`() = runBlocking {
        val requests = mutableListOf<GoogleLoginRequest>()
        var calls = 0
        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                requests += request
                calls += 1
                if (calls == 1) {
                    val errorBody = """{"success":false,"error":{"code":"SESSION_TAKEOVER_REQUIRED","message":"Continue here?","details":{"expectedActiveSessionIds":["session-old-123","session-old-456"],"expectedActiveDeviceIds":["device-old-123"]}}}"""
                    return Response.error(409, errorBody.toResponseBody("application/json".toMediaType()))
                }
                val authDto = AuthResponseDto(
                    accessToken = "takeover_access_token",
                    refreshToken = "takeover_refresh_token",
                    expiresIn = 3600,
                    user = UserDto(
                        id = "usr_takeover_001",
                        name = "Ride Boss Driver",
                        email = "driver@example.com",
                        accountStatus = "ACTIVE"
                    ),
                    device = DeviceDto(
                        installationUuid = request.installationUuid,
                        deviceFingerprint = request.deviceFingerprint,
                        deviceModel = request.deviceModel,
                        status = "AUTHORIZED"
                    )
                )
                return Response.success(ApiResponse(success = true, data = authDto))
            }
        }

        val originalInstallationUuid = sessionManager.getInstallationUuid()
        val originalFingerprint = sessionManager.getDeviceFingerprint()
        val authRepo = AuthRepository(sessionManager, mockApi)

        val challenge = authRepo.signInWithGoogle(context, "token_takeover_driver")
        assertTrue(challenge.isFailure)
        assertTrue(authRepo.authState.first() is AuthState.SessionTakeoverRequired)
        assertFalse(sessionManager.isLoggedIn())

        val confirmed = authRepo.confirmSessionTakeover()
        assertTrue(confirmed.isSuccess)
        assertEquals(2, requests.size)
        assertFalse(requests[0].confirmSessionTakeover)
        assertTrue(requests[1].confirmSessionTakeover)
        assertEquals(listOf("session-old-123", "session-old-456"), requests[1].expectedActiveSessionIds)
        assertEquals(listOf("device-old-123"), requests[1].expectedActiveDeviceIds)
        assertEquals(originalInstallationUuid, sessionManager.getInstallationUuid())
        assertEquals(originalFingerprint, sessionManager.getDeviceFingerprint())
        assertTrue(sessionManager.isLoggedIn())
        assertTrue(authRepo.authState.first() is AuthState.LoggedIn)
    }

    @Test
    fun `clearSession preserves installation identity while clearing only auth credentials`() {
        val originalInstallationUuid = sessionManager.getInstallationUuid()
        val originalFingerprint = sessionManager.getDeviceFingerprint()
        val localPrefs = context.getSharedPreferences("ride_boss_session_prefs", Context.MODE_PRIVATE)
        localPrefs.edit().putString("test_preserved_local_setting", "keep-me").apply()
        sessionManager.saveTokens(
            accessToken = "temporary_access",
            refreshToken = "temporary_refresh",
            userId = "usr_session_only",
            email = "driver@example.com"
        )

        sessionManager.clearSession()

        assertFalse(sessionManager.isLoggedIn())
        assertEquals(null, sessionManager.getAccessToken())
        assertEquals(originalInstallationUuid, sessionManager.getInstallationUuid())
        assertEquals(originalFingerprint, sessionManager.getDeviceFingerprint())
        assertEquals("keep-me", localPrefs.getString("test_preserved_local_setting", null))
    }

    @Test
    fun `missing fingerprint still requires explicit session takeover`() = runBlocking {
        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                val errorBody = """{"success":false,"error":{"code":"SESSION_TAKEOVER_REQUIRED","message":"Your account is active on another device. Continue here and sign out the previous device?","details":{"expectedActiveSessionIds":["session-old-789"],"expectedActiveDeviceIds":["device-old-789"]}}}"""
                return Response.error(409, errorBody.toResponseBody("application/json".toMediaType()))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "token_missing_fingerprint")

        assertTrue(result.isFailure)
        assertFalse(sessionManager.isLoggedIn())
        assertTrue(authRepo.authState.first() is AuthState.SessionTakeoverRequired)
    }

    @Test
    fun `legacy device field keeps lifetime free admin authorized when live membership sync is transiently unavailable`() = runBlocking {
        sessionManager.saveTokens(
            accessToken = "access_token",
            refreshToken = "refresh_token",
            userId = "usr_admin_lifetime",
            email = "admin@example.com"
        )

        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun getUserProfile(bearerToken: String): Response<ApiResponse<UserProfileDto>> =
                Response.success(
                    ApiResponse(
                        success = true,
                        data = UserProfileDto(
                            id = "usr_admin_lifetime",
                            name = "Admin Driver",
                            email = "admin@example.com",
                            accountStatus = "ACTIVE",
                            adminRole = "SUPER_ADMIN",
                            device = DeviceDto(
                                installationUuid = sessionManager.getInstallationUuid(),
                                status = "AUTHORIZED"
                            ),
                            membership = MembershipDto(
                                status = "ACTIVE",
                                startDate = "2026-09-01T00:00:00.000Z",
                                expiryDate = null,
                                isActive = true,
                                daysRemaining = 99999,
                                isLifetime = true
                            )
                        )
                    )
                )

            override suspend fun getLiveMembership(bearerToken: String): Response<ApiResponse<LiveMembershipDto>> {
                throw java.io.IOException("temporary backend wake-up failure")
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.refreshProfile()

        assertTrue(result.isSuccess)
        val user = result.getOrThrow()
        assertTrue("Legacy device payload must still authorize this installation", user.isDeviceAuthorized)
        assertTrue("Lifetime Free/Admin entitlement must remain active", user.isLifetimeFree)
        assertEquals(MembershipStatus.ACTIVE, user.membershipStatus)
        assertTrue("Premium access must not flash to Membership Required", AccessManager.isPremiumAccessAllowed(user))
    }

    @Test
    fun `transient profile omissions preserve last verified active paid entitlement`() = runBlocking {
        val futureExpiry = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000
        val verifiedPaidUser = UserProfile(
            userId = "usr_paid_verified",
            displayName = "Paid Driver",
            email = "paid@example.com",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = false,
            currentPlanId = "plan_active",
            currentPlanName = "7 Days Membership",
            expiryDate = futureExpiry,
            deviceId = sessionManager.getInstallationUuid(),
            isDeviceAuthorized = true,
            isAuthenticated = true
        )
        sessionManager.saveTokens(
            accessToken = "paid_access",
            refreshToken = "paid_refresh",
            userId = verifiedPaidUser.userId,
            email = verifiedPaidUser.email
        )
        sessionManager.saveCachedUserProfile(verifiedPaidUser)

        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun getUserProfile(bearerToken: String): Response<ApiResponse<UserProfileDto>> =
                Response.success(
                    ApiResponse(
                        success = true,
                        data = UserProfileDto(
                            id = verifiedPaidUser.userId,
                            name = verifiedPaidUser.displayName,
                            email = verifiedPaidUser.email,
                            accountStatus = "ACTIVE",
                            membership = null,
                            authorizedDevice = null,
                            device = null
                        )
                    )
                )

            override suspend fun getLiveMembership(bearerToken: String): Response<ApiResponse<LiveMembershipDto>> {
                throw java.io.IOException("temporary membership endpoint failure")
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.refreshProfile()

        assertTrue(result.isSuccess)
        val user = result.getOrThrow()
        assertEquals(MembershipStatus.ACTIVE, user.membershipStatus)
        assertEquals(futureExpiry, user.expiryDate)
        assertTrue(user.isDeviceAuthorized)
        assertTrue("Active paid access must survive a transient sync omission", AccessManager.isPremiumAccessAllowed(user))
    }

    @Test
    fun `authoritative active live membership clears stale locally cached lock`() {
        val mockApi = MockDeviceBindingApi()
        val authRepo = AuthRepository(sessionManager, mockApi)
        val staleLocked = UserProfile(
            userId = "usr_recovered",
            displayName = "Recovered Driver",
            email = "recovered@example.com",
            accountStatus = AccountStatus.LOCKED,
            membershipStatus = MembershipStatus.ACTIVE,
            isLifetimeFree = true,
            isDeviceAuthorized = true,
            isAuthenticated = true
        )

        val recovered = authRepo.applyLiveMembership(
            staleLocked,
            LiveMembershipDto(
                status = "ACTIVE",
                isActive = true,
                isLifetime = true,
                accountStatus = "ACTIVE",
                adminRole = "SUPER_ADMIN",
                isDeviceAuthorized = true,
                remainingDays = 99999,
                remainingHours = 999999
            )
        )

        assertEquals(AccountStatus.ACTIVE, recovered.accountStatus)
        assertEquals(MembershipStatus.ACTIVE, recovered.membershipStatus)
        assertTrue(recovered.isDeviceAuthorized)
        assertTrue(AccessManager.isPremiumAccessAllowed(recovered))
    }

    open class MockDeviceBindingApi : RideBossApi {
        override suspend fun getAppConfig(): Response<ApiResponse<AppConfigDto>> =
            Response.success(ApiResponse(success = true))

        override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> =
            Response.success(ApiResponse(success = true, data = emptyList()))

        override suspend fun getAnnouncements(): Response<ApiResponse<List<AnnouncementDto>>> =
            Response.success(ApiResponse(success = true, data = emptyList()))

        override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> =
            Response.success(ApiResponse(success = false))

        override suspend fun refreshToken(request: RefreshTokenRequest): Response<ApiResponse<RefreshResponseDto>> =
            Response.success(ApiResponse(success = false))

        override suspend fun logout(bearerToken: String): Response<ApiResponse<Unit>> =
            Response.success(ApiResponse(success = true))

        override suspend fun getUserProfile(bearerToken: String): Response<ApiResponse<UserProfileDto>> =
            Response.success(ApiResponse(success = false))

        override suspend fun getLiveMembership(bearerToken: String): Response<ApiResponse<LiveMembershipDto>> =
            Response.success(ApiResponse(success = true, data = LiveMembershipDto(status = "ACTIVE", isActive = true, isLifetime = false, remainingDays = 30, remainingHours = 720, isDeviceAuthorized = true)))

        override suspend fun getMembership(bearerToken: String): Response<ApiResponse<LiveMembershipDto>> =
            Response.success(ApiResponse(success = true, data = LiveMembershipDto(status = "ACTIVE", isActive = true, isLifetime = false, remainingDays = 30, remainingHours = 720, isDeviceAuthorized = true)))

        override suspend fun getFreeTrialStatus(
        bearerToken: String
    ): Response<ApiResponse<com.example.network.model.FreeTrialStatusDto>> =
        Response.success(
            ApiResponse(
                success = true,
                data = com.example.network.model.FreeTrialStatusDto(
                    eligible = false,
                    reasonCode = "ACTIVE_MEMBERSHIP"
                )
            )
        )

    override suspend fun startFreeTrial(
        bearerToken: String
    ): Response<ApiResponse<com.example.network.model.FreeTrialStatusDto>> =
        Response.success(
            ApiResponse(
                success = true,
                data = com.example.network.model.FreeTrialStatusDto(
                    eligible = false,
                    reasonCode = "ACTIVE_MEMBERSHIP"
                )
            )
        )

    override suspend fun createPaymentOrder(
            bearerToken: String,
            request: CreateOrderRequest
        ): Response<ApiResponse<CreateOrderResponseDto>> =
            Response.success(ApiResponse(success = false))

        override suspend fun updateProfile(
            bearerToken: String,
            request: UpdateProfileRequest
        ): Response<ApiResponse<UserProfileDto>> =
            Response.success(ApiResponse(success = true, data = UserProfileDto(id = "usr_001", email = "test@example.com", accountStatus = "ACTIVE")))

        override suspend fun getPaymentStatus(
            bearerToken: String,
            orderId: String
        ): Response<ApiResponse<PaymentStatusDto>> =
            Response.success(ApiResponse(success = false))

        override suspend fun submitUtr(
            bearerToken: String,
            orderId: String,
            request: SubmitUtrRequestDto
        ): Response<ApiResponse<PaymentStatusDto>> =
            Response.success(ApiResponse(success = true, data = PaymentStatusDto(orderId = orderId, status = "PENDING", amountRupees = 79.0, isMembershipApplied = false)))
    }
}
