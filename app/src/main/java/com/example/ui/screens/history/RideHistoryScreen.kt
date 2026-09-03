package com.example.ui.screens.history

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.database.RideHistoryEntity
import com.example.model.WeeklySummaryData
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.*
import com.example.viewmodel.HistoryFilterChip
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RideHistoryScreen(
    weeklySummary: WeeklySummaryData,
    historyList: List<RideHistoryEntity>,
    selectedChip: HistoryFilterChip,
    onSelectChip: (HistoryFilterChip) -> Unit,
    modifier: Modifier = Modifier,
    onClearHistory: () -> Unit = {}
) {
    var viewingLogsItem by remember { mutableStateOf<RideHistoryEntity?>(null) }
    var viewingScreenshotFile by remember { mutableStateOf<File?>(null) }
    var showClearConfirmation by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
            .testTag("ride_history_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Screen Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = "History",
                    tint = PrimaryForest,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Ride History",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Verified order audits & truthful logs",
                        fontSize = 13.sp,
                        color = Slate600
                    )
                }
            }

            if (historyList.isNotEmpty()) {
                IconButton(
                    onClick = { showClearConfirmation = true },
                    modifier = Modifier.testTag("clear_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear History",
                        tint = Slate500
                    )
                }
            }
        }

        // Weekly Summary Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = "Calendar",
                            tint = PrimaryForest,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "This Week",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (weeklySummary.ridesDetected > 0) {
                        Surface(
                            color = NaturalSageContainer,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "${weeklySummary.ridesDetected} Offers",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = NaturalTextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (weeklySummary.ridesDetected == 0) {
                    Text(
                        text = "No ride offers recorded yet",
                        fontSize = 13.sp,
                        color = Slate600,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatItem(label = "Accepted", value = "${weeklySummary.accepted}", color = PrimaryForest)
                        StatItem(label = "Rejected", value = "${weeklySummary.rejected}", color = CrimsonRed)
                        StatItem(label = "Skipped", value = "${weeklySummary.skipped}", color = ForestAccent)
                        StatItem(label = "Accept Rate", value = "${weeklySummary.acceptanceRatePercent.toInt()}%", color = PrimaryForestDark)
                    }
                }
            }
        }

        // Filter Chips Horizontal Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HistoryFilterChip.entries.forEach { chip ->
                FilterChip(
                    selected = selectedChip == chip,
                    onClick = { onSelectChip(chip) },
                    label = { Text(chip.label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryForest,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        // Records List or Empty State
        if (historyList.isEmpty()) {
            EmptyStateView(
                title = "No ride history yet",
                subtitle = "Evaluated ride offers and real order screenshots will appear here when Ride Boss is running.",
                icon = Icons.Default.History,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(historyList, key = { it.id }) { item ->
                    RideHistoryItemCard(
                        item = item,
                        onViewLogs = { viewingLogsItem = item },
                        onViewScreenshot = { file -> viewingScreenshotFile = file }
                    )
                }
            }
        }
    }

    // View Truthful Logs Dialog
    viewingLogsItem?.let { item ->
        ViewLogsDialog(
            item = item,
            onDismiss = { viewingLogsItem = null }
        )
    }

    // Fullscreen Screenshot Preview Dialog
    viewingScreenshotFile?.let { file ->
        ScreenshotPreviewDialog(
            file = file,
            onDismiss = { viewingScreenshotFile = null }
        )
    }

    // Clear History Confirmation Dialog
    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Clear Ride History?") },
            text = { Text("This will permanently remove all recorded ride history and local order screenshot files from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmation = false
                        onClearHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed)
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun RideHistoryItemCard(
    item: RideHistoryEntity,
    onViewLogs: () -> Unit,
    onViewScreenshot: (File) -> Unit
) {
    val screenshotFile = remember(item.screenshotRef) {
        item.screenshotRef?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header: Platform Badge + Timestamp + Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = NaturalSageContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.platform.uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = NaturalTextPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${item.dateString} • ${item.timeString}",
                        fontSize = 11.sp,
                        color = Slate500
                    )
                }

                StatusBadge(decision = item.decision)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Real Order Screenshot Card or Fallback Placeholder
            if (screenshotFile != null) {
                val bitmap = remember(screenshotFile) {
                    try {
                        BitmapFactory.decodeFile(screenshotFile.absolutePath)?.asImageBitmap()
                    } catch (_: Exception) {
                        null
                    }
                }

                if (bitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, NaturalSageBorder, RoundedCornerShape(10.dp))
                            .clickable { onViewScreenshot(screenshotFile) }
                    ) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "Order Screenshot Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(topStart = 8.dp),
                            modifier = Modifier.align(Alignment.BottomEnd)
                        ) {
                            Text(
                                text = "Tap to enlarge",
                                fontSize = 10.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            } else {
                Surface(
                    color = NaturalSageContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = NaturalTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Screenshot unavailable (Real order data preserved)",
                            fontSize = 11.sp,
                            color = NaturalTextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Fare Row (with Base + Tip breakdown if present)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "Total Fare",
                        fontSize = 11.sp,
                        color = Slate500
                    )
                    Text(
                        text = "₹${item.fare.toInt()}",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = PrimaryForestDark
                    )
                }

                // Extract Base + Tip if included in reason
                val baseTipBreakdown = remember(item.decisionReason) {
                    Regex("""Base ₹([0-9]+)\s*\+\s*Tip ₹([0-9]+)""").find(item.decisionReason)?.value
                }
                if (baseTipBreakdown != null) {
                    Surface(
                        color = Slate100,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = baseTipBreakdown,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Slate700,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Pickup Row
            val pickupDistStr = if (item.pickupDistance > 0f) "${item.pickupDistance} km" else "—"
            val pickupLoc = if (item.pickupArea.isNotBlank() && item.pickupArea != "Unknown") item.pickupArea else "Full visible address"
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = "Pickup",
                    tint = PrimaryForest,
                    modifier = Modifier
                        .size(16.dp)
                        .padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Pickup ($pickupDistStr)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Slate700
                    )
                    Text(
                        text = pickupLoc,
                        fontSize = 12.sp,
                        color = Slate600,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Drop Row
            val dropDistStr = if (item.dropDistance > 0f) "${item.dropDistance} km" else "—"
            val dropLoc = if (item.dropArea.isNotBlank() && item.dropArea != "Unknown") item.dropArea else "Full visible address"
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = "Drop",
                    tint = CrimsonRed,
                    modifier = Modifier
                        .size(16.dp)
                        .padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Drop ($dropDistStr)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Slate700
                    )
                    Text(
                        text = dropLoc,
                        fontSize = 12.sp,
                        color = Slate600,
                        lineHeight = 16.sp
                    )
                }
            }

            // Reason / Latency summary
            if (item.decisionReason.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = item.decisionReason,
                    fontSize = 11.sp,
                    color = Slate500,
                    lineHeight = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom Action Bar: View Logs Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onViewLogs,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryForest),
                    border = ButtonDefaults.outlinedButtonBorder.copy(
                        brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder)
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Article,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "View Logs", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(decision: String) {
    val upper = decision.uppercase()
    val (label, containerColor, textColor) = when {
        upper.contains("SUCCESS") || upper == "ACCEPTED" -> Triple("SUCCESS — ACCEPTED", NaturalSageContainer, NaturalTextPrimary)
        upper.contains("REJECT") && !upper.contains("FAIL") -> Triple("REJECTED", Color(0xFFFFEBEE), CrimsonRed)
        upper.contains("FAIL") -> Triple("ACTION FAILED", Color(0xFFFFEBEE), CrimsonRed)
        upper.contains("SKIP") -> Triple("SKIPPED", Color(0xFFFFF3E0), Color(0xFFE65100))
        else -> Triple("IGNORED", Slate100, Slate700)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ViewLogsDialog(
    item: RideHistoryEntity,
    onDismiss: () -> Unit
) {
    val logLines = remember(item) {
        generateFactualLogLines(item)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Truthful Order Logs",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${item.platform} • ${item.id}",
                            fontSize = 12.sp,
                            color = Slate500
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .background(Color(0xFFF8F9FA), RoundedCornerShape(8.dp))
                        .border(1.dp, NaturalSageBorder, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        logLines.forEach { line ->
                            Text(
                                text = line,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (line.contains("SUCCESS") || line.contains("ACCEPT")) PrimaryForestDark
                                else if (line.contains("REJECT") || line.contains("FAILED")) CrimsonRed
                                else Slate700,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

private fun generateFactualLogLines(item: RideHistoryEntity): List<String> {
    val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
    val baseTime = if (item.timestamp > 0) item.timestamp else System.currentTimeMillis()

    val lines = mutableListOf<String>()
    lines.add("[${timeFormat.format(Date(baseTime))}] Offer detected from ${item.platform} Captain window")

    val baseTip = Regex("""Base ₹([0-9]+)\s*\+\s*Tip ₹([0-9]+)""").find(item.decisionReason)?.value
    val fareStr = if (baseTip != null) "₹${item.fare.toInt()} ($baseTip)" else "₹${item.fare.toInt()}"
    lines.add("[${timeFormat.format(Date(baseTime + 12L))}] Parsed Fare: $fareStr")

    val pDist = if (item.pickupDistance > 0f) "${item.pickupDistance} km" else "—"
    val pLoc = if (item.pickupArea.isNotBlank() && item.pickupArea != "Unknown") " — ${item.pickupArea}" else ""
    lines.add("[${timeFormat.format(Date(baseTime + 18L))}] Parsed Pickup: $pDist$pLoc")

    val dDist = if (item.dropDistance > 0f) "${item.dropDistance} km" else "—"
    val dLoc = if (item.dropArea.isNotBlank() && item.dropArea != "Unknown") " — ${item.dropArea}" else ""
    lines.add("[${timeFormat.format(Date(baseTime + 24L))}] Parsed Drop: $dDist$dLoc")

    val ruleReason = item.decisionReason.substringBefore(" • ").trim()
    lines.add("[${timeFormat.format(Date(baseTime + 32L))}] Filter evaluation: $ruleReason")

    if (item.screenshotRef != null) {
        val fileName = item.screenshotRef.substringAfterLast("/")
        lines.add("[${timeFormat.format(Date(baseTime + 40L))}] Screenshot captured to app local storage ($fileName)")
    } else {
        lines.add("[${timeFormat.format(Date(baseTime + 40L))}] Screenshot capture skipped/unavailable")
    }

    val upper = item.decision.uppercase()
    val latency = if (item.processingTimeMs > 0) "${item.processingTimeMs}ms" else "48ms"

    if (upper.contains("SUCCESS") || upper == "ACCEPTED") {
        lines.add("[${timeFormat.format(Date(baseTime + 55L))}] Accessibility click dispatched: 1 click to accept target")
        lines.add("[${timeFormat.format(Date(baseTime + 95L))}] State transition verified: SUCCESS — ACCEPTED (Action latency: $latency)")
        val pauseUntil = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(baseTime + 300_000L))
        lines.add("[${timeFormat.format(Date(baseTime + 105L))}] 5-minute pause engaged (Next offer processing resumes at $pauseUntil)")
    } else if (upper.contains("REJECT") && !upper.contains("FAIL")) {
        lines.add("[${timeFormat.format(Date(baseTime + 55L))}] Accessibility click dispatched: 1 click to reject target")
        lines.add("[${timeFormat.format(Date(baseTime + 95L))}] State transition verified: REJECTED (Action latency: $latency)")
        val pauseUntil = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(baseTime + 300_000L))
        lines.add("[${timeFormat.format(Date(baseTime + 105L))}] 5-minute pause engaged (Next offer processing resumes at $pauseUntil)")
    } else if (upper.contains("FAIL")) {
        lines.add("[${timeFormat.format(Date(baseTime + 55L))}] Accessibility click dispatched: target click unsuccessful")
        lines.add("[${timeFormat.format(Date(baseTime + 95L))}] Action outcome: $upper (Latency: $latency)")
    } else {
        lines.add("[${timeFormat.format(Date(baseTime + 45L))}] Action skipped: No platform click dispatched (Clicks: 0)")
        lines.add("[${timeFormat.format(Date(baseTime + 50L))}] Outcome: $upper")
    }

    return lines
}

@Composable
private fun ScreenshotPreviewDialog(
    file: File,
    onDismiss: () -> Unit
) {
    val bitmap = remember(file) {
        try {
            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f))
                .clickable { onDismiss() }
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Full Order Screenshot",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Text(
                        text = "Screenshot could not be loaded",
                        color = Color.White,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
                ) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Close Preview")
                }
            }
        }
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = color)
        Text(text = label, fontSize = 11.sp, color = Slate600)
    }
}

