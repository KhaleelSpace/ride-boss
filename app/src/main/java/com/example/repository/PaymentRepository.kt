package com.example.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.database.PaymentHistoryDao
import com.example.database.PaymentRecordEntity
import com.example.model.MembershipPlan
import com.example.model.PaymentState
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import com.example.network.RideBossApi
import com.example.network.SessionManager
import com.example.network.model.CreateOrderRequest
import com.example.network.model.PaymentHistoryDto
import com.example.network.model.PaymentStatusDto
import com.example.network.model.SubmitUtrRequestDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.Response
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

internal fun authoritativePaymentStatus(status: String, isMembershipApplied: Boolean): TransactionStatus {
    val normalized = status.uppercase(Locale.US)
    return when {
        normalized in setOf("SUCCESS", "COMPLETED", "APPROVED") && isMembershipApplied ->
            TransactionStatus.SUCCESSFUL
        normalized == "REJECTED" -> TransactionStatus.REJECTED
        normalized == "FAILED" -> TransactionStatus.FAILED
        normalized == "CANCELLED" -> TransactionStatus.CANCELLED
        normalized == "EXPIRED" -> TransactionStatus.EXPIRED
        else -> TransactionStatus.PENDING
    }
}

interface PaymentService {
    val currentPaymentState: Flow<PaymentState>
    val currentTransaction: Flow<PaymentTransaction?>
    val paymentHistory: Flow<List<PaymentTransaction>>

    suspend fun createPaymentOrder(
        plan: MembershipPlan,
        idempotencyKey: String = UUID.randomUUID().toString(),
        shouldPublish: () -> Boolean = { true }
    ): Result<PaymentTransaction>

    suspend fun initiatePhonePeUpiPayment(
        transaction: PaymentTransaction,
        context: Context? = null
    )

    suspend fun submitUtr(orderId: String, utr: String): Result<PaymentTransaction>
    suspend fun verifyPaymentStatus(orderId: String): Result<PaymentTransaction>
    suspend fun pollPaymentStatusUntilResolved(
        orderId: String,
        maxAttempts: Int = 10
    ): Result<PaymentTransaction>

    suspend fun refreshPaymentHistory(): Result<Unit>
    fun markPaymentExpired(orderId: String)
    fun resetPaymentState()
}

class PhonePePaymentRepository(
    private val paymentHistoryDao: PaymentHistoryDao,
    private val authRepository: AuthRepository,
    private val sessionManager: SessionManager,
    private val apiService: RideBossApi
) : PaymentService {

    private val _paymentState = MutableStateFlow(PaymentState.SELECT_PLAN)
    override val currentPaymentState: Flow<PaymentState> = _paymentState.asStateFlow()

    private val _currentTransaction = MutableStateFlow<PaymentTransaction?>(null)
    override val currentTransaction: Flow<PaymentTransaction?> = _currentTransaction.asStateFlow()

    private val historyRefreshMutex = Mutex()

    override val paymentHistory: Flow<List<PaymentTransaction>> =
        paymentHistoryDao.getAllPayments()
            .onStart { refreshPaymentHistory() }
            .map { entities ->
                entities.map { entity ->
                    val status = try {
                        TransactionStatus.valueOf(entity.status)
                    } catch (_: Exception) {
                        TransactionStatus.PENDING
                    }
                    PaymentTransaction(
                        id = entity.id,
                        orderId = entity.orderId,
                        planId = entity.planId,
                        planName = entity.planName,
                        amountInRupees = entity.amountInRupees,
                        durationDays = entity.durationDays,
                        paymentMethod = entity.paymentMethod,
                        providerReference = entity.providerReference,
                        transactionId = entity.transactionId,
                        timestamp = entity.timestamp,
                        status = status,
                        failureReason = entity.failureReason
                    )
                }
            }

    override suspend fun createPaymentOrder(
        plan: MembershipPlan,
        idempotencyKey: String,
        shouldPublish: () -> Boolean
    ): Result<PaymentTransaction> {
        if (shouldPublish()) {
            _paymentState.value = PaymentState.STARTING_PAYMENT
            _currentTransaction.value = null
        }

        return withContext(Dispatchers.IO) {
            try {
                val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Please sign in before creating a payment order.")

                val plansResponse = apiService.getMembershipPlans()
                val plansBody = plansResponse.body()
                val serverPlans = plansBody?.data
                if (!plansResponse.isSuccessful || plansBody?.success != true || serverPlans.isNullOrEmpty()) {
                    throw IllegalStateException(
                        serverErrorMessage(
                            plansResponse,
                            "Membership plans are temporarily unavailable. Please retry."
                        )
                    )
                }

                val serverPlan = serverPlans.firstOrNull { it.id == plan.id }
                    ?: serverPlans.singleOrNull {
                        it.durationDays == plan.durationDays &&
                            it.priceRupees.toInt() == plan.priceInRupees
                    }
                    ?: throw IllegalStateException(
                        "Membership plans are temporarily unavailable. Please retry."
                    )

                val response = apiService.createPaymentOrder(
                    "Bearer $token",
                    CreateOrderRequest(
                        planId = serverPlan.id,
                        idempotencyKey = idempotencyKey
                    )
                )
                val body = response.body()
                if (!response.isSuccessful || body?.success != true || body.data == null) {
                    throw IllegalStateException(
                        serverErrorMessage(
                            response,
                            "Could not create a secure payment order. Please try again."
                        )
                    )
                }

                val data = body.data
                if (data.orderId.isBlank()) {
                    throw IllegalStateException("Server returned an invalid payment order.")
                }
                if (data.planName.isBlank() || data.durationDays <= 0 || data.amountRupees <= 0) {
                    throw IllegalStateException("Server returned invalid membership details.")
                }
                if (data.provider.isBlank()) {
                    throw IllegalStateException("Server returned an invalid payment provider.")
                }

                val serverQr = data.upiQrString?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException(
                        "Server payment order did not include a valid UPI payment request."
                    )
                val serverUpiId = try {
                    Uri.parse(serverQr).getQueryParameter("pa")?.trim()?.takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                } ?: throw IllegalStateException(
                    "Server payment order did not include a valid UPI merchant."
                )

                val now = System.currentTimeMillis()
                val transaction = PaymentTransaction(
                    id = UUID.randomUUID().toString(),
                    orderId = data.orderId,
                    planId = serverPlan.id,
                    planName = data.planName,
                    amountInRupees = data.amountRupees.toInt(),
                    durationDays = data.durationDays,
                    paymentMethod = data.provider,
                    providerReference = serverUpiId,
                    transactionId = null,
                    timestamp = now,
                    expiresAt = now + 300_000L,
                    upiQrString = serverQr,
                    status = TransactionStatus.PENDING
                )

                // A stale request may still have created a real server order. Keep it in history,
                // but never let that stale response replace the currently selected checkout.
                saveTransaction(transaction)
                if (shouldPublish()) {
                    _currentTransaction.value = transaction
                }
                Result.success(transaction)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (shouldPublish()) {
                    _paymentState.value = PaymentState.PAYMENT_FAILED
                }
                Result.failure(e)
            }
        }
    }

    override suspend fun initiatePhonePeUpiPayment(
        transaction: PaymentTransaction,
        context: Context?
    ) {
        val serverUpiUri = transaction.upiQrString?.takeIf { it.isNotBlank() }
        if (serverUpiUri == null) {
            _paymentState.value = PaymentState.PAYMENT_FAILED
            return
        }

        _paymentState.value = PaymentState.OPENING_PHONEPE_UPI
        if (context != null) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(serverUpiUri)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                }
            } catch (_: Exception) {
                // Returning from or failing to open a UPI app never means payment success.
            }
        }
        _paymentState.value = PaymentState.PAYMENT_PENDING
    }

    override suspend fun submitUtr(orderId: String, utr: String): Result<PaymentTransaction> {
        val current = _currentTransaction.value?.takeIf { it.orderId == orderId }
            ?: return Result.failure(IllegalStateException("No active server payment order."))
        val cleanUtr = utr.trim()
        if (cleanUtr.length !in 4..40) {
            return Result.failure(
                IllegalArgumentException(
                    "Please enter a valid UPI Reference / UTR / Transaction ID (4 to 40 characters)"
                )
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Please sign in before submitting a UTR.")
                val response = apiService.submitUtr(
                    "Bearer $token",
                    orderId,
                    SubmitUtrRequestDto(cleanUtr)
                )
                val body = response.body()
                if (!response.isSuccessful || body?.success != true || body.data == null) {
                    throw IllegalStateException(
                        serverErrorMessage(response, "UTR submission was rejected by the server.")
                    )
                }

                val statusDto = body.data
                val updated = applyServerStatus(current, statusDto).copy(
                    transactionId = statusDto.utr?.takeIf { it.isNotBlank() } ?: cleanUtr
                )
                _currentTransaction.value = updated
                saveTransaction(updated)

                when (updated.status) {
                    TransactionStatus.SUCCESSFUL -> {
                        val membershipSync = authRepository.syncLiveMembership()
                        if (membershipSync.isFailure) {
                            _paymentState.value = PaymentState.PAYMENT_PROCESSING
                            return@withContext Result.failure(
                                IllegalStateException(
                                    "Payment was approved, but membership sync failed. Please check again."
                                )
                            )
                        }
                        _paymentState.value = PaymentState.PAYMENT_SUCCESSFUL
                    }
                    TransactionStatus.FAILED,
                    TransactionStatus.REJECTED -> {
                        _paymentState.value = PaymentState.PAYMENT_FAILED
                        return@withContext Result.failure(
                            IllegalStateException(updated.failureReason ?: "Payment was rejected.")
                        )
                    }
                    else -> _paymentState.value = PaymentState.PAYMENT_PENDING
                }

                Result.success(updated)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    override suspend fun verifyPaymentStatus(orderId: String): Result<PaymentTransaction> {
        _paymentState.value = PaymentState.PAYMENT_PROCESSING
        val current = _currentTransaction.value
        if (current == null || current.orderId != orderId) {
            return Result.failure(
                IllegalStateException("No matching server payment order found.")
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Please sign in to check payment status.")
                val response = apiService.getPaymentStatus("Bearer $token", orderId)
                val body = response.body()
                if (!response.isSuccessful || body?.success != true || body.data == null) {
                    throw IllegalStateException(
                        serverErrorMessage(response, "Payment status check failed.")
                    )
                }

                val updated = applyServerStatus(current, body.data)
                _currentTransaction.value = updated
                saveTransaction(updated)

                when (updated.status) {
                    TransactionStatus.SUCCESSFUL -> {
                        val membershipSync = authRepository.syncLiveMembership()
                        if (membershipSync.isFailure) {
                            _paymentState.value = PaymentState.PAYMENT_PROCESSING
                            return@withContext Result.failure(
                                IllegalStateException(
                                    "Payment was approved, but membership sync failed. Please check again."
                                )
                            )
                        }
                        _paymentState.value = PaymentState.PAYMENT_SUCCESSFUL
                    }
                    TransactionStatus.FAILED,
                    TransactionStatus.REJECTED -> _paymentState.value = PaymentState.PAYMENT_FAILED
                    else -> _paymentState.value = PaymentState.PAYMENT_PENDING
                }

                Result.success(updated)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    override suspend fun pollPaymentStatusUntilResolved(
        orderId: String,
        maxAttempts: Int
    ): Result<PaymentTransaction> {
        var lastResult: Result<PaymentTransaction>? = null
        repeat(maxAttempts) {
            val result = verifyPaymentStatus(orderId)
            lastResult = result
            if (result.isFailure) return result

            val transaction = result.getOrNull()
            if (transaction?.status == TransactionStatus.SUCCESSFUL ||
                transaction?.status == TransactionStatus.FAILED ||
                transaction?.status == TransactionStatus.REJECTED
            ) {
                return result
            }
            delay(2500L)
        }
        return lastResult ?: Result.failure(
            IllegalStateException("Payment status unavailable.")
        )
    }

    fun markPaymentPending() {
        _paymentState.value = PaymentState.PAYMENT_PENDING
    }

    fun markPaymentFailed(
        reason: String = "Payment transaction was declined or timed out."
    ) {
        val current = _currentTransaction.value
        if (current != null) {
            _currentTransaction.value = current.copy(
                status = TransactionStatus.FAILED,
                failureReason = reason
            )
        }
        _paymentState.value = PaymentState.PAYMENT_FAILED
    }

    override fun markPaymentExpired(orderId: String) {
        val current = _currentTransaction.value
        if (current != null && current.orderId == orderId) {
            _currentTransaction.value = current.copy(
                status = TransactionStatus.EXPIRED,
                failureReason = "QR session ended after 5:00 minutes"
            )
        }
    }

    override fun resetPaymentState() {
        _paymentState.value = PaymentState.SELECT_PLAN
        _currentTransaction.value = null
    }

    override suspend fun refreshPaymentHistory(): Result<Unit> {
        if (!historyRefreshMutex.tryLock()) {
            return Result.success(Unit)
        }
        return try {
            syncPaymentHistoryFromServer()
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            // Existing Room data is deliberately preserved when the server is unavailable.
            Result.failure(e)
        } finally {
            historyRefreshMutex.unlock()
        }
    }

    private suspend fun syncPaymentHistoryFromServer() {
        withContext(Dispatchers.IO) {
            val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                ?: return@withContext
            val response = apiService.getPaymentHistory("Bearer $token")
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                throw IllegalStateException("Payment history refresh failed.")
            }

            body.data.forEach { serverPayment ->
                val existing = paymentHistoryDao.getPaymentByOrderId(serverPayment.orderId)
                saveTransaction(historyToTransaction(serverPayment, existing))
            }
        }
    }

    private fun historyToTransaction(
        payment: PaymentHistoryDto,
        existing: PaymentRecordEntity?
    ): PaymentTransaction {
        val transactionStatus = authoritativePaymentStatus(
            payment.status,
            payment.isMembershipApplied
        )

        return PaymentTransaction(
            id = existing?.id ?: UUID.randomUUID().toString(),
            orderId = payment.orderId,
            planId = payment.planId ?: existing?.planId ?: "",
            planName = payment.planName,
            amountInRupees = payment.amountRupees.toInt(),
            durationDays = payment.durationDays,
            paymentMethod = payment.provider ?: existing?.paymentMethod ?: "UPI_MANUAL",
            providerReference = payment.upiIdUsed ?: existing?.providerReference ?: "",
            transactionId = payment.utr ?: payment.providerTransactionId ?: existing?.transactionId,
            timestamp = parseServerTimestamp(payment.createdAt)
                ?: existing?.timestamp
                ?: System.currentTimeMillis(),
            status = transactionStatus,
            failureReason = if (
                transactionStatus == TransactionStatus.FAILED ||
                transactionStatus == TransactionStatus.REJECTED
            ) {
                payment.rejectionReason
            } else {
                null
            }
        )
    }

    private fun applyServerStatus(
        base: PaymentTransaction,
        statusDto: PaymentStatusDto
    ): PaymentTransaction {
        val status = authoritativePaymentStatus(
            statusDto.status,
            statusDto.isMembershipApplied
        )

        return base.copy(
            transactionId = statusDto.utr?.takeIf { it.isNotBlank() } ?: base.transactionId,
            status = status,
            failureReason = if (
                status == TransactionStatus.FAILED || status == TransactionStatus.REJECTED
            ) {
                statusDto.rejectionReason ?: "Payment was rejected."
            } else {
                null
            }
        )
    }

    private suspend fun saveTransaction(transaction: PaymentTransaction) {
        val existing = paymentHistoryDao.getPaymentByOrderId(transaction.orderId)
        val record = PaymentRecordEntity(
            id = existing?.id ?: transaction.id,
            orderId = transaction.orderId,
            planId = transaction.planId,
            planName = transaction.planName,
            amountInRupees = transaction.amountInRupees,
            durationDays = transaction.durationDays,
            paymentMethod = transaction.paymentMethod,
            providerReference = transaction.providerReference,
            transactionId = transaction.transactionId,
            timestamp = transaction.timestamp,
            status = transaction.status.name,
            failureReason = transaction.failureReason
        )
        paymentHistoryDao.upsertPayment(record)
    }

    private fun serverErrorMessage(response: Response<*>, fallback: String): String {
        val rawBody = try {
            response.errorBody()?.string()
        } catch (_: Exception) {
            null
        }
        if (rawBody.isNullOrBlank()) return fallback

        return try {
            val root = JSONObject(rawBody)
            val message = root.optJSONObject("error")?.optString("message")?.trim()
            if (!message.isNullOrBlank()) message else fallback
        } catch (_: Exception) {
            fallback
        }
    }

    private fun parseServerTimestamp(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX"
        )
        for (pattern in patterns) {
            try {
                val formatter = SimpleDateFormat(pattern, Locale.US)
                formatter.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = formatter.parse(value)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try the next ISO timestamp pattern.
            }
        }
        return null
    }
}
