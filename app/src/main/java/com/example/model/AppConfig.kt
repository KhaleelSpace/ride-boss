package com.example.model

/**
 * Dynamic application configuration that will be synchronized with the
 * Phase 2 Ride Boss Backend and Web Admin Panel.
 */
data class AppConfig(
    val telegramSupportHandle: String = "@RideBossSupport",
    val supportEmail: String = "support@rideboss.app",
    val developerContact: String = "admin@rideboss.app",
    val phonePeMerchantDisplayRef: String = "BHARATPE2U0J0T1J8G45363@unitype",
    val upiId: String = "BHARATPE2U0J0T1J8G45363@unitype",
    val paymentMode: String = "UPI_MANUAL",
    val paymentDisplayName: String = "Ride Boss Membership",
    val paymentInstructions: String = "Pay using any UPI app (GPay, PhonePe, Paytm, BHIM) to BHARATPE2U0J0T1J8G45363@unitype and enter your UTR / Transaction ID for admin activation.",
    val backendBaseUrl: String = "https://ride-boss-backend.onrender.com/api/v1/",
    val isServerPaymentVerificationEnabled: Boolean = true,
    val showPreviewNotice: Boolean = true
)
