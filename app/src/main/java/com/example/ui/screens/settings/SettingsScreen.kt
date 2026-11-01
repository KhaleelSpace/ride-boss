package com.example.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.repository.RidePreferencesRepository
import com.example.model.DirectSaveText
import com.example.model.DirectFilterToggle
import com.example.model.RideFilterConfig
import com.example.model.DirectNumericField
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collect
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    onRelaunchTutorial: () -> Unit,
    onBack: () -> Unit,
    isAdmin: Boolean = false,
    pickupGuardConfig: RideFilterConfig = RideFilterConfig(),
    onSetPickupGuardEnabled: (Boolean) -> Unit = {},
    onSavePickupGuardMax: (String) -> Unit = {},
    pickupGuardFeedback: SharedFlow<String>? = null,
    isAdminTestDevice: Boolean = false,
    onOpenMockOrderSimulator: () -> Unit = {},
    onSwitchGoogleAccount: () -> Unit = {},
    onSoundAlertsChanged: (Boolean, (Boolean) -> Unit) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val preferencesRepository = remember { RidePreferencesRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val soundAlertsEnabled by preferencesRepository.soundAlertsEnabled.collectAsStateWithLifecycle(initialValue = true)
    var notice by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var noticeCounter by remember { mutableStateOf(0) }
    LaunchedEffect(notice) {
        val current = notice
        if (current != null) {
            delay(1800)
            if (notice == current) notice = null
        }
    }

    // Settings is a separate destination from Main, so consume direct-save feedback here.
    LaunchedEffect(pickupGuardFeedback, isAdmin) {
        if (isAdmin) pickupGuardFeedback?.collect { message ->
            noticeCounter += 1
            notice = noticeCounter to message
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // App Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Settings",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Admin-only placement; all saved values and ride decisions retain their existing code paths.
        if (isAdmin) {
            AdminPickupGuardCard(
                config = pickupGuardConfig,
                onSetEnabled = onSetPickupGuardEnabled,
                onSaveMaxPickup = onSavePickupGuardMax,
                onValidationError = { message ->
                    noticeCounter += 1
                    notice = noticeCounter to message
                }
            )
        }

        // Notification & Audio Alert Settings
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Sound Alerts",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                SettingSwitchRow(
                    title = "Accepted Ride Sound",
                    subtitle = "Play a chime or vibration for an accepted ride decision",
                    isChecked = soundAlertsEnabled,
                    onCheckedChange = { isChecked ->
                        onSoundAlertsChanged(isChecked) { applied ->
                            noticeCounter += 1
                            notice = noticeCounter to if (applied) {
                                DirectSaveText.toggle(DirectFilterToggle.SOUND_ALERTS, isChecked)
                            } else {
                                "Could not save Sound Alerts. Please retry."
                            }
                        }
                    }
                )
            }
        }

        // Customer-facing app information: compact, professional, and easy to find.
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("about_ride_boss_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "About Ride Boss",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ride Boss",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryForestDark
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Smart ride preference assistant for drivers.",
                    fontSize = 13.sp,
                    color = Slate600
                )
                Text(
                    text = "Helps apply your saved fare, distance, and area settings while you work.",
                    fontSize = 13.sp,
                    color = Slate600
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ride Boss v${BuildConfig.VERSION_NAME}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Slate600
                )
            }
        }

        if (isAdmin) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                    width = 1.dp
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Admin Testing",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Run synthetic ride offers through the same filters and GO TO / NO GO rules without tapping any real driver app.",
                        fontSize = 13.sp,
                        color = Slate600
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenMockOrderSimulator,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_mock_order_simulator_btn"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryForest)
                    ) {
                        Text("Open Mock Order Simulator", color = PrimaryForest, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (isAdminTestDevice) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_test_device_account_switch_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                    width = 1.dp
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Admin Test Device",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "This trusted device can temporarily test another Google account without replacing that customer's normal Ride Boss device binding.",
                        fontSize = 13.sp,
                        color = Slate600,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onSwitchGoogleAccount,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("switch_google_account_btn"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryForest)
                    ) {
                        Text(
                            "Switch Google Account",
                            color = PrimaryForest,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Tutorial Relaunch
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Onboarding & Help",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Review how to configure pickup limits, drop limits, and area groups.",
                    fontSize = 13.sp,
                    color = Slate600
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onRelaunchTutorial,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryForest)
                ) {
                    Icon(imageVector = Icons.Default.School, contentDescription = "Tutorial", tint = PrimaryForest)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Relaunch Driver Tutorial", color = PrimaryForest, fontWeight = FontWeight.Bold)
                }
            }
        }

    }
    notice?.let { (_, message) ->
        Snackbar(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) { Text(message) }
    }
    }
}


/** Same Admin-only Pickup Guard controls previously displayed below Home Main Filter. */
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

    val accent = rideBossFilterAccent()
    val palette = rideBossCardColors(8) // Deep gray for Admin-only Pickup Guard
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                    value = guardPickupDraft,
                    onValueChange = { guardPickupDraft = it; guardPickupEdited = true },
                    modifier = Modifier.fillMaxWidth().testTag("pickup_reject_guard_max_km"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedContainerColor = Color(0xFFF9FAFD),
                        unfocusedContainerColor = Color(0xFFF9FAFD),
                        focusedLabelColor = accent,
                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        cursorColor = accent
                    ),
                    singleLine = true
                    )
                }
                Button(
                    onClick = ::saveGuardPickup,
                    enabled = guardPickupEdited,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryForest,
                        contentColor = Color.White,
                        disabledContainerColor = NaturalSageContainer,
                        disabledContentColor = PrimaryForestDark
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
                if (config.isFastestModeEnabled) {
                    Text("Manual Choice takes priority over Quick Random Mode.",
                        fontSize = 10.sp, color = secondaryText)
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = Slate600,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = PrimaryForest,
                uncheckedThumbColor = Slate400,
                uncheckedTrackColor = Slate200
            )
        )
    }
}
