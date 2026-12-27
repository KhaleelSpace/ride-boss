package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TimeBasedOrderFilter
import com.example.model.TimeBasedOrderFilterLimits
import com.example.ui.theme.rideBossSoftSurface
import java.util.UUID
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.height

private data class TimeBasedFilterDraft(
    val id: String,
    val enabled: Boolean,
    val minFare: String,
    val maxPickup: String,
    val maxDropMinutes: String
) {
    fun toRule(): TimeBasedOrderFilter? {
        fun parse(value: String): Float? {
            if (value.isBlank()) return null
            return value.trim().toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                ?: Float.NaN
        }
        val fare = parse(minFare)
        val pickup = parse(maxPickup)
        val drop = parse(maxDropMinutes)
        if (fare == null && pickup == null && drop == null) return null
        if (listOf(fare, pickup, drop).any { it?.isNaN() == true }) return null
        return TimeBasedOrderFilter(
            id = id,
            enabled = enabled,
            minFareRupees = fare,
            maxPickupKm = pickup,
            maxDropTimeMinutes = drop
        )
    }

    fun complete(): Boolean =
        minFare.trim().toFloatOrNull()?.let { it.isFinite() && it >= 0f } == true &&
            maxPickup.trim().toFloatOrNull()?.let { it.isFinite() && it >= 0f } == true &&
            maxDropMinutes.trim().toFloatOrNull()?.let { it.isFinite() && it >= 0f } == true
}

@Composable
fun TimeBasedOrderFiltersCard(
    rules: List<TimeBasedOrderFilter>,
    masterEnabled: Boolean,
    onSave: (List<TimeBasedOrderFilter>) -> Unit,
    onMasterEnabledChange: (Boolean) -> Unit,
    actionSnackbarHost: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val accent = rideBossSoftSurface(Color(0xFF00796B), Color(0xFF72E2D1))
    val cardSurface = rideBossSoftSurface(Color(0xFFEAF7F5), Color(0xFF173B38))
    val rowSurface = rideBossSoftSurface(Color(0xFFF7FCFB), Color(0xFF204944))
    val border = rideBossSoftSurface(Color(0xFFA7D5CE), Color(0xFF397A72))
    fun draftsFromRules(source: List<TimeBasedOrderFilter>) = source.map {
        TimeBasedFilterDraft(
            id = it.id,
            enabled = it.enabled,
            minFare = it.minFareRupees?.let(::formatNumber).orEmpty(),
            maxPickup = it.maxPickupKm?.let(::formatNumber).orEmpty(),
            maxDropMinutes = it.maxDropTimeMinutes?.let(::formatNumber).orEmpty()
        )
    }
    var drafts by remember { mutableStateOf(draftsFromRules(rules)) }
    var lastPersistedRules by remember { mutableStateOf(rules) }

    // A master bulk-toggle changes only persisted enabled flags. Preserve any unsaved
    // input text and newly added draft rows while refreshing those flags from DataStore.
    // A normal Save (criteria/order/IDs changed) still refreshes the drafts from persisted data.
    LaunchedEffect(rules) {
        if (rules != lastPersistedRules) {
            val onlyEnabledFlagsChanged =
                rules.size == lastPersistedRules.size &&
                    rules.zip(lastPersistedRules).all { (current, previous) ->
                        current.copy(enabled = previous.enabled) == previous
                    }

            if (onlyEnabledFlagsChanged) {
                val enabledById = rules.associate { it.id to it.enabled }
                drafts = drafts.map { draft ->
                    enabledById[draft.id]?.let { enabled -> draft.copy(enabled = enabled) } ?: draft
                }
            } else {
                drafts = draftsFromRules(rules)
            }
            lastPersistedRules = rules
        }
    }
    var expanded by remember { mutableStateOf(true) }
    var validationMessage by remember { mutableStateOf<String?>(null) }
    val enabledCount = drafts.count { it.enabled }
    val feedbackScope = rememberCoroutineScope()

    Card(
        modifier = modifier.fillMaxWidth().testTag("time_based_filters_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = cardSurface),
        border = BorderStroke(1.5.dp, border)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Time-Based Order Filters (Max 10)",
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${drafts.size}/10 added  â€¢  $enabledCount ON",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "Show", color = accent, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Time-Based Filters master",
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
    if (masterEnabled) "ON — Active" else "OFF — Paused",
    color = if (masterEnabled) accent else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
    fontSize = 12.sp,
    fontWeight = FontWeight.Bold
)
                }
                Switch(
                    checked = masterEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && drafts.any { !it.complete() }) {
                            val message =
                                "Complete Min Fare, Pickup km and Drop min in every rule before turning the master ON."
                            validationMessage = message
                            feedbackScope.launch { actionSnackbarHost.showSnackbar(message) }
                        } else {
                            drafts = drafts.map { it.copy(enabled = enabled) }
                            validationMessage = null
                            onMasterEnabledChange(enabled)
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent),
                    modifier = Modifier.testTag("time_based_master_switch")
                )
            }

            if (expanded) {
                Text(
                    "Same row = AND • Enabled rows = OR. Drop-time estimates include a 7 min buffer; they are not live traffic ETAs.",
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
                drafts.forEachIndexed { index, draft ->
                    Card(
                        shape = RoundedCornerShape(13.dp),
                        colors = CardDefaults.cardColors(containerColor = rowSurface),
                        border = BorderStroke(1.dp, border)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(9.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Rule ${index + 1}",
                                    modifier = Modifier.weight(1f),
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = if (draft.enabled) "ON" else "OFF",
                                    modifier = Modifier.width(40.dp),
                                    color = if (draft.enabled) accent else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Switch(
                                    checked = draft.enabled,
                                    enabled = masterEnabled,
                                    onCheckedChange = { checked ->
                                        if (!checked || draft.complete()) {
                                            drafts = drafts.mapIndexed { i, row ->
                                                if (i == index) row.copy(enabled = checked) else row
                                            }
                                            validationMessage = null
                                            feedbackScope.launch {
                                                actionSnackbarHost.showSnackbar(
                                                    "Time-Based Rule ${index + 1} turned ${if (checked) "ON" else "OFF"}. Tap Save to apply."
                                                )
                                            }
                                        } else {
                                            val message = "Complete all three values before enabling Rule ${index + 1}."
                                            validationMessage = message
                                            feedbackScope.launch {
                                                actionSnackbarHost.showSnackbar(message)
                                            }
                                        }
                                    },
                                    colors = SwitchDefaults.colors(checkedTrackColor = accent),
                                    modifier = Modifier.testTag("time_based_row_switch_$index")
                                )
                                TextButton(onClick = {
                                    drafts = drafts.filterIndexed { i, _ -> i != index }
                                    validationMessage = null
                                }) { Text("Delete", color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("Min Fare", fontSize = 10.sp, maxLines = 1)
                                    OutlinedTextField(
                                        value = draft.minFare,
                                        placeholder = { Text("₹100", color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f), fontSize = 12.sp) },
                                        onValueChange = { value -> drafts = drafts.mapIndexed { i, row -> if (i == index) row.copy(minFare = value) else row } },
                                        modifier = Modifier.fillMaxWidth().height(56.dp).testTag("time_based_min_fare_$index"),
                                        textStyle = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("Pickup km", fontSize = 10.sp, maxLines = 1)
                                    OutlinedTextField(
                                        value = draft.maxPickup,
                                        placeholder = { Text("0.8", color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f), fontSize = 12.sp) },
                                        onValueChange = { value -> drafts = drafts.mapIndexed { i, row -> if (i == index) row.copy(maxPickup = value) else row } },
                                        modifier = Modifier.fillMaxWidth().height(56.dp).testTag("time_based_max_pickup_$index"),
                                        textStyle = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("Drop min", fontSize = 10.sp, maxLines = 1)
                                    OutlinedTextField(
                                        value = draft.maxDropMinutes,
                                        placeholder = { Text("35", color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f), fontSize = 12.sp) },
                                        onValueChange = { value -> drafts = drafts.mapIndexed { i, row -> if (i == index) row.copy(maxDropMinutes = value) else row } },
                                        modifier = Modifier.fillMaxWidth().height(56.dp).testTag("time_based_max_drop_$index"),
                                        textStyle = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                                    )
                                }
                            }
                        }
                    }
                }

                if (drafts.size < TimeBasedOrderFilterLimits.MAX_FILTERS) {
                    OutlinedButton(
                        onClick = {
                            drafts = drafts + TimeBasedFilterDraft(
                                id = UUID.randomUUID().toString(),
                                enabled = false,
                                minFare = "",
                                maxPickup = "",
                                maxDropMinutes = ""
                            )
                            validationMessage = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, accent)
                    ) { Text("Add Filter", color = accent) }
                }

                validationMessage?.let {
                    Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 11.sp)
                }

                Button(
                    onClick = {
                        val parsed = drafts.mapNotNull { it.toRule() }
                        val invalidDraft = drafts.any { draft ->
                            listOf(draft.minFare, draft.maxPickup, draft.maxDropMinutes).any { raw ->
                                raw.isNotBlank() && raw.trim().toFloatOrNull()?.let { it.isFinite() && it >= 0f } != true
                            }
                        }
                        when {
                            invalidDraft -> validationMessage = "Enter valid non-negative numbers in the filter fields."
                            parsed.any { it.enabled && !it.isComplete() } -> validationMessage = "Every enabled row needs Min â‚¹, Max Pickup km and Max Drop min."
                            parsed.size > TimeBasedOrderFilterLimits.MAX_FILTERS -> validationMessage = "Maximum ten Time-Based Filters are allowed."
                            else -> {
                                onSave(parsed)
                                validationMessage = null
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) { Text("Save Time-Based Filters", color = Color.White) }
            }
        }
    }
}

@Composable
fun SmartOrderAcceptHomeCard(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = rideBossSoftSurface(Color(0xFF5E35B1), Color(0xFFC5A9FF))
    Card(
        modifier = modifier.fillMaxWidth().testTag("home_smart_order_accept_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = rideBossSoftSurface(Color(0xFFF2EDFC), Color(0xFF302747))
        ),
        border = BorderStroke(
            1.5.dp,
            rideBossSoftSurface(Color(0xFFD0C1ED), Color(0xFF66528C))
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Smart Order Accept",
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Independent scoring gate. When Time-Based Filters are also ON, both gates must pass.",
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
                colors = SwitchDefaults.colors(checkedTrackColor = accent),
                modifier = Modifier.testTag("toggle_smart_order_accept")
            )
        }
    }
}

private fun formatNumber(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString() else value.toString()