package com.example.ui.screens.simulator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.RidePlatform
import com.example.model.RuleDecision
import com.example.service.RuntimeHealth
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.Slate600
import com.example.viewmodel.MockOrderSimulationResult

/**
 * Keeps the mock-result headline aligned with the actual rule decision.
 * In particular, a NO GO decision is REJECT (not IGNORE).
 */
internal fun mockOrderDecisionHeadline(
    platform: RidePlatform,
    decision: RuleDecision
): String {
    val outcome = when (decision) {
        RuleDecision.ACCEPT -> "WOULD ACCEPT"
        RuleDecision.REJECT -> "WOULD REJECT"
        RuleDecision.SKIP -> "WOULD SKIP"
        RuleDecision.IGNORE -> "WOULD IGNORE"
    }
    return if (platform == RidePlatform.UBER) {
        "RIDE RULES: $outcome"
    } else {
        outcome
    }
}

@Composable
fun MockOrderSimulatorScreen(
    simulationResult: MockOrderSimulationResult?,
    isRideBossRunning: Boolean,
    runtimeHealth: RuntimeHealth,
    onSimulate: (
        platform: RidePlatform,
        fareInRupees: Float,
        pickupDistanceKm: Float?,
        dropDistanceKm: Float?,
        pickupArea: String,
        dropArea: String,
        isBundleOrder: Boolean,
        pickupEtaMinutes: Int?,
        dropEtaMinutes: Int?,
        maxPickupEtaMinutes: Int?,
        maxDropEtaMinutes: Int?,
        maxTotalRideEtaMinutes: Int?
    ) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var platform by remember { mutableStateOf(RidePlatform.RAPIDO) }
    var fare by remember { mutableStateOf("199") }
    var pickupDistance by remember { mutableStateOf("1.0") }
    var dropDistance by remember { mutableStateOf("8.0") }
    var pickupArea by remember { mutableStateOf("Test Pickup") }
    var dropArea by remember { mutableStateOf("Test Drop") }
    var bundleOrder by remember { mutableStateOf(false) }
    var pickupEta by remember { mutableStateOf("6") }
    var dropEta by remember { mutableStateOf("8") }
    var maxPickupEta by remember { mutableStateOf("15") }
    var maxDropEta by remember { mutableStateOf("25") }
    var maxTotalEta by remember { mutableStateOf("40") }

    val canRunMockOrder = isRideBossRunning && runtimeHealth == RuntimeHealth.HEALTHY
    val pickupEtaValue = pickupEta.trim().toIntOrNull()
    val dropEtaValue = dropEta.trim().toIntOrNull()
    val totalEtaPreview = if (
        pickupEtaValue != null && pickupEtaValue >= 0 &&
        dropEtaValue != null && dropEtaValue >= 0
    ) {
        pickupEtaValue.toLong() + dropEtaValue.toLong()
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("mock_order_simulator_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Text(
                text = "Mock Order Simulator",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                width = 1.dp
            )
        ) {
            Text(
                text = "Synthetic test only. This simulator never taps Accept/Reject in Rapido, Uber or Ola. It evaluates the same Ride Boss filters and area rules and shows what Ride Boss WOULD do.",
                modifier = Modifier.padding(14.dp),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(
                    if (canRunMockOrder) PrimaryForest else CrimsonRed
                ),
                width = 1.dp
            )
        ) {
            Text(
                text = if (canRunMockOrder) {
                    "Ride Boss is ON and RUNNING — mock orders are enabled."
                } else {
                    "Ride Boss must be ON and RUNNING before any mock order can run."
                },
                modifier = Modifier.padding(12.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (canRunMockOrder) PrimaryForest else CrimsonRed
            )
        }

        Text("Platform", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RidePlatform.entries.forEach { item ->
                FilterChip(
                    selected = platform == item,
                    onClick = { platform = item },
                    label = { Text(item.displayName) }
                )
            }
        }

        OutlinedTextField(
            value = fare,
            onValueChange = { fare = it },
            label = { Text("Fare ₹") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = pickupDistance,
            onValueChange = { pickupDistance = it },
            label = { Text("Pickup distance km (blank = unknown)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = dropDistance,
            onValueChange = { dropDistance = it },
            label = { Text("Drop distance km (blank = unknown)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = pickupArea,
            onValueChange = { pickupArea = it },
            label = { Text("Pickup area") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = dropArea,
            onValueChange = { dropArea = it },
            label = { Text("Drop area") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (platform == RidePlatform.UBER) {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("uber_eta_simulation_card"),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                    width = 1.dp
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Uber ETA Check — Offline Simulation", fontWeight = FontWeight.Bold)
                    Text(
                        "Enter the minutes shown on the offer. These demo limits are separate from Rapido settings. Leave a limit blank to disable it.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pickupEta,
                        onValueChange = { pickupEta = it },
                        label = { Text("Pickup ETA (min)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("uber_pickup_eta_input")
                    )
                    OutlinedTextField(
                        value = dropEta,
                        onValueChange = { dropEta = it },
                        label = { Text("Trip / Drop ETA (min)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("uber_drop_eta_input")
                    )
                    Text(
                        text = "Calculated total ETA: ${totalEtaPreview?.let { "$it min" } ?: "Unavailable"}",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Demo limits", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = maxPickupEta,
                        onValueChange = { maxPickupEta = it },
                        label = { Text("Maximum pickup ETA (min)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("uber_max_pickup_eta_input")
                    )
                    OutlinedTextField(
                        value = maxDropEta,
                        onValueChange = { maxDropEta = it },
                        label = { Text("Maximum trip / drop ETA (min)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("uber_max_drop_eta_input")
                    )
                    OutlinedTextField(
                        value = maxTotalEta,
                        onValueChange = { maxTotalEta = it },
                        label = { Text("Maximum total ETA (min)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("uber_max_total_eta_input")
                    )
                }
            }
        }
        if (platform == RidePlatform.RAPIDO) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = bundleOrder,
                    onCheckedChange = { bundleOrder = it }
                )
                Text("Rapido bundle order")
            }
        }

        Button(
            enabled = canRunMockOrder,
            onClick = {
                val parsedFare = fare.toFloatOrNull() ?: return@Button
                onSimulate(
                    platform,
                    parsedFare,
                    pickupDistance.trim().takeIf { it.isNotEmpty() }?.toFloatOrNull(),
                    dropDistance.trim().takeIf { it.isNotEmpty() }?.toFloatOrNull(),
                    pickupArea,
                    dropArea,
                    bundleOrder,
                    pickupEtaValue,
                    dropEtaValue,
                    maxPickupEta.trim().toIntOrNull(),
                    maxDropEta.trim().toIntOrNull(),
                    maxTotalEta.trim().toIntOrNull()
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("run_mock_order_btn")
        ) {
            Text("Run Mock Order", fontWeight = FontWeight.Bold)
        }

        simulationResult?.let { simulation ->
            val wouldAccept = simulation.result.decision == RuleDecision.ACCEPT
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(
                        if (wouldAccept) PrimaryForest else CrimsonRed
                    ),
                    width = 1.5.dp
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = mockOrderDecisionHeadline(
                            platform = simulation.input.platform,
                            decision = simulation.result.decision
                        ),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = if (wouldAccept) PrimaryForest else CrimsonRed
                    )
                    simulation.uberEtaEvaluation?.let { eta ->
                        Text("UBER ETA CHECK — SIMULATION ONLY", fontWeight = FontWeight.Bold)
                        Text("ETA status: ${eta.status.name}", fontWeight = FontWeight.SemiBold)
                        Text("Pickup ETA: ${eta.pickupEtaMinutes?.let { "$it min" } ?: "Unavailable"}")
                        Text("Drop ETA: ${eta.dropEtaMinutes?.let { "$it min" } ?: "Unavailable"}")
                        Text("Total ETA: ${eta.totalEtaMinutes?.let { "$it min" } ?: "Unavailable"}")
                        simulation.uberEtaLimits?.let { limits ->
                            Text(
                                "Limits | Pickup: ${limits.maxPickupEtaMinutes?.let { "$it min" } ?: "OFF"}" +
                                    " | Drop: ${limits.maxDropEtaMinutes?.let { "$it min" } ?: "OFF"}" +
                                    " | Total: ${limits.maxTotalRideEtaMinutes?.let { "$it min" } ?: "OFF"}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            eta.reason,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("Decision: ${simulation.result.decision.displayName}", fontWeight = FontWeight.SemiBold)
                    Text("Rule: ${simulation.result.appliedRule}", fontSize = 13.sp)
                    Text("Reason: ${simulation.result.reason}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    simulation.result.matchedArea?.let {
                        Text("Matched area: $it", fontSize = 13.sp)
                    }
                    Text(
                        text = "No real partner-app action was executed.",
                        modifier = Modifier.fillMaxWidth(),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Button(
                onClick = onClear,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear Result")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}
