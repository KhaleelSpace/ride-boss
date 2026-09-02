package com.example.ui.screens.filters

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ForestAccent
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.NaturalSageContainer
import com.example.ui.theme.NaturalTextPrimary
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.PrimaryForestDark
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate700
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun RideFiltersScreen(
    config: RideFilterConfig,
    onApplyChanges: (RideFilterConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Local mutable state for editing before Apply
    var filterMode by remember(config) { mutableStateOf(config.filterMode) }
    var minFare by remember(config) { mutableFloatStateOf(config.fareFilterConfig.minFareRupees ?: 70f) }
    var maxFare by remember(config) { mutableFloatStateOf(config.fareFilterConfig.maxFareRupees ?: 999f) }
    var isMaxFareEnabled by remember(config) { mutableStateOf(config.fareFilterConfig.maxFareRupees != null) }

    var maxPickupKm by remember(config) { mutableFloatStateOf(config.distanceFilterConfig.maxPickupDistanceKm ?: 3.0f) }
    var maxDropKm by remember(config) { mutableFloatStateOf(config.distanceFilterConfig.maxDropDistanceKm ?: 15.0f) }

    var isFastestMode by remember(config) { mutableStateOf(config.isFastestModeEnabled) }
    var isAutoRejectBadOrders by remember(config) { mutableStateOf(config.isAutoRejectBadOrdersEnabled) }

    var rapidoEnabled by remember(config) { mutableStateOf(config.rapidoEnabled) }
    var uberEnabled by remember(config) { mutableStateOf(config.uberEnabled) }
    var olaEnabled by remember(config) { mutableStateOf(config.olaEnabled) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("ride_filters_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = "Ride Filters",
                tint = PrimaryForest,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Ride Filters",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Set criteria for automated ride offer decisions",
                    fontSize = 13.sp,
                    color = Slate600
                )
            }
        }

        // 1. FASTEST MODE TOGGLE CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isFastestMode) NaturalSageContainer else MaterialTheme.colorScheme.surface
            ),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(if (isFastestMode) PrimaryForest else Slate300),
                width = if (isFastestMode) 1.5.dp else 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = "Fastest Mode",
                            tint = if (isFastestMode) PrimaryForest else Slate500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Fastest Mode",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = if (isFastestMode) PrimaryForest else Slate200,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = if (isFastestMode) "ACTIVE" else "OFF",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isFastestMode) Color.White else Slate600,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Accepts the first valid offer immediately without waiting for drop-location parsing or filter checks.",
                                fontSize = 12.sp,
                                color = Slate600,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Switch(
                        checked = isFastestMode,
                        onCheckedChange = { isFastestMode = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        ),
                        modifier = Modifier.testTag("toggle_fastest_mode")
                    )
                }
            }
        }

        // 2. AUTO-REJECT BAD ORDERS TOGGLE CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(if (isAutoRejectBadOrders) CrimsonRed.copy(alpha = 0.5f) else Slate300),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cancel,
                            contentDescription = "Auto-Reject",
                            tint = if (isAutoRejectBadOrders) CrimsonRed else Slate500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Auto-Reject Bad Orders",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isAutoRejectBadOrders)
                                    "ON: Failed orders may become eligible for auto-reject on supported platforms."
                                else
                                    "OFF: Failed orders are ignored (no auto-accept and no auto-reject).",
                                fontSize = 12.sp,
                                color = Slate600,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Switch(
                        checked = isAutoRejectBadOrders,
                        onCheckedChange = { isAutoRejectBadOrders = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonRed
                        ),
                        modifier = Modifier.testTag("toggle_auto_reject")
                    )
                }
            }
        }

        // 3. FILTER MODE SELECTOR (Fare / Distance / Both)
        if (!isFastestMode) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(Slate300),
                    width = 1.dp
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Filter Mode",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose which criteria to evaluate for automated decisions",
                        fontSize = 12.sp,
                        color = Slate600
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = filterMode == FilterMode.FARE,
                            onClick = { filterMode = FilterMode.FARE },
                            label = { Text("Fare Only", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PrimaryForest,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.weight(1f).testTag("chip_mode_fare")
                        )

                        FilterChip(
                            selected = filterMode == FilterMode.DISTANCE,
                            onClick = { filterMode = FilterMode.DISTANCE },
                            label = { Text("Distance Only", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PrimaryForest,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.weight(1f).testTag("chip_mode_distance")
                        )

                        FilterChip(
                            selected = filterMode == FilterMode.BOTH,
                            onClick = { filterMode = FilterMode.BOTH },
                            label = { Text("Both", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PrimaryForest,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.weight(1f).testTag("chip_mode_both")
                        )
                    }
                }
            }

            // 4. FARE SETTINGS CARD (Shown if FARE or BOTH)
            if (filterMode == FilterMode.FARE || filterMode == FilterMode.BOTH) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(PrimaryForest.copy(alpha = 0.6f)),
                        width = 1.dp
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CurrencyRupee,
                                contentDescription = "Fare",
                                tint = PrimaryForest,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Fare Criteria (₹)",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Minimum Fare
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Minimum Fare",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NaturalTextPrimary
                            )
                            Text(
                                text = "₹${minFare.roundToInt()}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryForest
                            )
                        }

                        Slider(
                            value = minFare,
                            onValueChange = { newMin ->
                                minFare = (newMin / 5f).roundToInt() * 5f
                                if (isMaxFareEnabled && maxFare < minFare) {
                                    maxFare = minFare + 50f
                                }
                            },
                            valueRange = 30f..1000f,
                            steps = 193,
                            colors = SliderDefaults.colors(
                                thumbColor = PrimaryForest,
                                activeTrackColor = PrimaryForest
                            ),
                            modifier = Modifier.testTag("slider_min_fare")
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Divider(color = Slate200, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(10.dp))

                        // Maximum Fare (Optional)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Maximum Fare Limit",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NaturalTextPrimary
                                )
                                Text(
                                    text = if (isMaxFareEnabled) "₹${maxFare.roundToInt()}" else "No maximum limit (any high fare allowed)",
                                    fontSize = 12.sp,
                                    color = if (isMaxFareEnabled) PrimaryForestDark else Slate500,
                                    fontWeight = if (isMaxFareEnabled) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            Switch(
                                checked = isMaxFareEnabled,
                                onCheckedChange = { isMaxFareEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = PrimaryForest
                                ),
                                modifier = Modifier.testTag("toggle_max_fare")
                            )
                        }

                        if (isMaxFareEnabled) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = maxFare,
                                onValueChange = { newMax ->
                                    val stepped = (newMax / 25f).roundToInt() * 25f
                                    maxFare = stepped.coerceAtLeast(minFare + 25f)
                                },
                                valueRange = 100f..3000f,
                                steps = 115,
                                colors = SliderDefaults.colors(
                                    thumbColor = PrimaryForestDark,
                                    activeTrackColor = PrimaryForestDark
                                ),
                                modifier = Modifier.testTag("slider_max_fare")
                            )
                        }
                    }
                }
            }

            // 5. DISTANCE SETTINGS CARD (Shown if DISTANCE or BOTH)
            if (filterMode == FilterMode.DISTANCE || filterMode == FilterMode.BOTH) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(PrimaryForest.copy(alpha = 0.6f)),
                        width = 1.dp
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.NearMe,
                                contentDescription = "Distance",
                                tint = PrimaryForest,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Distance Criteria (km)",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Maximum Pickup km only (with decimal precision)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Maximum Pickup Distance",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NaturalTextPrimary
                                )
                                Text(
                                    text = "Accept rides within this pickup radius",
                                    fontSize = 11.sp,
                                    color = Slate500
                                )
                            }
                            Text(
                                text = "${String.format(Locale.US, "%.1f", maxPickupKm)} km",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryForest
                            )
                        }

                        Slider(
                            value = maxPickupKm,
                            onValueChange = { raw ->
                                // Step by 0.1 km (allows 0.3, 0.5, 0.7, 3.5, etc.)
                                maxPickupKm = ((raw * 10f).roundToInt() / 10f).coerceIn(0.2f, 15.0f)
                            },
                            valueRange = 0.2f..15.0f,
                            steps = 147,
                            colors = SliderDefaults.colors(
                                thumbColor = PrimaryForest,
                                activeTrackColor = PrimaryForest
                            ),
                            modifier = Modifier.testTag("slider_max_pickup")
                        )

                        // Decimal quick-pick chips for pickup
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0.5f, 1.0f, 2.0f, 3.0f, 5.0f).forEach { preset ->
                                FilterChip(
                                    selected = (maxPickupKm == preset),
                                    onClick = { maxPickupKm = preset },
                                    label = { Text("${preset}km", fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PrimaryForest,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Divider(color = Slate200, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(12.dp))

                        // Maximum Drop km only (with decimal precision)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Maximum Drop Distance",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NaturalTextPrimary
                                )
                                Text(
                                    text = "Accept rides up to this trip length",
                                    fontSize = 11.sp,
                                    color = Slate500
                                )
                            }
                            Text(
                                text = "${String.format(Locale.US, "%.1f", maxDropKm)} km",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryForestDark
                            )
                        }

                        Slider(
                            value = maxDropKm,
                            onValueChange = { raw ->
                                // Step by 0.5 km (e.g. 3.5, 5.5, 10.0, etc.)
                                maxDropKm = ((raw * 2f).roundToInt() / 2f).coerceIn(1.0f, 50.0f)
                            },
                            valueRange = 1.0f..50.0f,
                            steps = 97,
                            colors = SliderDefaults.colors(
                                thumbColor = PrimaryForestDark,
                                activeTrackColor = PrimaryForestDark
                            ),
                            modifier = Modifier.testTag("slider_max_drop")
                        )

                        // Decimal quick-pick chips for drop
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(5.0f, 10.0f, 15.0f, 25.0f, 35.0f).forEach { preset ->
                                FilterChip(
                                    selected = (maxDropKm == preset),
                                    onClick = { maxDropKm = preset },
                                    label = { Text("${preset.toInt()}km", fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PrimaryForestDark,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. PLATFORM SETTINGS CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(Slate300),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Supported Platforms",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                PlatformToggleRow(
                    name = "Rapido",
                    isEnabled = rapidoEnabled,
                    onToggle = { rapidoEnabled = it }
                )
                Divider(color = Slate200, thickness = 1.dp)
                PlatformToggleRow(
                    name = "Uber",
                    isEnabled = uberEnabled,
                    onToggle = { uberEnabled = it }
                )
                Divider(color = Slate200, thickness = 1.dp)
                PlatformToggleRow(
                    name = "Ola",
                    isEnabled = olaEnabled,
                    onToggle = { olaEnabled = it }
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 7. APPLY CHANGES BUTTON
        Button(
            onClick = {
                val updatedConfig = RideFilterConfig(
                    filterMode = filterMode,
                    fareFilterConfig = FareFilterConfig(
                        minFareRupees = minFare,
                        maxFareRupees = if (isMaxFareEnabled) maxFare else null
                    ),
                    distanceFilterConfig = DistanceFilterConfig(
                        maxPickupDistanceKm = maxPickupKm,
                        maxDropDistanceKm = maxDropKm
                    ),
                    isFastestModeEnabled = isFastestMode,
                    isAutoRejectBadOrdersEnabled = isAutoRejectBadOrders,
                    rapidoEnabled = rapidoEnabled,
                    uberEnabled = uberEnabled,
                    olaEnabled = olaEnabled
                )
                onApplyChanges(updatedConfig)
                Toast.makeText(context, "Filter settings applied successfully", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("btn_apply_filters"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Apply",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "APPLY CHANGES",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun PlatformToggleRow(
    name: String,
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.DirectionsCar,
                contentDescription = name,
                tint = if (isEnabled) PrimaryForest else Slate400,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isEnabled) MaterialTheme.colorScheme.onSurface else Slate500
            )
        }

        Switch(
            checked = isEnabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = PrimaryForest
            )
        )
    }
}
