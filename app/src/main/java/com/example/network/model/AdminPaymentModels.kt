package com.example.network.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class PaymentAdminAccessDto(
    @Json(name = "adminId") val adminId: String,
    @Json(name = "name") val name: String,
    @Json(name = "role") val role: String,
    @Json(name = "displayRole") val displayRole: String,
    @Json(name = "canReviewPayments") val canReviewPayments: Boolean = false,
    @Json(name = "canApprovePayments") val canApprovePayments: Boolean = false,
    @Json(name = "canRejectPayments") val canRejectPayments: Boolean = false,
    @Json(name = "authSurface") val authSurface: String? = null
)

@JsonClass(generateAdapter = true)
data class AdminPaymentUserDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "email") val email: String
)

@JsonClass(generateAdapter = true)
data class AdminPaymentVerifiedByDto(
    @Json(name = "name") val name: String,
    @Json(name = "role") val role: String,
    @Json(name = "displayRole") val displayRole: String,
    @Json(name = "verifiedAt") val verifiedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class AdminPaymentDto(
    @Json(name = "id") val id: String,
    @Json(name = "orderId") val orderId: String,
    @Json(name = "user") val user: AdminPaymentUserDto? = null,
    @Json(name = "planName") val planName: String,
    @Json(name = "amountRupees") val amountRupees: Double,
    @Json(name = "amountPaise") val amountPaise: Long,
    @Json(name = "currency") val currency: String = "INR",
    @Json(name = "provider") val provider: String? = null,
    @Json(name = "providerTransactionId") val providerTransactionId: String? = null,
    @Json(name = "utr") val utr: String? = null,
    @Json(name = "verifiedReference") val verifiedReference: String? = null,
    @Json(name = "recipientUpiId") val recipientUpiId: String? = null,
    @Json(name = "expectedPaymentNote") val expectedPaymentNote: String? = null,
    @Json(name = "status") val status: String,
    @Json(name = "rejectionReason") val rejectionReason: String? = null,
    @Json(name = "isMembershipApplied") val isMembershipApplied: Boolean = false,
    @Json(name = "createdAt") val createdAt: String,
    @Json(name = "verifiedAt") val verifiedAt: String? = null,
    @Json(name = "verifiedBy") val verifiedBy: AdminPaymentVerifiedByDto? = null
) {
    val displayReference: String
        get() = verifiedReference?.takeIf { it.isNotBlank() }
            ?: utr?.takeIf { it.isNotBlank() }
            ?: "—"
}

@JsonClass(generateAdapter = true)
data class AdminPaymentPageDto(
    @Json(name = "total") val total: Int = 0,
    @Json(name = "page") val page: Int = 1,
    @Json(name = "limit") val limit: Int = 20,
    @Json(name = "totalPages") val totalPages: Int = 1,
    @Json(name = "payments") val payments: List<AdminPaymentDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PaymentReconciliationDto(
    @Json(name = "orderId") val orderId: String,
    @Json(name = "amountPaise") val amountPaise: Long,
    @Json(name = "amountRupees") val amountRupees: Double,
    @Json(name = "currency") val currency: String,
    @Json(name = "recipient") val recipient: String,
    @Json(name = "claimedReference") val claimedReference: String? = null,
    @Json(name = "verifiedReference") val verifiedReference: String? = null,
    @Json(name = "expectedPaymentNote") val expectedPaymentNote: String,
    @Json(name = "planName") val planName: String,
    @Json(name = "durationDays") val durationDays: Int,
    @Json(name = "provider") val provider: String,
    @Json(name = "status") val status: String,
    @Json(name = "isMembershipApplied") val isMembershipApplied: Boolean,
    @Json(name = "createdAt") val createdAt: String,
    @Json(name = "user") val user: AdminPaymentUserDto,
    @Json(name = "instructions") val instructions: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ManualPaymentApprovalRequestDto(
    @Json(name = "verifiedReference") val verifiedReference: String,
    @Json(name = "merchantRecordConfirmed") val merchantRecordConfirmed: Boolean,
    @Json(name = "verificationSource") val verificationSource: String
)

@JsonClass(generateAdapter = true)
data class ManualPaymentRejectRequestDto(
    @Json(name = "reasonCode") val reasonCode: String
)

enum class AdminPaymentTab(val apiStatus: String, val label: String) {
    PENDING("PENDING", "Pending"),
    APPROVED("SUCCESS", "Approved"),
    REJECTED("FAILED", "Rejected")
}

enum class VerificationSourcePreset(val apiValue: String, val label: String) {
    MERCHANT_HISTORY("MERCHANT_TRANSACTION_HISTORY", "Merchant transaction history"),
    BANK_RECORD("BANK_TRANSACTION_RECORD", "Bank transaction record")
}

enum class RejectReasonPreset(val apiValue: String, val label: String) {
    PAYMENT_NOT_FOUND("PAYMENT_NOT_FOUND", "Payment not found"),
    REFERENCE_MISMATCH("REFERENCE_MISMATCH", "Reference mismatch"),
    AMOUNT_MISMATCH("AMOUNT_MISMATCH", "Amount mismatch"),
    RECIPIENT_MISMATCH("RECIPIENT_MISMATCH", "Wrong recipient"),
    DUPLICATE_PAYMENT("DUPLICATE_PAYMENT", "Payment already used"),
    VERIFICATION_FAILED("VERIFICATION_FAILED", "Receiving record not verified")
}
