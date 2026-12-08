package com.example.ui.screens.settings

import com.example.ui.components.RideBossBrandedHeader
import android.os.Build
import java.io.File
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.theme.rideBossSwitchColors
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    onRelaunchTutorial: () -> Unit,
    onBack: () -> Unit,
    isAdmin: Boolean = false,
    isAdminTestDevice: Boolean = false,
    onOpenMockOrderSimulator: () -> Unit = {},
    onSwitchGoogleAccount: () -> Unit = {},
    onSoundAlertsChanged: (Boolean, (Boolean) -> Unit) -> Unit = { _, _ -> },
    onCreateLocalBackupJson: suspend () -> String = { throw IllegalStateException("Backup export is unavailable.") },
    themeMode: String = "SYSTEM",
    onThemeModeChanged: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val preferencesRepository = remember { RidePreferencesRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val soundAlertsEnabled by preferencesRepository.soundAlertsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val quietModeEnabled by preferencesRepository.quietModeEnabled.collectAsStateWithLifecycle(initialValue = false)
    val hideRecentsPreviewEnabled by preferencesRepository.hideRecentsPreviewEnabled.collectAsStateWithLifecycle(initialValue = false)
    var notice by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var noticeCounter by remember { mutableStateOf(0) }
    // Keep only a private cache-file path in saved UI state, never the full JSON payload.
    var pendingBackupFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val file = pendingBackupFilePath?.let(::File)
        pendingBackupFilePath = null
        try {
            if (uri != null && file?.isFile == true) {
                file.inputStream().buffered().use { input ->
                    requireNotNull(context.contentResolver.openOutputStream(uri)).use { output ->
                        input.copyTo(output)
                    }
                }
                Toast.makeText(context, "Ride Boss backup exported.", Toast.LENGTH_SHORT).show()
            } else if (uri != null) {
                Toast.makeText(context, "The prepared backup is no longer available. Please export again.", Toast.LENGTH_LONG).show()
            }
        } catch (_: Exception) {
            Toast.makeText(context, "Could not write the backup file.", Toast.LENGTH_LONG).show()
        } finally {
            file?.delete()
        }
    }
    LaunchedEffect(notice) {
        val current = notice
        if (current != null) {
            delay(1800)
            if (notice == current) notice = null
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
        // Shared premium heading with a clear back affordance.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            RideBossBrandedHeader(
                title = "Settings",
                helperText = "Personalise alerts, privacy and your Ride Boss experience.",
                eyebrow = "PREFERENCES",
                modifier = Modifier.weight(1f)
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth().testTag("settings_appearance_selector"),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = rideBossSoftSurface(Color(0xFFEAF4EC), Color(0xFF243D30))
            ),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                rideBossSoftSurface(Color(0xFFAACDB5), Color(0xFF527C60))
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Appearance",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose how Ride Boss looks on this device.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.FilterChip(
                        selected = themeMode == "SYSTEM",
                        onClick = { onThemeModeChanged("SYSTEM") },
                        label = { Text("System") }
                    )
                    androidx.compose.material3.FilterChip(
                        selected = themeMode == "LIGHT",
                        onClick = { onThemeModeChanged("LIGHT") },
                        label = { Text("Light") }
                    )
                    androidx.compose.material3.FilterChip(
                        selected = themeMode == "DARK",
                        onClick = { onThemeModeChanged("DARK") },
                        label = { Text("Dark") }
                    )
                }
            }
        }

        // Notification & Audio Alert Settings
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Sound & Quiet Controls",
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingSwitchRow(
                    title = "Quiet Mode",
                    subtitle = "Mute the Ride Boss acceptance chime without changing filters or ride decisions",
                    isChecked = quietModeEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            try {
                                preferencesRepository.setQuietModeEnabled(enabled)
                                noticeCounter += 1
                                notice = noticeCounter to if (enabled) {
                                    "Quiet Mode ON — Ride Boss chimes are muted."
                                } else {
                                    "Quiet Mode OFF — your sound-alert setting is restored."
                                }
                            } catch (_: Exception) {
                                noticeCounter += 1
                                notice = noticeCounter to "Could not save Quiet Mode. Please retry."
                            }
                        }
                    }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Privacy",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    SettingSwitchRow(
                        title = "Hide Recent Apps Preview",
                        subtitle = "Prevent Android from capturing the Ride Boss screen for its Recent Apps preview. Android may show the app window background instead; normal screenshots and screen recordings remain available.",
                        isChecked = hideRecentsPreviewEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                try {
                                    preferencesRepository.setHideRecentsPreviewEnabled(enabled)
                                    noticeCounter += 1
                                    notice = noticeCounter to if (enabled) {
                                        "Recent Apps screen capture disabled."
                                    } else {
                                        "Recent Apps screen capture restored."
                                    }
                                } catch (_: Exception) {
                                    noticeCounter += 1
                                    notice = noticeCounter to "Could not save the privacy setting. Please retry."
                                }
                            }
                        }
                    )
                } else {
                    Text(
                        text = "Hide Recent Apps Preview requires Android 13 (API 33) or newer. Your current Android version does not support this option.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Local Backup",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Save a copy of your filter settings and GO TO / NO GO groups as a JSON file.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
                Text(
                    text = "The file contains your saved area names and ride preferences. Keep it private. Device-only Quiet Mode and Recent Apps preview privacy are not included. Export stays on this device until you choose a save location; it does not upload or restore data.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                val json = onCreateLocalBackupJson()
                                val cacheFile = File.createTempFile("rideboss-backup-", ".json", context.cacheDir)
                                cacheFile.writeText(json, Charsets.UTF_8)
                                pendingBackupFilePath = cacheFile.absolutePath
                                backupExportLauncher.launch("RideBoss-settings-backup.json")
                            } catch (error: Exception) {
                                pendingBackupFilePath?.let { File(it).delete() }
                                pendingBackupFilePath = null
                                Toast.makeText(
                                    context,
                                    error.message ?: "Could not prepare the local backup.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
                ) {
                    Text("Export Local Backup", fontWeight = FontWeight.Bold)
                }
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
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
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
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Smart ride preference assistant for drivers.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Helps apply your saved fare, distance, and area settings while you work.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ride Boss v${BuildConfig.VERSION_NAME}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (isAdmin) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        Text("Open Mock Order Simulator", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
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
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            color = MaterialTheme.colorScheme.primary,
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
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    Text("Relaunch Driver Tutorial", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            colors = rideBossSwitchColors()
        )
    }
}
