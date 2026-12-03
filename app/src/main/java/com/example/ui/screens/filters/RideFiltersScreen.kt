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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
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
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DirectSaveText
import com.example.model.DynamicFilterRule
import com.example.model.RidePlatform
import com.example.ui.components.DynamicFilterSection
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.RideSoftBlue
import com.example.ui.theme.RideSoftBlueDark
import com.example.ui.theme.RideSoftLavender
import com.example.ui.theme.RideSoftLavenderDark
import com.example.ui.theme.RideAccentLavender
import com.example.ui.theme.rideBossSoftSurface
import com.example.ui.theme.rideBossCardColors
import com.example.ui.theme.ForestAccent
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.NaturalSageContainer
import com.example.ui.theme.NaturalTextPrimary
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.PrimaryForestDark
import com.example.ui.theme.rideBossFilterAccent
import com.example.ui.theme.rideBossFilterCardBackground
import com.example.ui.theme.rideBossFilterBorder
import com.example.ui.theme.rideBossFilterSecondaryText
import com.example.ui.theme.rideBossSwitchColors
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
    onSetToggle: (DirectFilterToggle, Boolean) -> Unit,
    onCommitNumber: (DirectNumericField, String) -> Unit,
    onPersistDynamic: (Boolean, List<DynamicFilterRule>, String, List<DynamicFilterRule>) -> Unit,
    onValidationError: (String) -> Unit,
    actionSnackbarHost: SnackbarHostState,
    modifier: Modifier = Modifier,
    goToGroups: List<GoToGroup> = emptyList(),
    noGoAreas: List<NoGoGroup> = emptyList()
) {
    val context = LocalContext.current
    val accent = rideBossFilterAccent()
    val secondaryText = rideBossFilterSecondaryText()
    val quickRandomColors = rideBossCardColors(11) // Deep Turquoise
    val rideControlsColors = rideBossCardColors(19) // Deep Peach

    fun Float.displayValue(): String = if (this % 1f == 0f) toInt().toString() else toString()

    var fastestMaxPickupText by remember(config.fastestModeMaxPickupDistanceKm) {
        mutableStateOf(config.fastestModeMaxPickupDistanceKm?.displayValue() ?: "")
    }
    var fastestPickupFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    fun commitPickup() {
        val value = try { DirectSaveText.safeNumber(fastestMaxPickupText) }
        catch (_: IllegalArgumentException) {
            onValidationError("Enter a valid filter value.")
            return
        }
        if (value != config.fastestModeMaxPickupDistanceKm) {
            onCommitNumber(DirectNumericField.QUICK_PICKUP, fastestMaxPickupText)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("ride_filters_screen"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Ride Filters",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Ride Actions & Extra Amount Filters",
                    fontSize = 12.sp,
                    color = secondaryText
                )
            }
        }

        // 1. FASTEST MODE TOGGLE CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = quickRandomColors.background
            ),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(quickRandomColors.border),
                width = if (config.isFastestModeEnabled) 1.5.dp else 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(4.dp).height(46.dp)
                                .background(quickRandomColors.border, RoundedCornerShape(50))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SPEED MODE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = quickRandomColors.content
                            )
                            Text(
                                text = "Quick Random Mode",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = quickRandomColors.content
                            )
                            Text(
                                text = "Uses pickup distance only. Fare, drop and area filters are skipped.",
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = quickRandomColors.secondary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            color = if (config.isFastestModeEnabled) PrimaryForest else Slate200,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = if (config.isFastestModeEnabled) "ACTIVE" else "OFF",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (config.isFastestModeEnabled) Color.White else Slate600,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Switch(
                        checked = config.isFastestModeEnabled,
                        onCheckedChange = { enabled ->
                            onSetToggle(DirectFilterToggle.QUICK_RANDOM, enabled)
                        },
                        colors = rideBossSwitchColors(),
                        modifier = Modifier.testTag("toggle_fastest_mode")
                    )
                }
            }
        }

        if (config.isFastestModeEnabled) {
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

                    Text(
                        text = "Maximum Pickup Distance (km)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    OutlinedTextField(
                        value = fastestMaxPickupText,
                        onValueChange = {
                            fastestMaxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' }
                        },
                        // Fixed label above the input avoids outlined-field label cutout.
                        label = null,
                        placeholder = { Text("Optional", fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            focusedLabelColor = accent,
                            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            focusedBorderColor = accent,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            cursorColor = accent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { state ->
                                if (fastestPickupFocused && !state.isFocused) commitPickup()
                                fastestPickupFocused = state.isFocused
                            }
                            .testTag("input_fastest_max_pickup")
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Leave blank for no pickup-distance limit.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2. RIDE ACTIONS — compact controls kept together in Filters
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = rideControlsColors.background),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideControlsColors.border),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = rideControlsColors.content,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Surface(color = NaturalSageContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "RIDE CONTROLS",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Ride Actions",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = rideControlsColors.content
                        )
                        Text(
                            text = "Alerts, Auto Reject, Bundle and Multi-Stop Orders.",
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            color = rideControlsColors.secondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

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
                            tint = if (config.isAutoRejectBadOrdersEnabled) CrimsonRed else rideControlsColors.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Bad Ride Alert",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = rideControlsColors.content
                            )
                            Text(
                                text = "Alerts for rides that don’t match your settings.",
                                fontSize = 11.sp,
                                color = rideControlsColors.secondary,
                                lineHeight = 13.sp
                            )
                        }
                    }
                    Switch(
                        checked = config.isAutoRejectBadOrdersEnabled,
                        onCheckedChange = { onSetToggle(DirectFilterToggle.BAD_RIDE_ALERT, it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonRed
                        ),
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_bad_ride_alert")
                    )
                }

                Divider(color = rideControlsColors.border.copy(alpha = 0.55f))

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
                            tint = if (config.isAutoDeclineBadRidesEnabled) CrimsonRed else rideControlsColors.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Auto Reject",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = rideControlsColors.content
                            )
                            Text(
                                text = "Rejects non-matching Rapido rides. Applies immediately.",
                                fontSize = 11.sp,
                                color = rideControlsColors.secondary,
                                lineHeight = 13.sp
                            )
                        }
                    }
                    Switch(
                        checked = config.isAutoDeclineBadRidesEnabled,
                        onCheckedChange = { onSetToggle(DirectFilterToggle.AUTO_REJECT, it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonRed
                        ),
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_auto_reject")
                    )
                }

                Divider(color = rideControlsColors.border.copy(alpha = 0.55f))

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
                            tint = if (config.isBundleOrdersEnabled) PrimaryForest else rideControlsColors.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Bundle Orders",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = rideControlsColors.content
                            )
                            Text(
                                text = "When ON, accepts Bundle Orders that match your Filters & Areas.",
                                fontSize = 11.sp,
                                color = rideControlsColors.secondary,
                                lineHeight = 13.sp
                            )
                        }
                    }
                    Switch(
                        checked = config.isBundleOrdersEnabled,
                        onCheckedChange = { onSetToggle(DirectFilterToggle.BUNDLE, it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("toggle_bundle_orders")
                    )
                }

                Divider(color = rideControlsColors.border.copy(alpha = 0.55f))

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
                            tint = if (config.isMultiStopOrdersEnabled) PrimaryForest else rideControlsColors.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Multi-Stop Orders",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = rideControlsColors.content
                            )
                            Text(
                                text = "1 Stop ride. When ON, accepts matching Multi-Stop Orders using Filters & Areas.",
                                fontSize = 11.sp,
                                color = rideControlsColors.secondary,
                                lineHeight = 13.sp
                            )
                        }
                    }
                    Switch(
                        checked = config.isMultiStopOrdersEnabled,
                        onCheckedChange = { onSetToggle(DirectFilterToggle.MULTI_STOP, it) },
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

        // Single-line spacing groups both required helpers with the Extra master row.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Independent Extra Amount Filter group; Main/Normal filters remain on Home.
            Text(
                text = "EXTRA AMOUNT FILTERS",
                modifier = Modifier.fillMaxWidth()
                    .background(rideBossSoftSurface(RideSoftLavender, RideSoftLavenderDark), RoundedCornerShape(9.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xFFCFB8FF) else RideAccentLavender,
                letterSpacing = 0.6.sp
            )
            Text(
                text = "Use ONLY the green +₹ amount beside the main Rapido fare.",
                fontSize = 11.sp,
                color = secondaryText
            )
            Text(
                text = "Choose the ride rules that suit you.",
                fontSize = 11.sp,
                color = secondaryText
            )

            DynamicFilterSection(
                title = "",
                helper = "",
                extra = true,
                rules = config.extraAmountFilters,
                peerRules = emptyList(), // Extra Amount duplicate validation is Extra-only.
                onPersistRules = { updated, message, before ->
                    onPersistDynamic(true, updated, message, before)
                },
                onValidationError = onValidationError,
                actionSnackbarHost = actionSnackbarHost,
                masterEnabled = config.extraFiltersMasterEnabled,
                onMasterEnabledChange = { enabled ->
                    onSetToggle(DirectFilterToggle.EXTRA_MASTER, enabled)
                },
                modifier = Modifier.testTag("filters_extra_amount_filters")
            )
        }

        if (!config.isMainFilterEnabled &&
            config.effectiveNormalFilters().none { it.enabled } &&
            config.extraAmountFilters.none { it.enabled }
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
