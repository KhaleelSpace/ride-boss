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
import com.example.network.NetworkClient
import com.example.network.SessionManager
import com.example.network.model.CreateOrderRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

interface PaymentService {
    val currentPaymentState: Flow<PaymentState>
    val currentTransaction: Flow<PaymentTransaction?>
    val paymentHistory: Flow<List<PaymentTransaction>>

    suspend fun createPaymentOrder(plan: MembershipPlan): Result<PaymentTransaction>
    suspend fun initiatePhonePeUpiPayment(transaction: PaymentTransaction, context: Context? = null)
    suspend fun submitUtr(orderId: String, utr: String): Result<PaymentTransaction>
    suspend fun verifyPaymentStatus(orderId: String): Result<PaymentTransaction>
    suspend fun pollPaymentStatusUntilResolved(orderId: String, maxAttempts: Int = 10): Result<PaymentTransaction>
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

    companion object {
        const val PHONEPE_MERCHANT_REF = "BHARATPE2U0J0T1J8G45363@unitype"
    }

    private val _paymentState = MutableStateFlow(PaymentState.SELECT_PLAN)
    override val currentPaymentState: Flow<PaymentState> = _paymentState.asStateFlow()

    private val _currentTransaction = MutableStateFlow<PaymentTransaction?>(null)
    override val currentTransaction: Flow<PaymentTransaction?> = _currentTransaction.asStateFlow()

    private val paymentOrderCreationMutex = Mutex()

    override val paymentHistory: Flow<List<PaymentTransaction>> = paymentHistoryDao.getAllPayments().map { entities ->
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

    override suspend fun createPaymentOrder(plan: MembershipPlan): Result<PaymentTransaction> =
        withContext(Dispatchers.IO) {
            paymentOrderCreationMutex.withLock {
                val now = System.currentTimeMillis()
                val existing = _currentTransaction.value

                // If the same plan already has a live server-created order, reuse it.
                // This also collapses overlapping UI requests into one backend order.
                if (
                    existing != null &&
                    existing.planId == plan.id &&
                    existing.status == TransactionStatus.PENDING &&
                    existing.expiresAt > now
                ) {
                    return@withLock Result.success(existing)
                }

                _paymentState.value = PaymentState.STARTING_PAYMENT
                _currentTransaction.value = null

                try {
                    val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Please sign in before creating a payment order.")

                    val response = apiService.createPaymentOrder(
                        "Bearer $token",
                        CreateOrderRequest(planId = plan.id)
                    )
                    val body = response.body()
                    val data = body?.data

                    if (!response.isSuccessful || body?.success != true || data == null) {
                        throw IllegalStateException(
                            "Could not create a secure payment order. Please try again."
                        )
                    }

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

                    val createdAt = System.currentTimeMillis()
                    val transaction = PaymentTransaction(
                        id = UUID.randomUUID().toString(),
                        orderId = data.orderId,
                        planId = plan.id,
                        planName = data.planName,
                        amountInRupees = data.amountRupees.toInt(),
                        durationDays = data.durationDays,
                        paymentMethod = data.provider,
                        providerReference = serverUpiId,
                        transactionId = null,
                        timestamp = createdAt,
                        expiresAt = createdAt + 300_000L,
                        upiQrString = serverQr,
                        status = TransactionStatus.PENDING
                    )

                    _currentTransaction.value = transaction
                    paymentHistoryDao.insertPayment(
                        PaymentRecordEntity(
                            id = transaction.id,
                            orderId = transaction.orderId,
                            planId = transaction.planId,
                            planName = transaction.planName,
                            amountInRupees = transaction.amountInRupees,
                            durationDays = transaction.durationDays,
                            paymentMethod = transaction.paymentMethod,
                            providerReference = transaction.providerReference,
                            transactionId = transaction.transactionId,
                            timestamp = transaction.timestamp,
                            status = transaction.status.name
                        )
                    )

                    Result.success(transaction)
                } catch (e: Exception) {
                    _paymentState.value = PaymentState.PAYMENT_FAILED
                    Result.failure(e)
                }
            }
        }

    override suspend fun initiatePhonePeUpiPayment(transaction: PaymentTransaction, context: Context?) {
        _paymentState.value = PaymentState.OPENING_PHONEPE_UPI

        authRepository.setPaymentPending(transaction.planId, transaction.planName)

        if (context != null) {
            try {
                // Construct standard UPI Intent uri to BHARATPE2U0J0T1J8G45363@unitype
                val upiUri = Uri.parse(
                    "upi://pay?pa=BHARATPE2U0J0T1J8G45363@unitype&pn=RideBoss&mc=5411&tid=${transaction.orderId}&tr=${transaction.orderId}&am=${transaction.amountInRupees}.00&cu=INR&tn=RideBossMembership"
                )
                val intent = Intent(Intent.ACTION_VIEW, upiUri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                }
            } catch (_: Exception) {
                // Intent fallback handled gracefully in UI
            }
        }

        _paymentState.value = PaymentState.PAYMENT_PENDING
    }

    override suspend fun submitUtr(orderId: String, utr: String): Result<PaymentTransaction> {
        val current = _currentTransaction.value ?: return Result.failure(IllegalStateException("No active transaction"))
        return withContext(Dispatchers.IO) {
            try {
                val token = sessionManager.getAccessToken()
                if (!token.isNullOrBlank()) {
                    apiService.submitUtr("Bearer $token", orderId, com.example.network.model.SubmitUtrRequestDto(utr))
                }
                val updated = current.copy(
                    transactionId = utr,
                    status = TransactionStatus.PENDING
                )
                _currentTransaction.value = updated
                paymentHistoryDao.updatePayment(
                    PaymentRecordEntity(
                        id = updated.id,
                        orderId = updated.orderId,
                        planId = updated.planId,
                        planName = updated.planName,
                        amountInRupees = updated.amountInRupees,
                        durationDays = updated.durationDays,
                        paymentMethod = updated.paymentMethod,
                        providerReference = updated.providerReference,
                        transactionId = utr,
                        timestamp = updated.timestamp,
                        status = updated.status.name
                    )
                )
                _paymentState.value = PaymentState.PAYMENT_PENDING
                Result.success(updated)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    override suspend fun verifyPaymentStatus(orderId: String): Result<PaymentTransaction> {
        _paymentState.value = PaymentState.PAYMENT_PROCESSING
        val current = _currentTransaction.value
        if (current == null || current.orderId != orderId) {
            _paymentState.value = PaymentState.PAYMENT_FAILED
            return Result.failure(IllegalStateException("No matching payment order found for $orderId"))
        }

        return withContext(Dispatchers.IO) {
            try {
                val token = sessionManager.getAccessToken()
                if (token.isNullOrBlank()) {
                    _paymentState.value = PaymentState.PAYMENT_PENDING
                    return@withContext Result.success(current)
                }

                val response = apiService.getPaymentStatus("Bearer $token", orderId)

                if (response.isSuccessful && response.body()?.success == true) {
                    val statusDto = response.body()!!.data!!

                    val isSuccess = (statusDto.status == "COMPLETED" || statusDto.status == "SUCCESS" || statusDto.status == "APPROVED") && (statusDto.isMembershipApplied || statusDto.status == "APPROVED" || statusDto.status == "SUCCESS")
                    val isFailed = statusDto.status == "FAILED"

                    val updatedStatus = when {
                        isSuccess -> TransactionStatus.SUCCESSFUL
                        isFailed -> TransactionStatus.FAILED
                        else -> TransactionStatus.PENDING
                    }

                    val updatedTransaction = current.copy(
                        status = updatedStatus,
                        failureReason = if (isFailed) "Payment declined by payment gateway" else null
                    )
                    _currentTransaction.value = updatedTransaction

                    paymentHistoryDao.updatePayment(
                        PaymentRecordEntity(
                            id = updatedTransaction.id,
                            orderId = updatedTransaction.orderId,
                            planId = updatedTransaction.planId,
                            planName = updatedTransaction.planName,
                            amountInRupees = updatedTransaction.amountInRupees,
                            durationDays = updatedTransaction.durationDays,
                            paymentMethod = updatedTransaction.paymentMethod,
                            providerReference = updatedTransaction.providerReference,
                            transactionId = updatedTransaction.transactionId,
                            timestamp = updatedTransaction.timestamp,
                            status = updatedTransaction.status.name
                        )
                    )

                    if (isSuccess) {
                        // Authoritative activation: refresh full profile from server
                        authRepository.refreshProfile()
                        _paymentState.value = PaymentState.PAYMENT_SUCCESSFUL
                    } else if (isFailed) {
                        _paymentState.value = PaymentState.PAYMENT_FAILED
                    } else {
                        _paymentState.value = PaymentState.PAYMENT_PENDING
                    }

                    Result.success(updatedTransaction)
                } else {
                    _paymentState.value = PaymentState.PAYMENT_PENDING
                    Result.success(current)
                }
            } catch (e: Exception) {
                _paymentState.value = PaymentState.PAYMENT_PENDING
                Result.success(current)
            }
        }
    }

    override suspend fun refreshPaymentHistory(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val token = sessionManager.getAccessToken()
                ?: return@withContext Result.failure(IllegalStateException("Please sign in to view payment history."))

            val response = NetworkClient.getPaymentHistoryApi(sessionManager)
                .getPaymentHistory("Bearer $token")
            val body = response.body()
            val items = body?.data

            if (!response.isSuccessful || body?.success != true || items == null) {
                return@withContext Result.failure(IllegalStateException("Could not refresh payment history."))
            }

            val records = items.map { item ->
                val status = runCatching { TransactionStatus.valueOf(item.status) }
                    .getOrDefault(TransactionStatus.PENDING)

                PaymentRecordEntity(
                    id = item.orderId,
                    orderId = item.orderId,
                    planId = item.planId ?: "server_plan",
                    planName = item.planName,
                    amountInRupees = item.amountRupees.toInt(),
                    durationDays = item.durationDays,
                    paymentMethod = item.provider,
                    providerReference = item.upiIdUsed ?: PHONEPE_MERCHANT_REF,
                    transactionId = item.utr ?: item.providerTransactionId,
                    timestamp = item.createdAtEpochMs ?: System.currentTimeMillis(),
                    status = status.name,
                    failureReason = item.rejectionReason
                )
            }

            paymentHistoryDao.replaceAllPayments(records)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun pollPaymentStatusUntilResolved(orderId: String, maxAttempts: Int): Result<PaymentTransaction> {
        var attempts = 0
        while (attempts < maxAttempts) {
            attempts++
            val result = verifyPaymentStatus(orderId)
            val current = _currentTransaction.value
            if (current?.status == TransactionStatus.SUCCESS || 
                current?.status == TransactionStatus.SUCCESSFUL || 
                current?.status == TransactionStatus.APPROVED || 
                current?.status == TransactionStatus.FAILED) {
                return result
            }
            delay(2500)
        }
        return Result.success(_currentTransaction.value ?: throw IllegalStateException("Order not found"))
    }

    fun markPaymentPending() {
        _paymentState.value = PaymentState.PAYMENT_PENDING
    }

    fun markPaymentFailed(reason: String = "Payment transaction was declined or timed out.") {
        val current = _currentTransaction.value
        if (current != null) {
            val failed = current.copy(status = TransactionStatus.FAILED, failureReason = reason)
            _currentTransaction.value = failed
        }
        _paymentState.value = PaymentState.PAYMENT_FAILED
    }

    override fun markPaymentExpired(orderId: String) {
        val current = _currentTransaction.value
        if (current != null && current.orderId == orderId) {
            val expired = current.copy(
                status = TransactionStatus.EXPIRED,
                failureReason = "Payment QR code expired after 5:00 minutes"
            )
            _currentTransaction.value = expired
        }
    }

    override fun resetPaymentState() {
        _paymentState.value = PaymentState.SELECT_PLAN
        _currentTransaction.value = null
    }
}
