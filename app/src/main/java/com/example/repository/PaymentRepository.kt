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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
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
    suspend fun syncPaymentHistory(): Result<Unit>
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

    override val paymentHistory: Flow<List<PaymentTransaction>> = paymentHistoryDao.getAllPayments().map { rows -> rows.map(::toDomain) }

    override suspend fun createPaymentOrder(plan: MembershipPlan): Result<PaymentTransaction> = withContext(Dispatchers.IO) {
        _paymentState.value = PaymentState.STARTING_PAYMENT
        _currentTransaction.value = null
        try {
            val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Please sign in before creating a payment order.")
            val response = apiService.createPaymentOrder("Bearer $token", CreateOrderRequest(plan.id))
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                throw IllegalStateException(body?.error?.message ?: "Could not create a secure payment order. Please try again.")
            }
            val dto = body.data
            if (dto.orderId.isBlank() || dto.planName.isBlank() || dto.durationDays <= 0 || dto.amountRupees <= 0.0 || dto.provider.isBlank()) {
                throw IllegalStateException("Server returned an invalid payment order.")
            }
            val paymentUri = dto.upiQrString?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Server payment order did not include a valid UPI payment request.")
            val providerRef = dto.upiId?.takeIf { it.isNotBlank() } ?: dto.merchantDisplayRef?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Server payment order did not include a UPI merchant reference.")
            val now = System.currentTimeMillis()
            val transaction = PaymentTransaction(
                id = UUID.randomUUID().toString(), orderId = dto.orderId, planId = plan.id,
                planName = dto.planName, amountInRupees = dto.amountRupees.toInt(), durationDays = dto.durationDays,
                paymentMethod = dto.provider, providerReference = providerRef, timestamp = now,
                expiresAt = now + 300_000L, upiQrString = paymentUri, status = TransactionStatus.PENDING
            )
            _currentTransaction.value = transaction
            upsert(transaction)
            Result.success(transaction)
        } catch (e: Exception) {
            _paymentState.value = PaymentState.PAYMENT_FAILED
            Result.failure(e)
        }
    }

    override suspend fun initiatePhonePeUpiPayment(transaction: PaymentTransaction, context: Context?) {
        val uri = transaction.upiQrString?.takeIf { it.isNotBlank() } ?: return
        _paymentState.value = PaymentState.OPENING_PHONEPE_UPI
        if (context != null) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            if (intent.resolveActivity(context.packageManager) != null) context.startActivity(intent)
        }
        _paymentState.value = PaymentState.PAYMENT_PENDING
    }

    override suspend fun submitUtr(orderId: String, utr: String): Result<PaymentTransaction> = withContext(Dispatchers.IO) {
        val current = _currentTransaction.value?.takeIf { it.orderId == orderId }
            ?: return@withContext Result.failure(IllegalStateException("No active server payment order."))
        val clean = utr.trim()
        if (clean.length !in 4..40) return@withContext Result.failure(IllegalArgumentException("Please enter a valid UPI Reference / UTR / Transaction ID (4 to 40 characters)"))
        try {
            val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Please sign in before submitting a UTR.")
            val response = apiService.submitUtr("Bearer $token", orderId, SubmitUtrRequestDto(clean))
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                throw IllegalStateException(body?.error?.message ?: "UTR submission was rejected by the server.")
            }
            val updated = applyStatus(current, body.data).copy(transactionId = body.data.utr ?: clean)
            _currentTransaction.value = updated
            upsert(updated)
            _paymentState.value = when (updated.status) {
                TransactionStatus.FAILED, TransactionStatus.REJECTED -> PaymentState.PAYMENT_FAILED
                else -> PaymentState.PAYMENT_PENDING
            }
            Result.success(updated)
        } catch (e: Exception) { Result.failure(e) }
    }

    override suspend fun verifyPaymentStatus(orderId: String): Result<PaymentTransaction> = withContext(Dispatchers.IO) {
        _paymentState.value = PaymentState.PAYMENT_PROCESSING
        val current = _currentTransaction.value?.takeIf { it.orderId == orderId }
            ?: return@withContext Result.failure(IllegalStateException("No matching server payment order found.")).also { _paymentState.value = PaymentState.PAYMENT_FAILED }
        try {
            val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Please sign in to check payment status.")
            val response = apiService.getPaymentStatus("Bearer $token", orderId)
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                throw IllegalStateException(body?.error?.message ?: "Payment status check failed.")
            }
            val updated = applyStatus(current, body.data)
            _currentTransaction.value = updated
            upsert(updated)
            when (updated.status) {
                TransactionStatus.SUCCESSFUL -> {
                    val sync = authRepository.syncLiveMembership()
                    if (sync.isFailure) throw IllegalStateException("Payment was approved, but membership sync failed. Please check again.", sync.exceptionOrNull())
                    _paymentState.value = PaymentState.PAYMENT_SUCCESSFUL
                }
                TransactionStatus.FAILED, TransactionStatus.REJECTED -> _paymentState.value = PaymentState.PAYMENT_FAILED
                else -> _paymentState.value = PaymentState.PAYMENT_PENDING
            }
            Result.success(updated)
        } catch (e: Exception) {
            _paymentState.value = PaymentState.PAYMENT_FAILED
            Result.failure(e)
        }
    }

    override suspend fun pollPaymentStatusUntilResolved(orderId: String, maxAttempts: Int): Result<PaymentTransaction> {
        var last: Result<PaymentTransaction>? = null
        repeat(maxAttempts) {
            last = verifyPaymentStatus(orderId)
            if (last!!.isFailure || last!!.getOrNull()?.status in setOf(TransactionStatus.SUCCESSFUL, TransactionStatus.FAILED, TransactionStatus.REJECTED)) return last!!
            delay(2500)
        }
        return last ?: Result.failure(IllegalStateException("Payment status unavailable."))
    }

    override suspend fun syncPaymentHistory(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val token = sessionManager.getAccessToken()?.takeIf { it.isNotBlank() } ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
            val response = apiService.getPaymentHistory("Bearer $token")
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) throw IllegalStateException(body?.error?.message ?: "Payment history sync failed.")
            body.data.forEach { dto ->
                val existing = paymentHistoryDao.getPaymentByOrderId(dto.orderId)
                val transaction = fromHistory(dto, existing)
                upsert(transaction)
            }
            Result.success(Unit)
        } catch (e: Exception) { Result.failure(e) }
    }

    private fun applyStatus(current: PaymentTransaction, dto: PaymentStatusDto): PaymentTransaction {
        val status = dto.status.uppercase(Locale.US)
        val successful = status in setOf("SUCCESS", "COMPLETED", "APPROVED") && dto.isMembershipApplied
        val failed = status in setOf("FAILED", "REJECTED")
        return current.copy(
            transactionId = dto.utr ?: current.transactionId,
            status = when { successful -> TransactionStatus.SUCCESSFUL; failed -> if (status == "REJECTED") TransactionStatus.REJECTED else TransactionStatus.FAILED; else -> TransactionStatus.PENDING },
            failureReason = if (failed) dto.rejectionReason ?: "Payment was rejected." else null
        )
    }

    private fun fromHistory(dto: PaymentHistoryDto, existing: PaymentRecordEntity?): PaymentTransaction {
        val status = dto.status.uppercase(Locale.US)
        val mapped = when {
            status in setOf("SUCCESS", "COMPLETED", "APPROVED") && dto.isMembershipApplied -> TransactionStatus.SUCCESSFUL
            status == "REJECTED" -> TransactionStatus.REJECTED
            status == "FAILED" -> TransactionStatus.FAILED
            else -> TransactionStatus.PENDING
        }
        return PaymentTransaction(
            id = existing?.id ?: UUID.randomUUID().toString(), orderId = dto.orderId,
            planId = dto.planId ?: existing?.planId.orEmpty(), planName = dto.planName,
            amountInRupees = dto.amountRupees.toInt(), durationDays = dto.durationDays,
            paymentMethod = dto.provider ?: existing?.paymentMethod ?: "UPI_MANUAL",
            providerReference = dto.upiIdUsed ?: existing?.providerReference.orEmpty(),
            transactionId = dto.utr ?: dto.providerTransactionId, timestamp = parseTime(dto.createdAt) ?: existing?.timestamp ?: System.currentTimeMillis(),
            status = mapped, failureReason = if (mapped in setOf(TransactionStatus.FAILED, TransactionStatus.REJECTED)) dto.rejectionReason else null
        )
    }

    private fun toDomain(e: PaymentRecordEntity) = PaymentTransaction(e.id,e.orderId,e.planId,e.planName,e.amountInRupees,e.durationDays,e.paymentMethod,e.providerReference,e.transactionId,e.timestamp,status=runCatching { TransactionStatus.valueOf(e.status) }.getOrDefault(TransactionStatus.PENDING),failureReason=e.failureReason)
    private suspend fun upsert(t: PaymentTransaction) {
        val row = PaymentRecordEntity(t.id,t.orderId,t.planId,t.planName,t.amountInRupees,t.durationDays,t.paymentMethod,t.providerReference,t.transactionId,t.timestamp,t.status.name,t.failureReason)
        if (paymentHistoryDao.getPaymentByOrderId(t.orderId) == null) paymentHistoryDao.insertPayment(row) else paymentHistoryDao.updatePayment(row)
    }
    private fun parseTime(value: String?): Long? { if (value.isNullOrBlank()) return null; return runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone=TimeZone.getTimeZone("UTC") }.parse(value)?.time }.getOrNull() }
    override fun markPaymentExpired(orderId: String) { _currentTransaction.value?.takeIf { it.orderId==orderId }?.let { _currentTransaction.value=it.copy(status=TransactionStatus.EXPIRED,failureReason="Payment QR code expired after 5:00 minutes") } }
    override fun resetPaymentState() { _paymentState.value=PaymentState.SELECT_PLAN; _currentTransaction.value=null }
}
