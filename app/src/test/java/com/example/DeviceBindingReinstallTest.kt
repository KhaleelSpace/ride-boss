package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
import com.example.network.model.PaymentHistoryDto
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
@Config(sdk = [36])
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
    fun `different device fingerprint is blocked with DEVICE_MISMATCH`() = runBlocking {
        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                val errorBody = "{\"success\":false,\"error\":{\"code\":\"DEVICE_MISMATCH\",\"message\":\"This Ride Boss account is already bound to another device. Please contact support (@RideBossSupport) to perform a device reset.\",\"details\":{\"currentAuthorizedModel\":\"Pixel 8 Pro\"}}}"
                return Response.error(403, errorBody.toResponseBody("application/json".toMediaType()))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "token_different_phone")

        assertTrue(result.isFailure)
        assertFalse(sessionManager.isLoggedIn())

        val state = authRepo.authState.first()
        assertTrue(state is AuthState.DeviceUnauthorized)
        val devState = state as AuthState.DeviceUnauthorized
        assertEquals(
            "This account is already linked to another Ride Boss installation. Ask Admin to reset the device binding.",
            devState.message
        )
    }

    @Test
    fun `missing fingerprint does not bypass security and is rejected`() = runBlocking {
        val mockApi = object : MockDeviceBindingApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                val errorBody = "{\"success\":false,\"error\":{\"code\":\"DEVICE_MISMATCH\",\"message\":\"Account bound to another device. Missing or mismatched fingerprint.\",\"details\":{}}}"
                return Response.error(403, errorBody.toResponseBody("application/json".toMediaType()))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "token_missing_fingerprint")

        assertTrue(result.isFailure)
        assertFalse(sessionManager.isLoggedIn())

        val state = authRepo.authState.first()
        assertTrue(state is AuthState.DeviceUnauthorized)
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

        override suspend fun getPaymentHistory(
            bearerToken: String
        ): Response<ApiResponse<List<PaymentHistoryDto>>> =
            Response.success(ApiResponse(success = true, data = emptyList()))

        override suspend fun getPaymentAdminAccess(
            bearerToken: String
        ): Response<ApiResponse<com.example.network.model.PaymentAdminAccessDto>> =
            throw AssertionError("Unexpected getPaymentAdminAccess invocation in DeviceBindingReinstallTest")

        override suspend fun getAdminPayments(
            bearerToken: String,
            status: String,
            limit: Int
        ): Response<ApiResponse<com.example.network.model.AdminPaymentPageDto>> =
            throw AssertionError("Unexpected getAdminPayments invocation in DeviceBindingReinstallTest")

        override suspend fun getAdminPaymentReconciliation(
            bearerToken: String,
            orderId: String
        ): Response<ApiResponse<com.example.network.model.PaymentReconciliationDto>> =
            throw AssertionError("Unexpected getAdminPaymentReconciliation invocation in DeviceBindingReinstallTest")

        override suspend fun approveAdminPayment(
            bearerToken: String,
            orderId: String,
            request: com.example.network.model.ManualPaymentApprovalRequestDto
        ): Response<ApiResponse<Map<String, Any>>> =
            throw AssertionError("Unexpected approveAdminPayment invocation in DeviceBindingReinstallTest")

        override suspend fun rejectAdminPayment(
            bearerToken: String,
            orderId: String,
            request: com.example.network.model.ManualPaymentRejectRequestDto
        ): Response<ApiResponse<Map<String, Any>>> =
            throw AssertionError("Unexpected rejectAdminPayment invocation in DeviceBindingReinstallTest")
    }
}