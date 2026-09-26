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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ForestAccent
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.NaturalSageContainer
import com.example.ui.theme.NaturalTextPrimary
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.PrimaryForestDark
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate700
import java.util.Locale

@Composable
fun RideFiltersScreen(
    config: RideFilterConfig,
    onApplyChanges: (RideFilterConfig) -> Unit,
    modifier: Modifier = Modifier,
    goToGroups: List<GoToGroup> = emptyList(),
    noGoAreas: List<NoGoGroup> = emptyList()
) {
    val context = LocalContext.current

    // Local mutable state for editing before Apply
    var filterMode by remember(config) { mutableStateOf(config.filterMode) }
    
    var minFareText by remember(config) {
        mutableStateOf(config.fareFilterConfig.minFareRupees?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: "")
    }
    var maxFareText by remember(config) {
        mutableStateOf(config.fareFilterConfig.maxFareRupees?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: "")
    }

    var maxPickupKmText by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxPickupDistanceKm?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: "")
    }
    var maxDropKmText by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxDropDistanceKm?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: "")
    }

    var isFastestMode by remember(config) { mutableStateOf(config.isFastestModeEnabled) }
    var isBadRideFilterEnabled by remember(config) { mutableStateOf(config.isAutoRejectBadOrdersEnabled) }
    var isAutoDeclineBadRides by remember(config) { mutableStateOf(config.isAutoDeclineBadRidesEnabled) }
    var isBundleOrdersEnabled by remember(config) { mutableStateOf(config.isBundleOrdersEnabled) }

    var rapidoEnabled by remember(config) { mutableStateOf(config.rapidoEnabled) }
    var uberEnabled by remember(config) { mutableStateOf(config.uberEnabled) }
    var olaEnabled by remember(config) { mutableStateOf(config.olaEnabled) }

    fun saveSettings() {
        val parsedMinFare = minFareText.trim().toFloatOrNull()
        val parsedMaxFare = maxFareText.trim().toFloatOrNull()
        val parsedMaxPickup = maxPickupKmText.trim().toFloatOrNull()
        val parsedMaxDrop = maxDropKmText.trim().toFloatOrNull()

        val updatedConfig = RideFilterConfig(
            filterMode = filterMode,
            fareFilterConfig = FareFilterConfig(
                minFareRupees = parsedMinFare,
                maxFareRupees = parsedMaxFare
            ),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = parsedMaxPickup,
                maxDropDistanceKm = parsedMaxDrop
            ),
            isFastestModeEnabled = isFastestMode,
            isAutoRejectBadOrdersEnabled = isBadRideFilterEnabled,
            isAutoDeclineBadRidesEnabled = isAutoDeclineBadRides,
            isBundleOrdersEnabled = isBundleOrdersEnabled,
            rapidoEnabled = rapidoEnabled,
            uberEnabled = false,
            olaEnabled = false
        )
        onApplyChanges(updatedConfig)

        val activeGoToNames = goToGroups.filter { it.isEnabled }.map { it.name.trim() }.filter { it.isNotEmpty() }
        val activeNoGoNames = noGoAreas.filter { it.isEnabled }.map { it.name.trim() }.filter { it.isNotEmpty() }
        val goToText = if (activeGoToNames.isNotEmpty()) activeGoToNames.joinToString(", ") else "None"
        val noGoText = if (activeNoGoNames.isNotEmpty()) activeNoGoNames.joinToString(", ") else "None"

        Toast.makeText(
            context,
            "Settings saved\nGO TO: $goToText\nNO GO: $noGoText",
            Toast.LENGTH_LONG
        ).show()
    }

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
                    text = "Set rules for auto ride order decisions",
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
                                text = "Accept every ride, Ignores Drop Locations, High Speed.",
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
                brush = androidx.compose.ui.graphics.SolidColor(if (isBadRideFilterEnabled) CrimsonRed.copy(alpha = 0.5f) else Slate300),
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
                            contentDescription = "Bad Ride Filter",
                            tint = if (isBadRideFilterEnabled) CrimsonRed else Slate500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Bad Ride Filter",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Alerts on orders failing active criteria",
                                fontSize = 12.sp,
                                color = Slate600,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Switch(
                        checked = isBadRideFilterEnabled,
                        onCheckedChange = { isBadRideFilterEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonRed
                        ),
                        modifier = Modifier.testTag("toggle_auto_reject")
                    )
                }
            }
        }

        // 3. AUTO DECLINE TOGGLE CARD — separate from Bad Ride Filter alerts
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(if (isAutoDeclineBadRides) CrimsonRed.copy(alpha = 0.5f) else Slate300),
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
                            contentDescription = "Auto Decline",
                            tint = if (isAutoDeclineBadRides) CrimsonRed else Slate500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Auto Decline",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Automatically declines Rapido rides failing active criteria",
                                fontSize = 12.sp,
                                color = Slate600,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Switch(
                        checked = isAutoDeclineBadRides,
                        onCheckedChange = { isAutoDeclineBadRides = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonRed
                        ),
                        modifier = Modifier.testTag("toggle_auto_decline")
                    )
                }
            }
        }

        // 4. BUNDLE ORDERS TOGGLE CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isBundleOrdersEnabled) NaturalSageContainer else MaterialTheme.colorScheme.surface
            ),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(if (isBundleOrdersEnabled) PrimaryForest else Slate300),
                width = if (isBundleOrdersEnabled) 1.5.dp else 1.dp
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
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = "Bundle Orders",
                            tint = if (isBundleOrdersEnabled) PrimaryForest else Slate500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Bundle Orders",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isBundleOrdersEnabled) {
                                    "ON: evaluate using Filters & Area Preferences"
                                } else {
                                    "OFF: ignore Rapido Bundle Orders"
                                },
                                fontSize = 12.sp,
                                color = Slate600,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    Switch(
                        checked = isBundleOrdersEnabled,
                        onCheckedChange = { isBundleOrdersEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        ),
                        modifier = Modifier.testTag("toggle_bundle_orders")
                    )
                }
            }
        }

        // 5. FILTER MODE SELECTOR (Hidden when Fastest Mode is ON)
        if (!isFastestMode) {
            // FILTER MODE SELECTOR (Fare / Distance / Both)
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
                        text = "Global Filter Mode",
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

            // 4. FARE SETTINGS CARD (Visible only in Fare Only or Both modes)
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

                        Spacer(modifier = Modifier.height(10.dp))

                        // Compact 2-column fare controls.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = minFareText,
                                onValueChange = { minFareText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Min Fare (₹)", fontSize = 11.sp) },
                                placeholder = { Text("70", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    focusedLabelColor = PrimaryForest,
                                    cursorColor = PrimaryForest
                                ),
                                modifier = Modifier.weight(1f).testTag("input_min_fare")
                            )

                            OutlinedTextField(
                                value = maxFareText,
                                onValueChange = { maxFareText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Max Fare (₹)", fontSize = 11.sp) },
                                placeholder = { Text("999", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    focusedLabelColor = PrimaryForest,
                                    cursorColor = PrimaryForest
                                ),
                                modifier = Modifier.weight(1f).testTag("input_max_fare")
                            )
                        }

                        Text(
                            text = if (maxFareText.isBlank()) "Max Fare: no limit" else "Max Fare: ₹$maxFareText",
                            fontSize = 10.sp,
                            color = Slate500,
                            modifier = Modifier.padding(top = 3.dp, start = 4.dp)
                        )
                    }
                }
            }
        }

        // 5. DISTANCE SETTINGS CARD (Visible in Fastest Mode OR when Distance Only / Both is selected)
        if (isFastestMode || filterMode == FilterMode.DISTANCE || filterMode == FilterMode.BOTH) {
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
                            text = if (isFastestMode) "Fastest Mode Criteria (km)" else "Distance Criteria (km)",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (isFastestMode) {
                        OutlinedTextField(
                            value = maxPickupKmText,
                            onValueChange = { maxPickupKmText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text("Max Pickup (km)", fontSize = 11.sp) },
                            placeholder = { Text("0.8", fontSize = 12.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PrimaryForest,
                                focusedLabelColor = PrimaryForest,
                                cursorColor = PrimaryForest
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("input_max_pickup")
                        )
                    } else {
                        // Compact 2-column distance controls.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = maxPickupKmText,
                                onValueChange = { maxPickupKmText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Max Pickup (km)", fontSize = 11.sp) },
                                placeholder = { Text("0.8", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    focusedLabelColor = PrimaryForest,
                                    cursorColor = PrimaryForest
                                ),
                                modifier = Modifier.weight(1f).testTag("input_max_pickup")
                            )

                            OutlinedTextField(
                                value = maxDropKmText,
                                onValueChange = { maxDropKmText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Max Drop (km)", fontSize = 11.sp) },
                                placeholder = { Text("5", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    focusedLabelColor = PrimaryForest,
                                    cursorColor = PrimaryForest
                                ),
                                modifier = Modifier.weight(1f).testTag("input_max_drop")
                            )
                        }
                    }
                }
            }
        }

        // Normal modes save after Fare/Distance criteria and before Supported Platforms.
        if (!isFastestMode) {
            Button(
                onClick = { saveSettings() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("btn_apply_filters"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Save",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SAVE SETTINGS",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        // Fastest Mode does not show Global Filter Mode, so keep SAVE SETTINGS available here.
        if (isFastestMode) {
            Button(
                onClick = { saveSettings() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("btn_apply_filters"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Save",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SAVE SETTINGS",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
        }

        // 7. PLATFORM SETTINGS CARD (Compact 1-row, equal card sizes)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(Slate300),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Supported Platforms",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactPlatformItem(
                        name = "Rapido",
                        isEnabled = rapidoEnabled,
                        onToggle = { rapidoEnabled = it },
                        modifier = Modifier.weight(1f)
                    )
                    CompactPlatformItem(
                        name = "Uber — Coming Soon",
                        statusBadge = "Experimental",
                        isEnabled = false,
                        isLocked = true,
                        onToggle = {
                            Toast.makeText(context, "Uber live automation is experimental and paused for MVP (Coming Soon)", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    CompactPlatformItem(
                        name = "Ola — Coming Soon",
                        statusBadge = "Experimental",
                        isEnabled = false,
                        isLocked = true,
                        onToggle = {
                            Toast.makeText(context, "Ola live automation is experimental and paused for MVP (Coming Soon)", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun CompactPlatformItem(
    name: String,
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    statusBadge: String? = null,
    isLocked: Boolean = false
) {
    Surface(
        onClick = { onToggle(!isEnabled) },
        shape = RoundedCornerShape(12.dp),
        color = if (isEnabled) NaturalSageContainer else Slate100,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isEnabled) PrimaryForest else Slate300
        ),
        modifier = modifier
            .height(84.dp)
            .testTag("toggle_platform_${name.lowercase().split(" ")[0].trim()}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                fontSize = if (statusBadge != null) 11.sp else 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isEnabled) PrimaryForestDark else Slate700,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = 14.sp,
                maxLines = 2
            )
            if (statusBadge != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = statusBadge,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isLocked) Slate500 else PrimaryForestDark,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Switch(
                checked = isEnabled,
                onCheckedChange = { if (!isLocked) onToggle(it) else onToggle(!isEnabled) },
                enabled = !isLocked,
                modifier = Modifier.scale(0.75f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = PrimaryForest,
                    disabledUncheckedThumbColor = Slate400,
                    disabledUncheckedTrackColor = Slate200
                )
            )
        }
    }
}
