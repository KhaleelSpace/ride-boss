package com.example.network.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class PaymentHistoryDto(
    @Json(name = "orderId") val orderId: String,
    @Json(name = "planId") val planId: String? = null,
    @Json(name = "planName") val planName: String,
    @Json(name = "durationDays") val durationDays: Int,
    @Json(name = "amountRupees") val amountRupees: Double,
    @Json(name = "status") val status: String,
    @Json(name = "provider") val provider: String? = null,
    @Json(name = "providerTransactionId") val providerTransactionId: String? = null,
    @Json(name = "utr") val utr: String? = null,
    @Json(name = "upiIdUsed") val upiIdUsed: String? = null,
    @Json(name = "rejectionReason") val rejectionReason: String? = null,
    @Json(name = "isMembershipApplied") val isMembershipApplied: Boolean = false,
    @Json(name = "createdAt") val createdAt: String? = null
)
