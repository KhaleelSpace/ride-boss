package com.example.model

enum class PaymentState {
    SELECT_PLAN,
    STARTING_PAYMENT,
    OPENING_PHONEPE_UPI,
    PAYMENT_PROCESSING,
    PAYMENT_PENDING,
    PAYMENT_SUCCESSFUL,
    PAYMENT_FAILED,
    PAYMENT_CANCELLED
}

enum class TransactionStatus(val displayName: String) {
    SUCCESSFUL("Successful"),
    SUCCESS("Successful"),
    APPROVED("Approved"),
    PENDING("Pending"),
    PENDING_VERIFICATION("Pending Verification"),
    FAILED("Failed"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled"),
    REFUNDED("Refunded"),
    EXPIRED("Expired")
}

data class PaymentTransaction(
    val id: String,
    val orderId: String,
    val planId: String,
    val planName: String,
    val amountInRupees: Int,
    val durationDays: Int,
    val paymentMethod: String = "UPI QR / Intent",
    val providerReference: String = "BHARATPE2U0J0T1J8G45363@unitype",
    val transactionId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long = timestamp + 300000L, // 5 minutes (300 seconds)
    val upiQrString: String? = null,
    val status: TransactionStatus = TransactionStatus.PENDING,
    val failureReason: String? = null
)
