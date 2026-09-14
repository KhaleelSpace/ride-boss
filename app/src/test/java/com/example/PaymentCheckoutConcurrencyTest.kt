package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.RideBossDatabase
import com.example.model.MembershipPlan
import com.example.model.PaymentState
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import com.example.network.SessionManager
import com.example.network.model.ApiResponse
import com.example.network.model.CreateOrderRequest
import com.example.network.model.CreateOrderResponseDto
import com.example.network.model.PaymentHistoryDto
import com.example.network.model.PlanDto
import com.example.payment.PaymentOrderRequestGate
import com.example.repository.AuthRepository
import com.example.repository.PhonePePaymentRepository
import com.example.repository.authoritativePaymentStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentCheckoutConcurrencyTest {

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
    fun `regenerate and auto ensure cannot create two concurrent requests`() {
        val gate = PaymentOrderRequestGate()
        gate.selectPlan("plan-a")

        val regenerate = gate.tryAcquire("plan-a")
        assertNotNull(regenerate)
        assertNull(gate.tryAcquire("plan-a", forceNewCheckout = true))

        assertTrue(gate.release(regenerate!!))
        assertNotNull(gate.tryAcquire("plan-a"))
    }

    @Test
    fun `rapid repeated requests are dropped rather than queued`() {
        val gate = PaymentOrderRequestGate()
        gate.selectPlan("plan-a")
        val first = gate.tryAcquire("plan-a")

        repeat(20) {
            assertNull(gate.tryAcquire("plan-a"))
        }

        assertTrue(gate.release(first!!))
        assertNotNull(gate.tryAcquire("plan-a"))
    }

    @Test
    fun `failure or cancellation release permits retry with the same idempotency key`() {
        val gate = PaymentOrderRequestGate()
        gate.selectPlan("plan-a")
        val failedAttempt = gate.tryAcquire("plan-a")!!
        assertTrue(gate.release(failedAttempt))
        assertFalse(gate.isInFlight())

        val retry = gate.tryAcquire("plan-a")
        assertNotNull(retry)
        assertEquals(failedAttempt.idempotencyKey, retry!!.idempotencyKey)
    }

    @Test
    fun `intentional new checkout rotates the idempotency key`() {
        val gate = PaymentOrderRequestGate()
        gate.selectPlan("plan-a")
        val first = gate.tryAcquire("plan-a")!!
        assertTrue(gate.release(first))

        val newCheckout = gate.tryAcquire("plan-a", forceNewCheckout = true)
        assertNotNull(newCheckout)
        assertNotEquals(first.idempotencyKey, newCheckout!!.idempotencyKey)
    }

    @Test
    fun `plan change makes old response stale and latest plan gets a new idempotency key`() {
        val gate = PaymentOrderRequestGate()
        gate.selectPlan("plan-a")
        val old = gate.tryAcquire("plan-a")!!

        gate.selectPlan("plan-b")
        assertFalse(gate.isCurrent(old))
        assertNull(gate.tryAcquire("plan-b"))

        assertTrue(gate.release(old))
        val latest = gate.tryAcquire("plan-b")
        assertNotNull(latest)
        assertTrue(gate.isCurrent(latest!!))
        assertNotEquals(old.idempotencyKey, latest.idempotencyKey)
    }

    @Test
    fun `stale successful server order is saved but cannot overwrite checkout`() = runBlocking {
        var submittedIdempotencyKey: String? = null
        val api = object : MockRideBossApi() {
            override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> =
                Response.success(
                    ApiResponse(
                        success = true,
                        data = listOf(
                            PlanDto(
                                id = "server-plan-a",
                                name = "15 Days",
                                priceRupees = 199.0,
                                pricePaise = 19900,
                                durationDays = 15,
                                displayOrder = 1
                            )
                        )
                    )
                )

            override suspend fun createPaymentOrder(
                bearerToken: String,
                request: CreateOrderRequest
            ): Response<ApiResponse<CreateOrderResponseDto>> {
                submittedIdempotencyKey = request.idempotencyKey
                return Response.success(
                    ApiResponse(
                        success = true,
                        data = CreateOrderResponseDto(
                            orderId = "RB_ORD_STALE_1",
                            amountPaise = 19900,
                            amountRupees = 199.0,
                            planName = "15 Days",
                            durationDays = 15,
                            provider = "UPI_MANUAL",
                            upiQrString = "upi://pay?pa=testmerchant&pn=RideBoss&am=199.00&cu=INR&tn=RB_ORD_STALE_1"
                        )
                    )
                )
            }
        }

        val repo = PhonePePaymentRepository(
            db.paymentHistoryDao(),
            AuthRepository(sessionManager, api),
            sessionManager,
            api
        )
        val selected = MembershipPlan(
            id = "server-plan-a",
            name = "15 Days",
            durationDays = 15,
            priceInRupees = 199
        )
        val key = "checkout-attempt-stale-0001"

        val result = repo.createPaymentOrder(selected, idempotencyKey = key) { false }
        assertTrue(result.isSuccess)
        assertEquals(key, submittedIdempotencyKey)
        assertNull(repo.currentTransaction.first())

        val records = db.paymentHistoryDao().getAllPayments().first()
        assertEquals(1, records.size)
        assertEquals("RB_ORD_STALE_1", records.single().orderId)
    }

    @Test
    fun `overlapping payment history refreshes are coalesced and preserve authoritative status`() = runBlocking {
        val calls = AtomicInteger(0)
        val api = object : MockRideBossApi() {
            override suspend fun getPaymentHistory(
                bearerToken: String
            ): Response<ApiResponse<List<PaymentHistoryDto>>> {
                calls.incrementAndGet()
                delay(100)
                return Response.success(
                    ApiResponse(
                        success = true,
                        data = listOf(
                            PaymentHistoryDto(
                                orderId = "ORDER_HISTORY_1",
                                planId = "server-plan",
                                planName = "3 Days",
                                durationDays = 3,
                                amountRupees = 79.0,
                                status = "SUCCESS",
                                provider = "UPI_MANUAL",
                                isMembershipApplied = false,
                                createdAt = "2026-09-14T00:00:00.000Z"
                            )
                        )
                    )
                )
            }
        }
        val repo = PhonePePaymentRepository(
            db.paymentHistoryDao(),
            AuthRepository(sessionManager, api),
            sessionManager,
            api
        )

        val first = async { repo.refreshPaymentHistory() }
        delay(10)
        val overlapping = async { repo.refreshPaymentHistory() }
        assertTrue(first.await().isSuccess)
        assertTrue(overlapping.await().isSuccess)
        assertEquals(1, calls.get())

        val row = db.paymentHistoryDao().getAllPayments().first().single()
        assertEquals(TransactionStatus.PENDING.name, row.status)
    }

    @Test
    fun `failed history refresh keeps existing local records`() = runBlocking {
        val seedApi = object : MockRideBossApi() {
            override suspend fun getMembershipPlans(): Response<ApiResponse<List<PlanDto>>> =
                Response.success(
                    ApiResponse(
                        success = true,
                        data = listOf(
                            PlanDto("plan", "3 Days", 79.0, 7900, 3, 1)
                        )
                    )
                )

            override suspend fun createPaymentOrder(
                bearerToken: String,
                request: CreateOrderRequest
            ): Response<ApiResponse<CreateOrderResponseDto>> =
                Response.success(
                    ApiResponse(
                        success = true,
                        data = CreateOrderResponseDto(
                            orderId = "KEEP_ME",
                            amountPaise = 7900,
                            amountRupees = 79.0,
                            planName = "3 Days",
                            durationDays = 3,
                            provider = "UPI_MANUAL",
                            upiQrString = "upi://pay?pa=testmerchant&pn=RideBoss&am=79.00&cu=INR&tn=KEEP_ME"
                        )
                    )
                )
        }
        val seedRepo = PhonePePaymentRepository(
            db.paymentHistoryDao(),
            AuthRepository(sessionManager, seedApi),
            sessionManager,
            seedApi
        )
        seedRepo.createPaymentOrder(
            MembershipPlan(
                id = "plan",
                name = "3 Days",
                durationDays = 3,
                priceInRupees = 79
            )
        )

        val failingApi = object : MockRideBossApi() {
            override suspend fun getPaymentHistory(
                bearerToken: String
            ): Response<ApiResponse<List<PaymentHistoryDto>>> {
                throw IllegalStateException("offline")
            }
        }
        val failingRepo = PhonePePaymentRepository(
            db.paymentHistoryDao(),
            AuthRepository(sessionManager, failingApi),
            sessionManager,
            failingApi
        )

        assertTrue(failingRepo.refreshPaymentHistory().isFailure)
        assertEquals("KEEP_ME", db.paymentHistoryDao().getAllPayments().first().single().orderId)
    }

    @Test
    fun `unpaid UPI app return remains pending and cannot imply membership success`() = runBlocking {
        val api = MockRideBossApi()
        val repo = PhonePePaymentRepository(
            db.paymentHistoryDao(),
            AuthRepository(sessionManager, api),
            sessionManager,
            api
        )
        val transaction = PaymentTransaction(
            id = "local",
            orderId = "ORDER_PENDING",
            planId = "plan",
            planName = "3 Days",
            amountInRupees = 79,
            durationDays = 3,
            providerReference = "testmerchant",
            upiQrString = "upi://pay?pa=testmerchant&am=79.00&cu=INR",
            status = TransactionStatus.PENDING
        )

        repo.initiatePhonePeUpiPayment(transaction, context = null)

        assertEquals(PaymentState.PAYMENT_PENDING, repo.currentPaymentState.first())
        assertEquals(TransactionStatus.PENDING, transaction.status)
        assertEquals(TransactionStatus.PENDING, authoritativePaymentStatus("SUCCESS", false))
        assertEquals(TransactionStatus.SUCCESSFUL, authoritativePaymentStatus("SUCCESS", true))
    }
}
