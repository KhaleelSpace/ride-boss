package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.example.model.DEFAULT_MEMBERSHIP_PLANS
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import com.example.ui.screens.payment.PaymentHistoryScreen
import com.example.ui.screens.payment.PaymentScreen
import com.example.ui.screens.payment.PaymentSuccessScreen
import com.example.ui.theme.RideBossTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PaymentOrderIdUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fullOrderId = "RB_ORD_1790726480_539052d8"
    private val shortOrderId = "RB-539052D8"

    private fun transaction() = PaymentTransaction(
        id = "payment-1",
        orderId = fullOrderId,
        planId = "plan_3_days",
        planName = "3 Days Access",
        amountInRupees = 79,
        durationDays = 3,
        providerReference = "merchant@upi",
        timestamp = 1_790_726_480_000L,
        upiQrString = "upi://pay?pa=merchant%40upi&pn=Ride%20Boss&am=79&cu=INR&tn=RideBoss-$fullOrderId",
        status = TransactionStatus.PENDING
    )

    private fun assertShortVisibleAndFullHidden() {
        assertTrue(
            composeRule.onAllNodesWithText(shortOrderId, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue(
            composeRule.onAllNodesWithText(fullOrderId, substring = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun `payment instructions show short Order ID without exposing full internal ID`() {
        composeRule.setContent {
            RideBossTheme {
                PaymentScreen(
                    plan = DEFAULT_MEMBERSHIP_PLANS.first(),
                    transaction = transaction(),
                    onEnsureOrderCreated = {},
                    onSubmitUtr = {},
                    onGenerateNewQr = {},
                    onMarkExpired = {},
                    onBack = {}
                )
            }
        }

        assertShortVisibleAndFullHidden()
    }

    @Test
    fun `payment success receipt shows short Order ID`() {
        composeRule.setContent {
            RideBossTheme {
                PaymentSuccessScreen(
                    user = null,
                    transaction = transaction(),
                    onContinue = {}
                )
            }
        }

        assertShortVisibleAndFullHidden()
    }

    @Test
    fun `payment history shows short Order ID`() {
        composeRule.setContent {
            RideBossTheme {
                PaymentHistoryScreen(
                    payments = listOf(transaction()),
                    onBack = {}
                )
            }
        }

        assertShortVisibleAndFullHidden()
    }
}
