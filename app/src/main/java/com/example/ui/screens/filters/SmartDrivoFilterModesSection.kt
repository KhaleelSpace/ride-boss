package com.example.ui.screens.filters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ExclusiveSmartFilterMode
import com.example.model.KmEarningsSet
import com.example.model.RideFilterConfig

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

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "SMART FILTER MODE",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "Choose one active mode. STANDARD keeps your existing Main, Multiple and Extra filters.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = mode == ExclusiveSmartFilterMode.STANDARD,
                    onClick = { mode = ExclusiveSmartFilterMode.STANDARD },
                    label = { Text("Standard") }
                )
                FilterChip(
                    selected = mode == ExclusiveSmartFilterMode.FARE_MATCH,
                    onClick = { mode = ExclusiveSmartFilterMode.FARE_MATCH },
                    label = { Text("Fare") }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = mode == ExclusiveSmartFilterMode.DISTANCE_MATCH,
                    onClick = { mode = ExclusiveSmartFilterMode.DISTANCE_MATCH },
                    label = { Text("Distance") }
                )
                FilterChip(
                    selected = mode == ExclusiveSmartFilterMode.KM_EARNINGS,
                    onClick = { mode = ExclusiveSmartFilterMode.KM_EARNINGS },
                    label = { Text("KM Earnings") }
                )
                FilterChip(
                    selected = mode == ExclusiveSmartFilterMode.MINIMUM_HOURLY,
                    onClick = { mode = ExclusiveSmartFilterMode.MINIMUM_HOURLY },
                    label = { Text("₹/Hour") }
                )
            }

            when (mode) {
                ExclusiveSmartFilterMode.STANDARD -> Text(
                    "Your saved Ride Boss filters remain active. SmartDrivo modes are stored but not applied.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ExclusiveSmartFilterMode.FARE_MATCH -> {
                    Text("Fare Match limits (inclusive)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmartNumericField("Minimum ₹", fareMinimum, { fareMinimum = it }, Modifier.weight(1f))
                        SmartNumericField("Maximum ₹", fareMaximum, { fareMaximum = it }, Modifier.weight(1f))
                    }
                }
                ExclusiveSmartFilterMode.DISTANCE_MATCH -> {
                    Text("Maximum pickup and drop distances", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmartNumericField("Max pickup km", distancePickup, { distancePickup = it }, Modifier.weight(1f))
                        SmartNumericField("Max drop km", distanceDrop, { distanceDrop = it }, Modifier.weight(1f))
                    }
                }
                ExclusiveSmartFilterMode.KM_EARNINGS -> {
                    Text("Each enabled set requires all three limits. Any matching set qualifies (OR). ₹/km uses DROP distance only.",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    kmSets.forEachIndexed { index, set ->
                        KmEarningsSetRow(
                            index = index + 1,
                            set = set,
                            onChange = { changed ->
                                kmSets = kmSets.toMutableList().also { it[index] = changed }
                            }
                        )
                    }
                }
                ExclusiveSmartFilterMode.MINIMUM_HOURLY -> {
                    Text("Estimate: (pickup + drop) at 20 km/h plus five waiting minutes.",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmartNumericField("Minimum ₹/hour", hourlyMinimum, { hourlyMinimum = it }, Modifier.weight(1f))
                        SmartNumericField("Max pickup km", hourlyPickup, { hourlyPickup = it }, Modifier.weight(1f))
                    }
                }
            }

            Text(
                "NO GO always takes priority. GO TO destination matching and GO TO Custom limits are checked before these exclusive modes. Quick Random is unavailable while GO TO groups are active.",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Save Smart Filter Mode")
            }
        }
    }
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
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Set $index", modifier = Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Switch(
                checked = set.enabled,
                onCheckedChange = { onChange(set.copy(enabled = it)) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmartNumericField("Max pickup", maxPickup, {
                maxPickup = it
                onChange(set.copy(maxPickupKm = parse(it)))
            }, Modifier.weight(1f))
            SmartNumericField("Min drop", minDrop, {
                minDrop = it
                onChange(set.copy(minDropKm = parse(it)))
            }, Modifier.weight(1f))
            SmartNumericField("Min ₹/drop-km", minPerKm, {
                minPerKm = it
                onChange(set.copy(minRupeesPerDropKm = parse(it)))
            }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SmartNumericField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}
