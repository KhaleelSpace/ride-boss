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
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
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

    // Home and Filters edit the same stored RideFilterConfig; there is no duplicate settings source.
    // Legacy FilterMode is intentionally ignored by the final three-filter architecture.
    fun Float.displayValue(): String = if (this % 1f == 0f) toInt().toString() else toString()

    var mainEnabled by remember(config) { mutableStateOf(config.isMainFilterEnabled) }
    var mainMinFareText by remember(config) {
        mutableStateOf(config.fareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var mainMaxPickupText by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var mainMaxDropText by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var filter2Enabled by remember(config) { mutableStateOf(config.isFilter2Enabled) }
    var filter2MinFareText by remember(config) {
        mutableStateOf(config.filter2FareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var filter2MaxPickupText by remember(config) {
        mutableStateOf(config.filter2DistanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var filter2MaxDropText by remember(config) {
        mutableStateOf(config.filter2DistanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var filter3Enabled by remember(config) { mutableStateOf(config.isFilter3Enabled) }
    var filter3MinFareText by remember(config) {
        mutableStateOf(config.filter3FareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var filter3MaxPickupText by remember(config) {
        mutableStateOf(config.filter3DistanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var filter3MaxDropText by remember(config) {
        mutableStateOf(config.filter3DistanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var isFastestMode by remember(config) { mutableStateOf(config.isFastestModeEnabled) }
    var isBadRideFilterEnabled by remember(config) { mutableStateOf(config.isAutoRejectBadOrdersEnabled) }
    var isAutoDeclineBadRides by remember(config) { mutableStateOf(config.isAutoDeclineBadRidesEnabled) }
    var isBundleOrdersEnabled by remember(config) { mutableStateOf(config.isBundleOrdersEnabled) }

    var rapidoEnabled by remember(config) { mutableStateOf(config.rapidoEnabled) }
    var uberEnabled by remember(config) { mutableStateOf(config.uberEnabled) }
    var olaEnabled by remember(config) { mutableStateOf(config.olaEnabled) }

    fun saveSettings() {
        val updatedConfig = config.copy(
            isMainFilterEnabled = mainEnabled,
            fareFilterConfig = FareFilterConfig(
                minFareRupees = mainMinFareText.trim().toFloatOrNull(),
                maxFareRupees = null
            ),
            distanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = mainMaxPickupText.trim().toFloatOrNull(),
                maxDropDistanceKm = mainMaxDropText.trim().toFloatOrNull()
            ),
            isFilter2Enabled = filter2Enabled,
            filter2FareFilterConfig = FareFilterConfig(
                minFareRupees = filter2MinFareText.trim().toFloatOrNull(),
                maxFareRupees = null
            ),
            filter2DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter2MaxPickupText.trim().toFloatOrNull(),
                maxDropDistanceKm = filter2MaxDropText.trim().toFloatOrNull()
            ),
            isFilter3Enabled = filter3Enabled,
            filter3FareFilterConfig = FareFilterConfig(
                minFareRupees = filter3MinFareText.trim().toFloatOrNull(),
                maxFareRupees = null
            ),
            filter3DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter3MaxPickupText.trim().toFloatOrNull(),
                maxDropDistanceKm = filter3MaxDropText.trim().toFloatOrNull()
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
            "Filter settings saved\nGO TO: $goToText\nNO GO: $noGoText",
            Toast.LENGTH_LONG
        ).show()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("ride_filters_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    text = "Main + alternate filter settings",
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
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(
                        title = "Fastest Mode",
                        helperText = "Uses pickup distance only. Fare, drop and area filters are skipped.",
                        eyebrow = "SPEED MODE",
                        icon = Icons.Default.Bolt,
                        style = SectionHeaderStyle.ACCENT_BAR,
                        modifier = Modifier.weight(1f),
                        trailing = {
                            Surface(
                                color = if (isFastestMode) PrimaryForest else Slate200,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = if (isFastestMode) "ACTIVE" else "OFF",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isFastestMode) Color.White else Slate600,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    )
                    Switch(
                        checked = isFastestMode,
                        onCheckedChange = { enabled ->
                            isFastestMode = enabled
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        ),
                        modifier = Modifier.testTag("toggle_fastest_mode")
                    )
                }
            }
        }

        // 2. RIDE ACTIONS — compact controls kept together in Filters
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(Slate300),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                SectionHeader(
                    title = "Ride Actions",
                    helperText = "Alerts, Auto Reject and Bundle Orders.",
                    eyebrow = "RIDE CONTROLS",
                    icon = Icons.Default.DirectionsCar,
                    style = SectionHeaderStyle.MINIMAL
                )

                Spacer(modifier = Modifier.height(6.dp))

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
                            contentDescription = "Bad Ride Alert",
                            tint = if (isBadRideFilterEnabled) CrimsonRed else Slate500,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Bad Ride Alert",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Alerts for rides that don’t match your settings.",
                                fontSize = 11.sp,
                                color = Slate600,
                                lineHeight = 14.sp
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
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_bad_ride_alert")
                    )
                }

                Divider(color = Slate200)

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
                            contentDescription = "Auto Reject",
                            tint = if (isAutoDeclineBadRides) CrimsonRed else Slate500,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Auto Reject",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Rejects rides that don’t match your settings.",
                                fontSize = 11.sp,
                                color = Slate600,
                                lineHeight = 14.sp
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
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_auto_reject")
                    )
                }

                Divider(color = Slate200)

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
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Bundle Orders",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Use my settings for bundle rides.",
                                fontSize = 11.sp,
                                color = Slate600,
                                lineHeight = 14.sp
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
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_bundle_orders")
                    )
                }
            }
        }

        // 3. MAIN FILTER — same stored values shown on Home.
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(Slate300),
                width = 1.dp
            )
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Global Filter Mode: ${filterMode.displayName}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Slate600
                )

                Text(
                    text = "Main Filter",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Primary ride rules",
                    fontSize = 11.sp,
                    color = Slate600
                )

                if (isFastestMode) {
                    OutlinedTextField(
                        value = mainMaxPickupText,
                        onValueChange = { mainMaxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Max Pickup (km)", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryForest,
                            focusedLabelColor = PrimaryForest,
                            cursorColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("filters_main_max_pickup")
                    )
                } else {
                    when (filterMode) {
                        FilterMode.FARE -> {
                            OutlinedTextField(
                                value = mainMinFareText,
                                onValueChange = { mainMinFareText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Minimum Fare (₹)", fontSize = 10.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    focusedLabelColor = PrimaryForest,
                                    cursorColor = PrimaryForest
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("filters_main_min_fare")
                            )
                        }
                        FilterMode.DISTANCE -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = mainMaxPickupText,
                                    onValueChange = { mainMaxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Max Pickup (km)", fontSize = 10.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("filters_main_max_pickup")
                                )
                                OutlinedTextField(
                                    value = mainMaxDropText,
                                    onValueChange = { mainMaxDropText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Max Drop (km)", fontSize = 10.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("filters_main_max_drop")
                                )
                            }
                        }
                        FilterMode.BOTH -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = mainMinFareText,
                                    onValueChange = { mainMinFareText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Min Fare (₹)", fontSize = 9.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("filters_main_min_fare")
                                )
                                OutlinedTextField(
                                    value = mainMaxPickupText,
                                    onValueChange = { mainMaxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Max Pickup", fontSize = 9.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("filters_main_max_pickup")
                                )
                                OutlinedTextField(
                                    value = mainMaxDropText,
                                    onValueChange = { mainMaxDropText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("Max Drop", fontSize = 9.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = PrimaryForest,
                                        focusedLabelColor = PrimaryForest,
                                        cursorColor = PrimaryForest
                                    ),
                                    modifier = Modifier.weight(1f).testTag("filters_main_max_drop")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. FILTER 2 — same stored alternate values shown on Home.
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (filter2Enabled) NaturalSageContainer else MaterialTheme.colorScheme.surface
            ),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(if (filter2Enabled) PrimaryForest else Slate300),
                width = if (filter2Enabled) 1.5.dp else 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(
                        title = "Filter 2",
                        helperText = "Alternate ride rules",
                        eyebrow = "SECOND FILTER",
                        icon = Icons.Default.Tune,
                        style = SectionHeaderStyle.ACCENT_BAR,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = filter2Enabled,
                        onCheckedChange = { filter2Enabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_filter_2")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    color = Slate100,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "Global mode: ${filterMode.displayName}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Slate700,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }

                if (isFastestMode) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Fastest Mode ON • normal filters skipped",
                        fontSize = 11.sp,
                        color = Slate600,
                        lineHeight = 15.sp
                    )
                } else if (filter2Enabled) {
                    if (filterMode == FilterMode.FARE || filterMode == FilterMode.BOTH) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Fare",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = filter2MinFareText,
                            onValueChange = { filter2MinFareText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text("Minimum Fare (₹)", fontSize = 11.sp) },
                            placeholder = { Text("80", fontSize = 12.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PrimaryForest,
                                focusedLabelColor = PrimaryForest,
                                cursorColor = PrimaryForest
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_filter2_min_fare")
                        )
                    }

                    if (filterMode == FilterMode.DISTANCE || filterMode == FilterMode.BOTH) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Distance",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = filter2MaxPickupText,
                                onValueChange = { filter2MaxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Max Pickup (km)", fontSize = 11.sp) },
                                placeholder = { Text("0.7", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    focusedLabelColor = PrimaryForest,
                                    cursorColor = PrimaryForest
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("input_filter2_max_pickup")
                            )

                            OutlinedTextField(
                                value = filter2MaxDropText,
                                onValueChange = { filter2MaxDropText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Max Drop (km)", fontSize = 11.sp) },
                                placeholder = { Text("6", fontSize = 12.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrimaryForest,
                                    focusedLabelColor = PrimaryForest,
                                    cursorColor = PrimaryForest
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("input_filter2_max_drop")
                            )
                        }
                    }
                }
            }
        }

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
                text = "SAVE FILTER SETTINGS",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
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
