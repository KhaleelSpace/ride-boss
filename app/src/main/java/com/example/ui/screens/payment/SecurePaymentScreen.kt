package com.example.ui.screens.payment

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.model.MembershipPlan
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import com.example.ui.components.QrCodeImage
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CrimsonRedLight
import com.example.ui.theme.ForestSubtle
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.NaturalSageContainer
import com.example.ui.theme.NaturalTextPrimary
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Payment checkout with the existing visual design. The five-minute timer is a
 * client checkout/QR-session timer only; authoritative order/payment status
 * remains on the backend.
 */
@Composable
fun SecurePaymentScreen(
    plan: MembershipPlan?,
    transaction: PaymentTransaction?,
    onEnsureOrderCreated: (MembershipPlan) -> Unit,
    onSubmitUtr: (String) -> Unit,
    onGenerateNewQr: (MembershipPlan) -> Unit,
    onMarkExpired: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scrollState = rememberScrollState()
    val stagingPaymentHandoffDisabled = BuildConfig.IS_STAGING

    // The ViewModel single-flight gate makes this initial ensure idempotent.
    // The PR #5 staging build intentionally does not create a payable order.
    LaunchedEffect(plan?.id, transaction?.planId, stagingPaymentHandoffDisabled) {
        if (!stagingPaymentHandoffDisabled &&
            plan != null &&
            (transaction == null || transaction.planId != plan.id)
        ) {
            onEnsureOrderCreated(plan)
        }
    }

    val checkoutTransaction = selectedPaymentCheckout(plan, transaction)
    val planPrice = checkoutTransaction?.amountInRupees ?: plan?.priceInRupees ?: 0
    val planName = checkoutTransaction?.planName ?: plan?.name ?: "Membership Plan"
    val durationDays = checkoutTransaction?.durationDays ?: plan?.durationDays ?: 0

    var millisRemaining by remember(checkoutTransaction?.orderId, checkoutTransaction?.expiresAt) {
        mutableLongStateOf(
            checkoutTransaction?.let { paymentMillisRemaining(it.expiresAt, System.currentTimeMillis()) } ?: 0L
        )
    }

    var utrInput by remember(checkoutTransaction?.orderId) { mutableStateOf("") }

    LaunchedEffect(checkoutTransaction?.orderId, checkoutTransaction?.expiresAt) {
        val activeTransaction = checkoutTransaction ?: return@LaunchedEffect
        while (millisRemaining > 0L) {
            delay(1000L)
            millisRemaining = paymentMillisRemaining(activeTransaction.expiresAt, System.currentTimeMillis())
        }
        if (millisRemaining <= 0L && activeTransaction.status != TransactionStatus.EXPIRED) {
            onMarkExpired(activeTransaction.orderId)
        }
    }

    val isExpired = checkoutTransaction != null &&
        (millisRemaining <= 0L || checkoutTransaction.status == TransactionStatus.EXPIRED)
    val handoffDecision = paymentHandoffDecision(
        checkout = checkoutTransaction,
        isStaging = stagingPaymentHandoffDisabled,
        sessionExpired = isExpired
    )
    val secondsLeft = (millisRemaining / 1000).toInt()
    val minutes = secondsLeft / 60
    val seconds = secondsLeft % 60
    val formattedTime = String.format(Locale.US, "%02d:%02d", minutes, seconds)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(scrollState)
            .testTag("payment_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = NaturalTextPrimary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    text = "UPI QR Payment",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Ride Boss Membership Unlock",
                    fontSize = 12.sp,
                    color = Slate600
                )
            }
        }

        if (plan != null || checkoutTransaction != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = PrimaryForest)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "SELECTED MEMBERSHIP PLAN",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = ForestSubtle
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = planName,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Text(
                            text = "₹$planPrice",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Access Duration: $durationDays Days",
                        fontSize = 13.sp,
                        color = ForestSubtle
                    )
                }
            }

            if (checkoutTransaction == null) {
                if (stagingPaymentHandoffDisabled) {
                    PaymentHandoffNotice(
                        message = STAGING_PAYMENT_DISABLED_MESSAGE,
                        testTag = "staging_payment_disabled"
                    )
                } else {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("creating_payment_order"),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                            width = 1.5.dp
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(
                                color = PrimaryForest,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Creating secure payment order…",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Payment details will appear after Ride Boss confirms the server order.",
                                fontSize = 12.sp,
                                color = Slate600,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                val currentOrderId = checkoutTransaction.orderId
                val upiId = handoffDecision.payeeUpiId.orEmpty()
                val upiQrContent = handoffDecision.paymentUri.orEmpty()
                val paymentNote = "Ride Boss ${checkoutTransaction.planName} - $currentOrderId"
                val hasPaymentDetails = handoffDecision.hasPaymentDetailsForManualVerification

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(
                            if (handoffDecision.state == PaymentHandoffState.EXPIRED) {
                                CrimsonRed.copy(alpha = 0.5f)
                            } else {
                                NaturalSageBorder
                            }
                        ),
                        width = 1.5.dp
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (hasPaymentDetails) Icons.Default.QrCode2 else Icons.Default.Warning,
                                    contentDescription = if (hasPaymentDetails) "QR" else "Payment unavailable",
                                    tint = if (handoffDecision.state == PaymentHandoffState.EXPIRED) CrimsonRed else PrimaryForest,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (hasPaymentDetails) "Scan & Pay via UPI" else "Payment Details",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (hasPaymentDetails) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (handoffDecision.state == PaymentHandoffState.EXPIRED) CrimsonRedLight else NaturalSageContainer,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (handoffDecision.state == PaymentHandoffState.EXPIRED) {
                                            CrimsonRed.copy(alpha = 0.4f)
                                        } else {
                                            PrimaryForest.copy(alpha = 0.3f)
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Timer,
                                            contentDescription = "Timer",
                                            tint = if (handoffDecision.state == PaymentHandoffState.EXPIRED) CrimsonRed else PrimaryForest,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (handoffDecision.state == PaymentHandoffState.EXPIRED) "ENDED" else formattedTime,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (handoffDecision.state == PaymentHandoffState.EXPIRED) CrimsonRed else PrimaryForest
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        when (handoffDecision.state) {
                            PaymentHandoffState.PAYABLE -> {
                                if (handoffDecision.canRenderQr) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Color.White)
                                            .border(1.5.dp, NaturalSageBorder, RoundedCornerShape(16.dp))
                                            .padding(12.dp)
                                            .testTag("upi_qr_code_box"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        QrCodeImage(
                                            content = upiQrContent,
                                            size = 200.dp
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Scan with GPay, PhonePe, Paytm, BHIM, or any UPI App",
                                        fontSize = 12.sp,
                                        color = Slate600,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            PaymentHandoffState.EXPIRED -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(CrimsonRedLight.copy(alpha = 0.6f))
                                        .border(1.5.dp, CrimsonRed.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                        .padding(24.dp)
                                        .testTag("expired_qr_box"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = "QR session ended",
                                            tint = CrimsonRed,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "QR Session Ended",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = CrimsonRed
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "This 5-minute checkout session ended. The server order may still be pending; this timer does not confirm payment status. Generate a new QR session if you still want to pay.",
                                            fontSize = 12.sp,
                                            color = Slate600,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Button(
                                            onClick = {
                                                if (plan != null) {
                                                    onGenerateNewQr(plan)
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("generate_new_qr_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = "New QR session",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Generate New 5:00 QR Session", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            PaymentHandoffState.STAGING_DISABLED -> {
                                PaymentHandoffNoticeContent(
                                    message = STAGING_PAYMENT_DISABLED_MESSAGE,
                                    testTag = "staging_payment_disabled"
                                )
                            }

                            PaymentHandoffState.UNAVAILABLE -> {
                                PaymentHandoffNoticeContent(
                                    message = PAYMENT_DETAILS_UNAVAILABLE_MESSAGE,
                                    testTag = "payment_details_unavailable"
                                )
                            }

                            PaymentHandoffState.NO_CHECKOUT -> Unit
                        }

                        if (hasPaymentDetails) {
                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider(color = NaturalSageBorder.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(14.dp))

                            SecurePaymentFieldRow(
                                label = "UPI ID",
                                value = upiId,
                                onCopy = {
                                    clipboardManager.setText(AnnotatedString(upiId))
                                    Toast.makeText(context, "UPI ID copied", Toast.LENGTH_SHORT).show()
                                }
                            )

                            SecurePaymentFieldRow(
                                label = "Exact Amount",
                                value = "₹${checkoutTransaction.amountInRupees}.00",
                                onCopy = {
                                    clipboardManager.setText(AnnotatedString("${checkoutTransaction.amountInRupees}"))
                                    Toast.makeText(context, "Amount copied: ₹${checkoutTransaction.amountInRupees}", Toast.LENGTH_SHORT).show()
                                }
                            )

                            SecurePaymentFieldRow(
                                label = "Order ID",
                                value = currentOrderId,
                                onCopy = {
                                    clipboardManager.setText(AnnotatedString(currentOrderId))
                                    Toast.makeText(context, "Order ID copied", Toast.LENGTH_SHORT).show()
                                }
                            )

                            SecurePaymentFieldRow(
                                label = "Payment Note",
                                value = paymentNote,
                                onCopy = {
                                    clipboardManager.setText(AnnotatedString(paymentNote))
                                    Toast.makeText(context, "Payment note copied", Toast.LENGTH_SHORT).show()
                                }
                            )

                            if (handoffDecision.state == PaymentHandoffState.PAYABLE) {
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = {
                                        val launchUri = paymentIntentUriForLaunch(
                                            checkout = selectedPaymentCheckout(plan, transaction),
                                            isStaging = BuildConfig.IS_STAGING,
                                            nowMillis = System.currentTimeMillis()
                                        )
                                        if (launchUri == null) {
                                            Toast.makeText(
                                                context,
                                                PAYMENT_DETAILS_UNAVAILABLE_MESSAGE,
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(launchUri)).apply {
                                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                                }
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(
                                                    context,
                                                    "No UPI app found. Please scan the QR code above.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                        .testTag("open_upi_intent_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = "Open UPI",
                                        tint = PrimaryForest,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Pay via Installed UPI App",
                                        color = PrimaryForest,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                if (hasPaymentDetails) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                            width = 1.dp
                        )
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = "STEP 2: SUBMIT UPI REFERENCE (UTR)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryForest
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "After transferring ₹${checkoutTransaction.amountInRupees} to $upiId, enter your UPI Reference / UTR / Transaction ID below for manual verification.",
                                fontSize = 13.sp,
                                color = Slate600,
                                lineHeight = 18.sp
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            OutlinedTextField(
                                value = utrInput,
                                onValueChange = {
                                    utrInput = it.filter { ch ->
                                        ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '/'
                                    }.take(35)
                                },
                                label = { Text("UPI Reference / UTR / Txn ID") },
                                placeholder = { Text("e.g. 423589123456 or T2408...") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    if (utrInput.trim().length >= 4) {
                                        onSubmitUtr(utrInput.trim())
                                    }
                                }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    unfocusedBorderColor = NaturalSageBorder
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("utr_input_field")
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Button(
                                onClick = {
                                    if (utrInput.trim().length >= 4) {
                                        onSubmitUtr(utrInput.trim())
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Please enter a valid UPI Reference / UTR number",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                enabled = utrInput.trim().length >= 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("submit_utr_btn"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PrimaryForest,
                                    disabledContainerColor = Slate400
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Send,
                                    contentDescription = "Submit",
                                    tint = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Submit UTR for Verification",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 15.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "• Your submitted reference is an unverified claim until an authorised admin independently matches the merchant/bank record.\n• Verification Mode: UPI_MANUAL. Submission alone never activates membership.",
                                fontSize = 11.sp,
                                color = Slate500,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentHandoffNotice(
    message: String,
    testTag: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
            width = 1.5.dp
        )
    ) {
        PaymentHandoffNoticeContent(message = message, testTag = testTag)
    }
}

@Composable
private fun PaymentHandoffNoticeContent(
    message: String,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = "Payment information",
            tint = PrimaryForest,
            modifier = Modifier.size(36.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = message,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
    }
}

@Composable
private fun SecurePaymentFieldRow(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, fontSize = 11.sp, color = Slate500)
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = NaturalTextPrimary
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy $label",
                tint = PrimaryForest,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
