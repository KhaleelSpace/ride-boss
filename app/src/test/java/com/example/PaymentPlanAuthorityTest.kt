package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.DEFAULT_MEMBERSHIP_PLANS
import com.example.network.SessionManager
import com.example.network.model.ApiResponse
import com.example.network.model.CreateOrderRequest
import com.example.network.model.CreateOrderResponseDto
import com.example.network.model.PlanDto
import com.example.repository.AuthRepository
import com.example.repository.PhonePePaymentRepository
import com.example.repository.PlanRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaymentPlanAuthorityTest {

    private lateinit var context: Context
    private lateinit var sessionManager: SessionManager
    private lateinit var db: RideBossDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sessionManager = SessionManager(context)
        sessionManager.clearSession()
        sessionManager.saveTokens("test_access", "test_refresh")
        db = Room.inMemoryDatabaseBuilder(context, RideBossDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        sessionManager.clearSession()
    }

    @Test
    fun `local fallback plan is not authoritative before server refresh`() {
        val repository = PlanRepository(null)
        val fallback = DEFAULT_MEMBERSHIP_PLANS.first()

        assertFalse(repository.isAuthoritativePlan(fallback))
        assertNull(repository.resolveAuthoritativePlan(fallback))
    }

    @Test
    fun `backend plan id is used for create order`() = runBlocking {
        var submittedPlanId: String? = null
        val mockApi = object : MockRideBossApi() {
            override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> =
                Response.success(
                    ApiResponse(
                        success = true,
                        data = listOf(
                            PlanDto(
                                id = "server-plan-15",
                                name = "15 Days Access",
                                priceRupees = 199.0,
                                pricePaise = 19900,
                                durationDays = 15,
                                displayOrder = 2
                            )
                        )
                    )
                )

            override suspend fun createPaymentOrder(
                bearerToken: String,
                request: CreateOrderRequest
            ): Response<ApiResponse<CreateOrderResponseDto>> {
                submittedPlanId = request.planId
                return Response.success(
                    ApiResponse(
                        success = true,
                        data = CreateOrderResponseDto(
                            orderId = "RB_ORD_TEST_15",
                            amountPaise = 19900,
                            amountRupees = 199.0,
                            planName = "15 Days Access",
                            durationDays = 15,
                            provider = "UPI_MANUAL",
                            merchantDisplayRef = "testmerchant",
                            upiId = "testmerchant",
                            upiQrString = "upi://pay?pa=testmerchant&pn=RideBoss&am=199.00&cu=INR&tn=RB_ORD_TEST_15"
                        )
                    )
                )
            }
        }

        val authRepository = AuthRepository(sessionManager, mockApi)
        val paymentRepository = PhonePePaymentRepository(
            db.paymentHistoryDao(),
            authRepository,
            sessionManager,
            mockApi
        )

        val result = paymentRepository.createPaymentOrder(DEFAULT_MEMBERSHIP_PLANS[1])

        assertTrue(result.isSuccess)
        assertEquals("server-plan-15", submittedPlanId)
        assertEquals("server-plan-15", result.getOrNull()?.planId)
    }

    @Test
    fun `plan fetch failure blocks create order with retryable message`() = runBlocking {
        var createOrderCalled = false
        val mockApi = object : MockRideBossApi() {
            override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> =
                Response.success(ApiResponse(success = false, data = null))

            override suspend fun createPaymentOrder(
                bearerToken: String,
                request: CreateOrderRequest
            ): Response<ApiResponse<CreateOrderResponseDto>> {
                createOrderCalled = true
                return Response.success(ApiResponse(success = false, data = null))
            }
        }

        val authRepository = AuthRepository(sessionManager, mockApi)
        val paymentRepository = PhonePePaymentRepository(
            db.paymentHistoryDao(),
            authRepository,
            sessionManager,
            mockApi
        )

        val result = paymentRepository.createPaymentOrder(DEFAULT_MEMBERSHIP_PLANS.first())

        assertTrue(result.isFailure)
        assertFalse(createOrderCalled)
        assertEquals(
            "Membership plans are temporarily unavailable. Please retry.",
            result.exceptionOrNull()?.message
        )
    }

    @Test
    fun `failed payment back path returns to plans instead of endless creating state`() {
        val source = File("src/main/java/com/example/ui/navigation/RideBossNavGraph.kt").readText()
        val failedBlock = source
            .substringAfter("composable(Screen.PaymentFailed.route)")
            .substringBefore("composable(Screen.PaymentHistory.route)")

        assertTrue(failedBlock.contains("BackHandler"))
        assertTrue(failedBlock.contains("appViewModel.resetPayment()"))
        assertTrue(failedBlock.contains("Screen.Membership.route"))
    }
}
