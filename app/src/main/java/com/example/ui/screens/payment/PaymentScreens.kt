package com.example.ui.screens.payment

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Payment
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
import com.example.model.MembershipPlan
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import com.example.model.UserProfile
import com.example.ui.components.EmptyStateView
import com.example.ui.components.QrCodeImage
import com.example.ui.theme.rideBossOutlinedTextFieldColors
import com.example.ui.theme.*
import com.example.util.OrderIdFormatter
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun paymentMillisRemaining(expiresAt: Long, now: Long): Long =
    (expiresAt - now).coerceAtLeast(0L)

internal fun buildUpiPaymentUri(transaction: PaymentTransaction): Uri {
    val serverUri = transaction.upiQrString
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { Uri.parse(it) }.getOrNull() }

    if (
        serverUri?.scheme.equals("upi", ignoreCase = true) &&
        serverUri?.host.equals("pay", ignoreCase = true) &&
        !serverUri?.getQueryParameter("pa").isNullOrBlank()
    ) {
        return serverUri!!
    }

    return Uri.Builder()
        .scheme("upi")
        .authority("pay")
        .appendQueryParameter("pa", transaction.providerReference)
        .appendQueryParameter("pn", "Ride Boss Membership")
        .appendQueryParameter("am", transaction.amountInRupees.toString())
        .appendQueryParameter("cu", "INR")
        .appendQueryParameter("tr", transaction.orderId)
        .appendQueryParameter("tn", "RideBoss-${transaction.orderId}")
        .build()
}

internal fun launchInstalledUpiApp(context: Context, upiUri: Uri): Boolean {
    val baseIntent = Intent(Intent.ACTION_VIEW, upiUri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
    }

    fun launch(intent: Intent): Boolean = try {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    val handlers = runCatching {
        context.packageManager.queryIntentActivities(baseIntent, 0)
    }.getOrDefault(emptyList())

    if (handlers.size > 1) {
        val chooser = Intent.createChooser(baseIntent, "Pay with UPI")
        if (launch(chooser)) return true
    } else if (handlers.size == 1 && launch(baseIntent)) {
        return true
    }

    val knownUpiPackages = listOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp"
    )
    for (packageName in knownUpiPackages) {
        if (launch(Intent(baseIntent).setPackage(packageName))) {
            return true
        }
    }

    return launch(baseIntent)
}

@Composable
fun PaymentScreen(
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

    // Automatically trigger initial order generation if none exists for the selected plan.
    LaunchedEffect(plan?.id, transaction?.planId) {
        if (plan != null && (transaction == null || transaction.planId != plan.id)) {
            onEnsureOrderCreated(plan)
        }
    }

    val checkoutTransaction = transaction?.takeIf { plan == null || it.planId == plan.id }
    val planPrice = checkoutTransaction?.amountInRupees ?: plan?.priceInRupees ?: 0
    val planName = checkoutTransaction?.planName ?: plan?.name ?: "Membership Plan"
    val durationDays = checkoutTransaction?.durationDays ?: plan?.durationDays ?: 0

    var millisRemaining by remember(checkoutTransaction?.orderId, checkoutTransaction?.expiresAt) {
        mutableLongStateOf(
            checkoutTransaction?.let { paymentMillisRemaining(it.expiresAt, System.currentTimeMillis()) } ?: 0L
        )
    }

    var utrInput by remember { mutableStateOf("") }
    var isSubmittingUtr by remember { mutableStateOf(false) }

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
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (plan != null || checkoutTransaction != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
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
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("creating_payment_order"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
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
                            color = MaterialTheme.colorScheme.primary,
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                val currentOrderId = checkoutTransaction.orderId
                val displayOrderId = OrderIdFormatter.formatDisplayOrderId(currentOrderId)
                val upiId = checkoutTransaction.providerReference
                val upiQrContent = checkoutTransaction.upiQrString.orEmpty()

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(
                            if (isExpired) CrimsonRed.copy(alpha = 0.5f) else NaturalSageBorder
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
                                    imageVector = Icons.Default.QrCode2,
                                    contentDescription = "QR",
                                    tint = if (isExpired) CrimsonRed else PrimaryForest,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Scan & Pay via UPI",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isExpired) CrimsonRedLight else NaturalSageContainer,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isExpired) CrimsonRed.copy(alpha = 0.4f) else PrimaryForest.copy(alpha = 0.3f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Timer,
                                        contentDescription = "Timer",
                                        tint = if (isExpired) CrimsonRed else PrimaryForest,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isExpired) "EXPIRED" else formattedTime,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isExpired) CrimsonRed else PrimaryForest
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        if (!isExpired) {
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        } else {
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
                                        contentDescription = "Expired",
                                        tint = CrimsonRed,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "QR Code Expired",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CrimsonRed
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "This payment request expired after 5 minutes. Generate a new QR code to proceed safely.",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Button(
                                        onClick = {
                                            if (plan != null) {
                                                onGenerateNewQr(plan)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("generate_new_qr_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "New QR",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Generate New 5:00 Min QR", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Spacer(modifier = Modifier.height(14.dp))

                        PaymentFieldRow(
                            label = "UPI ID",
                            value = upiId,
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(upiId))
                                Toast.makeText(context, "UPI ID copied", Toast.LENGTH_SHORT).show()
                            }
                        )

                        PaymentFieldRow(
                            label = "Exact Amount",
                            value = "₹${checkoutTransaction.amountInRupees}.00",
                            onCopy = {
                                clipboardManager.setText(AnnotatedString("${checkoutTransaction.amountInRupees}"))
                                Toast.makeText(context, "Amount copied: ₹${checkoutTransaction.amountInRupees}", Toast.LENGTH_SHORT).show()
                            }
                        )

                        PaymentFieldRow(
                            label = "Order ID",
                            value = displayOrderId,
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(displayOrderId))
                                Toast.makeText(context, "Order ID copied", Toast.LENGTH_SHORT).show()
                            }
                        )

                        if (!isExpired) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = {
                                    val launched = launchInstalledUpiApp(
                                        context = context,
                                        upiUri = buildUpiPaymentUri(checkoutTransaction)
                                    )
                                    if (!launched) {
                                        Toast.makeText(
                                            context,
                                            "Could not open an installed UPI app. Please use the QR code above.",
                                            Toast.LENGTH_SHORT
                                        ).show()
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
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pay via Installed UPI App", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        OutlinedTextField(
                            value = utrInput,
                            onValueChange = { utrInput = it.filter { ch -> ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '/' }.take(35) },
                            label = { Text("UPI Reference / UTR / Txn ID") },
                            placeholder = { Text("e.g. 423589123456 or T2408...") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                if (utrInput.trim().length >= 4) {
                                    isSubmittingUtr = true
                                    onSubmitUtr(utrInput.trim())
                                }
                            }),
                            colors = rideBossOutlinedTextFieldColors(PrimaryForest),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("utr_input_field")
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                if (utrInput.trim().length >= 4) {
                                    isSubmittingUtr = true
                                    onSubmitUtr(utrInput.trim())
                                } else {
                                    Toast.makeText(context, "Please enter a valid UPI Reference / UTR number", Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = utrInput.trim().length >= 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("submit_utr_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                disabledContainerColor = Slate400
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Send, contentDescription = "Submit", tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Submit UTR for Verification",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 15.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "• Verification Mode: UPI_MANUAL (Admin will verify and unlock membership access).\n• No payment gateway or automated card deduction.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentFieldRow(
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
            Text(text = label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy $label",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun PaymentProcessingScreen(
    onVerifyPayment: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag("payment_processing_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(ForestSubtle),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.5.dp,
                modifier = Modifier.size(44.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Checking Payment Status",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Please wait while we check your membership status with the Ride Boss system.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onVerifyPayment,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("confirm_payment_btn"),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(imageVector = Icons.Default.Refresh, contentDescription = "Check", tint = MaterialTheme.colorScheme.onPrimary)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Refresh Payment Status", fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
fun PaymentSuccessScreen(
    user: UserProfile?,
    transaction: PaymentTransaction?,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag("payment_success_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(ForestSubtle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Success",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(52.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Membership Approved!",
            fontSize = 24.sp,
            fontWeight = FontWeight.Black,
            color = PrimaryForest
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Your Ride Boss Membership is now Active.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Receipt Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                ReceiptRow(label = "Plan", value = transaction?.planName ?: user?.currentPlanName ?: "Membership")
                ReceiptRow(label = "Amount Paid", value = "₹${transaction?.amountInRupees ?: 79}")
                ReceiptRow(
                    label = "Order ID",
                    value = OrderIdFormatter.formatDisplayOrderId(transaction?.orderId)
                )
                ReceiptRow(label = "Remaining Days", value = "${user?.remainingDays ?: 3} Days")
                val dateStr = user?.expiryDate?.let {
                    SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(it))
                } ?: "N/A"
                ReceiptRow(label = "Expires On", value = dateStr)
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("continue_to_rideboss_btn"),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = "Continue to Ride Boss",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = Color.White
            )
        }
    }
}

@Composable
fun PaymentPendingScreen(
    onCheckStatus: () -> Unit,
    onContactSupport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag("payment_pending_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(NaturalSageContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.HourglassTop,
                contentDescription = "Pending",
                tint = Slate700,
                modifier = Modifier.size(44.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Pending Admin Verification",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Your UTR reference has been submitted. An admin will review and verify your payment to unlock full membership access.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onCheckStatus,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("check_payment_status_btn"),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(imageVector = Icons.Default.Refresh, contentDescription = "Check", tint = MaterialTheme.colorScheme.onPrimary)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Check Approval Status", fontWeight = FontWeight.Bold, color = Color.White)
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onContactSupport,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("contact_support_btn"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Contact Support (Telegram)", color = PrimaryForest)
        }
    }
}

@Composable
fun PaymentFailedScreen(
    onTryAgain: () -> Unit,
    onViewPlans: () -> Unit,
    onContactSupport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag("payment_failed_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(CrimsonRedLight),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Cancel,
                contentDescription = "Failed",
                tint = CrimsonRed,
                modifier = Modifier.size(48.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Payment Request Failed",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = CrimsonRed
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Your payment could not be completed or verified. Your membership was not activated.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onTryAgain,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Try Again / Generate New QR", fontWeight = FontWeight.Bold, color = Color.White)
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onViewPlans,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("View Membership Plans", color = PrimaryForest)
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = onContactSupport,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Contact Support", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PaymentHistoryScreen(
    payments: List<PaymentTransaction>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .padding(16.dp)
            .testTag("payment_history_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = NaturalTextPrimary)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Payment History",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (payments.isEmpty()) {
            EmptyStateView(
                title = "No payment records",
                subtitle = "Your membership payment receipts and transaction records will appear here.",
                icon = Icons.Default.Payment,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(payments, key = { it.orderId }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                            width = 1.dp
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.planName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryForest
                                )
                                Text(
                                    text = "₹${item.amountInRupees}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Order ID: ${OrderIdFormatter.formatDisplayOrderId(item.orderId)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!item.transactionId.isNullOrBlank()) {
                                Text(
                                    text = "UTR / Ref: ${item.transactionId}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "Status: ${item.status.displayName}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = when (item.status) {
                                    TransactionStatus.SUCCESSFUL, TransactionStatus.SUCCESS, TransactionStatus.APPROVED -> PrimaryForest
                                    TransactionStatus.FAILED, TransactionStatus.REJECTED -> CrimsonRed
                                    TransactionStatus.EXPIRED -> CrimsonRed
                                    else -> Slate600
                                }
                            )
                            val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(item.timestamp))
                            Text(
                                text = dateStr,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PrimaryForest)
    }
}
