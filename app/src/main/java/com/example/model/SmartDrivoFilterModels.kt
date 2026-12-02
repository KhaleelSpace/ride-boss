package com.example.model

import com.squareup.moshi.JsonClass

/**
 * One independent SmartDrivo-style KM Earnings set.
 * Each enabled set uses AND across its three thresholds; enabled sets use OR.
 */
@JsonClass(generateAdapter = true)
data class KmEarningsSet(
    val id: String,
    val enabled: Boolean = false,
    val maxPickupKm: Float? = null,
    val minDropKm: Float? = null,
    val minRupeesPerDropKm: Float? = null
) {
    fun isValid(): Boolean =
        id.isNotBlank() &&
            maxPickupKm?.let { it.isFinite() && it >= 0f } == true &&
            minDropKm?.let { it.isFinite() && it >= 0f } == true &&
            minRupeesPerDropKm?.let { it.isFinite() && it >= 0f } == true
}

enum class ExclusiveSmartFilterMode {
    STANDARD,
    FARE_MATCH,
    DISTANCE_MATCH,
    KM_EARNINGS,
    MINIMUM_HOURLY
}
