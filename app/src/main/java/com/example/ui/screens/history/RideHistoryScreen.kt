package com.example.ui.screens.history

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.database.RideHistoryEntity
import com.example.model.WeeklySummaryData
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.*
import com.example.viewmodel.HistoryFilterChip

@Composable
fun RideHistoryScreen(
    weeklySummary: WeeklySummaryData,
    historyList: List<RideHistoryEntity>,
    selectedChip: HistoryFilterChip,
    onSelectChip: (HistoryFilterChip) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
            .testTag("ride_history_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Screen Header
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
                    text = "Summary of processed ride offers",
                    fontSize = 13.sp,
                    color = Slate600
                )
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
                        text = "No ride data yet",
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
                        StatItem(label = "Rate", value = "${weeklySummary.acceptanceRatePercent.toInt()}%", color = PrimaryForestDark)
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
                subtitle = "Your ride records will appear here when supported Ride Boss ride integration is active.",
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(historyList, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                            width = 1.dp
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.platform,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryForest
                                )
                                Text(
                                    text = item.decision,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        item.decision.startsWith("ACCEPT", ignoreCase = true) -> PrimaryForest
                                        item.decision.startsWith("REJECT", ignoreCase = true) -> CrimsonRed
                                        item.decision.startsWith("SKIP", ignoreCase = true) -> ForestAccent
                                        else -> Slate600
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            val pickupStr = if (item.pickupDistance > 0f) "${item.pickupDistance} km" else "Unknown"
                            val dropStr = if (item.dropDistance > 0f) "${item.dropDistance} km" else "Unknown"
                            Text(
                                text = "Fare: ₹${item.fare.toInt()} • Pickup: $pickupStr • Drop: $dropStr",
                                fontSize = 12.sp,
                                color = Slate600
                            )
                            if (item.decisionReason.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Reason: ${item.decisionReason}",
                                    fontSize = 11.sp,
                                    color = Slate500,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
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
