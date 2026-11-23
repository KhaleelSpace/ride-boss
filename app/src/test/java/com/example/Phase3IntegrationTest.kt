package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.PaymentHistoryDao
import com.example.database.RideBossDatabase
import com.example.model.AccountStatus
import com.example.model.DEFAULT_MEMBERSHIP_PLANS
import com.example.model.MembershipPlan
import com.example.model.MembershipStatus
import com.example.model.PaymentState
import com.example.model.TransactionStatus
import com.example.model.UserProfile
import com.example.network.RideBossApi
import com.example.network.SessionManager
import com.example.network.model.ApiResponse
import com.example.network.model.AppConfigDto
import com.example.network.model.AuthResponseDto
import com.example.network.model.DeviceDto
import com.example.network.model.GoogleLoginRequest
import com.example.network.model.MembershipDto
import com.example.network.model.PaymentStatusDto
import com.example.network.model.PlanDto
import com.example.network.model.UserDto
import com.example.network.model.UserProfileDto
import com.example.repository.AppConfigRepository
import com.example.repository.AuthState
import com.example.repository.AuthRepository
import com.example.repository.PhonePePaymentRepository
import com.example.repository.PlanRepository
import com.example.rules.AccessManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.SQLiteMode
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@Config(sdk = [36])
class Phase3IntegrationTest {

    private lateinit var context: Context
    private lateinit var sessionManager: SessionManager
    private lateinit var db: RideBossDatabase
    private lateinit var paymentHistoryDao: PaymentHistoryDao

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sessionManager = SessionManager(context)
        sessionManager.clearSession()

        db = Room.inMemoryDatabaseBuilder(context, RideBossDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        paymentHistoryDao = db.paymentHistoryDao()
    }

    @After
    fun tearDown() {
        db.close()
        sessionManager.clearSession()
    }

    @Test
    fun `session manager persists installation uuid and tokens`() {
        val uuid1 = sessionManager.getInstallationUuid()
        assertNotNull(uuid1)
        assertTrue(uuid1.isNotBlank())

        val uuid2 = sessionManager.getInstallationUuid()
        assertEquals("Installation UUID must be stable across invocations", uuid1, uuid2)

        assertFalse(sessionManager.isLoggedIn())
        sessionManager.saveTokens("mock_access_token", "mock_refresh_token", "user_123", "driver@rideboss.app")

        assertTrue(sessionManager.isLoggedIn())
        assertEquals("mock_access_token", sessionManager.getAccessToken())
        assertEquals("mock_refresh_token", sessionManager.getRefreshToken())
        assertEquals("user_123", sessionManager.getUserId())

        sessionManager.clearSession()
        assertFalse(sessionManager.isLoggedIn())
        assertNull(sessionManager.getAccessToken())
    }

    @Test
    fun `plan repository fetches and maps remote plans correctly`() = runBlocking {
        val mockApi = object : MockRideBossApi() {
            override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> {
                val plans = listOf(
                    PlanDto(id = "p1", name = "3 Days", priceRupees = 79.0, pricePaise = 7900, durationDays = 3, displayOrder = 1),
                    PlanDto(id = "p2", name = "15 Days", priceRupees = 199.0, pricePaise = 19900, durationDays = 15, displayOrder = 2),
                    PlanDto(id = "p3", name = "30 Days", priceRupees = 349.0, pricePaise = 34900, durationDays = 30, displayOrder = 3)
                )
                return Response.success(ApiResponse(success = true, data = plans))
            }
        }

        val planRepo = PlanRepository(mockApi)
        val result = planRepo.fetchPlansFromBackend()

        assertTrue(result.isSuccess)
        val plans = planRepo.plans.first()
        assertEquals(3, plans.size)
        assertEquals("3 Days", plans[0].name)
        assertEquals(79, plans[0].priceInRupees)
        assertEquals(15, plans[1].durationDays)
        assertTrue(plans[1].isPopular)
    }

    @Test
    fun `checkout resolves fallback plan id to authoritative server plan id`() = runBlocking {
        val serverPlanId = "7b9d8b52-1234-4e8c-9abc-1234567890ab"
        val mockApi = object : MockRideBossApi() {
            override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> {
                return Response.success(
                    ApiResponse(
                        success = true,
                        data = listOf(
                            PlanDto(
                                id = serverPlanId,
                                name = "15 Days Access",
                                priceRupees = 199.0,
                                pricePaise = 19900,
                                durationDays = 15,
                                displayOrder = 2
                            )
                        )
                    )
                )
            }
        }

        val planRepo = PlanRepository(mockApi)
        val fallbackPlan = DEFAULT_MEMBERSHIP_PLANS[1]
        assertEquals("plan_15_days", fallbackPlan.id)

        val resolved = planRepo.resolvePlanForCheckout(fallbackPlan)

        assertTrue(resolved.isSuccess)
        assertEquals(serverPlanId, resolved.getOrNull()?.id)
        assertEquals(15, resolved.getOrNull()?.durationDays)
        assertEquals(199, resolved.getOrNull()?.priceInRupees)
    }

    @Test
    fun `auth repository handles successful login and server device binding`() = runBlocking {
        val mockApi = object : MockRideBossApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                val authDto = AuthResponseDto(
                    accessToken = "jwt_access_123",
                    refreshToken = "jwt_refresh_123",
                    expiresIn = 3600,
                    user = UserDto(
                        id = "usr_001",
                        name = "Suresh Driver",
                        email = "suresh@rideboss.app",
                        accountStatus = "ACTIVE"
                    ),
                    device = DeviceDto(
                        installationUuid = request.installationUuid,
                        deviceModel = request.deviceModel,
                        status = "AUTHORIZED"
                    ),
                    membership = MembershipDto(
                        status = "ACTIVE",
                        startDate = "2026-08-27T00:00:00.000Z",
                        expiryDate = "2026-09-27T00:00:00.000Z",
                        isActive = true,
                        daysRemaining = 31
                    )
                )
                return Response.success(ApiResponse(success = true, data = authDto))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "valid_test_token")

        assertTrue(result.isSuccess)
        val user = result.getOrNull()!!
        assertEquals("Suresh Driver", user.displayName)
        assertEquals("suresh@rideboss.app", user.email)
        assertEquals(AccountStatus.ACTIVE, user.accountStatus)
        assertEquals(MembershipStatus.ACTIVE, user.membershipStatus)
        assertTrue(user.isDeviceAuthorized)
        assertEquals("jwt_access_123", sessionManager.getAccessToken())
        assertTrue(sessionManager.isLoggedIn())

        val state = authRepo.authState.first()
        assertTrue(state is AuthState.LoggedIn)
    }

    @Test
    fun `auth repository handles 403 device unauthorized state`() = runBlocking {
        val mockApi = object : MockRideBossApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                val errorBody = "{\"success\":false,\"error\":{\"code\":\"DEVICE_NOT_AUTHORIZED\",\"message\":\"Account is bound to another device\",\"details\":{\"supportHandle\":\"@RideBossSupport\"}}}"
                return Response.error(403, errorBody.toResponseBody("application/json".toMediaType()))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "token_other_device")

        assertTrue(result.isFailure)
        assertFalse(sessionManager.isLoggedIn())

        val state = authRepo.authState.first()
        assertTrue(state is AuthState.DeviceUnauthorized)
        val devState = state as AuthState.DeviceUnauthorized
        assertEquals(
            "This device is not authorized for this Ride Boss account. Please contact Ride Boss support if you believe this is an error.",
            devState.message
        )
    }

    @Test
    fun `auth repository handles 403 DEVICE_MISMATCH state from reinstall`() = runBlocking {
        val mockApi = object : MockRideBossApi() {
            override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> {
                val errorBody = "{\"success\":false,\"error\":{\"code\":\"DEVICE_MISMATCH\",\"message\":\"Mismatch with registered device\",\"details\":{\"supportHandle\":\"@RideBossSupport\"}}}"
                return Response.error(403, errorBody.toResponseBody("application/json".toMediaType()))
            }
        }

        val authRepo = AuthRepository(sessionManager, mockApi)
        val result = authRepo.signInWithGoogle(context, "token_reinstalled_device")

        assertTrue(result.isFailure)
        assertFalse(sessionManager.isLoggedIn())

        val state = authRepo.authState.first()
        assertTrue(state is AuthState.DeviceUnauthorized)
        val devState = state as AuthState.DeviceUnauthorized
        assertEquals(
            "This device is not authorized for this Ride Boss account. Please contact Ride Boss support if you believe this is an error.",
            devState.message
        )
    }

    @Test
    fun `payment repository creates order and verifies authoritative status`() = runBlocking {
        val mockApi = object : MockRideBossApi() {
            override suspend fun createPaymentOrder(
                bearerToken: String,
                request: com.example.network.model.CreateOrderRequest
            ): Response<ApiResponse<com.example.network.model.CreateOrderResponseDto>> {
                val orderDto = com.example.network.model.CreateOrderResponseDto(
                    orderId = "RB_ORD_1001",
                    amountPaise = 19900,
                    amountRupees = 199.0,
                    planName = "15 Days Access",
                    durationDays = 15,
                    upiQrString = "upi://pay?pa=rideboss-test@upi&pn=Ride%20Boss%20Test&am=199.0&cu=INR&tn=RideBoss-Test-RB_ORD_1001",
                    phonePeConfigured = true
                )
                return Response.success(ApiResponse(success = true, data = orderDto))
            }

            override suspend fun getPaymentStatus(
                bearerToken: String,
                orderId: String
            ): Response<ApiResponse<PaymentStatusDto>> {
                val statusDto = PaymentStatusDto(
                    orderId = orderId,
                    status = "COMPLETED",
                    amountRupees = 199.0,
                    isMembershipApplied = true,
                    membership = MembershipDto(
                        status = "ACTIVE",
                        startDate = "2026-08-27T00:00:00.000Z",
                        expiryDate = "2026-09-11T00:00:00.000Z",
                        isActive = true,
                        daysRemaining = 15
                    )
                )
                return Response.success(ApiResponse(success = true, data = statusDto))
            }
        }

        sessionManager.saveTokens("valid_token", "valid_refresh")
        val authRepo = AuthRepository(sessionManager, mockApi)
        val paymentRepo = PhonePePaymentRepository(paymentHistoryDao, authRepo, sessionManager, mockApi)

        val plan = DEFAULT_MEMBERSHIP_PLANS[1] // 15 Days
        val orderResult = paymentRepo.createPaymentOrder(plan)
        assertTrue(orderResult.isSuccess)
        val txn = orderResult.getOrNull()!!
        assertEquals("RB_ORD_1001", txn.orderId)
        assertEquals(199, txn.amountInRupees)

        // Verify status
        val verifyResult = paymentRepo.verifyPaymentStatus("RB_ORD_1001")
        assertTrue(verifyResult.isSuccess)
        val verifiedTxn = verifyResult.getOrNull()!!
        assertEquals(TransactionStatus.SUCCESSFUL, verifiedTxn.status)
        assertEquals(PaymentState.PAYMENT_SUCCESSFUL, paymentRepo.currentPaymentState.first())

        // Check local database
        val allPayments = paymentRepo.paymentHistory.first()
        assertEquals(1, allPayments.size)
        assertEquals("RB_ORD_1001", allPayments[0].orderId)
        assertEquals(TransactionStatus.SUCCESSFUL, allPayments[0].status)
    }

    @Test
    fun `duplicate payment order requests reuse one server order`() = runBlocking {
        var createCalls = 0
        val mockApi = object : MockRideBossApi() {
            override suspend fun createPaymentOrder(
                bearerToken: String,
                request: com.example.network.model.CreateOrderRequest
            ): Response<ApiResponse<com.example.network.model.CreateOrderResponseDto>> {
                createCalls += 1
                kotlinx.coroutines.delay(50)
                return Response.success(
                    ApiResponse(
                        success = true,
                        data = com.example.network.model.CreateOrderResponseDto(
                            orderId = "RB_ORD_SINGLE",
                            amountPaise = 19900,
                            amountRupees = 199.0,
                            planName = "15 Days Access",
                            durationDays = 15,
                            upiQrString = "upi://pay?pa=rideboss-test@upi&pn=Ride%20Boss%20Test&am=199.0&cu=INR&tn=RideBoss-Test-RB_ORD_SINGLE",
                            phonePeConfigured = false
                        )
                    )
                )
            }
        }

        sessionManager.saveTokens("valid_token", "valid_refresh")
        val authRepo = AuthRepository(sessionManager, mockApi)
        val paymentRepo = PhonePePaymentRepository(paymentHistoryDao, authRepo, sessionManager, mockApi)
        val plan = DEFAULT_MEMBERSHIP_PLANS[1]

        val results = coroutineScope {
            listOf(
                async { paymentRepo.createPaymentOrder(plan) },
                async { paymentRepo.createPaymentOrder(plan) }
            ).awaitAll()
        }

        assertEquals(1, createCalls)
        assertTrue(results.all { it.isSuccess })
        assertEquals("RB_ORD_SINGLE", results[0].getOrNull()?.orderId)
        assertEquals("RB_ORD_SINGLE", results[1].getOrNull()?.orderId)
        assertEquals(1, paymentRepo.paymentHistory.first().size)
    }

    @Test
    fun `access manager allows premium features only when user membership is active`() {
        val userActive = UserProfile(
            userId = "1",
            displayName = "Active Driver",
            email = "driver@rideboss.app",
            accountStatus = AccountStatus.ACTIVE,
            membershipStatus = MembershipStatus.ACTIVE,
            expiryDate = System.currentTimeMillis() + 86400000,
            isAuthenticated = true,
            isDeviceAuthorized = true
        )
        assertTrue(AccessManager.isPremiumAccessAllowed(userActive))

        val userExpired = userActive.copy(
            accountStatus = AccountStatus.EXPIRED,
            membershipStatus = MembershipStatus.EXPIRED,
            expiryDate = System.currentTimeMillis() - 1000
        )
        assertFalse(AccessManager.isPremiumAccessAllowed(userExpired))
        assertTrue(AccessManager.getAccessDenialReason(userExpired).contains("expired"))

        val userLocked = userActive.copy(
            accountStatus = AccountStatus.LOCKED
        )
        assertFalse(AccessManager.isPremiumAccessAllowed(userLocked))
        assertTrue(AccessManager.getAccessDenialReason(userLocked).contains("locked"))
    }
}

// Open base mock implementation for RideBossApi in unit tests
open class MockRideBossApi : RideBossApi {
    override suspend fun getAppConfig(): Response<ApiResponse<AppConfigDto>> =
        Response.success(ApiResponse(success = true, data = AppConfigDto()))

    override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> =
        Response.success(ApiResponse(success = true, data = emptyList()))

    override suspend fun getAnnouncements(): Response<ApiResponse<List<com.example.network.model.AnnouncementDto>>> =
        Response.success(ApiResponse(success = true, data = emptyList()))

    override suspend fun authenticateWithGoogle(request: GoogleLoginRequest): Response<ApiResponse<AuthResponseDto>> =
        Response.success(ApiResponse(success = false))

    override suspend fun refreshToken(request: com.example.network.model.RefreshTokenRequest): Response<ApiResponse<com.example.network.model.RefreshResponseDto>> =
        Response.success(ApiResponse(success = false))

    override suspend fun logout(bearerToken: String): Response<ApiResponse<Unit>> =
        Response.success(ApiResponse(success = true))

    override suspend fun getUserProfile(bearerToken: String): Response<ApiResponse<UserProfileDto>> =
        Response.success(ApiResponse(success = false))

    override suspend fun getLiveMembership(bearerToken: String): Response<ApiResponse<com.example.network.model.LiveMembershipDto>> =
        Response.success(ApiResponse(success = true, data = com.example.network.model.LiveMembershipDto(status = "ACTIVE", isActive = true, isLifetime = false, remainingDays = 30, remainingHours = 720, isDeviceAuthorized = true)))

    override suspend fun getMembership(bearerToken: String): Response<ApiResponse<com.example.network.model.LiveMembershipDto>> =
        Response.success(ApiResponse(success = true, data = com.example.network.model.LiveMembershipDto(status = "ACTIVE", isActive = true, isLifetime = false, remainingDays = 30, remainingHours = 720, isDeviceAuthorized = true)))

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
        request: com.example.network.model.CreateOrderRequest
    ): Response<ApiResponse<com.example.network.model.CreateOrderResponseDto>> =
        Response.success(ApiResponse(success = false))

    override suspend fun updateProfile(
        bearerToken: String,
        request: com.example.network.model.UpdateProfileRequest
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
        request: com.example.network.model.SubmitUtrRequestDto
    ): Response<ApiResponse<PaymentStatusDto>> =
        Response.success(ApiResponse(success = true, data = PaymentStatusDto(orderId = orderId, status = "PENDING", amountRupees = 79.0, isMembershipApplied = false)))
}
