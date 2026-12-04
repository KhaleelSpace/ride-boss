package com.example.ui.screens.history

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.database.RideHistoryEntity
import com.example.model.WeeklySummaryData
import com.example.model.RideHistoryOutcome
import com.example.model.classifyRideHistoryOutcome
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.theme.*
import com.example.viewmodel.HistoryFilterChip
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar

internal data class HistorySnapshotTotals(
    val totalOrders: Int = 0,
    val accepted: Int = 0,
    val filtered: Int = 0,
    val notConfirmed: Int = 0,
    val skipped: Int = 0,
    val acceptedFareRupees: Float = 0f
)

internal fun calculateHistorySnapshotTotals(records: List<RideHistoryEntity>): HistorySnapshotTotals {
    val realRecords = records.filterNot {
        it.id.startsWith("RH_MOCK-", ignoreCase = true) ||
            it.decisionReason.startsWith("[MOCK SIMULATION]", ignoreCase = true)
    }
    if (realRecords.isEmpty()) return HistorySnapshotTotals()
    val outcomes = realRecords.map {
        classifyRideHistoryOutcome(
            decision = it.decision,
            reason = it.decisionReason,
            isBundleOrder = it.decisionReason.contains("Bundle Order", ignoreCase = true) ||
                it.pickupArea.contains("Bundle Order", ignoreCase = true) ||
                it.dropArea.contains("Bundle Order", ignoreCase = true)
        )
    }
    val accepted = outcomes.count { it == RideHistoryOutcome.ACCEPTED }
    val filtered = outcomes.count {
        it == RideHistoryOutcome.FILTERED || it == RideHistoryOutcome.REJECTED
    }
    val acceptedFare = realRecords.indices
        .filter { outcomes[it] == RideHistoryOutcome.ACCEPTED }
        .sumOf { realRecords[it].fare.toDouble() }
        .toFloat()
    return HistorySnapshotTotals(
        totalOrders = realRecords.size,
        accepted = accepted,
        filtered = filtered,
        notConfirmed = outcomes.count { it == RideHistoryOutcome.NOT_CONFIRMED },
        skipped = outcomes.count { it == RideHistoryOutcome.SKIPPED },
        acceptedFareRupees = acceptedFare
    )
}

internal fun historyTimestampRange(
    period: String,
    nowMillis: Long = System.currentTimeMillis()
): LongRange {
    val today = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val start = (today.clone() as Calendar).apply {
        when (period.uppercase(Locale.ROOT)) {
            "YESTERDAY" -> add(Calendar.DAY_OF_YEAR, -1)
            "WEEK" -> add(Calendar.DAY_OF_YEAR, -6)
        }
    }
    val end = (today.clone() as Calendar).apply {
        if (!period.equals("YESTERDAY", ignoreCase = true)) add(Calendar.DAY_OF_YEAR, 1)
    }
    return start.timeInMillis until end.timeInMillis
}

@Composable
fun RideHistoryScreen(
    weeklySummary: WeeklySummaryData,
    historyList: List<RideHistoryEntity>,
    selectedChip: HistoryFilterChip,
    onSelectChip: (HistoryFilterChip) -> Unit,
    modifier: Modifier = Modifier,
    onClearHistory: () -> Unit = {},
    allHistory: List<RideHistoryEntity> = historyList
) {
    val context = LocalContext.current
    var selectedDateRange by remember { mutableStateOf("TODAY") }
    val currentDateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    val dateRange = remember(selectedDateRange, currentDateKey) {
        historyTimestampRange(selectedDateRange)
    }
    val sourceHistory = if (allHistory.isEmpty()) historyList else allHistory
    val snapshotRecords = remember(sourceHistory, dateRange) {
        sourceHistory.filter { it.timestamp in dateRange }
    }
    val displayHistory = remember(historyList, dateRange) {
        historyList.filter { it.timestamp in dateRange }
    }
    val snapshotTotals = remember(snapshotRecords) { calculateHistorySnapshotTotals(snapshotRecords) }
    var exportRows by remember { mutableStateOf(emptyList<RideHistoryEntity>()) }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val output = requireNotNull(context.contentResolver.openOutputStream(uri))
                output.bufferedWriter(Charsets.UTF_8).use { writer ->
                    val headers = listOf(
                        "Platform", "Date", "Time", "Offer Fare (INR)",
                        "Pickup Distance (km)", "Pickup Area", "Drop Distance (km)",
                        "Drop Area", "Decision", "Decision Reason", "Processing Time (ms)"
                    )
                    writer.appendLine(headers.joinToString(",") { csvCell(it) })
                    exportRows.forEach { ride ->
                        val values = listOf(
                            ride.platform,
                            ride.dateString,
                            ride.timeString,
                            String.format(Locale.US, "%.2f", ride.fare),
                            String.format(Locale.US, "%.2f", ride.pickupDistance),
                            ride.pickupArea,
                            String.format(Locale.US, "%.2f", ride.dropDistance),
                            ride.dropArea,
                            ride.decision,
                            ride.decisionReason,
                            ride.processingTimeMs.toString()
                        )
                        writer.appendLine(values.joinToString(",") { csvCell(it) })
                    }
                }
                Toast.makeText(context, "Exported ${exportRows.size} ride records.", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(context, "Could not export ride history.", Toast.LENGTH_LONG).show()
            }
        }
    }
    var viewingScreenshotFile by remember { mutableStateOf<File?>(null) }
    var showClearConfirmation by remember { mutableStateOf(false) }

    // LazyListState to ensure latest order at top is visible on open & on new order insertion
    val listState = rememberLazyListState()
    val newestRideId = displayHistory.firstOrNull()?.id
    var lastSeenNewestId by remember { mutableStateOf<String?>(null) }
    var initialScrolled by remember { mutableStateOf(false) }

    // A. When Ride History screen is opened: immediately show top of the list
    LaunchedEffect(displayHistory.isNotEmpty()) {
        if (displayHistory.isNotEmpty() && !initialScrolled) {
            initialScrolled = true
            lastSeenNewestId = newestRideId
            listState.scrollToItem(0)
        }
    }

    // B. When a genuinely NEW ride history record is added at the top:
    // smoothly scroll to the top to reveal the new order
    LaunchedEffect(newestRideId) {
        if (newestRideId != null) {
            if (lastSeenNewestId == null) {
                lastSeenNewestId = newestRideId
                listState.scrollToItem(0)
            } else if (newestRideId != lastSeenNewestId) {
                lastSeenNewestId = newestRideId
                listState.animateScrollToItem(0)
            }
        }
    }

    // When switching filter chips, show top of that filtered view
    LaunchedEffect(selectedChip, selectedDateRange) {
        if (displayHistory.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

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
            SectionHeader(
                title = "Ride History",
                helperText = "Your processed rides.",
                eyebrow = "RIDE RECORDS",
                icon = Icons.Default.History,
                style = SectionHeaderStyle.ICON_TILE,
                modifier = Modifier.weight(1f)
            )

            if (displayHistory.isNotEmpty()) {
                TextButton(
                    onClick = {
                        exportRows = displayHistory
                        exportLauncher.launch("ride-boss-history.csv")
                    },
                    modifier = Modifier.testTag("export_history_csv_button")
                ) {
                    Text("Export CSV", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(
                    onClick = { showClearConfirmation = true },
                    modifier = Modifier.testTag("clear_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear History",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Keep seven calendar days of order snapshots and allow direct day/week switching.
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("TODAY" to "Today", "YESTERDAY" to "Yesterday", "WEEK" to "Week").forEach { (key, label) ->
                FilterChip(
                    selected = selectedDateRange == key,
                    onClick = { selectedDateRange = key },
                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("history_period_$key"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryForest,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        // Period Snapshot Card
        Card(
            modifier = Modifier.fillMaxWidth().testTag("history_today_summary_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(
                    rideBossSoftSurface(Color(0xFFC7DAD7), Color(0xFF647D87))
                ),
                width = 1.dp
            )
        ) {
            // Blend all four outcome tints around the four stronger stat tiles.
            val todayBrush = Brush.horizontalGradient(
                listOf(
                    rideBossSoftSurface(RideHistoryTodayMint, RideHistoryTodayMintDark),
                    rideBossSoftSurface(RideHistoryTodayRose, RideHistoryTodayRoseDark),
                    rideBossSoftSurface(RideHistoryTodayAmber, RideHistoryTodayAmberDark),
                    rideBossSoftSurface(RideHistoryTodayBlue, RideHistoryTodayBlueDark)
                )
            )
            Column(modifier = Modifier.background(todayBrush).padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = "Calendar",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (selectedDateRange) {
                                "YESTERDAY" -> "Yesterday"
                                "WEEK" -> "Week"
                                else -> "Today"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Existing "XX Orders" pill/badge preserved as total count indicator
                    Surface(
                        color = rideBossSoftSurface(RideSoftLavender, RideSoftLavenderDark),
                        shape = RoundedCornerShape(50)
                    ) {
                        val orderCount = snapshotTotals.totalOrders
                        val ordersLabel = if (orderCount == 1) "1 Order" else "${orderCount} Orders"
                        Text(
                            text = ordersLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val accepted = snapshotTotals.accepted
                val filtered = snapshotTotals.filtered
                val notConfirmed = snapshotTotals.notConfirmed
                val skipped = snapshotTotals.skipped

                // Keep the four simple History totals: Accepted, Filtered, Not Confirmed, Skipped.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatItem(label = "Accepted", value = "$accepted", color = PrimaryForest)
                    StatItem(label = "Filtered", value = "$filtered", color = CrimsonRed)
                    StatItem(label = "Not Confirmed", value = "$notConfirmed", color = RideAccentAmber)
                    StatItem(label = "Skipped", value = "$skipped", color = RideAccentBlue)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Accepted Fare",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        color = rideBossSoftSurface(RideSoftMint, RideSoftMintDark),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "₹${String.format(Locale.US, "%.0f", snapshotTotals.acceptedFareRupees)}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (rideBossIsDarkTheme()) Color(0xFFA3F0BE) else PrimaryForestDark,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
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
        if (displayHistory.isEmpty()) {
            EmptyStateView(
                title = "No ride orders yet",
                subtitle = "Ride orders and screenshots will show here when Ride Boss is running.",
                icon = Icons.Default.History,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(displayHistory, key = { it.id }) { item ->
                    RideHistoryItemCard(
                        item = item,
                        onViewScreenshot = { file -> viewingScreenshotFile = file }
                    )
                }
            }
        }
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
            title = { Text("Clear ride history?") },
            text = { Text("This will delete all saved ride orders and screenshots from this phone.") },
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

internal fun sanitizeDisplayReason(reason: String): String {
    // Display-only: keep RideHistoryEntity.decisionReason intact for debugging.
    // Walk the engine's original evaluation order and show only its first real reason.
    val filterPrefix = Regex(
        """^(?:(?:Main Filter|Filter \d+|Extra Filter \d+|GO TO Custom)\s*:\s*)+""",
        RegexOption.IGNORE_CASE
    )
    val number = """([0-9]+(?:\.[0-9]+)?)"""
    val pickupTooFar = Regex(
        """\bPickup\s+${number}\s*km\s*(?:exceeds\s+maximum|>\s*Max)\s*${number}\s*km""",
        RegexOption.IGNORE_CASE
    )
    val dropTooFar = Regex(
        """\bDrop\s+${number}\s*km\s*(?:exceeds\s+maximum|>\s*Max)\s*${number}\s*km""",
        RegexOption.IGNORE_CASE
    )
    val fareTooLow = Regex(
        """\bFare\s*₹\s*${number}\s*is\s+below\s+minimum\s*₹\s*${number}""",
        RegexOption.IGNORE_CASE
    )
    val extraTooLow = Regex(
        """\bHeader\s+extra\s*₹\s*${number}\s*below\s+minimum\s*₹\s*${number}""",
        RegexOption.IGNORE_CASE
    )
    val goToMismatch = Regex(
        """^Drop area '(.+)' does not match any enabled GO TO area$""",
        RegexOption.IGNORE_CASE
    )

    val meaningful = reason.split("•").asSequence()
        .map { filterPrefix.replace(it.trim(), "").trim() }
        .filter { part ->
            part.isNotEmpty() &&
                !part.equals("No enabled filter matched", ignoreCase = true) &&
                !part.startsWith("Latency", ignoreCase = true) &&
                !part.startsWith("Clicks", ignoreCase = true) &&
                !part.contains("latency:", ignoreCase = true) &&
                !part.contains("clicks:", ignoreCase = true) &&
                !part.matches(Regex("""(?i)Bundle Order(?:\s*\+\s*Multi-Stop Order)?|Multi-Stop Order"""))
        }
        .firstOrNull() ?: return if (reason.contains("No enabled filter matched", ignoreCase = true)) {
            "No matching filter"
        } else {
            ""
        }

    fun String.shortNumber(): String =
        if (contains('.')) trimEnd('0').trimEnd('.') else this

    pickupTooFar.find(meaningful)?.let { match ->
        return "Pickup too far: ${match.groupValues[1].shortNumber()} km • Max ${match.groupValues[2].shortNumber()} km"
    }
    dropTooFar.find(meaningful)?.let { match ->
        return "Drop too far: ${match.groupValues[1].shortNumber()} km • Max ${match.groupValues[2].shortNumber()} km"
    }
    fareTooLow.find(meaningful)?.let { match ->
        return "Fare too low: ₹${match.groupValues[1].shortNumber()} • Min ₹${match.groupValues[2].shortNumber()}"
    }
    extraTooLow.find(meaningful)?.let { match ->
        return "Extra too low: ₹${match.groupValues[1].shortNumber()} • Min ₹${match.groupValues[2].shortNumber()}"
    }
    if (meaningful.contains("No verified +₹ extra", ignoreCase = true)) return "No extra amount found"
    if (meaningful.contains("Bundle Orders OFF", ignoreCase = true) ||
        meaningful.contains("Bundle ride", ignoreCase = true)
    ) return "Bundle ride"
    if (meaningful.contains("Pickup distance missing", ignoreCase = true) ||
        meaningful.contains("Pickup distance unknown", ignoreCase = true)
    ) return "Pickup distance missing"
    if (meaningful.contains("Drop distance missing", ignoreCase = true)) return "Drop distance missing"
    if (meaningful.contains("Accept not confirmed", ignoreCase = true)) return "Accept not confirmed"

    val goTo = goToMismatch.matchEntire(meaningful)
    if (goTo != null) {
        val area = goTo.groupValues[1].substringBefore(" - ").substringBefore(",").trim()
        return "Drop not in GO TO area: $area"
    }

    // Older/unknown reasons remain visible, without a filter-name list.
    // The History Text below also limits the result to two rendered lines.
    return meaningful
        .replace("<", "")
        .replace(">", "")
        .replace(Regex("""(?i)\bminimum\b"""), "Min")
        .replace(Regex("""(?i)\bmaximum\b"""), "Max")
        .take(100)
        .trim()
}

@Composable
private fun RideHistoryItemCard(
    item: RideHistoryEntity,
    onViewScreenshot: (File) -> Unit
) {
    val screenshotFile = remember(item.screenshotRef) {
        item.screenshotRef?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
    }
    val isBundleOrder = item.decisionReason.contains("Bundle Order", ignoreCase = true) ||
        item.pickupArea.contains("Bundle Order", ignoreCase = true) ||
        item.dropArea.contains("Bundle Order", ignoreCase = true)
    // Same classification as the status badge: only visual presentation changes.
    val outcome = classifyRideHistoryOutcome(item.decision, item.decisionReason, isBundleOrder)
    val cardColor = when (outcome) {
        RideHistoryOutcome.ACCEPTED -> rideBossSoftSurface(RideSoftMint, RideSoftMintDark)
        RideHistoryOutcome.REJECTED -> rideBossSoftSurface(Color(0xFFFFE0D8), Color(0xFF69352D))
        RideHistoryOutcome.FILTERED -> rideBossSoftSurface(RideSoftRose, RideSoftRoseDark)
        RideHistoryOutcome.NOT_CONFIRMED -> rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark)
        RideHistoryOutcome.SKIPPED -> rideBossSoftSurface(RideHistorySkippedBlue, RideHistorySkippedBlueDark)
    }
    val cardBorderColor = when (outcome) {
        RideHistoryOutcome.ACCEPTED -> rideBossSoftSurface(Color(0xFFB0DEC0), Color(0xFF507961))
        RideHistoryOutcome.REJECTED -> rideBossSoftSurface(Color(0xFFF0B9AA), Color(0xFF7F564D))
        RideHistoryOutcome.FILTERED -> rideBossSoftSurface(Color(0xFFF2C6D0), Color(0xFF85515F))
        RideHistoryOutcome.NOT_CONFIRMED -> rideBossSoftSurface(Color(0xFFEBD7AC), Color(0xFF82704B))
        RideHistoryOutcome.SKIPPED -> rideBossSoftSurface(Color(0xFFB4D7F4), Color(0xFF5B83A1))
    }
    val isDark = rideBossIsDarkTheme()
    val reasonColor = when (outcome) {
        RideHistoryOutcome.ACCEPTED -> if (isDark) Color(0xFFA3F0BE) else PrimaryForestDark
        RideHistoryOutcome.REJECTED -> if (isDark) Color(0xFFFFB4A7) else Color(0xFF9C2F1B)
        RideHistoryOutcome.FILTERED -> if (isDark) Color(0xFFFFA4AC) else CrimsonRed
        RideHistoryOutcome.NOT_CONFIRMED -> if (isDark) Color(0xFFFFCE7A) else RideAccentAmber
        RideHistoryOutcome.SKIPPED -> if (isDark) Color(0xFF98D4FF) else RideAccentBlue
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag("history_order_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(cardBorderColor),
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
                    val platformBadgeColor = when (item.platform.trim().lowercase(Locale.ROOT)) {
                        "rapido" -> rideBossSoftSurface(RideHistoryRapidoCream, RideHistoryRapidoCreamDark)
                        "uber" -> rideBossSoftSurface(RideHistoryUberGray, RideHistoryUberGrayDark)
                        "ola" -> rideBossSoftSurface(RideHistoryOlaLime, RideHistoryOlaLimeDark)
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    Surface(
                        color = platformBadgeColor,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.platform.uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${item.dateString} • ${item.timeString}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.decisionReason.startsWith("[MOCK SIMULATION]", ignoreCase = true)) {
                        Surface(
                            color = rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "MOCK",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFFFFCE7A) else Color(0xFFE65100),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    StatusBadge(
                        decision = item.decision,
                        reason = item.decisionReason,
                        isBundleOrder = isBundleOrder
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Real Order Screenshot Card (hidden completely if not available)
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "₹${item.fare.toInt()}",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isDark) Color(0xFFA3F0BE) else PrimaryForestDark
                    )
                }

                // Extract Base + Tip if included in reason
                val baseTipBreakdown = remember(item.decisionReason) {
                    Regex("""Base ₹([0-9]+)\s*\+\s*Tip ₹([0-9]+)""").find(item.decisionReason)?.value
                }
                if (baseTipBreakdown != null) {
                    Surface(
                        color = rideBossSoftSurface(RideSoftMint, RideSoftMintDark),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = baseTipBreakdown,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isDark) Color(0xFFA3F0BE) else PrimaryForestDark,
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
                    tint = MaterialTheme.colorScheme.primary,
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
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = pickupLoc,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = dropLoc,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }

            // Reason summary (latency and clicks removed)
            if (item.decisionReason.isNotBlank()) {
                val cleanReason = sanitizeDisplayReason(item.decisionReason)
                if (cleanReason.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = cleanReason,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = reasonColor,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    decision: String,
    reason: String = "",
    isBundleOrder: Boolean = false
) {
    val outcome = classifyRideHistoryOutcome(decision, reason, isBundleOrder)

    val isDark = rideBossIsDarkTheme()
    val (label, containerColor, textColor) = when (outcome) {
        RideHistoryOutcome.ACCEPTED -> Triple(
            "ACCEPTED", rideBossSoftSurface(RideSoftMint, RideSoftMintDark),
            if (isDark) Color(0xFFA3F0BE) else PrimaryForestDark
        )
        RideHistoryOutcome.REJECTED -> Triple(
            "REJECTED", rideBossSoftSurface(Color(0xFFFFE0D8), Color(0xFF69352D)),
            if (isDark) Color(0xFFFFB4A7) else Color(0xFF9C2F1B)
        )
        RideHistoryOutcome.FILTERED -> Triple(
            "FILTERED", rideBossSoftSurface(RideSoftRose, RideSoftRoseDark),
            if (isDark) Color(0xFFFFA4AC) else CrimsonRed
        )
        RideHistoryOutcome.NOT_CONFIRMED -> Triple(
            "NOT CONFIRMED", rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark),
            if (isDark) Color(0xFFFFCE7A) else RideAccentAmber
        )
        RideHistoryOutcome.SKIPPED -> Triple(
            "SKIPPED", rideBossSoftSurface(RideHistorySkippedBlue, RideHistorySkippedBlueDark),
            if (isDark) Color(0xFF98D4FF) else RideAccentBlue
        )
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
                        text = "Screenshot could not be opened",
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
                    Text("Close")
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
    val tileBackground = when (label) {
        "Accepted" -> rideBossSoftSurface(RideSoftMint, RideSoftMintDark)
        "Filtered" -> rideBossSoftSurface(RideSoftRose, RideSoftRoseDark)
        "Not Confirmed" -> rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark)
        "Skipped" -> rideBossSoftSurface(RideHistorySkippedBlue, RideHistorySkippedBlueDark)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val metricColor = if (rideBossIsDarkTheme()) {
        when (label) {
            "Accepted" -> Color(0xFFA3F0BE)
            "Filtered" -> Color(0xFFFFA4AC)
            "Not Confirmed" -> Color(0xFFFFCE7A)
            "Skipped" -> Color(0xFF98D4FF)
            else -> MaterialTheme.colorScheme.onSurface
        }
    } else color
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(min = 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tileBackground)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = metricColor)
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}



internal fun csvCell(value: String): String {
    val normalized = value.replace("\r", " ").replace("\n", " ")
    // Formula markers are dangerous even when preceded by spaces or a BOM.
    val firstMeaningful = normalized.firstOrNull { !it.isWhitespace() && it != '\uFEFF' }
    val safe = if (
        firstMeaningful == '=' || firstMeaningful == '+' ||
        firstMeaningful == '-' || firstMeaningful == '@'
    ) {
        "'$normalized"
    } else {
        normalized
    }
    return "\"" + safe.replace("\"", "\"\"") + "\""
}
