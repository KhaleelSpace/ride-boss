package com.example.ui.screens.filters

import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.FilterMode
import com.example.model.GoToGroup
import com.example.model.NoGoGroup
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.ui.components.RideFilterSettingsCard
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

    // Filters tab owns independent Filters 4/5/6; Home owns Filters 1/2/3.
    // Legacy FilterMode is intentionally ignored by the final six-filter architecture.
    fun Float.displayValue(): String = if (this % 1f == 0f) toInt().toString() else toString()

    // Auto Reject is saved immediately. Exclude only that flag from the form's
    // remember keys so changing it never discards unsaved Filter 4–6 or Fastest Mode edits.
    val filterDraftKey = config.copy(isAutoDeclineBadRidesEnabled = false)

    var filter4Enabled by remember(filterDraftKey) { mutableStateOf(config.isFilter4Enabled) }
    var filter4MinFareText by remember(filterDraftKey) {
        mutableStateOf(config.filter4FareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var filter4MaxPickupText by remember(filterDraftKey) {
        mutableStateOf(config.filter4DistanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var filter4MaxDropText by remember(filterDraftKey) {
        mutableStateOf(config.filter4DistanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var filter5Enabled by remember(filterDraftKey) { mutableStateOf(config.isFilter5Enabled) }
    var filter5MinFareText by remember(filterDraftKey) {
        mutableStateOf(config.filter5FareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var filter5MaxPickupText by remember(filterDraftKey) {
        mutableStateOf(config.filter5DistanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var filter5MaxDropText by remember(filterDraftKey) {
        mutableStateOf(config.filter5DistanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var filter6Enabled by remember(filterDraftKey) { mutableStateOf(config.isFilter6Enabled) }
    var filter6MinFareText by remember(filterDraftKey) {
        mutableStateOf(config.filter6FareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var filter6MaxPickupText by remember(filterDraftKey) {
        mutableStateOf(config.filter6DistanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var filter6MaxDropText by remember(filterDraftKey) {
        mutableStateOf(config.filter6DistanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var isFastestMode by remember(filterDraftKey) { mutableStateOf(config.isFastestModeEnabled) }
    var fastestMaxPickupText by remember(filterDraftKey) {
        mutableStateOf(config.fastestModeMaxPickupDistanceKm?.displayValue() ?: "")
    }
    var isBadRideFilterEnabled by remember(filterDraftKey) { mutableStateOf(config.isAutoRejectBadOrdersEnabled) }
    var isAutoDeclineBadRides by remember(config.isAutoDeclineBadRidesEnabled) { mutableStateOf(config.isAutoDeclineBadRidesEnabled) }
    var isBundleOrdersEnabled by remember(filterDraftKey) { mutableStateOf(config.isBundleOrdersEnabled) }
    var isMultiStopOrdersEnabled by remember(filterDraftKey) { mutableStateOf(config.isMultiStopOrdersEnabled) }


    fun saveSettings() {
        val updatedConfig = config.copy(
            isFilter4Enabled = filter4Enabled,
            filter4FareFilterConfig = FareFilterConfig(
                minFareRupees = filter4MinFareText.trim().toFloatOrNull(),
                maxFareRupees = null
            ),
            filter4DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter4MaxPickupText.trim().toFloatOrNull(),
                maxDropDistanceKm = filter4MaxDropText.trim().toFloatOrNull()
            ),
            isFilter5Enabled = filter5Enabled,
            filter5FareFilterConfig = FareFilterConfig(
                minFareRupees = filter5MinFareText.trim().toFloatOrNull(),
                maxFareRupees = null
            ),
            filter5DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter5MaxPickupText.trim().toFloatOrNull(),
                maxDropDistanceKm = filter5MaxDropText.trim().toFloatOrNull()
            ),
            isFilter6Enabled = filter6Enabled,
            filter6FareFilterConfig = FareFilterConfig(
                minFareRupees = filter6MinFareText.trim().toFloatOrNull(),
                maxFareRupees = null
            ),
            filter6DistanceFilterConfig = DistanceFilterConfig(
                maxPickupDistanceKm = filter6MaxPickupText.trim().toFloatOrNull(),
                maxDropDistanceKm = filter6MaxDropText.trim().toFloatOrNull()
            ),
            isFastestModeEnabled = isFastestMode,
            fastestModeMaxPickupDistanceKm = fastestMaxPickupText.trim().toFloatOrNull(),
            isAutoRejectBadOrdersEnabled = isBadRideFilterEnabled,
            isAutoDeclineBadRidesEnabled = isAutoDeclineBadRides,
            isBundleOrdersEnabled = isBundleOrdersEnabled,
            isMultiStopOrdersEnabled = isMultiStopOrdersEnabled,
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
                    text = "Filters 4–6 • independent ride options",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        title = "Quick Random Mode",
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

        if (isFastestMode) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fastest_mode_criteria_card"),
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
                            contentDescription = "Pickup Only Mode Criteria",
                            tint = PrimaryForest,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Pickup Only Mode Criteria (km)",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = fastestMaxPickupText,
                        onValueChange = {
                            fastestMaxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' }
                        },
                        label = { Text("Maximum Pickup Distance (km)", fontSize = 11.sp) },
                        placeholder = { Text("1.0", fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryForest,
                            focusedLabelColor = PrimaryForest,
                            cursorColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_fastest_max_pickup")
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
                    helperText = "Alerts, Auto Reject, Bundle and Multi-Stop Orders.",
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                text = "Rejects non-matching Rapido rides. Applies immediately.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 14.sp
                            )
                        }
                    }
                    Switch(
                        checked = isAutoDeclineBadRides,
                        onCheckedChange = { enabled ->
                            isAutoDeclineBadRides = enabled
                            // Save this action toggle now; do not save or modify draft filter values.
                            onApplyChanges(config.copy(isAutoDeclineBadRidesEnabled = enabled))
                        },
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
                                text = "When ON, apply filters and areas to bundle rides.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            imageVector = Icons.Default.NearMe,
                            contentDescription = "Multi-Stop Orders",
                            tint = if (isMultiStopOrdersEnabled) PrimaryForest else Slate500,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Multi-Stop Orders",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "1 Stop, 2 Stops or more. When ON, use filters and areas.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 14.sp
                            )
                        }
                    }
                    Switch(
                        checked = isMultiStopOrdersEnabled,
                        onCheckedChange = { isMultiStopOrdersEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_multi_stop_orders")
                    )
                }
            }
        }

        // 3. FILTERS 4–6 — independent from the three Home filters.
        Text(
            text = "RIDE FILTERS",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = PrimaryForest,
            letterSpacing = 0.6.sp
        )
        Text(
            text = "Choose the ride rules that suit you.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        RideFilterSettingsCard(
            badge = "FILTER 4",
            title = "Filter 4",
            helper = "Fourth ride option",
            enabled = filter4Enabled,
            onEnabledChange = { filter4Enabled = it },
            minFare = filter4MinFareText,
            onMinFareChange = { filter4MinFareText = it },
            maxPickup = filter4MaxPickupText,
            onMaxPickupChange = { filter4MaxPickupText = it },
            maxDrop = filter4MaxDropText,
            onMaxDropChange = { filter4MaxDropText = it },
            tagPrefix = "filters_filter4"
        )

        RideFilterSettingsCard(
            badge = "FILTER 5",
            title = "Filter 5",
            helper = "Fifth ride option",
            enabled = filter5Enabled,
            onEnabledChange = { filter5Enabled = it },
            minFare = filter5MinFareText,
            onMinFareChange = { filter5MinFareText = it },
            maxPickup = filter5MaxPickupText,
            onMaxPickupChange = { filter5MaxPickupText = it },
            maxDrop = filter5MaxDropText,
            onMaxDropChange = { filter5MaxDropText = it },
            tagPrefix = "filters_filter5"
        )

        RideFilterSettingsCard(
            badge = "FILTER 6",
            title = "Filter 6",
            helper = "Sixth ride option",
            enabled = filter6Enabled,
            onEnabledChange = { filter6Enabled = it },
            minFare = filter6MinFareText,
            onMinFareChange = { filter6MinFareText = it },
            maxPickup = filter6MaxPickupText,
            onMaxPickupChange = { filter6MaxPickupText = it },
            maxDrop = filter6MaxDropText,
            onMaxDropChange = { filter6MaxDropText = it },
            tagPrefix = "filters_filter6"
        )

        if (!config.isMainFilterEnabled && !config.isFilter2Enabled && !config.isFilter3Enabled &&
            !filter4Enabled && !filter5Enabled && !filter6Enabled
        ) {
            Surface(
                color = Color(0xFFFFF3CD),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Turn on at least one filter",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF856404),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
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
                text = "SAVE FILTERS 4–6",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        // Informational cards only: no new vehicle-selection controls or ride rules.
        Column(
            modifier = Modifier.fillMaxWidth().testTag("supported_vehicle_types"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Supported Vehicle Types",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                VehicleTypeInfoCard(
                    title = "Auto Rickshaw",
                    note = "Smart City Rides",
                    illustrationRes = R.drawable.vehicle_auto_illustration,
                    modifier = Modifier.weight(1f)
                )
                VehicleTypeInfoCard(
                    title = "Car",
                    note = "Comfortable Trips",
                    illustrationRes = R.drawable.vehicle_car_illustration,
                    modifier = Modifier.weight(1f)
                )
                VehicleTypeInfoCard(
                    title = "Bike",
                    note = "Quick City Trips",
                    illustrationRes = R.drawable.vehicle_bike_illustration,
                    modifier = Modifier.weight(1f)
                )
            }
        }

    }
}

@Composable
private fun VehicleTypeInfoCard(
    title: String,
    note: String,
    illustrationRes: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(84.dp)
            .testTag("vehicle_type_${title.lowercase().replace(" ", "_")}"),
        shape = RoundedCornerShape(14.dp),
        color = NaturalSageContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, NaturalSageBorder)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Image(
                painter = painterResource(id = illustrationRes),
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(38.dp)
            )
            Text(
                text = title,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                maxLines = 1,
                lineHeight = 11.sp,
                textAlign = TextAlign.Center
            )
            Text(
                text = note,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
        }
    }
}
