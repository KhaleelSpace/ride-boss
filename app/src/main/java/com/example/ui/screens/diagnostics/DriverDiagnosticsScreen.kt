package com.example.ui.screens.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.service.RuntimeHealth
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate700

@Composable
fun DriverDiagnosticsScreen(
    runtimeHealth: RuntimeHealth,
    requestedRunning: Boolean,
    engineEnabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val statusColor = when (runtimeHealth) {
        RuntimeHealth.HEALTHY -> Color(0xFF23844D)
        RuntimeHealth.STOPPED -> Slate600
        RuntimeHealth.STARTING -> Color(0xFF3976C6)
        RuntimeHealth.RECOVERING -> Color(0xFFB7791F)
        RuntimeHealth.DEGRADED -> CrimsonRed
        RuntimeHealth.ACCESSIBILITY_REQUIRED -> Color(0xFFB45309)
    }
    val guidance = when (runtimeHealth) {
        RuntimeHealth.STOPPED ->
            "Ride Boss is currently stopped. Start it from Home only when you are safely parked."
        RuntimeHealth.STARTING ->
            "Startup checks are still in progress. If this status persists, review the required Accessibility and foreground-service notification permissions."
        RuntimeHealth.HEALTHY ->
            "The latest runtime checks report a healthy service. This confirms Ride Boss runtime health, not the availability or contents of another driver app."
        RuntimeHealth.RECOVERING ->
            "A runtime component is reconnecting. Check that Ride Boss Accessibility access remains enabled and its foreground notification is allowed."
        RuntimeHealth.DEGRADED ->
            "A runtime heartbeat or processing signal appears stale. When safely stopped, review permissions and restart Ride Boss if needed."
        RuntimeHealth.ACCESSIBILITY_REQUIRED ->
            "Android is not reporting the Ride Boss Accessibility connection. Review Settings > Accessibility > Installed apps and enable Ride Boss when appropriate."
    }
    val diagnosticReport = remember(runtimeHealth, requestedRunning, engineEnabled, guidance) {
        listOf(
            "Ride Boss diagnostics",
            "App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "Android version: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
            "Engine setting: ${if (engineEnabled) "Enabled" else "Disabled"}",
            "Run requested: ${if (requestedRunning) "Yes" else "No"}",
            "Observed runtime health: ${runtimeHealth.label}",
            "Guidance: $guidance",
            "This report excludes account details, ride records, fares, areas, and authentication data."
        ).joinToString("\n")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Spacer(Modifier.width(4.dp))
            SectionHeader(
                title = "Service Diagnostics",
                helperText = "Check Ride Boss runtime state and find safe next steps.",
                eyebrow = "DEVICE STATUS",
                icon = Icons.Default.Info,
                style = SectionHeaderStyle.PILL,
                modifier = Modifier.weight(1f)
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = statusColor.copy(alpha = 0.10f)),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(statusColor.copy(alpha = 0.48f)),
                width = 1.dp
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    "OBSERVED RUNTIME STATUS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor,
                    letterSpacing = 1.sp
                )
                Text(
                    runtimeHealth.label,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = statusColor
                )
                Text(
                    guidance,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Runtime checks",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                DiagnosticRow("Engine setting", if (engineEnabled) "Enabled" else "Disabled")
                DiagnosticRow("Run requested", if (requestedRunning) "Yes" else "No")
                DiagnosticRow("Observed status", runtimeHealth.label)
                DiagnosticRow("App version", BuildConfig.VERSION_NAME)
                DiagnosticRow(
                    "Android version",
                    "${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})"
                )
            }
        }

        Button(
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Ride Boss diagnostics", diagnosticReport))
                    Toast.makeText(context, "Diagnostic summary copied.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Could not access the clipboard.", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Copy Diagnostic Summary", fontWeight = FontWeight.Bold)
        }

        Text(
            "The copied summary contains app/runtime status only. It does not send anything to Ride Boss or include account details, saved areas, fares, or ride history.",
            modifier = Modifier.fillMaxWidth(),
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Text(
            value,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
