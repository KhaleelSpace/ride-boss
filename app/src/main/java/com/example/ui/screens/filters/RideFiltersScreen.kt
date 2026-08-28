package com.example.ui.screens.filters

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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DistanceFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.OutOfRangeAction
import com.example.model.RideFilterConfig
import com.example.model.RidePlatform
import com.example.model.RuleScope
import com.example.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun RideFiltersScreen(
    config: RideFilterConfig,
    onUpdateGlobalPickup: (min: Float, max: Float) -> Unit,
    onUpdateGlobalDrop: (min: Float, max: Float) -> Unit,
    onToggleGlobalDistance: (Boolean) -> Unit,
    onUpdateOutOfRangeAction: (OutOfRangeAction) -> Unit,
    onUpdateRuleScope: (RuleScope) -> Unit,
    onTogglePlatform: (RidePlatform, Boolean) -> Unit,
    onUpdatePlatformDistance: (RidePlatform, Float, Float, Float, Float) -> Unit,
    onToggleFareFilter: (Boolean) -> Unit = {},
    onUpdateFareFilterSettings: (minFare: Float, isMaxFareEnabled: Boolean, maxFare: Float, action: OutOfRangeAction) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var selectedPlatformTabIndex by remember { mutableIntStateOf(0) }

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
                    text = "Configure distance thresholds, fare rules & platform controls",
                    fontSize = 13.sp,
                    color = Slate600
                )
            }
        }

        // Fare / Amount Filter Card
        FareFilterCard(
            fareConfig = config.fareFilterConfig,
            onToggleEnabled = onToggleFareFilter,
            onUpdateSettings = onUpdateFareFilterSettings
        )

        // Rule Scope Selector (Same for All vs Per Platform)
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
                    text = "Distance Rule Application Scope",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = config.ruleScope == RuleScope.SAME_FOR_ALL,
                        onClick = { onUpdateRuleScope(RuleScope.SAME_FOR_ALL) },
                        label = { Text("Same for All Platforms", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PrimaryForest,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    FilterChip(
                        selected = config.ruleScope == RuleScope.PER_PLATFORM,
                        onClick = { onUpdateRuleScope(RuleScope.PER_PLATFORM) },
                        label = { Text("Different per Platform", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PrimaryForest,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Platform Toggles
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
                    text = "Platform Settings",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))

                PlatformToggleRow(
                    name = "Rapido",
                    isEnabled = config.rapidoEnabled,
                    onToggle = { onTogglePlatform(RidePlatform.RAPIDO, it) }
                )
                Divider(color = Slate200, thickness = 1.dp)
                PlatformToggleRow(
                    name = "Uber",
                    isEnabled = config.uberEnabled,
                    onToggle = { onTogglePlatform(RidePlatform.UBER, it) }
                )
                Divider(color = Slate200, thickness = 1.dp)
                PlatformToggleRow(
                    name = "Ola",
                    isEnabled = config.olaEnabled,
                    onToggle = { onTogglePlatform(RidePlatform.OLA, it) }
                )
            }
        }

        // Distance Limit Sliders
        if (config.ruleScope == RuleScope.SAME_FOR_ALL) {
            DistanceControlsCard(
                title = "Global Distance Rules",
                distanceConfig = config.globalDistanceConfig,
                onToggleEnabled = onToggleGlobalDistance,
                onUpdatePickup = onUpdateGlobalPickup,
                onUpdateDrop = onUpdateGlobalDrop
            )
        } else {
            // Per Platform Tab Controls
            val platforms = listOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA)
            val currentPlatform = platforms[selectedPlatformTabIndex]
            val currentDistConfig = when (currentPlatform) {
                RidePlatform.RAPIDO -> config.rapidoDistanceConfig
                RidePlatform.UBER -> config.uberDistanceConfig
                RidePlatform.OLA -> config.olaDistanceConfig
            }

            TabRow(
                selectedTabIndex = selectedPlatformTabIndex,
                containerColor = Slate100,
                contentColor = PrimaryForest,
                modifier = Modifier.background(Slate100, RoundedCornerShape(12.dp))
            ) {
                platforms.forEachIndexed { index, plat ->
                    Tab(
                        selected = selectedPlatformTabIndex == index,
                        onClick = { selectedPlatformTabIndex = index },
                        text = { Text(plat.displayName, fontWeight = FontWeight.Bold) }
                    )
                }
            }

            DistanceControlsCard(
                title = "${currentPlatform.displayName} Distance Rules",
                distanceConfig = currentDistConfig,
                onToggleEnabled = { enabled ->
                    onUpdatePlatformDistance(
                        currentPlatform,
                        currentDistConfig.minPickupDistanceKm,
                        currentDistConfig.maxPickupDistanceKm,
                        currentDistConfig.minDropDistanceKm,
                        currentDistConfig.maxDropDistanceKm
                    )
                },
                onUpdatePickup = { min, max ->
                    onUpdatePlatformDistance(
                        currentPlatform,
                        min,
                        max,
                        currentDistConfig.minDropDistanceKm,
                        currentDistConfig.maxDropDistanceKm
                    )
                },
                onUpdateDrop = { min, max ->
                    onUpdatePlatformDistance(
                        currentPlatform,
                        currentDistConfig.minPickupDistanceKm,
                        currentDistConfig.maxPickupDistanceKm,
                        min,
                        max
                    )
                }
            )
        }

        // Out of Distance Action Selector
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
                    text = "Out-of-Range Distance Action",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Action when a ride exceeds distance thresholds",
                    fontSize = 12.sp,
                    color = Slate600
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutOfRangeActionChip(
                        action = OutOfRangeAction.REJECT,
                        icon = Icons.Default.Block,
                        iconColor = CrimsonRed,
                        isSelected = config.outOfRangeAction == OutOfRangeAction.REJECT,
                        onClick = { onUpdateOutOfRangeAction(OutOfRangeAction.REJECT) },
                        modifier = Modifier.weight(1f)
                    )

                    OutOfRangeActionChip(
                        action = OutOfRangeAction.SKIP,
                        icon = Icons.Default.SkipNext,
                        iconColor = ForestAccent,
                        isSelected = config.outOfRangeAction == OutOfRangeAction.SKIP,
                        onClick = { onUpdateOutOfRangeAction(OutOfRangeAction.SKIP) },
                        modifier = Modifier.weight(1f)
                    )

                    OutOfRangeActionChip(
                        action = OutOfRangeAction.IGNORE,
                        icon = Icons.Default.RemoveRedEye,
                        iconColor = Slate500,
                        isSelected = config.outOfRangeAction == OutOfRangeAction.IGNORE,
                        onClick = { onUpdateOutOfRangeAction(OutOfRangeAction.IGNORE) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun FareFilterCard(
    fareConfig: FareFilterConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onUpdateSettings: (Float, Boolean, Float, OutOfRangeAction) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(
                if (fareConfig.isEnabled) PrimaryForest else Slate300
            ),
            width = if (fareConfig.isEnabled) 1.5.dp else 1.dp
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
                        imageVector = Icons.Default.CurrencyRupee,
                        contentDescription = "Fare Filter",
                        tint = PrimaryForest,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Fare / Amount Filter",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Filter rides based on booking amount",
                            fontSize = 12.sp,
                            color = Slate600
                        )
                    }
                }

                Switch(
                    checked = fareConfig.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = PrimaryForest
                    ),
                    modifier = Modifier.testTag("toggle_fare_filter")
                )
            }

            if (fareConfig.isEnabled) {
                Spacer(modifier = Modifier.height(14.dp))
                Divider(color = Slate200, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                // Minimum Fare
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Minimum Fare",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NaturalTextPrimary
                    )
                    Text(
                        text = "₹${fareConfig.minFareRupees.roundToInt()}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryForest
                    )
                }

                Slider(
                    value = fareConfig.minFareRupees,
                    onValueChange = { newMin ->
                        onUpdateSettings(
                            newMin,
                            fareConfig.isMaxFareEnabled,
                            fareConfig.maxFareRupees.coerceAtLeast(newMin + 50f),
                            fareConfig.outOfRangeAction
                        )
                    },
                    valueRange = 30f..1000f,
                    steps = 96,
                    colors = SliderDefaults.colors(
                        thumbColor = PrimaryForest,
                        activeTrackColor = PrimaryForest
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Optional Maximum Fare
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Enable Maximum Fare",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NaturalTextPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "(Optional)",
                            fontSize = 11.sp,
                            color = Slate500
                        )
                    }

                    Switch(
                        checked = fareConfig.isMaxFareEnabled,
                        onCheckedChange = { isEnabled ->
                            onUpdateSettings(
                                fareConfig.minFareRupees,
                                isEnabled,
                                fareConfig.maxFareRupees,
                                fareConfig.outOfRangeAction
                            )
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        )
                    )
                }

                if (fareConfig.isMaxFareEnabled) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Maximum Fare Limit",
                            fontSize = 12.sp,
                            color = Slate600
                        )
                        Text(
                            text = "₹${fareConfig.maxFareRupees.roundToInt()}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryForestDark
                        )
                    }

                    Slider(
                        value = fareConfig.maxFareRupees,
                        onValueChange = { newMax ->
                            val validMax = newMax.coerceAtLeast(fareConfig.minFareRupees + 20f)
                            onUpdateSettings(
                                fareConfig.minFareRupees,
                                true,
                                validMax,
                                fareConfig.outOfRangeAction
                            )
                        },
                        valueRange = 100f..3000f,
                        steps = 57,
                        colors = SliderDefaults.colors(
                            thumbColor = PrimaryForestDark,
                            activeTrackColor = PrimaryForestDark
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Divider(color = Slate200, thickness = 1.dp)
                Spacer(modifier = Modifier.height(12.dp))

                // Action when Fare Rule is Not Met
                Text(
                    text = "Action when Fare is Below/Above Limits",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NaturalTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutOfRangeActionChip(
                        action = OutOfRangeAction.REJECT,
                        icon = Icons.Default.Block,
                        iconColor = CrimsonRed,
                        isSelected = fareConfig.outOfRangeAction == OutOfRangeAction.REJECT,
                        onClick = {
                            onUpdateSettings(
                                fareConfig.minFareRupees,
                                fareConfig.isMaxFareEnabled,
                                fareConfig.maxFareRupees,
                                OutOfRangeAction.REJECT
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )

                    OutOfRangeActionChip(
                        action = OutOfRangeAction.SKIP,
                        icon = Icons.Default.SkipNext,
                        iconColor = ForestAccent,
                        isSelected = fareConfig.outOfRangeAction == OutOfRangeAction.SKIP,
                        onClick = {
                            onUpdateSettings(
                                fareConfig.minFareRupees,
                                fareConfig.isMaxFareEnabled,
                                fareConfig.maxFareRupees,
                                OutOfRangeAction.SKIP
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )

                    OutOfRangeActionChip(
                        action = OutOfRangeAction.IGNORE,
                        icon = Icons.Default.RemoveRedEye,
                        iconColor = Slate500,
                        isSelected = fareConfig.outOfRangeAction == OutOfRangeAction.IGNORE,
                        onClick = {
                            onUpdateSettings(
                                fareConfig.minFareRupees,
                                fareConfig.isMaxFareEnabled,
                                fareConfig.maxFareRupees,
                                OutOfRangeAction.IGNORE
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Note: Displayed booking fare may not equal final driver earnings due to platform commissions, tolls, or taxes.",
                    fontSize = 11.sp,
                    color = Slate500,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun DistanceControlsCard(
    title: String,
    distanceConfig: DistanceFilterConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onUpdatePickup: (Float, Float) -> Unit,
    onUpdateDrop: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(Slate300),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Switch(
                    checked = distanceConfig.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = PrimaryForest
                    )
                )
            }

            if (distanceConfig.isEnabled) {
                Spacer(modifier = Modifier.height(16.dp))

                // Pickup Distance Slider
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.NearMe,
                        contentDescription = "Pickup",
                        tint = PrimaryForest,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Pickup Distance",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Min: ${distanceConfig.minPickupDistanceKm.roundToInt()} km",
                        fontSize = 12.sp,
                        color = Slate600
                    )
                    Text(
                        text = "Max: ${distanceConfig.maxPickupDistanceKm.roundToInt()} km",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryForest
                    )
                }

                Slider(
                    value = distanceConfig.maxPickupDistanceKm,
                    onValueChange = { newMax ->
                        val validMax = newMax.coerceAtLeast(distanceConfig.minPickupDistanceKm + 0.5f)
                        onUpdatePickup(distanceConfig.minPickupDistanceKm, validMax)
                    },
                    valueRange = 0.5f..20f,
                    steps = 38,
                    colors = SliderDefaults.colors(
                        thumbColor = PrimaryForest,
                        activeTrackColor = PrimaryForest
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))
                Divider(color = Slate200, thickness = 1.dp)
                Spacer(modifier = Modifier.height(16.dp))

                // Drop Distance Slider
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "Drop",
                        tint = PrimaryForestDark,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Drop Distance",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Min: ${distanceConfig.minDropDistanceKm.roundToInt()} km",
                        fontSize = 12.sp,
                        color = Slate600
                    )
                    Text(
                        text = "Max: ${distanceConfig.maxDropDistanceKm.roundToInt()} km",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryForestDark
                    )
                }

                Slider(
                    value = distanceConfig.maxDropDistanceKm,
                    onValueChange = { newMax ->
                        val validMax = newMax.coerceAtLeast(distanceConfig.minDropDistanceKm + 1.0f)
                        onUpdateDrop(distanceConfig.minDropDistanceKm, validMax)
                    },
                    valueRange = 1f..50f,
                    steps = 48,
                    colors = SliderDefaults.colors(
                        thumbColor = PrimaryForestDark,
                        activeTrackColor = PrimaryForestDark
                    )
                )
            }
        }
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

@Composable
private fun OutOfRangeActionChip(
    action: OutOfRangeAction,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) PrimaryForest else Slate100
        ),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(
                if (isSelected) PrimaryForestDark else Slate300
            ),
            width = 1.dp
        ),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = action.displayName,
                tint = if (isSelected) Color.White else iconColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = action.displayName,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isSelected) Color.White else Slate700
            )
        }
    }
}
