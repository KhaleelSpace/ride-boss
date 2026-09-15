package com.example

import com.example.model.MembershipPlan
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import com.example.ui.screens.payment.PAYMENT_DETAILS_UNAVAILABLE_MESSAGE
import com.example.ui.screens.payment.PaymentHandoffState
import com.example.ui.screens.payment.STAGING_PAYMENT_DISABLED_MESSAGE
import com.example.ui.screens.payment.paymentHandoffDecision
import com.example.ui.screens.payment.paymentIntentUriForLaunch
import com.example.ui.screens.payment.selectedPaymentCheckout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentHandoffDecisionTest {

    private val now = 1_000_000L
    private val validUri =
        "upi://pay?pa=rideboss%40upi&pn=Ride%20Boss&am=79&cu=INR&tn=RB-ORDER"

    @Test
    fun `absent malformed and non payment uris cannot render or launch`() {
        val invalidUris = listOf<String?>(
            null,
            "",
            "   ",
            "not a uri",
            "https://example.com/pay?pa=rideboss%40upi",
            "upi://collect?pa=rideboss%40upi",
            "upi://pay?pn=Ride%20Boss&am=79",
            "upi://pay?pa=%ZZ"
        )

        invalidUris.forEachIndexed { index, uri ->
            val checkout = transaction(
                orderId = "invalid-$index",
                planId = "plan-a",
                uri = uri,
                expiresAt = now + 300_000L
            )
            val decision = paymentHandoffDecision(
                checkout = checkout,
                isStaging = false,
                sessionExpired = false
            )

            assertEquals(PaymentHandoffState.UNAVAILABLE, decision.state)
            assertFalse(decision.canRenderQr)
            assertFalse(decision.canLaunchExternalIntent)
            assertNull(paymentIntentUriForLaunch(checkout, isStaging = false, nowMillis = now))
        }

        assertEquals(
            "Payment details are currently unavailable. Please go back and try again later.",
            PAYMENT_DETAILS_UNAVAILABLE_MESSAGE
        )
    }

    @Test
    fun `valid server upi checkout remains payable`() {
        val checkout = transaction(
            orderId = "valid-order",
            planId = "plan-a",
            uri = validUri,
            expiresAt = now + 300_000L
        )

        val decision = paymentHandoffDecision(
            checkout = checkout,
            isStaging = false,
            sessionExpired = false
        )

        assertEquals(PaymentHandoffState.PAYABLE, decision.state)
        assertTrue(decision.canRenderQr)
        assertTrue(decision.canLaunchExternalIntent)
        assertTrue(decision.hasPaymentDetailsForManualVerification)
        assertEquals(validUri, decision.paymentUri)
        assertEquals("rideboss@upi", decision.payeeUpiId)
        assertEquals(validUri, paymentIntentUriForLaunch(checkout, isStaging = false, nowMillis = now))
    }

    @Test
    fun `expired checkout never reaches external launch guard`() {
        val checkout = transaction(
            orderId = "expired-order",
            planId = "plan-a",
            uri = validUri,
            expiresAt = now - 1L
        )

        val decision = paymentHandoffDecision(
            checkout = checkout,
            isStaging = false,
            sessionExpired = true
        )

        assertEquals(PaymentHandoffState.EXPIRED, decision.state)
        assertFalse(decision.canRenderQr)
        assertFalse(decision.canLaunchExternalIntent)
        assertTrue(decision.hasPaymentDetailsForManualVerification)
        assertNull(paymentIntentUriForLaunch(checkout, isStaging = false, nowMillis = now))
    }

    @Test
    fun `switching selected checkout cannot reuse previous plan uri`() {
        val planA = MembershipPlan("plan-a", "Plan A", 3, 79)
        val planB = MembershipPlan("plan-b", "Plan B", 15, 199)
        val checkoutA = transaction(
            orderId = "order-a",
            planId = planA.id,
            uri = validUri,
            expiresAt = now + 300_000L
        )

        val selectedA = selectedPaymentCheckout(planA, checkoutA)
        assertSame(checkoutA, selectedA)
        assertEquals(validUri, paymentIntentUriForLaunch(selectedA, false, now))

        val staleCheckoutForPlanB = selectedPaymentCheckout(planB, checkoutA)
        assertNull(staleCheckoutForPlanB)
        assertNull(paymentIntentUriForLaunch(staleCheckoutForPlanB, false, now))

        val checkoutBWithoutUri = transaction(
            orderId = "order-b",
            planId = planB.id,
            uri = null,
            expiresAt = now + 300_000L
        )
        val selectedB = selectedPaymentCheckout(planB, checkoutBWithoutUri)
        val decisionB = paymentHandoffDecision(selectedB, false, false)

        assertEquals(PaymentHandoffState.UNAVAILABLE, decisionB.state)
        assertNull(decisionB.paymentUri)
        assertNull(paymentIntentUriForLaunch(selectedB, false, now))
    }

    @Test
    fun `staging checkout is non payable even when a uri is present`() {
        val checkout = transaction(
            orderId = "staging-order",
            planId = "plan-a",
            uri = validUri,
            expiresAt = now + 300_000L
        )

        val decision = paymentHandoffDecision(
            checkout = checkout,
            isStaging = true,
            sessionExpired = false
        )

        assertEquals(PaymentHandoffState.STAGING_DISABLED, decision.state)
        assertFalse(decision.canRenderQr)
        assertFalse(decision.canLaunchExternalIntent)
        assertFalse(decision.hasPaymentDetailsForManualVerification)
        assertNull(paymentIntentUriForLaunch(checkout, isStaging = true, nowMillis = now))
        assertEquals(
            "Payments are disabled in this test environment. No payment is required.",
            STAGING_PAYMENT_DISABLED_MESSAGE
        )
    }

    private fun transaction(
        orderId: String,
        planId: String,
        uri: String?,
        expiresAt: Long,
        status: TransactionStatus = TransactionStatus.PENDING
    ) = PaymentTransaction(
        id = "tx-$orderId",
        orderId = orderId,
        planId = planId,
        planName = "Test Plan",
        amountInRupees = 79,
        durationDays = 3,
        providerReference = "rideboss@upi",
        timestamp = now,
        expiresAt = expiresAt,
        upiQrString = uri,
        status = status
    )
}
