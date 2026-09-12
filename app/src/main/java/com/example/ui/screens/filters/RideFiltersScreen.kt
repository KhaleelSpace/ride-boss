package com.example.ui.screens.filters

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.*
import com.example.repository.RidePreferencesRepository
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun RideFiltersScreen(
    config: RideFilterConfig,
    onApplyChanges: (RideFilterConfig) -> Unit,
    modifier: Modifier = Modifier,
    goToGroups: List<GoToGroup> = emptyList(),
    noGoAreas: List<NoGoGroup> = emptyList()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { RidePreferencesRepository(context.applicationContext) }
    var filterMode by remember(config.filterMode) { mutableStateOf(config.filterMode) }
    var minFareText by remember(config.fareFilterConfig.minFareRupees) { mutableStateOf(config.fareFilterConfig.minFareRupees?.cleanNumber() ?: "") }
    var maxFareText by remember(config.fareFilterConfig.maxFareRupees) { mutableStateOf(config.fareFilterConfig.maxFareRupees?.cleanNumber() ?: "") }
    var maxPickupKmText by remember(config.distanceFilterConfig.maxPickupDistanceKm) { mutableStateOf(config.distanceFilterConfig.maxPickupDistanceKm?.cleanNumber() ?: "") }
    var maxDropKmText by remember(config.distanceFilterConfig.maxDropDistanceKm) { mutableStateOf(config.distanceFilterConfig.maxDropDistanceKm?.cleanNumber() ?: "") }
    var isFastestMode by remember(config.isFastestModeEnabled) { mutableStateOf(config.isFastestModeEnabled) }
    var isAutoRejectBadOrders by remember(config.isAutoRejectBadOrdersEnabled) { mutableStateOf(config.isAutoRejectBadOrdersEnabled) }
    var rapidoEnabled by remember(config.rapidoEnabled) { mutableStateOf(config.rapidoEnabled) }
    var uberEnabled by remember(config.uberEnabled) { mutableStateOf(config.uberEnabled) }
    var olaEnabled by remember(config.olaEnabled) { mutableStateOf(config.olaEnabled) }

    fun savePlatform(platform: RidePlatform, enabled: Boolean) {
        when (platform) {
            RidePlatform.RAPIDO -> rapidoEnabled = enabled
            RidePlatform.UBER -> uberEnabled = enabled
            RidePlatform.OLA -> olaEnabled = enabled
        }
        scope.launch { preferences.setPlatformEnabled(platform, enabled) }
    }

    Column(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(16.dp).testTag("ride_filters_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Tune, "Ride Filters", tint = PrimaryForest)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Ride Filters", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Set rules for auto ride order decisions", fontSize = 13.sp, color = Slate600)
            }
        }

        SettingSwitchCard("Fastest Mode", "Accept every ride using the existing fastest-mode rules.", isFastestMode, "toggle_fastest_mode") { isFastestMode = it }
        SettingSwitchCard("Bad Ride Filter", "Alerts on orders failing active criteria", isAutoRejectBadOrders, "toggle_auto_reject") { isAutoRejectBadOrders = it }

        if (!isFastestMode) {
            FilterCard("Global Filter Mode") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip("Fare Only", filterMode == FilterMode.FARE, Modifier.weight(1f)) { filterMode = FilterMode.FARE }
                    ModeChip("Distance Only", filterMode == FilterMode.DISTANCE, Modifier.weight(1f)) { filterMode = FilterMode.DISTANCE }
                    ModeChip("Both", filterMode == FilterMode.BOTH, Modifier.weight(1f)) { filterMode = FilterMode.BOTH }
                }
            }
        }

        if (!isFastestMode && (filterMode == FilterMode.FARE || filterMode == FilterMode.BOTH)) {
            FilterCard("Fare Criteria (₹)") {
                NumberField(minFareText, "Minimum Fare (₹)", "input_min_fare") { minFareText = it }
                Spacer(Modifier.height(10.dp))
                NumberField(maxFareText, "Maximum Fare (₹)", "input_max_fare") { maxFareText = it }
            }
        }

        if (isFastestMode || filterMode == FilterMode.DISTANCE || filterMode == FilterMode.BOTH) {
            FilterCard(if (isFastestMode) "Fastest Mode Criteria (km)" else "Distance Criteria (km)") {
                NumberField(maxPickupKmText, "Maximum Pickup Distance (km)", "input_max_pickup") { maxPickupKmText = it }
                if (!isFastestMode) {
                    Spacer(Modifier.height(10.dp))
                    NumberField(maxDropKmText, "Maximum Drop Distance (km)", "input_max_drop") { maxDropKmText = it }
                }
            }
        }

        Button(
            onClick = {
                onApplyChanges(
                    RideFilterConfig(
                        filterMode = filterMode,
                        fareFilterConfig = FareFilterConfig(minFareText.toFloatOrNull(), maxFareText.toFloatOrNull()),
                        distanceFilterConfig = DistanceFilterConfig(maxPickupKmText.toFloatOrNull(), maxDropKmText.toFloatOrNull()),
                        isFastestModeEnabled = isFastestMode,
                        isAutoRejectBadOrdersEnabled = isAutoRejectBadOrders,
                        rapidoEnabled = rapidoEnabled,
                        uberEnabled = uberEnabled,
                        olaEnabled = olaEnabled,
                        autoAcceptEnabled = config.autoAcceptEnabled
                    )
                )
                val goToText = goToGroups.filter { it.isEnabled }.joinToString(", ") { it.name }.ifBlank { "None" }
                val noGoText = noGoAreas.filter { it.isEnabled }.joinToString(", ") { it.name }.ifBlank { "None" }
                Toast.makeText(context, "Global Filter Mode applied\nGO TO: $goToText\nNO GO: $noGoText", Toast.LENGTH_LONG).show()
            },
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("btn_apply_filters"),
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
        ) {
            Icon(Icons.Default.Check, "Apply", tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text("Apply Global Filter Mode Changes", fontWeight = FontWeight.Bold)
        }

        FilterCard("Supported Platforms") {
            Text("Platform switches save immediately.", fontSize = 12.sp, color = Slate600)
            Spacer(Modifier.height(8.dp))
            PlatformRow("Rapido", null, rapidoEnabled, "toggle_platform_rapido") { savePlatform(RidePlatform.RAPIDO, it) }
            PlatformRow("Uber", "Experimental", uberEnabled, "toggle_platform_uber") { savePlatform(RidePlatform.UBER, it) }
            PlatformRow("Ola", "Experimental", olaEnabled, "toggle_platform_ola") { savePlatform(RidePlatform.OLA, it) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable private fun FilterCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) { Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp); Spacer(Modifier.height(10.dp)); content() }
    }
}

@Composable private fun SettingSwitchCard(title: String, subtitle: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    FilterCard(title) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(subtitle, Modifier.weight(1f), fontSize = 12.sp, color = Slate600)
            Switch(checked, onChange, modifier = Modifier.testTag(tag), colors = SwitchDefaults.colors(checkedTrackColor = PrimaryForest))
        }
    }
}

@Composable private fun ModeChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilterChip(selected, onClick, { Text(label, fontSize = 12.sp) }, modifier = modifier,
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PrimaryForest, selectedLabelColor = Color.White))
}

@Composable private fun NumberField(value: String, label: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.filter { ch -> ch.isDigit() || ch == '.' }) }, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag(tag))
}

@Composable private fun PlatformRow(name: String, badge: String?, enabled: Boolean, tag: String, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontWeight = FontWeight.SemiBold)
            if (badge != null) { Spacer(Modifier.width(8.dp)); Surface(shape = RoundedCornerShape(20.dp), color = NaturalSageContainer) { Text(badge, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 10.sp, color = PrimaryForestDark) } }
        }
        Switch(enabled, onToggle, modifier = Modifier.testTag(tag), colors = SwitchDefaults.colors(checkedTrackColor = PrimaryForest))
    }
}

private fun Float.cleanNumber(): String = if (this % 1f == 0f) toInt().toString() else toString()
