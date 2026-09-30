package com.example

import com.example.model.PaymentTransaction
import com.example.ui.screens.payment.buildUpiPaymentUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpiPaymentIntentTest {

    private fun transaction(upiQrString: String? = null) = PaymentTransaction(
        id = "tx-1",
        orderId = "RB_ORD_1790726480_539052d8",
        planId = "plan-15",
        planName = "15 Days",
        amountInRupees = 199,
        durationDays = 15,
        providerReference = "merchant@upi",
        upiQrString = upiQrString
    )

    @Test
    fun validServerUpiUriIsPreserved() {
        val uri = buildUpiPaymentUri(
            transaction("upi://pay?pa=merchant%40upi&pn=Ride%20Boss&am=199&cu=INR")
        )

        assertEquals("upi", uri.scheme)
        assertEquals("pay", uri.host)
        assertEquals("merchant@upi", uri.getQueryParameter("pa"))
        assertEquals("199", uri.getQueryParameter("am"))
    }

    @Test
    fun missingServerUriBuildsSafeFallbackFromTransaction() {
        val uri = buildUpiPaymentUri(transaction())

        assertEquals("upi", uri.scheme)
        assertEquals("pay", uri.host)
        assertEquals("merchant@upi", uri.getQueryParameter("pa"))
        assertEquals("199", uri.getQueryParameter("am"))
        assertEquals("INR", uri.getQueryParameter("cu"))
        assertEquals("RB_ORD_1790726480_539052d8", uri.getQueryParameter("tr"))
        assertTrue(uri.getQueryParameter("tn").orEmpty().contains("RB_ORD_1790726480_539052d8"))
    }
}
