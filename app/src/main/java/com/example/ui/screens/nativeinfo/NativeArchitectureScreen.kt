package com.example.ui.screens.nativeinfo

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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

@Composable
fun NativeArchitectureScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("native_info_screen"),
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
                text = "Native Architecture Specs",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "System Architecture & Phase 2 Roadmap",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ride Boss provides an Android native foundation with structured database persistence, local rule engine, and interfaces for background OS automation.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                    lineHeight = 18.sp
                )
            }
        }

        // Module 1: Rule Engine
        ArchitectureCard(
            title = "1. Local Rule Evaluation Engine",
            icon = Icons.Default.Memory,
            iconColor = MaterialTheme.colorScheme.primary,
            items = listOf(
                "Strict priority hierarchy: 1. NO GO Area -> 2. Platform Status -> 3. Distance Range -> 4. GO TO Area Group.",
                "Zero cloud latency: All evaluations run instantaneously on-device in pure Kotlin.",
                "Deterministic decision output: ACCEPT, REJECT, SKIP, IGNORE."
            )
        )

        // Module 2: Native Service Interfaces
        ArchitectureCard(
            title = "2. Background Native Services",
            icon = Icons.Default.Layers,
            iconColor = MaterialTheme.colorScheme.primaryDark,
            items = listOf(
                "RideDetectionService: Listens to incoming offer accessibility window events.",
                "RideActionService: Dispatches simulated driver taps (Accept / Decline / Ignore).",
                "RideOverlayService: Floating overlay badge rendering real-time ride decisions.",
                "DeviceIntegrityService: Validates single device hardware authorization."
            )
        )

        // Module 3: UPI Payment & Membership Gateway
        ArchitectureCard(
            title = "3. UPI Payment Integration",
            icon = Icons.Default.Payment,
            iconColor = ForestAccent,
            items = listOf(
                "Active UPI ID: BHARATPE2U0J0T1J8G45363@unitype.",
                "Direct UPI Intent integration supporting GPay, PhonePe, Paytm, and BHIM.",
                "Secure server verification with automatic membership entitlement activation."
            )
        )

        // Module 4: Platform Adapters
        ArchitectureCard(
            title = "4. Driver Platform Adapters",
            icon = Icons.Default.Code,
            iconColor = MaterialTheme.colorScheme.primary,
            items = listOf(
                "RapidoAdapter: Parses ride package 'com.rapido.rider', fare and pickup markers.",
                "UberAdapter: Parses driver package 'com.ubercab.driver', trip distance and drop.",
                "OlaAdapter: Parses partner package 'com.olacabs.partner', destination and fare."
            )
        )
    }
}

@Composable
private fun ArchitectureCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    items: List<String>
) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "•",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryForest,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = item,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}
