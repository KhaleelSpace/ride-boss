package com.example.ui.screens.payment

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.network.model.AdminPaymentDto
import com.example.network.model.AdminPaymentTab
import com.example.network.model.PaymentAdminAccessDto
import com.example.network.model.PaymentReconciliationDto
import com.example.network.model.RejectReasonPreset
import com.example.network.model.VerificationSourcePreset
import com.example.repository.AdminPaymentHttpException
import com.example.repository.AdminPaymentRepository
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.NaturalSageMuted
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.PrimaryForestDark
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun AdminPaymentReviewScreen(
    repository: AdminPaymentRepository,
    initialAccess: PaymentAdminAccessDto?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var access by remember { mutableStateOf(initialAccess) }
    var selectedTab by remember { mutableStateOf(AdminPaymentTab.PENDING) }
    var payments by remember { mutableStateOf<List<AdminPaymentDto>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshVersion by remember { mutableIntStateOf(0) }
    var approval by remember { mutableStateOf<PaymentReconciliationDto?>(null) }
    var rejectOrderId by remember { mutableStateOf<String?>(null) }

    suspend fun loadCurrentTab() {
        loading = true
        error = null
        val accessResult = if (access == null) repository.getAccess() else Result.success(access!!)
        if (accessResult.isFailure) {
            access = null
            error = accessResult.exceptionOrNull()?.message ?: "Admin payment access is unavailable."
            loading = false
            return
        }
        access = accessResult.getOrNull()
        val result = repository.getPayments(selectedTab)
        if (result.isSuccess) {
            payments = result.getOrNull()?.payments.orEmpty()
        } else {
            error = result.exceptionOrNull()?.message ?: "Unable to load payment requests."
        }
        loading = false
    }

    LaunchedEffect(selectedTab, refreshVersion) { loadCurrentTab() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Payment Review", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Manual receiving-record verification", fontSize = 12.sp, color = Slate600)
            }
            access?.let {
                Card(
                    colors = CardDefaults.cardColors(containerColor = NaturalSageMuted),
                    shape = RoundedCornerShape(20.dp),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = PrimaryForest)
                        Text(" ${it.displayRole}", fontWeight = FontWeight.Bold, color = PrimaryForestDark, fontSize = 12.sp)
                    }
                }
            }
            IconButton(onClick = { refreshVersion++ }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
            }
        }

        Text(
            "Admin payment access is independent of membership. Customer UTR/reference text is an unverified claim until you independently match the receiving merchant/bank record.",
            color = Slate600,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(vertical = 10.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AdminPaymentTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                if (selected) {
                    Button(onClick = { selectedTab = tab }, modifier = Modifier.weight(1f)) { Text(tab.label) }
                } else {
                    OutlinedButton(onClick = { selectedTab = tab }, modifier = Modifier.weight(1f)) { Text(tab.label) }
                }
            }
        }

        if (error != null) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                colors = CardDefaults.cardColors(containerColor = CrimsonRed.copy(alpha = 0.08f))
            ) {
                Text(error ?: "", color = CrimsonRed, modifier = Modifier.padding(12.dp), fontSize = 13.sp)
            }
        }

        if (loading) {
            Text("Refreshing authoritative payment records…", color = Slate600, modifier = Modifier.padding(vertical = 16.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!loading && payments.isEmpty()) {
                item { Text("No ${selectedTab.label.lowercase()} payment requests.", color = Slate500, modifier = Modifier.padding(12.dp)) }
            }
            items(payments, key = { it.id }) { payment ->
                AdminPaymentCard(
                    payment = payment,
                    tab = selectedTab,
                    onCopy = { clipboard.setText(AnnotatedString(it)) },
                    onApprove = {
                        scope.launch {
                            val result = repository.getReconciliation(payment.orderId)
                            if (result.isSuccess) approval = result.getOrNull()
                            else error = result.exceptionOrNull()?.message ?: "Unable to load reconciliation details."
                        }
                    },
                    onReject = { rejectOrderId = payment.orderId }
                )
            }
        }
    }

    approval?.let { details ->
        ApprovalDialog(
            details = details,
            onDismiss = { approval = null },
            onCopy = { clipboard.setText(AnnotatedString(it)) },
            onApprove = { verifiedReference, source, confirmed ->
                scope.launch {
                    val result = repository.approve(details.orderId, verifiedReference, source, confirmed)
                    if (result.isSuccess) {
                        approval = null
                        refreshVersion++
                    } else {
                        val failure = result.exceptionOrNull()
                        error = failure?.message ?: "Payment approval was not saved."
                        if (failure is AdminPaymentHttpException && failure.statusCode == 409) {
                            approval = null
                            refreshVersion++
                        }
                    }
                }
            }
        )
    }

    rejectOrderId?.let { orderId ->
        RejectDialog(
            onDismiss = { rejectOrderId = null },
            onReject = { reason ->
                scope.launch {
                    val result = repository.reject(orderId, reason)
                    if (result.isSuccess) {
                        rejectOrderId = null
                        refreshVersion++
                    } else {
                        val failure = result.exceptionOrNull()
                        error = failure?.message ?: "Payment rejection was not saved."
                        if (failure is AdminPaymentHttpException && failure.statusCode == 409) {
                            rejectOrderId = null
                            refreshVersion++
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun AdminPaymentCard(
    payment: AdminPaymentDto,
    tab: AdminPaymentTab,
    onCopy: (String) -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DetailRow("Customer", payment.user?.let { "${it.name}\n${it.email}" } ?: "—")
            DetailRow("Plan", payment.planName)
            DetailRow("Amount", "₹${formatMoney(payment.amountRupees)} ${payment.currency}")
            CopyDetailRow("Reference", payment.displayReference, onCopy)
            CopyDetailRow("Order ID", payment.orderId, onCopy)
            DetailRow("Date / time", formatDate(payment.createdAt))
            payment.verifiedBy?.let {
                DetailRow("Decision", "${it.displayRole} • ${it.name}${it.verifiedAt?.let { time -> "\n${formatDate(time)}" } ?: ""}")
            }
            payment.rejectionReason?.let { DetailRow("Reason", it) }

            if (tab == AdminPaymentTab.PENDING && !payment.isMembershipApplied) {
                HorizontalDivider(color = NaturalSageBorder, modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onApprove, modifier = Modifier.weight(1f)) { Text("Approve") }
                    OutlinedButton(
                        onClick = onReject,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRed)
                    ) { Text("Reject") }
                }
                Text("Not sure? Leave it Pending and verify later.", color = Slate500, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ApprovalDialog(
    details: PaymentReconciliationDto,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onApprove: (String, VerificationSourcePreset, Boolean) -> Unit
) {
    var verifiedReference by remember(details.orderId) { mutableStateOf("") }
    var source by remember(details.orderId) { mutableStateOf(VerificationSourcePreset.MERCHANT_HISTORY) }
    var confirmed by remember(details.orderId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verify incoming payment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Customer-entered reference is only a claim. Read the verification reference yourself from the receiving record.", color = Slate600, fontSize = 12.sp)
                DetailRow("Customer", "${details.user.name}\n${details.user.email}")
                DetailRow("Plan", details.planName)
                DetailRow("Expected amount", "₹${formatMoney(details.amountRupees)} ${details.currency}")
                DetailRow("Recipient", details.recipient)
                CopyDetailRow("Customer claim", details.claimedReference ?: "—", onCopy)
                CopyDetailRow("Order ID", details.orderId, onCopy)
                DetailRow("Payment note", details.expectedPaymentNote)
                DetailRow("Created", formatDate(details.createdAt))

                Text("Verification source", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                VerificationSourcePreset.entries.forEach { option ->
                    OutlinedButton(
                        onClick = { source = option },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (source == option) "✓ ${option.label}" else option.label)
                    }
                }

                OutlinedTextField(
                    value = verifiedReference,
                    onValueChange = { verifiedReference = it },
                    label = { Text("Reference from receiving record") },
                    placeholder = { Text("Enter merchant/bank transaction reference") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.Top) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
                    Text(
                        "I independently checked the receiving record and matched this order's amount, currency, intended recipient/payment note and transaction reference.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApprove(verifiedReference.trim(), source, confirmed) },
                enabled = verifiedReference.isNotBlank() && confirmed
            ) { Text("Approve") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep Pending") } }
    )
}

@Composable
private fun RejectDialog(
    onDismiss: () -> Unit,
    onReject: (RejectReasonPreset) -> Unit
) {
    var reason by remember { mutableStateOf(RejectReasonPreset.PAYMENT_NOT_FOUND) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reject payment claim") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Choose a preset reason. If verification is uncertain, keep the request Pending.", color = Slate600, fontSize = 12.sp)
                RejectReasonPreset.entries.forEach { option ->
                    OutlinedButton(onClick = { reason = option }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (reason == option) "✓ ${option.label}" else option.label)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onReject(reason) }, colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed)) { Text("Reject") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep Pending") } }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, color = Slate600, fontSize = 12.sp, modifier = Modifier.weight(0.36f))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.64f))
    }
}

@Composable
private fun CopyDetailRow(label: String, value: String, onCopy: (String) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Slate600, fontSize = 12.sp, modifier = Modifier.weight(0.36f))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.54f))
        IconButton(onClick = { if (value != "—") onCopy(value) }, modifier = Modifier.weight(0.1f)) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label")
        }
    }
}

private fun formatMoney(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.2f", value)

private fun formatDate(raw: String): String = try {
    val input = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val output = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
    input.parse(raw)?.let(output::format) ?: raw
} catch (_: Exception) {
    raw
}
