package com.example.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AdminPickupLocations
import com.example.model.DirectSaveText
import com.example.model.RideFilterConfig
import com.example.service.RapidoStageOneTelemetry
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.theme.rideBossOutlinedTextFieldColors
import com.example.ui.theme.*

/** Server-authorized role is checked in navigation AND at each admin feature surface. */
@Composable
fun AdminSettingsScreen(
    isAdmin: Boolean,
    onBack: () -> Unit
) {
    if (!isAdmin) return
    Column(
        modifier = Modifier.fillMaxSize()
            .rideBossColorfulPageBackground()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp)
            .testTag("admin_settings_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            SectionHeader(
                title = "Admin Settings",
                helperText = "Owner-only tools and live diagnostics.",
                eyebrow = "ADMIN CONTROL CENTRE",
                icon = Icons.Default.Settings,
                style = SectionHeaderStyle.ICON_TILE,
                modifier = Modifier.weight(1f)
            )
        }
        Surface(
            color = rideBossSoftSurface(Color(0xFFDFEDF5), Color(0xFF31475A)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "Admin-only live diagnostics. Normal driver accounts cannot access this page.",
                modifier = Modifier.padding(12.dp),
                fontSize = 12.sp,
                color = rideBossSoftSurface(Color(0xFF1E2D38), Color.White)
            )
        }
        // Rapido Stage 1 stays in Admin Settings; it is intentionally not part of Home controls.
        RapidoStageOneAdminCard()
    }
}

/** These controls are available to every driver on Home, immediately below Multiple Ride Filters. */
@Composable
fun HomeRideControlFeatures(
    config: RideFilterConfig,
    onSetAdminFlexEnabled: (Boolean) -> Unit,
    onSaveAdminFlex: (String, String, String) -> Unit,
    onSetPickupGuardEnabled: (Boolean) -> Unit,
    onSavePickupGuardMax: (String) -> Unit,
    onSetAdminPickupRejectEnabled: (Boolean) -> Unit,
    onSaveAdminPickupBlockedLocations: (String) -> Unit,
    onValidationError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var extraRideControlsExpanded by remember { mutableStateOf(true) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(
                title = "Extra Ride Controls",
                helperText = "Additional ride rules for your account.",
                eyebrow = "RIDE CONTROLS",
                icon = Icons.Default.Settings,
                style = SectionHeaderStyle.ICON_TILE,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { extraRideControlsExpanded = !extraRideControlsExpanded }, modifier = Modifier.testTag("extra_ride_controls_toggle")) {
                Text(if (extraRideControlsExpanded) "Hide" else "Show")
            }
        }
        if (extraRideControlsExpanded) {
            AdminFlexFilterCard(
                config = config,
                onSetEnabled = onSetAdminFlexEnabled,
                onSaveCriteria = onSaveAdminFlex,
                onValidationError = onValidationError
            )
            AdminPickupGuardCard(
                config = config,
                onSetEnabled = onSetPickupGuardEnabled,
                onSaveMaxPickup = onSavePickupGuardMax,
                onValidationError = onValidationError
            )
            AdminPickupRejectCard(
                config = config,
                onSetEnabled = onSetAdminPickupRejectEnabled,
                onSaveLocations = onSaveAdminPickupBlockedLocations,
                onValidationError = onValidationError
            )
        }
    }
}

private fun adminFlexNumber(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString() else value.toString()

@Composable
private fun AdminFlexFilterCard(
    config: RideFilterConfig,
    onSetEnabled: (Boolean) -> Unit,
    onSaveCriteria: (String, String, String) -> Unit,
    onValidationError: (String) -> Unit
) {
    var minFare by remember { mutableStateOf(adminFlexNumber(config.adminFlexMinFareRupees)) }
    var maxPickup by remember { mutableStateOf(adminFlexNumber(config.adminFlexMaxPickupKm)) }
    var maxDrop by remember { mutableStateOf(adminFlexNumber(config.adminFlexMaxDropKm)) }
    var edited by remember { mutableStateOf(false) }
    LaunchedEffect(config.adminFlexMinFareRupees, config.adminFlexMaxPickupKm, config.adminFlexMaxDropKm) {
        val saved = listOf(config.adminFlexMinFareRupees, config.adminFlexMaxPickupKm, config.adminFlexMaxDropKm)
        val drafts = listOf(minFare, maxPickup, maxDrop).map { it.toFloatOrNull() }
        if (!edited || drafts == saved) {
            minFare = adminFlexNumber(saved[0])
            maxPickup = adminFlexNumber(saved[1])
            maxDrop = adminFlexNumber(saved[2])
            edited = false
        }
    }
    fun save() {
        val raw = listOf(minFare, maxPickup, maxDrop)
        val valid = try {
            raw.map { DirectSaveText.safeNumber(it) }
                .all { it != null }
        } catch (_: IllegalArgumentException) { false }
        if (!valid) {
            onValidationError("Enter valid Min Fare, Max Pickup and Max Drop before saving.")
            return
        }
        onSaveCriteria(minFare, maxPickup, maxDrop)
    }
    val palette = rideBossFlexFilterColors()
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("admin_flex_filter_card"),
        shape = RoundedCornerShape(12.dp),
        color = palette.background
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("FLEX FILTER", fontSize = 14.sp,
                        fontWeight = FontWeight.Bold, color = palette.content)
                    Text("Extra acceptance route with normal-filter fallback", fontSize = 11.sp,
                        color = palette.secondary)
                }
                Switch(
                    checked = config.adminFlexFilterEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && edited) {
                            onValidationError("Save Flex Filter values before turning it ON.")
                        } else onSetEnabled(enabled)
                    },
                    colors = rideBossSwitchColors(),
                    modifier = Modifier.testTag("admin_flex_filter_toggle")
                )
            }
            Text("If all three Flex Filter limits match, accept without GO TO / NO GO. Otherwise, check Main, Additional and Extra Amount Filters with their normal GO TO / NO GO rules. Ride Controls still apply.",
                fontSize = 11.sp, color = palette.secondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    Triple("Min Fare ₹", minFare, "admin_flex_min_fare"),
                    Triple("Max Pickup (km)", maxPickup, "admin_flex_max_pickup"),
                    Triple("Max Drop (km)", maxDrop, "admin_flex_max_drop")
                ).forEachIndexed { index, (title, value, tag) ->
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(title, fontSize = 10.sp, maxLines = 2,
                            fontWeight = FontWeight.Medium, color = palette.content)
                        OutlinedTextField(
                            value = value,
                            onValueChange = { raw ->
                                val cleaned = raw.filter { it.isDigit() || it == '.' }
                                when (index) {
                                    0 -> minFare = cleaned
                                    1 -> maxPickup = cleaned
                                    else -> maxDrop = cleaned
                                }
                                edited = true
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = TextStyle(fontSize = 14.sp),
                            colors = rideBossOutlinedTextFieldColors(palette.content),
                            modifier = Modifier.fillMaxWidth().testTag(tag)
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = ::save,
                    enabled = edited,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.testTag("admin_flex_save")
                ) {
                    Text("SAVE", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
            }
            if (config.adminFlexFilterEnabled) {
                Text("FLEX FILTER ACTIVE • Normal filters remain available as fallback. Pickup Guard is temporarily overridden.",
                    fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.content)
            }
        }
    }
}

/** Pickup Guard controls displayed in Home's Extra Ride Controls section. */
@Composable
private fun AdminPickupGuardCard(
    config: RideFilterConfig,
    onSetEnabled: (Boolean) -> Unit,
    onSaveMaxPickup: (String) -> Unit,
    onValidationError: (String) -> Unit
) {
    fun Float.displayValue(): String = if (this % 1f == 0f) toInt().toString() else toString()
    var guardPickupDraft by remember {
        mutableStateOf(config.pickupRejectGuardMaxPickupKm.displayValue())
    }
    var guardPickupEdited by remember { mutableStateOf(false) }
    LaunchedEffect(config.pickupRejectGuardMaxPickupKm) {
        val saved = config.pickupRejectGuardMaxPickupKm
        if (!guardPickupEdited) guardPickupDraft = saved.displayValue()
        else if (guardPickupDraft.toFloatOrNull() == saved) {
            guardPickupEdited = false
        }
    }
    fun saveGuardPickup() {
        val entered = try { DirectSaveText.safeNumber(guardPickupDraft) }
            catch (_: IllegalArgumentException) { null }
        if (entered == null) {
            onValidationError("Enter a valid Max Pickup (km).")
            return
        }
        onSaveMaxPickup(guardPickupDraft)
        // Saved DataStore emission will clear the edited marker.
    }

    val palette = rideBossPickupGuardColors()
    val secondaryText = palette.secondary
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("pickup_reject_guard_card"),
        shape = RoundedCornerShape(12.dp),
        color = palette.background,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PICKUP GUARD",
                        fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        color = palette.content)
                    Text("Manual Choice Mode",
                        fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                        color = palette.content)
                }
                Switch(
                    checked = config.pickupRejectGuardEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && guardPickupEdited) {
                            onValidationError("Save Max Pickup before turning Manual Choice ON.")
                        } else onSetEnabled(enabled)
                    },
                    colors = rideBossSwitchColors(),
                    modifier = Modifier.testTag("pickup_reject_guard_toggle")
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Max Pickup (km)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.content
                    )
                    OutlinedTextField(
                    value = guardPickupDraft,
                    onValueChange = { guardPickupDraft = it; guardPickupEdited = true },
                    modifier = Modifier.fillMaxWidth().testTag("pickup_reject_guard_max_km"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = rideBossOutlinedTextFieldColors(
                        palette.content
                    ),
                    singleLine = true
                    )
                }
                Button(
                    onClick = ::saveGuardPickup,
                    enabled = guardPickupEdited,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp).testTag("pickup_reject_guard_save")
                ) {
                    Text("SAVE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                "Rejects rides beyond your pickup limit. Nearby rides stay visible for manual selection.",
                fontSize = 11.sp,
                color = secondaryText
            )
            if (config.pickupRejectGuardEnabled) {
                Text("MANUAL CHOICE MODE ACTIVE",
                    fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    color = palette.content)
                if (config.adminFlexFilterEnabled) {
                    Text("Flex Filter has priority while ON.", fontSize = 10.sp, color = secondaryText)
                }
                if (config.isFastestModeEnabled && !config.adminFlexFilterEnabled) {
                    Text("Manual Choice takes priority over Random Mode.",
                        fontSize = 10.sp, color = secondaryText)
                }
            }
        }
    }
}


/**
 * This separate blocked-pickup switch is usable together with Pickup
 * Guard. Fixed text labels, multiline input and a unique pale apricot card
 * retain the light-theme legibility/overflow guarantees.
 */
@Composable
private fun AdminPickupRejectCard(
    config: RideFilterConfig,
    onSetEnabled: (Boolean) -> Unit,
    onSaveLocations: (String) -> Unit,
    onValidationError: (String) -> Unit
) {
    var draft by remember { mutableStateOf(config.adminPickupBlockedLocations.joinToString("\n")) }
    var edited by remember { mutableStateOf(false) }
    LaunchedEffect(config.adminPickupBlockedLocations) {
        val saved = config.adminPickupBlockedLocations.joinToString("\n")
        if (!edited || draft == saved) {
            draft = saved
            edited = false
        }
    }
    val colors = rideBossCardColors(3).copy(
        background = rideBossSoftSurface(Color(0xFFF5E5EA), Color(0xFF432D36)),
        border = rideBossSoftSurface(Color(0xFFE2BCC8), Color(0xFF805363)),
        chip = rideBossSoftSurface(Color(0xFFEBD1DA), Color(0xFF5B3B49)),
        content = rideBossSoftSurface(Color(0xFF754354), Color(0xFFF8EAF0)),
        secondary = rideBossSoftSurface(Color(0xFF875B69), Color(0xFFDCC0CB))
    ) // Dusty Rose separates Pickup Auto Reject from the Flex Filter.
    Surface(
        color = colors.background,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("admin_pickup_reject_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AUTO REJECT PICKUP ORDERS", fontWeight = FontWeight.Bold,
                        fontSize = 13.sp, color = colors.content)
                    Text("Blocked pickup locations", fontSize = 11.sp,
                        color = colors.secondary)
                }
                Switch(
                    checked = config.adminPickupRejectEnabled,
                    onCheckedChange = { enabled ->
                        when {
                            enabled && edited ->
                                onValidationError("SAVE the blocked pickup list before turning ON.")
                            enabled && config.adminPickupBlockedLocations.isEmpty() ->
                                onValidationError("Add and SAVE at least one pickup location first.")
                            else -> onSetEnabled(enabled)
                        }
                    },
                    colors = rideBossSwitchColors(),
                    modifier = Modifier.testTag("admin_pickup_reject_toggle")
                )
            }
            Text(
                "Reject rides picked up from these areas or addresses. Works together with " +
                    "PICKUP GUARD, GO TO / NO GO and Ride Controls.",
                fontSize = 11.sp, color = colors.secondary
            )
            Text("Blocked Pickup Areas / Addresses (one per line)",
                fontWeight = FontWeight.Medium, fontSize = 11.sp, color = colors.content)
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it; edited = true },
                modifier = Modifier.fillMaxWidth().testTag("admin_pickup_reject_locations"),
                placeholder = {
                    Text("Example: Tank Bund\nExample: Hyderabad Railway Station",
                        fontSize = 11.sp)
                },
                minLines = 3,
                maxLines = 7,
                textStyle = TextStyle(fontSize = 13.sp),
                colors = rideBossOutlinedTextFieldColors(PrimaryForest)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${config.adminPickupBlockedLocations.size} saved",
                    fontSize = 11.sp, color = colors.secondary)
                Button(
                    onClick = {
                        val entries = try {
                            AdminPickupLocations.parse(draft)
                        } catch (e: IllegalArgumentException) {
                            onValidationError(e.message ?: "Invalid pickup location.")
                            return@Button
                        }
                        onSaveLocations(entries.joinToString("\n"))
                    },
                    enabled = edited,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.testTag("admin_pickup_reject_save")
                ) {
                    Text("SAVE", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
            if (config.adminPickupRejectEnabled) {
                Text("PICKUP LOCATION AUTO REJECT ACTIVE",
                    fontSize = 10.sp, fontWeight = FontWeight.Bold, color = colors.content)
            }
        }
    }
}


@Composable
private fun RapidoStageOneAdminCard() {
    val snapshot by RapidoStageOneTelemetry.snapshots.collectAsState()
    val archive by RapidoStageOneTelemetry.archivedReports.collectAsState()
    val context = LocalContext.current
    var selectedReportPeriod by remember { mutableStateOf("TODAY") }
    LaunchedEffect(context) { RapidoStageOneTelemetry.initialize(context) }
    val report = remember(snapshot, archive, selectedReportPeriod) {
        RapidoStageOneTelemetry.reportForPeriod(selectedReportPeriod, snapshot)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("rapido_stage_one_admin_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("RAPIDO STAGE 1", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface)
                    Text("On-device observations • no speed guarantee", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = snapshot.enabled,
                    onCheckedChange = RapidoStageOneTelemetry::setCollectionEnabled,
                    modifier = Modifier.testTag("rapido_stage_one_collection_toggle")
                )
            }
            Text("Seven-day on-device archive: Today, Yesterday and Week. Reports survive app restarts; no order/customer details are stored or uploaded. Each process session remains separately labelled.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Relevant Rapido callbacks: ${snapshot.eventCallbacksTotal}",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text("Reads ${snapshot.attemptsRetained}/128  •  Clicked ${snapshot.clicksRetained}/128  •  Total reads ${snapshot.attemptsTotal}  •  Overwritten ${snapshot.attemptsOverwritten}  •  Coalesced ${snapshot.coalesced}",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)

            Text("${archive.map { it.dateKey }.distinct().size}/7 days saved",
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("TODAY" to "Today", "YESTERDAY" to "Yesterday", "WEEK" to "Week").forEach { (key, label) ->
                    FilterChip(
                        selected = selectedReportPeriod == key,
                        onClick = { selectedReportPeriod = key },
                        label = { Text(label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("rapido_stage_one_period_$key"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PrimaryForest,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
            if (!snapshot.enabled) {
                Text("Collection is OFF. Turn it ON before testing to capture new measurements.",
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
            } else if (snapshot.eventCallbacksTotal == 0L) {
                Text("Waiting for a relevant Rapido accessibility event. Keep Ride Boss running and Rapido Captain in the foreground while a real offer arrives.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (snapshot.clicksTotal == 0L) {
                Text("Events are reaching Ride Boss, but no Accept dispatch has been measured yet. Complete a genuine matching offer to populate click timings.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Accept dispatch samples are available. Review the stage percentiles below to find where time is spent.",
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
            Text("Test routine: leave collection ON, receive and accept several real matching offers, then Copy report before resetting. Only the first real Accept dispatch per read enters speed percentiles; idle and recovery reads do not dilute click samples.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Keep the session action above the long report so it is reachable without
            // scrolling through hundreds of diagnostic lines.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Rapido Stage 1", report))
                    android.widget.Toast.makeText(context, if (clipboard != null) "Stage 1 report copied" else "Clipboard unavailable", android.widget.Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(1f).testTag("rapido_stage_one_copy_report")) {
                    Text("Copy ${selectedReportPeriod.lowercase().replaceFirstChar { it.uppercase() }} report")
                }
                OutlinedButton(
                    onClick = {
                        RapidoStageOneTelemetry.reset()
                        android.widget.Toast.makeText(context, "Current Stage 1 session reset", android.widget.Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f).testTag("rapido_stage_one_reset_session")
                ) { Text("Reset Current Session") }
            }
            Text(report, fontSize = 10.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
