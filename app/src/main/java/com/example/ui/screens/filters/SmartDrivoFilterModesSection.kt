package com.example.ui.screens.filters

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ExclusiveSmartFilterMode
import com.example.model.KmEarningsSet
import com.example.model.RideFilterConfig
import com.example.ui.theme.*

@Composable
fun SmartDrivoFilterModesSection(
    config: RideFilterConfig,
    onSave: (RideFilterConfig) -> Unit,
    onValidationError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by remember(config.exclusiveSmartFilterMode) {
        mutableStateOf(config.exclusiveSmartFilterMode)
    }
    var kmSets by remember(config.kmEarningsSets) {
        mutableStateOf((1..5).map { index ->
            config.kmEarningsSets.getOrNull(index - 1)
                ?: KmEarningsSet(id = "km-earnings-$index")
        })
    }
    var hourlyMinimum by remember(config.minHourlyRupeesPerHour) {
        mutableStateOf(config.minHourlyRupeesPerHour?.toString().orEmpty())
    }
    var hourlyPickup by remember(config.minHourlyMaxPickupKm) {
        mutableStateOf(config.minHourlyMaxPickupKm?.toString().orEmpty())
    }
    var fareMinimum by remember(config.fareMatchMinFareRupees) {
        mutableStateOf(config.fareMatchMinFareRupees?.toString().orEmpty())
    }
    var fareMaximum by remember(config.fareMatchMaxFareRupees) {
        mutableStateOf(config.fareMatchMaxFareRupees?.toString().orEmpty())
    }
    var distancePickup by remember(config.distanceMatchMaxPickupKm) {
        mutableStateOf(config.distanceMatchMaxPickupKm?.toString().orEmpty())
    }
    var distanceDrop by remember(config.distanceMatchMaxDropKm) {
        mutableStateOf(config.distanceMatchMaxDropKm?.toString().orEmpty())
    }

    fun parseOptional(raw: String, label: String): Float? {
        if (raw.isBlank()) return null
        val value = raw.trim().toFloatOrNull()
            ?: throw IllegalArgumentException("Enter a valid $label.")
        require(value.isFinite() && value >= 0f) { "Enter a non-negative $label." }
        return value
    }

    val panelLight = Color(0xFFF3F0FF)
    val panelDark = Color(0xFF2A243B)
    val panelBorderLight = Color(0xFFD4C9F4)
    val panelBorderDark = Color(0xFF65558D)
    val fieldSurfaceLight = Color(0xFFFAF9FF)
    val fieldSurfaceDark = Color(0xFF342D49)

    Card(
        modifier = modifier.testTag("smart_filter_mode_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = rideBossSoftSurface(panelLight, panelDark)),
        border = BorderStroke(1.dp, rideBossSoftSurface(panelBorderLight, panelBorderDark))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("SMART FILTER MODE", style = MaterialTheme.typography.titleMedium, color = rideBossFilterAccent())
                    Text(
                        "Choose how Ride Boss evaluates eligible offers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "5 MODES",
                    style = MaterialTheme.typography.labelSmall,
                    color = rideBossFilterAccent(),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(rideBossSoftSurface(Color(0xFFE6DEFF), Color(0xFF44395F)))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            Text("ACTIVE MODE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ModeChip("Standard", mode == ExclusiveSmartFilterMode.STANDARD,
                        { mode = ExclusiveSmartFilterMode.STANDARD }, Modifier.weight(1f), "smart_filter_mode_standard")
                    ModeChip("Fare Match", mode == ExclusiveSmartFilterMode.FARE_MATCH,
                        { mode = ExclusiveSmartFilterMode.FARE_MATCH }, Modifier.weight(1f), "smart_filter_mode_fare")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ModeChip("Distance Match", mode == ExclusiveSmartFilterMode.DISTANCE_MATCH,
                        { mode = ExclusiveSmartFilterMode.DISTANCE_MATCH }, Modifier.weight(1f), "smart_filter_mode_distance")
                    ModeChip("KM Earnings", mode == ExclusiveSmartFilterMode.KM_EARNINGS,
                        { mode = ExclusiveSmartFilterMode.KM_EARNINGS }, Modifier.weight(1f), "smart_filter_mode_km")
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    ModeChip("Minimum ₹/Hour", mode == ExclusiveSmartFilterMode.MINIMUM_HOURLY,
                        { mode = ExclusiveSmartFilterMode.MINIMUM_HOURLY }, Modifier.fillMaxWidth(), "smart_filter_mode_hourly")
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(rideBossSoftSurface(fieldSurfaceLight, fieldSurfaceDark))
                    .padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (mode) {
                    ExclusiveSmartFilterMode.STANDARD -> {
                        Text("Standard Ride Boss filters", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Your saved Main, Multiple and Extra Amount filters remain active in Standard mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ExclusiveSmartFilterMode.FARE_MATCH -> {
                        Text("Fare Match", style = MaterialTheme.typography.titleSmall)
                        Text("Set an inclusive fare range. Leave either limit blank to keep it open.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmartNumericField("Minimum ₹", fareMinimum, { fareMinimum = it },
                                Modifier.weight(1f), "smart_filter_fare_min")
                            SmartNumericField("Maximum ₹", fareMaximum, { fareMaximum = it },
                                Modifier.weight(1f), "smart_filter_fare_max")
                        }
                    }
                    ExclusiveSmartFilterMode.DISTANCE_MATCH -> {
                        Text("Distance Match", style = MaterialTheme.typography.titleSmall)
                        Text("Both distance limits are required for this mode.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmartNumericField("Max pickup km", distancePickup, { distancePickup = it },
                                Modifier.weight(1f), "smart_filter_distance_pickup")
                            SmartNumericField("Max drop km", distanceDrop, { distanceDrop = it },
                                Modifier.weight(1f), "smart_filter_distance_drop")
                        }
                    }
                    ExclusiveSmartFilterMode.KM_EARNINGS -> {
                        Text("KM Earnings", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Up to five independent sets. All three limits must match within a set; any enabled set can qualify. ₹/km uses DROP distance only.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        kmSets.forEachIndexed { index, set ->
                            KmEarningsSetRow(index = index + 1, set = set, onChange = { changed ->
                                kmSets = kmSets.toMutableList().also { it[index] = changed }
                            })
                        }
                    }
                    ExclusiveSmartFilterMode.MINIMUM_HOURLY -> {
                        Text("Minimum ₹/Hour", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Estimated time uses pickup + drop distance at 20 km/h, plus five waiting minutes.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmartNumericField("Minimum ₹/hour", hourlyMinimum, { hourlyMinimum = it },
                                Modifier.weight(1f), "smart_filter_hourly_minimum")
                            SmartNumericField("Max pickup km", hourlyPickup, { hourlyPickup = it },
                                Modifier.weight(1f), "smart_filter_hourly_pickup")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("PRIORITY", style = MaterialTheme.typography.labelSmall, color = rideBossFilterAccent(),
                    modifier = Modifier.padding(top = 2.dp))
                Text(
                    "NO GO takes priority. GO TO destination and GO TO Custom checks remain ahead of these modes. Quick Random is unavailable while GO TO groups are active.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = {
                    try {
                        val fareMin = parseOptional(fareMinimum, "minimum fare")
                        val fareMax = parseOptional(fareMaximum, "maximum fare")
                        val pickupMax = parseOptional(distancePickup, "maximum pickup distance")
                        val dropMax = parseOptional(distanceDrop, "maximum drop distance")
                        val hourlyRate = parseOptional(hourlyMinimum, "minimum hourly earnings")
                        val hourlyMaxPickup = parseOptional(hourlyPickup, "hourly maximum pickup distance")
                        require(fareMin == null || fareMax == null || fareMin <= fareMax) {
                            "Fare Match minimum cannot exceed maximum."
                        }
                        when (mode) {
                            ExclusiveSmartFilterMode.STANDARD -> Unit
                            ExclusiveSmartFilterMode.FARE_MATCH -> require(fareMin != null || fareMax != null) {
                                "Enter at least one Fare Match limit."
                            }
                            ExclusiveSmartFilterMode.DISTANCE_MATCH -> require(pickupMax != null && dropMax != null) {
                                "Enter both maximum pickup and maximum drop distances."
                            }
                            ExclusiveSmartFilterMode.KM_EARNINGS -> require(kmSets.any { it.enabled && it.isValid() }) {
                                "Enable and complete at least one KM Earnings set."
                            }
                            ExclusiveSmartFilterMode.MINIMUM_HOURLY -> require(hourlyRate != null && hourlyMaxPickup != null) {
                                "Enter minimum ₹/hour and maximum pickup distance."
                            }
                        }
                        onSave(config.copy(
                            exclusiveSmartFilterMode = mode,
                            kmEarningsSets = kmSets,
                            minHourlyRupeesPerHour = hourlyRate,
                            minHourlyMaxPickupKm = hourlyMaxPickup,
                            fareMatchMinFareRupees = fareMin,
                            fareMatchMaxFareRupees = fareMax,
                            distanceMatchMaxPickupKm = pickupMax,
                            distanceMatchMaxDropKm = dropMax
                        ))
                    } catch (error: IllegalArgumentException) {
                        onValidationError(error.message ?: "Check Smart Filter Mode settings.")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("smart_filter_mode_save"),
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = rideBossFilterAccent(),
                    contentColor = if (MaterialTheme.colorScheme.background == Slate900) Slate900 else Color.White
                )
            ) {
                Text("Save Smart Filter Mode", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier.testTag(testTag),
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        shape = RoundedCornerShape(13.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = rideBossSoftSurface(Color(0xFFE5DDFF), Color(0xFF4A3C68)),
            selectedLabelColor = rideBossFilterAccent(),
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}

@Composable
private fun KmEarningsSetRow(
    index: Int,
    set: KmEarningsSet,
    onChange: (KmEarningsSet) -> Unit
) {
    var maxPickup by remember(set.id, set.maxPickupKm) { mutableStateOf(set.maxPickupKm?.toString().orEmpty()) }
    var minDrop by remember(set.id, set.minDropKm) { mutableStateOf(set.minDropKm?.toString().orEmpty()) }
    var minPerKm by remember(set.id, set.minRupeesPerDropKm) { mutableStateOf(set.minRupeesPerDropKm?.toString().orEmpty()) }

    fun parse(raw: String): Float? = raw.trim().takeIf { it.isNotEmpty() }?.toFloatOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(rideBossSoftSurface(Color.White, Color(0xFF302A40)))
            .padding(11.dp)
            .testTag("km_earnings_set_$index"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("SET %02d".format(index), style = MaterialTheme.typography.labelLarge, color = rideBossFilterAccent())
                Text("All limits must match", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = set.enabled, onCheckedChange = { onChange(set.copy(enabled = it)) },
                colors = rideBossSwitchColors())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmartNumericField("Max pickup", maxPickup, {
                maxPickup = it
                onChange(set.copy(maxPickupKm = parse(it)))
            }, Modifier.weight(1f), "km_set_${index}_max_pickup")
            SmartNumericField("Min drop", minDrop, {
                minDrop = it
                onChange(set.copy(minDropKm = parse(it)))
            }, Modifier.weight(1f), "km_set_${index}_min_drop")
            SmartNumericField("Min ₹/drop-km", minPerKm, {
                minPerKm = it
                onChange(set.copy(minRupeesPerDropKm = parse(it)))
            }, Modifier.weight(1f), "km_set_${index}_min_per_km")
        }
    }
}

@Composable
private fun SmartNumericField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.testTag(testTag),
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = rideBossOutlinedTextFieldColors(rideBossFilterAccent())
    )
}
