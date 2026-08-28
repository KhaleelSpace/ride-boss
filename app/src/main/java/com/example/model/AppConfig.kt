package com.example.model

/**
 * Dynamic application configuration that will be synchronized with the
 * Phase 2 Ride Boss Backend and Web Admin Panel.
 */
data class AppConfig(
    val telegramSupportHandle: String = "@RideBossSupport",
    val supportEmail: String = "support@rideboss.app",
    val developerContact: String = "admin@rideboss.app",
    val phonePeMerchantDisplayRef: String = "kkhaleel@slc",
    val upiId: String = "kkhaleel@slc",
    val paymentMode: String = "UPI_MANUAL",
    val paymentDisplayName: String = "Ride Boss Membership",
    val paymentInstructions: String = "Pay using any UPI app (GPay, PhonePe, Paytm, BHIM) to kkhaleel@slc and enter your UTR / Transaction ID for admin activation.",
    val backendBaseUrl: String = "https://api.rideboss.app",
    val isServerPaymentVerificationEnabled: Boolean = true,
    val showPreviewNotice: Boolean = true
)
