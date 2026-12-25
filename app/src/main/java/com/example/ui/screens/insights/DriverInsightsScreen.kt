package com.example.ui.screens.insights

import com.example.model.pickupLocalityForInsights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.database.RideHistoryEntity
import com.example.model.RideHistoryOutcome
import com.example.model.classifyRideHistoryOutcome
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.theme.rideBossSoftSurface
import com.example.ui.theme.*
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun DriverInsightsScreen(
    historyList: List<RideHistoryEntity>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val realRecords = remember(historyList) {
        historyList.filterNot {
            it.id.startsWith("RH_MOCK-", ignoreCase = true) ||
                it.decisionReason.startsWith("[MOCK SIMULATION]", ignoreCase = true)
        }
    }
    val outcomes = remember(realRecords) {
        realRecords.map { classifyRideHistoryOutcome(it.decision, it.decisionReason) }
    }
    val accepted = outcomes.count { it == RideHistoryOutcome.ACCEPTED }
    val filtered = outcomes.count { it == RideHistoryOutcome.FILTERED }
    val notConfirmed = outcomes.count { it == RideHistoryOutcome.NOT_CONFIRMED }
    val skipped = outcomes.count { it == RideHistoryOutcome.SKIPPED }
    val acceptedOfferFare = remember(realRecords, outcomes) {
        realRecords.zip(outcomes).filter { it.second == RideHistoryOutcome.ACCEPTED }
            .sumOf { it.first.fare.toDouble() }
    }
    val averageProcessingMs = realRecords.takeIf { it.isNotEmpty() }
        ?.map { it.processingTimeMs.coerceAtLeast(0L) }
        ?.average()
        ?.toLong() ?: 0L
    val busiestHour = remember(realRecords) {
        realRecords.groupingBy {
            Calendar.getInstance().apply { timeInMillis = it.timestamp }.get(Calendar.HOUR_OF_DAY)
        }.eachCount().maxByOrNull { it.value }?.key
    }
    val busiestHourLabel = busiestHour?.let { hour ->
        val displayHour = if (hour % 12 == 0) 12 else hour % 12
        displayHour.toString() + if (hour < 12) " AM" else " PM"
    } ?: "—"
    val commonPickupArea = remember(realRecords) {
        val localities = realRecords.mapNotNull {
            pickupLocalityForInsights(it.pickupArea)
        }
        val commonKey = localities
            .groupingBy { it.lowercase(Locale.ROOT) }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
        commonKey?.let { key ->
            localities.firstOrNull { it.equals(key, ignoreCase = true) }
        }
    }
    val currencyFormat = remember { NumberFormat.getCurrencyInstance(Locale("en", "IN")) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .rideBossColorfulPageBackground()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.width(4.dp))
            SectionHeader(
                title = "Driver Insights",
                helperText = "A clear view of the ride offers recorded on this device.",
                eyebrow = "YOUR RIDE ACTIVITY",
                icon = Icons.Default.QueryStats,
                style = SectionHeaderStyle.PILL,
                modifier = Modifier.weight(1f)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InsightMetricCard("Offers recorded", realRecords.size.toString(), "Saved ride records", Color(0xFF3976C6), Modifier.weight(1f))
            InsightMetricCard("Accepted", accepted.toString(), "Recorded as accepted", PrimaryForest, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InsightMetricCard("Filtered", filtered.toString(), "Did not meet saved rules", CrimsonRed, Modifier.weight(1f))
            InsightMetricCard("Not confirmed", notConfirmed.toString(), "Outcome needs confirmation", AmberGoldDark, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InsightMetricCard("Skipped", skipped.toString(), "Recorded as skipped", Color(0xFF7655B5), Modifier.weight(1f))
            InsightMetricCard(
                "Average processing",
                if (realRecords.isEmpty()) "—" else "$averageProcessingMs ms",
                "Recorded local processing time",
                Color(0xFF168A91),
                Modifier.weight(1f)
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = rideBossSoftSurface(Color(0xFFE8F4EE), Color(0xFF24382D))),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideBossSoftSurface(Color(0xFF9CCAB0), Color(0xFF527D64))),
                width = 1.dp
            )
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Accepted offer value (estimate)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    if (realRecords.isEmpty()) "—" else currencyFormat.format(acceptedOfferFare),
                    fontSize = 27.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "This totals displayed fares for records marked accepted. It is not verified earnings, completed-trip income, or money received.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, contentDescription = null, tint = PrimaryForest)
                    Spacer(Modifier.width(8.dp))
                    Text("Activity patterns", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                InsightDetailRow("Most recorded offer hour", busiestHourLabel)
                InsightDetailRow("Most common pickup area", commonPickupArea ?: "Not enough data")
                InsightDetailRow(
                    "Acceptance rate",
                    if (realRecords.isEmpty()) "—" else "${(accepted * 100f / realRecords.size).toInt()}%"
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = AmberGoldDark)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Insights use locally saved ride-offer records. Simulator entries are excluded.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        if (realRecords.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    "No real ride records yet. Once Ride Boss records ride offers, your activity insights will appear here.",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun InsightMetricCard(
    title: String,
    value: String,
    caption: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.10f)),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(accent.copy(alpha = 0.45f)),
            width = 1.dp
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(title, fontSize = 11.sp, color = accent, fontWeight = FontWeight.Bold)
            Text(value, fontSize = 23.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.ExtraBold)
            Text(caption, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 13.sp)
        }
    }
}

@Composable
private fun InsightDetailRow(label: String, value: String) {
    if (value.length > 18) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            Text(
                value,
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.End
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                modifier = Modifier.weight(1.1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            Text(
                value,
                modifier = Modifier.weight(0.9f),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.End
            )
        }
    }
}
