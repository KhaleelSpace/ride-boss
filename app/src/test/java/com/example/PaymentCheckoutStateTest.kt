package com.example

import com.example.ui.screens.payment.paymentMillisRemaining
import com.example.viewmodel.paymentOrderIdForVerification
import com.example.viewmodel.safePaymentFailureMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PaymentCheckoutStateTest {

    @Test
    fun `checkout source does not fabricate local payment details when transaction is null`() {
        val source = File("src/main/java/com/example/ui/screens/payment/PaymentScreens.kt").readText()
        val paymentScreen = source
            .substringAfter("fun PaymentScreen(")
            .substringBefore("@Composable\nprivate fun PaymentFieldRow")

        assertFalse(paymentScreen.contains("RB_ORD_"))
        assertFalse(paymentScreen.contains("BHARATPE2U0J0T1J8G45363@unitype"))
        assertFalse(paymentScreen.contains("System.currentTimeMillis() + 300"))
        assertTrue(paymentScreen.contains("creating_payment_order"))
        assertTrue(paymentScreen.contains("checkoutTransaction.providerReference"))
        assertTrue(paymentScreen.contains("checkoutTransaction.upiQrString"))
    }

    @Test
    fun `timer uses genuine transaction expiry`() {
        val expiresAt = 1_500_000L
        val now = 1_200_000L

        assertEquals(300_000L, paymentMillisRemaining(expiresAt, now))
        assertEquals(0L, paymentMillisRemaining(expiresAt, expiresAt + 1L))
    }

    @Test
    fun `verify order id is never fabricated without a transaction`() {
        assertNull(paymentOrderIdForVerification(null))
    }

    @Test
    fun `safe backend error message reaches checkout UI`() {
        val result = Result.failure<Unit>(IllegalStateException("Server payment order did not include a payment QR."))

        assertEquals(
            "Server payment order did not include a payment QR.",
            safePaymentFailureMessage(result, "Failed to generate new payment QR.")
        )
    }
}
