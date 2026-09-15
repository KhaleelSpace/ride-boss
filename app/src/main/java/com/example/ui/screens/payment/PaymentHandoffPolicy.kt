package com.example.ui.screens.payment

import com.example.model.MembershipPlan
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

internal const val STAGING_PAYMENT_DISABLED_MESSAGE =
    "Payments are disabled in this test environment. No payment is required."

internal const val PAYMENT_DETAILS_UNAVAILABLE_MESSAGE =
    "Payment details are currently unavailable. Please go back and try again later."

internal enum class PaymentHandoffState {
    NO_CHECKOUT,
    PAYABLE,
    EXPIRED,
    STAGING_DISABLED,
    UNAVAILABLE
}

internal data class PaymentHandoffDecision(
    val state: PaymentHandoffState,
    val paymentUri: String? = null,
    val payeeUpiId: String? = null
) {
    val canRenderQr: Boolean
        get() = state == PaymentHandoffState.PAYABLE && paymentUri != null

    val canLaunchExternalIntent: Boolean
        get() = state == PaymentHandoffState.PAYABLE && paymentUri != null

    val hasPaymentDetailsForManualVerification: Boolean
        get() = state == PaymentHandoffState.PAYABLE || state == PaymentHandoffState.EXPIRED
}

internal fun selectedPaymentCheckout(
    plan: MembershipPlan?,
    transaction: PaymentTransaction?
): PaymentTransaction? = transaction?.takeIf { plan == null || it.planId == plan.id }

internal fun paymentHandoffDecision(
    checkout: PaymentTransaction?,
    isStaging: Boolean,
    sessionExpired: Boolean
): PaymentHandoffDecision {
    if (checkout == null) {
        return PaymentHandoffDecision(PaymentHandoffState.NO_CHECKOUT)
    }

    // PR #5 staging intentionally has external payment handoff disabled. Never
    // expose a synthetic/manual destination or an external UPI action there.
    if (isStaging) {
        return PaymentHandoffDecision(PaymentHandoffState.STAGING_DISABLED)
    }

    val validated = validateUpiPaymentUri(checkout.upiQrString)
        ?: return PaymentHandoffDecision(PaymentHandoffState.UNAVAILABLE)

    val expired = sessionExpired || checkout.status == TransactionStatus.EXPIRED
    return PaymentHandoffDecision(
        state = if (expired) PaymentHandoffState.EXPIRED else PaymentHandoffState.PAYABLE,
        paymentUri = validated.uri,
        payeeUpiId = validated.payeeUpiId
    )
}

/**
 * This is the final guard used by the UI's external-intent launch path. It
 * re-checks real time so a button composed immediately before expiry cannot
 * launch an expired checkout session.
 */
internal fun paymentIntentUriForLaunch(
    checkout: PaymentTransaction?,
    isStaging: Boolean,
    nowMillis: Long
): String? {
    if (checkout == null) return null
    val expiredNow = checkout.status == TransactionStatus.EXPIRED ||
        paymentMillisRemaining(checkout.expiresAt, nowMillis) <= 0L
    val decision = paymentHandoffDecision(checkout, isStaging, expiredNow)
    return decision.paymentUri?.takeIf { decision.canLaunchExternalIntent }
}

private data class ValidUpiPaymentUri(
    val uri: String,
    val payeeUpiId: String
)

private fun validateUpiPaymentUri(raw: String?): ValidUpiPaymentUri? {
    val normalized = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (normalized.any { it.isWhitespace() }) return null

    val parsed = try {
        URI(normalized)
    } catch (_: Exception) {
        return null
    }

    if (!parsed.scheme.equals("upi", ignoreCase = true) ||
        !parsed.host.equals("pay", ignoreCase = true)
    ) {
        return null
    }

    val rawQuery = parsed.rawQuery?.takeIf { it.isNotBlank() } ?: return null
    val payee = rawQuery
        .split('&')
        .asSequence()
        .mapNotNull { part ->
            val separator = part.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            val key = decodeQueryPart(part.substring(0, separator)) ?: return@mapNotNull null
            if (!key.equals("pa", ignoreCase = true)) return@mapNotNull null
            decodeQueryPart(part.substring(separator + 1))
        }
        .firstOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }
        ?: return null

    return ValidUpiPaymentUri(uri = normalized, payeeUpiId = payee)
}

private fun decodeQueryPart(value: String): String? = try {
    URLDecoder.decode(value, StandardCharsets.UTF_8.name())
} catch (_: Exception) {
    null
}
