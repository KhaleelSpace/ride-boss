package com.example.ui.screens.more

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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContactSupport
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

@Composable
fun MoreScreen(
    onNavigateToMembership: () -> Unit,
    onNavigateToPaymentHistory: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToContact: () -> Unit,
    onNavigateToTutorial: () -> Unit,
    onNavigateToNativeInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("more_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Screen Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Menu,
                contentDescription = "More Menu",
                tint = PrimaryForest,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "More Options",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Account, plans, support & settings",
                    fontSize = 13.sp,
                    color = Slate600
                )
            }
        }

        // Section 1: Membership & Payments
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "My Membership",
                    subtitle = "View current plan, remaining days & renewals",
                    icon = Icons.Default.CardMembership,
                    iconColor = PrimaryForest,
                    onClick = onNavigateToMembership
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "Payment History",
                    subtitle = "Past PhonePe / UPI transactions & order receipts",
                    icon = Icons.Default.Payment,
                    iconColor = PrimaryForestDark,
                    onClick = onNavigateToPaymentHistory
                )
            }
        }

        // Section 2: Account & Preferences
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "My Account",
                    subtitle = "Google profile, device binding & sign out",
                    icon = Icons.Default.AccountCircle,
                    iconColor = PrimaryForest,
                    onClick = onNavigateToAccount
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "Settings",
                    subtitle = "App preferences, platforms & permissions",
                    icon = Icons.Default.Settings,
                    iconColor = Slate700,
                    onClick = onNavigateToSettings
                )
            }
        }

        // Section 3: Support, Help & Specifications
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "Contact Ride Boss",
                    subtitle = "Telegram community (@RideBossSupport) & support",
                    icon = Icons.Default.ContactSupport,
                    iconColor = PrimaryForest,
                    onClick = onNavigateToContact
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "Driver Tutorial",
                    subtitle = "3-step guide to filters & areas",
                    icon = Icons.Default.School,
                    iconColor = ForestAccent,
                    onClick = onNavigateToTutorial
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "Native Architecture Specs",
                    subtitle = "Accessibility, Overlay & Phase 2 backend details",
                    icon = Icons.Default.Security,
                    iconColor = PrimaryForestDark,
                    onClick = onNavigateToNativeInfo
                )
            }
        }

        // App Footer Info
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Ride Boss",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Slate600
            )
            Text(
                text = "Version 1.0 • Native Android Foundation",
                fontSize = 12.sp,
                color = Slate500
            )
        }
    }
}

@Composable
private fun MoreMenuItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconColor: Color,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(0.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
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

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open",
                tint = Slate400,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
