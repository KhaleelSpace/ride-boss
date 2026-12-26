package com.example.ui.screens.history

import com.example.model.TimeBasedDropTimeEstimator

import android.widget.Toast
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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
import com.example.ui.components.RideBossBrandHeader
import com.example.ui.theme.*
import com.example.viewmodel.HistoryFilterChip
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar

private const val HISTORY_FIRST_RECORD_INDEX = 6

internal data class HistorySnapshotTotals(
    val totalOrders: Int = 0,
    val accepted: Int = 0,
    val filtered: Int = 0,
    val notConfirmed: Int = 0,
    val skipped: Int = 0,
    val rejected: Int = 0,
    val acceptedFareRupees: Float = 0f,
    val observed: Int = 0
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
    val filtered = outcomes.count { it == RideHistoryOutcome.FILTERED }
    val acceptedFare = realRecords.indices
        .filter { outcomes[it] == RideHistoryOutcome.ACCEPTED }
        .sumOf { realRecords[it].fare.toDouble() }
        .toFloat()
    return HistorySnapshotTotals(
        totalOrders = realRecords.size,
        observed = outcomes.count { it == RideHistoryOutcome.OBSERVED },
        accepted = accepted,
        filtered = filtered,
        notConfirmed = outcomes.count { it == RideHistoryOutcome.NOT_CONFIRMED },
        skipped = outcomes.count { it == RideHistoryOutcome.SKIPPED },
        rejected = outcomes.count { it == RideHistoryOutcome.REJECTED },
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
private fun HistoryStatusTile(
    chip: HistoryFilterChip,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (chip) {
        HistoryFilterChip.ALL -> Color(0xFF397FB8)
        HistoryFilterChip.ACCEPTED -> PrimaryForest
        HistoryFilterChip.FILTERED -> CrimsonRed
        HistoryFilterChip.SKIPPED -> RideAccentBlue
        HistoryFilterChip.REJECTED -> CrimsonRed
        HistoryFilterChip.NOT_CONFIRMED -> RideAccentAmber
        HistoryFilterChip.OBSERVED -> Color(0xFF7767B8)
    }
    val icon = when (chip) {
        HistoryFilterChip.ALL -> Icons.Default.History
        HistoryFilterChip.ACCEPTED -> Icons.Default.CheckCircle
        HistoryFilterChip.FILTERED -> Icons.Default.FilterList
        HistoryFilterChip.SKIPPED -> Icons.Default.SkipNext
        HistoryFilterChip.REJECTED -> Icons.Default.Close
        HistoryFilterChip.NOT_CONFIRMED -> Icons.Default.Schedule
        HistoryFilterChip.OBSERVED -> Icons.Default.Visibility
    }
    val tileShape = RoundedCornerShape(15.dp)

    Column(
        modifier = modifier
            .height(84.dp)
            .clip(tileShape)
            .background(
                if (selected) accent.copy(alpha = 0.09f)
                else MaterialTheme.colorScheme.surface
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else rideBossConceptCardBorder(),
                shape = tileShape
            )
            .clickable(onClick = onClick)
            .testTag("history_status_${chip.name.lowercase(Locale.ROOT)}")
            .padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(accent.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = chip.label,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = count.toString(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = accent
        )
    }
}

@Composable
private fun HistoryCompactStat(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.heightIn(min = 66.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = rideBossConceptCardSurface()),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(rideBossConceptCardBorder()),
            width = 1.dp
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
fun RideHistoryScreen(
    weeklySummary: WeeklySummaryData,
    historyList: List<RideHistoryEntity>,
    selectedChip: HistoryFilterChip,
    onSelectChip: (HistoryFilterChip) -> Unit,
    modifier: Modifier = Modifier,
    onClearHistory: () -> Unit = {},
    allHistory: List<RideHistoryEntity> = historyList,
    onDeleteAcceptedRecord: (String) -> Unit = {}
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
    var recordIdPendingDeletion by remember { mutableStateOf<String?>(null) }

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
                listState.animateScrollToItem(HISTORY_FIRST_RECORD_INDEX)
            }
        }
    }

    // When switching filter chips, show top of that filtered view
    LaunchedEffect(selectedChip, selectedDateRange) {
        if (displayHistory.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    // One parent LazyColumn owns the entire page. The header, selectors, summary,
    // Accepted Fare, empty state and ride records all move together from the top.
    Box(
        modifier = modifier
            .fillMaxSize()
            .rideBossColorfulPageBackground()
            .testTag("ride_history_screen")
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("history_records_list"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 8.dp)
    ) {
        item(key = "history_brand_header") {
            RideBossBrandHeader()
        }
        item(key = "history_title_and_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelectChip(HistoryFilterChip.ALL) }
                        .testTag("history_title_select_all")
                        .padding(vertical = 3.dp)
                ) {
                    Text(
                        text = "Ride History (${snapshotTotals.totalOrders})",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (displayHistory.isNotEmpty()) {
                    TextButton(
                        onClick = { exportRows = displayHistory; exportLauncher.launch("ride-boss-history.csv") },
                        modifier = Modifier.testTag("export_history_csv_button")
                    ) { Text("Export CSV", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                    IconButton(onClick = { showClearConfirmation = true },
                        modifier = Modifier.size(40.dp).testTag("clear_history_button")) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear History",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item(key = "history_header_divider") {
            HorizontalDivider(color = rideBossConceptCardBorder())
        }
        item(key = "history_period_selector_item") {
            // Keep date switching horizontal while the complete page scrolls vertically.
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .testTag("history_period_selector"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("TODAY" to "Today", "YESTERDAY" to "Yesterday", "WEEK" to "Week").forEach { (key, label) ->
                    FilterChip(
                        selected = selectedDateRange == key,
                        onClick = { selectedDateRange = key },
                        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                        modifier = Modifier.testTag("history_period_$key"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PrimaryForest,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }
        item(key = "history_status_tiles_item") {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("history_outcome_filters"),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HistoryFilterChip.entries.filter { it != HistoryFilterChip.OBSERVED }.forEach { chip ->
                    val count = when (chip) {
                        HistoryFilterChip.ALL -> snapshotTotals.totalOrders
                        HistoryFilterChip.ACCEPTED -> snapshotTotals.accepted
                        HistoryFilterChip.FILTERED -> snapshotTotals.filtered
                        HistoryFilterChip.SKIPPED -> snapshotTotals.skipped
                        HistoryFilterChip.REJECTED -> snapshotTotals.rejected
                        HistoryFilterChip.NOT_CONFIRMED -> snapshotTotals.notConfirmed
                        HistoryFilterChip.OBSERVED -> snapshotTotals.observed
                    }
                    HistoryStatusTile(
                        chip = chip,
                        count = count,
                        selected = selectedChip == chip,
                        onClick = { onSelectChip(chip) },
                        modifier = Modifier.width(92.dp)
                    )
                }
            }
        }
        if (displayHistory.isEmpty()) {
            item(key = "history_empty_state") {
                EmptyStateView(
                    title = "No ride orders yet",
                    subtitle = "Ride orders and screenshots will show here when Ride Boss is running.",
                    icon = Icons.Default.History,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp)
                )
            }
        } else {
            items(displayHistory, key = { it.id }) { item ->
                RideHistoryItemCard(
                    item = item,
                    onViewScreenshot = { file -> viewingScreenshotFile = file },
                    onDeleteAcceptedRecord = { recordId -> recordIdPendingDeletion = recordId }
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

    recordIdPendingDeletion?.let { recordId ->
        AlertDialog(
            onDismissRequest = { recordIdPendingDeletion = null },
            title = { Text("Delete accepted record?") },
            text = { Text("This removes this order and its saved screenshot from Ride Boss History only. It does not cancel the ride in Rapido.") },
            confirmButton = {
                Button(
                    onClick = {
                        recordIdPendingDeletion = null
                        onDeleteAcceptedRecord(recordId)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
                    modifier = Modifier.testTag("confirm_delete_accepted_history")
                ) { Text("Delete record") }
            },
            dismissButton = {
                TextButton(onClick = { recordIdPendingDeletion = null }) { Text("Keep record") }
            }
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

internal fun acceptedHistoryMatchSummary(reason: String): String {
    val timeBased = Regex(
        """(?i)(?:TB F(\d+)|TIME-BASED FILTER (\d+))\s+(MATCHED|NOT MATCHED)\s*\|\s*Fare\s*₹?([0-9]+(?:\.[0-9]+)?|N/A)\s*/\s*₹?([0-9]+(?:\.[0-9]+)?|N/A)\s*(PASS|FAIL)\s*\|\s*Pickup\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*/\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*km\s*(PASS|FAIL)\s*\|\s*Drop\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*/\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*min\s*(PASS|FAIL)"""
    ).find(reason)
    val pureFilter = Regex(
        """(?i)PURE FILTER (MATCHED|CLOSEST): (Main Filter|Filter \d+|Extra Filter \d+) (MATCHED|NOT MATCHED)(?: \| (Fare|Extra \+₹)\s*₹?([0-9]+(?:\.[0-9]+)?|N/A)/₹?([0-9]+(?:\.[0-9]+)?|N/A) (PASS|FAIL))?(?: \| Pickup ([0-9]+(?:\.[0-9]+)?|N/A)/([0-9]+(?:\.[0-9]+)?|N/A) km (PASS|FAIL))?(?: \| Drop ([0-9]+(?:\.[0-9]+)?|N/A)/([0-9]+(?:\.[0-9]+)?|N/A) km (PASS|FAIL))?"""
    ).find(reason)

    fun mark(value: String) = if (value.equals("PASS", true)) "✓" else "✗"
    val base = when {
        timeBased != null -> {
            val g = timeBased.groupValues
            val row = g[1].ifBlank { g[2] }
            "TB F$row ${g[3].uppercase(Locale.ROOT)}" +
                " · Fare ₹${g[4]}/₹${g[5]} ${mark(g[6])}" +
                " · Pickup ${g[7]}/${g[8]} km ${mark(g[9])}" +
                " · Drop ${g[10]}/${g[11]} min ${mark(g[12])}"
        }
        pureFilter != null -> {
            val g = pureFilter.groupValues
            val heading = if (g[1].equals("CLOSEST", true)) {
                "Closest Pure Filter: ${g[2]} NOT MATCHED"
            } else "${g[2]} MATCHED"
            buildList {
                add(heading)
                if (g[4].isNotBlank()) {
                    val extra = g[4].equals("Extra +₹", true)
                    val amountLabel = if (extra) "Extra +₹" else "Fare ₹"
                    val actualPrefix = ""
                    val limitPrefix = if (extra) "+" else ""
                    add("$amountLabel$actualPrefix${g[5]}/$limitPrefix₹${g[6]} ${mark(g[7])}")
                }
                if (g[8].isNotBlank()) add("Pickup ${g[8]}/${g[9]} km ${mark(g[10])}")
                if (g[11].isNotBlank()) {
                    add("Drop ${g[11]}/${g[12]} km ${mark(g[13])}")
                    TimeBasedDropTimeEstimator.estimateMinutes(g[11].toFloatOrNull())?.let { minutes ->
                        add("Drop time ~${minutes} min (estimate)")
                    }
                }
            }.joinToString(" · ")
        }
        else -> sanitizeDisplayReason(reason)
    }

    val matchedArea = Regex(
        """Matched (NO GO|GO TO|Pickup Block|Generic)?\s*(?:Area|Locality|Word) '([^']+)'""",
        RegexOption.IGNORE_CASE
    ).find(reason)
    val areaName = matchedArea?.groupValues?.getOrNull(2)?.trim()
    val areaType = matchedArea?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
        ?: when {
            reason.contains("NO GO", ignoreCase = true) || reason.contains("Danger", ignoreCase = true) -> "NO GO"
            reason.contains("GO TO", ignoreCase = true) -> "GO TO"
            else -> "Matched"
        }
    val areaSummary = areaName?.takeIf { it.isNotBlank() }?.let {
        if (areaType == "Matched") "Matched area: '$it'" else "$areaType matched area: '$it'"
    } ?: when {
        reason.contains("outside enabled GO TO areas", ignoreCase = true) ||
            reason.contains("does not match any enabled GO TO area", ignoreCase = true) ->
            "GO TO mismatch: drop is outside enabled areas ✗"
        reason.contains("NO GO", ignoreCase = true) && reason.contains("Reject", ignoreCase = true) ->
            "NO GO restriction matched ✗"
        else -> null
    }

    return listOfNotNull(
        base.takeIf { it.isNotBlank() },
        areaSummary
    ).distinct().joinToString(" · ")
}

internal fun sanitizeDisplayReason(reason: String): String {
    // Display-only: keep RideHistoryEntity.decisionReason intact for debugging.
    // Normalize legacy mojibake separators already stored by earlier builds before splitting metadata.
    val normalizedReason = reason
        .replace("â€¢", "•")
        .replace("â†’", "•")
        .replace("â€”", "—")
        .replace("â€“", "–")
    val timeBasedReason = Regex(
        """(?i)(?:TB F\d+|TIME-BASED FILTER \d+)\s+(?:MATCHED|NOT MATCHED).*"""
    ).find(normalizedReason)?.value
    if (!timeBasedReason.isNullOrBlank()) {
        val readableTimeBasedReason = timeBasedReason
            .replace(Regex("""(?i)\bTB F(\d+)\b"""), "TIME-BASED FILTER $1")
            .replace(" \u00C2\u00B7 ", " | ")
            .replace(" \u00B7 ", " | ")
            .replace("\u2713", "PASS")
            .replace("\u2717", "FAIL")
            .replace("\u00D7", "FAIL")
            .replace(Regex("""\s*\|\s*"""), " | ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return readableTimeBasedReason.take(200)
    }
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

    val meaningful = normalizedReason.split("•").asSequence()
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
        .firstOrNull() ?: return if (normalizedReason.contains("No enabled filter matched", ignoreCase = true)) {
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
internal fun acceptedHistoryMatchSummary(reason: String): String {
    val timeBased = Regex(
        """(?i)(?:TB F(\d+)|TIME-BASED FILTER (\d+))\s+(MATCHED|NOT MATCHED)\s*\|\s*Fare\s*₹?([0-9]+(?:\.[0-9]+)?|N/A)\s*/\s*₹?([0-9]+(?:\.[0-9]+)?|N/A)\s*(PASS|FAIL)\s*\|\s*Pickup\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*/\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*km\s*(PASS|FAIL)\s*\|\s*Drop\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*/\s*([0-9]+(?:\.[0-9]+)?|N/A)\s*min\s*(PASS|FAIL)"""
    ).find(reason)
    val pureFilter = Regex(
        """(?i)PURE FILTER (MATCHED|CLOSEST): (Main Filter|Filter \d+|Extra Filter \d+) (MATCHED|NOT MATCHED)(?: \| (Fare|Extra \+₹)\s*₹?([0-9]+(?:\.[0-9]+)?|N/A)/₹?([0-9]+(?:\.[0-9]+)?|N/A) (PASS|FAIL))?(?: \| Pickup ([0-9]+(?:\.[0-9]+)?|N/A)/([0-9]+(?:\.[0-9]+)?|N/A) km (PASS|FAIL))?(?: \| Drop ([0-9]+(?:\.[0-9]+)?|N/A)/([0-9]+(?:\.[0-9]+)?|N/A) km (PASS|FAIL))?"""
    ).find(reason)

    fun mark(value: String) = if (value.equals("PASS", true)) "✓" else "✗"
    val base = when {
        timeBased != null -> {
            val g = timeBased.groupValues
            val row = g[1].ifBlank { g[2] }
            "TB F$row ${g[3].uppercase(Locale.ROOT)}" +
                " · Fare ₹${g[4]}/₹${g[5]} ${mark(g[6])}" +
                " · Pickup ${g[7]}/${g[8]} km ${mark(g[9])}" +
                " · Drop ${g[10]}/${g[11]} min ${mark(g[12])}"
        }
        pureFilter != null -> {
            val g = pureFilter.groupValues
            val heading = if (g[1].equals("CLOSEST", true)) {
                "Closest Pure Filter: ${g[2]} NOT MATCHED"
            } else "${g[2]} MATCHED"
            buildList {
                add(heading)
                if (g[4].isNotBlank()) {
                    val extra = g[4].equals("Extra +₹", true)
                    val amountLabel = if (extra) "Extra +₹" else "Fare ₹"
                    val actualPrefix = ""
                    val limitPrefix = if (extra) "+" else ""
                    add("$amountLabel$actualPrefix${g[5]}/$limitPrefix₹${g[6]} ${mark(g[7])}")
                }
                if (g[8].isNotBlank()) add("Pickup ${g[8]}/${g[9]} km ${mark(g[10])}")
                if (g[11].isNotBlank()) {
                    add("Drop ${g[11]}/${g[12]} km ${mark(g[13])}")
                    TimeBasedDropTimeEstimator.estimateMinutes(g[11].toFloatOrNull())?.let { minutes ->
                        add("Drop time ~${minutes} min (estimate)")
                    }
                }
            }.joinToString(" · ")
        }
        else -> sanitizeDisplayReason(reason)
    }

    val matchedArea = Regex(
        """Matched (NO GO|GO TO|Pickup Block|Generic)?\s*(?:Area|Locality|Word) '([^']+)'""",
        RegexOption.IGNORE_CASE
    ).find(reason)
    val areaName = matchedArea?.groupValues?.getOrNull(2)?.trim()
    val areaType = matchedArea?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
        ?: when {
            reason.contains("NO GO", ignoreCase = true) || reason.contains("Danger", ignoreCase = true) -> "NO GO"
            reason.contains("GO TO", ignoreCase = true) -> "GO TO"
            else -> "Matched"
        }
    val areaSummary = areaName?.takeIf { it.isNotBlank() }?.let {
        if (areaType == "Matched") "Matched area: '$it'" else "$areaType matched area: '$it'"
    } ?: when {
        reason.contains("outside enabled GO TO areas", ignoreCase = true) ||
            reason.contains("does not match any enabled GO TO area", ignoreCase = true) ->
            "GO TO mismatch: drop is outside enabled areas ✗"
        reason.contains("NO GO", ignoreCase = true) && reason.contains("Reject", ignoreCase = true) ->
            "NO GO restriction matched ✗"
        else -> null
    }

    return listOfNotNull(
        base.takeIf { it.isNotBlank() },
        areaSummary
    ).distinct().joinToString(" · ")
}


private fun RideHistoryItemCard(
    item: RideHistoryEntity,
    onViewScreenshot: (File) -> Unit,
    onDeleteAcceptedRecord: (String) -> Unit
) {
    val screenshotFile = remember(item.screenshotRef) {
        item.screenshotRef?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
    }
    val screenshotBitmap = remember(screenshotFile) {
        try { screenshotFile?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() } }
        catch (_: Exception) { null }
    }
    val isBundleOrder = item.decisionReason.contains("Bundle Order", ignoreCase = true) ||
        item.pickupArea.contains("Bundle Order", ignoreCase = true) ||
        item.dropArea.contains("Bundle Order", ignoreCase = true)
    // Same classification as the status badge: only visual presentation changes.
    val outcome = classifyRideHistoryOutcome(item.decision, item.decisionReason, isBundleOrder)
    val cardBorderColor = when (outcome) {
        RideHistoryOutcome.ACCEPTED -> rideBossSoftSurface(Color(0xFFB0DEC0), Color(0xFF507961))
        RideHistoryOutcome.REJECTED -> rideBossSoftSurface(Color(0xFFF0B9AA), Color(0xFF7F564D))
        RideHistoryOutcome.FILTERED -> rideBossSoftSurface(Color(0xFFF2C6D0), Color(0xFF85515F))
        RideHistoryOutcome.NOT_CONFIRMED -> rideBossSoftSurface(Color(0xFFEBD7AC), Color(0xFF82704B))
        RideHistoryOutcome.SKIPPED -> rideBossSoftSurface(Color(0xFFB4D7F4), Color(0xFF5B83A1))
        RideHistoryOutcome.OBSERVED -> rideBossSoftSurface(Color(0xFFE5D9F7), Color(0xFF7754A2))
    }
    val isDark = rideBossIsDarkTheme()
    val reasonColor = when (outcome) {
        RideHistoryOutcome.ACCEPTED -> if (isDark) Color(0xFFA3F0BE) else PrimaryForestDark
        RideHistoryOutcome.REJECTED -> if (isDark) Color(0xFFFFB4A7) else Color(0xFF9C2F1B)
        RideHistoryOutcome.FILTERED -> if (isDark) Color(0xFFFFA4AC) else CrimsonRed
        RideHistoryOutcome.NOT_CONFIRMED -> if (isDark) Color(0xFFFFCE7A) else RideAccentAmber
        RideHistoryOutcome.SKIPPED -> if (isDark) Color(0xFF98D4FF) else RideAccentBlue
        RideHistoryOutcome.OBSERVED -> if (isDark) Color(0xFFD5B8FF) else Color(0xFF69439A)
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag("history_order_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(cardBorderColor),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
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

            // Fare stays prominent; screenshot remains available as a compact tap-to-enlarge preview.
            val baseTipBreakdown = remember(item.decisionReason) {
                Regex("""Base ₹([0-9]+)\s*\+\s*Tip ₹([0-9]+)""").find(item.decisionReason)?.value
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Total Fare", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("₹${item.fare.toInt()}", fontSize = 19.sp, fontWeight = FontWeight.Black,
                        color = if (isDark) Color(0xFFA3F0BE) else PrimaryForestDark)
                    if (baseTipBreakdown != null) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Surface(color = rideBossSoftSurface(RideSoftMint, RideSoftMintDark), shape = RoundedCornerShape(6.dp)) {
                            Text(baseTipBreakdown, fontSize = 10.sp, fontWeight = FontWeight.Medium,
                                color = if (isDark) Color(0xFFA3F0BE) else PrimaryForestDark,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                        }
                    }
                }
                if (screenshotFile != null && screenshotBitmap != null) {
                    Box(
                        modifier = Modifier.width(76.dp).height(88.dp).clip(RoundedCornerShape(9.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(9.dp))
                            .clickable { onViewScreenshot(screenshotFile) }
                            .testTag("history_screenshot_thumbnail")
                    ) {
                        Image(bitmap = screenshotBitmap, contentDescription = "Order Screenshot Preview",
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Surface(color = Color.Black.copy(alpha = 0.58f),
                            shape = RoundedCornerShape(topStart = 8.dp), modifier = Modifier.align(Alignment.BottomEnd)) {
                            Text("View", fontSize = 9.sp, color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(7.dp))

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pickup ($pickupDistStr)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = pickupLoc,
                        modifier = Modifier.fillMaxWidth().testTag("history_pickup_address"),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Drop ($dropDistStr)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = dropLoc,
                        modifier = Modifier.fillMaxWidth().testTag("history_drop_address"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }

            // All History outcomes use a SmartDrivo-style reason panel. The decision itself
            // remains untouched; only the explanation and visual status are formatted here.
            if (item.decisionReason.isNotBlank()) {
                val historySummary = acceptedHistoryMatchSummary(item.decisionReason)
                if (historySummary.isNotBlank()) {
                    val panelBackground = when (outcome) {
                        RideHistoryOutcome.ACCEPTED -> rideBossSoftSurface(RideSoftMint, RideSoftMintDark)
                        RideHistoryOutcome.REJECTED -> rideBossSoftSurface(Color(0xFFFFE0D8), Color(0xFF69352D))
                        RideHistoryOutcome.FILTERED, RideHistoryOutcome.NOT_CONFIRMED,
                        RideHistoryOutcome.SKIPPED -> rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark)
                        RideHistoryOutcome.OBSERVED -> rideBossSoftSurface(Color(0xFFEAE5FF), Color(0xFF3E3568))
                    }
                    val panelIcon = when (outcome) {
                        RideHistoryOutcome.ACCEPTED -> Icons.Default.CheckCircle
                        RideHistoryOutcome.REJECTED -> Icons.Default.Close
                        RideHistoryOutcome.FILTERED, RideHistoryOutcome.SKIPPED -> Icons.Default.Info
                        RideHistoryOutcome.NOT_CONFIRMED -> Icons.Default.Schedule
                        RideHistoryOutcome.OBSERVED -> Icons.Default.Visibility
                    }
                    val panelTitle = when (outcome) {
                        RideHistoryOutcome.ACCEPTED -> "Order Accepted"
                        RideHistoryOutcome.REJECTED -> "Order Rejected"
                        RideHistoryOutcome.FILTERED, RideHistoryOutcome.SKIPPED -> "Order Ignored"
                        RideHistoryOutcome.NOT_CONFIRMED -> "Accept Not Confirmed"
                        RideHistoryOutcome.OBSERVED -> "Order Observed"
                    }
                    val autoRejectPrefix = outcome == RideHistoryOutcome.REJECTED &&
                        (item.decisionReason.contains("No enabled filter matched", ignoreCase = true) ||
                            Regex("""(?i)(?:TB F\d+|TIME-BASED FILTER \d+) NOT MATCHED""")
                                .containsMatchIn(item.decisionReason))
                    val hasFailureDetail = outcome != RideHistoryOutcome.ACCEPTED &&
                        Regex("""(?i)(too far|too low|not matched|does not match|outside enabled|NO GO|exceeds|below|blocked|reject)""")
                            .containsMatchIn(item.decisionReason)
                    val markedSummary = if (hasFailureDetail && !historySummary.contains("✗")) {
                        "✗ $historySummary"
                    } else historySummary
                    val displaySummary = if (autoRejectPrefix) "Auto Reject: $markedSummary" else markedSummary
                    val summaryAnnotated = buildAnnotatedString {
                        var cursor = 0
                        Regex("[✓✗]").findAll(displaySummary).forEach { match ->
                            append(displaySummary.substring(cursor, match.range.first))
                            val markColor = when (match.value) {
                                "✗" -> if (isDark) Color(0xFFFF8A80) else Color(0xFFC62828)
                                else -> if (isDark) Color(0xFFA3F0BE) else Color(0xFF16834A)
                            }
                            withStyle(SpanStyle(color = markColor, fontWeight = FontWeight.Black)) {
                                append(match.value)
                            }
                            cursor = match.range.last + 1
                        }
                        append(displaySummary.substring(cursor))
                    }
                    Spacer(modifier = Modifier.height(7.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(panelBackground)
                            .border(1.dp, cardBorderColor, RoundedCornerShape(10.dp))
                            .padding(horizontal = 9.dp, vertical = 7.dp)
                            .testTag("history_reason_panel")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = panelIcon,
                                contentDescription = null,
                                tint = reasonColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = panelTitle,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = reasonColor
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = summaryAnnotated,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFE7EDF3) else Color(0xFF263238),
                            lineHeight = 14.sp,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

            if (outcome == RideHistoryOutcome.ACCEPTED) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { onDeleteAcceptedRecord(item.id) }, modifier = Modifier.testTag("delete_accepted_history_" + item.id)) {
                        Text(text = "Cancel record", color = CrimsonRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
        RideHistoryOutcome.OBSERVED -> Triple(
            "OBSERVED", rideBossSoftSurface(Color(0xFFEAE5FF), Color(0xFF3E3568)),
            if (isDark) Color(0xFFD0C2FF) else Color(0xFF574493)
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
    color: Color,
    modifier: Modifier = Modifier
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
        modifier = modifier.height(50.dp).clip(RoundedCornerShape(9.dp)).background(tileBackground)
            .padding(horizontal = 2.dp, vertical = 5.dp)
    ) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Black, color = metricColor)
        Text(label, fontSize = 9.sp, lineHeight = 10.sp, color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center, maxLines = 2)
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
