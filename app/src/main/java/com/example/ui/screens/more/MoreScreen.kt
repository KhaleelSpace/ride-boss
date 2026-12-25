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
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContactSupport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.components.RideBossBrandHeader
import com.example.ui.theme.*

@Composable
fun MoreScreen(
    onNavigateToMembership: () -> Unit,
    onNavigateToPaymentHistory: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAdminSettings: () -> Unit = {},
    isAdmin: Boolean = false,
    hasSavedLocalBackup: Boolean = false,
    onRestoreSavedLocalBackup: () -> Unit = {},
    onNavigateToContact: () -> Unit,
    onNavigateToTutorial: () -> Unit,
    onNavigateToInsights: () -> Unit = {},
    onNavigateToDiagnostics: () -> Unit = {},
    onNavigateToAreaCollector: () -> Unit = {},
    onNavigateToNativeInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showRestoreArchiveConfirmation by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .rideBossColorfulPageBackground()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("more_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        RideBossBrandHeader()
        Text(
            text = "More",
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag("more_page_title")
        )
        androidx.compose.material3.HorizontalDivider(color = rideBossConceptCardBorder())

        // Priority support: always first for customers
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = rideBossConceptSoftSurface()),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideBossConceptCardBorder()),
                width = 1.dp
            )
        ) {
            MoreMenuItem(
                title = "CONTACT RIDE BOSS",
                subtitle = "Priority support • Telegram, Instagram, YouTube & Facebook",
                icon = Icons.Default.ContactSupport,
                iconColor = PrimaryForest,
                onClick = onNavigateToContact,
                featured = true
            )
        }

        // Profile, Membership & Payments
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = rideBossConceptCardSurface()),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideBossConceptCardBorder()),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "My Profile",
                    subtitle = "View and edit your driver details",
                    icon = Icons.Default.Person,
                    iconColor = PrimaryForest,
                    onClick = onNavigateToAccount
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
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
                    subtitle = "Past UPI transactions & order receipts",
                    icon = Icons.Default.Payment,
                    iconColor = PrimaryForestDark,
                    onClick = onNavigateToPaymentHistory
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = rideBossConceptCardSurface()),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideBossConceptCardBorder()),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                Text(
                    text = "DRIVER TOOLS",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp
                )
                MoreMenuItem(
                    title = "Driver Insights",
                    subtitle = "Ride activity, outcomes and offer timing patterns",
                    icon = Icons.Default.QueryStats,
                    iconColor = PrimaryForest,
                    onClick = onNavigateToInsights
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                MoreMenuItem(
                    title = "Service Diagnostics",
                    subtitle = "Runtime status and safe troubleshooting steps",
                    icon = Icons.Default.Info,
                    iconColor = Color(0xFF168A91),
                    onClick = onNavigateToDiagnostics
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                MoreMenuItem(
                    title = "Lifetime Area Collector",
                    subtitle = "Your lifetime Pickup & Drop locality collection",
                    icon = Icons.Default.LocationOn,
                    iconColor = PrimaryForest,
                    onClick = onNavigateToAreaCollector
                )
            }
        }

        // App preferences & help
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = rideBossConceptCardSurface()),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "Settings",
                    subtitle = "App preferences, platforms & permissions",
                    icon = Icons.Default.Settings,
                    iconColor = Slate700,
                    onClick = onNavigateToSettings
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                if (hasSavedLocalBackup) {
                    MoreMenuItem(
                        title = "Restore Archived Copy",
                        subtitle = "Recover this account's archived settings and areas",
                        icon = Icons.Default.Info,
                        iconColor = PrimaryForest,
                        onClick = { showRestoreArchiveConfirmation = true }
                    )
                    HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                }
                if (isAdmin) {
                    MoreMenuItem(
                        title = "Admin Settings",
                        subtitle = "Rapido Stage 1 telemetry & diagnostics",
                        icon = Icons.Default.Security,
                        iconColor = PrimaryForest,
                        onClick = onNavigateToAdminSettings
                    )
                    HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                }
                MoreMenuItem(
                    title = "Driver Tutorial",
                    subtitle = "5-step guide to filters, areas, service health & history",
                    icon = Icons.Default.School,
                    iconColor = ForestAccent,
                    onClick = onNavigateToTutorial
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
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Version ${BuildConfig.VERSION_NAME}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showRestoreArchiveConfirmation) {
        AlertDialog(
            onDismissRequest = { showRestoreArchiveConfirmation = false },
            title = { Text("Restore archived settings?") },
            text = {
                Text(
                    "The archived copy will be restored on this phone. Its current settings and areas are saved first, " +
                        "then Ride Boss will ask you to review the website-versus-device versions. Nothing is uploaded automatically."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreArchiveConfirmation = false
                        onRestoreSavedLocalBackup()
                    }
                ) {
                    Text("Restore Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreArchiveConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MoreMenuItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconColor: Color,
    onClick: () -> Unit,
    featured: Boolean = false
) {
    val rowColors = if (title == "Admin Settings") {
        rideBossCardColors(4).copy(
            background = rideBossSoftSurface(Color(0xFFDFEDF5), Color(0xFF31475A))
        )
    } else null
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (rowColors != null) 12.dp else 0.dp),
        colors = CardDefaults.cardColors(
            containerColor = rowColors?.background ?: Color.Transparent
        ),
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
                    .size(if (featured) 44.dp else 40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (featured) iconColor else iconColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (featured) Color.White else iconColor,
                    modifier = Modifier.size(if (featured) 24.dp else 22.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = if (featured) FontWeight.Bold else FontWeight.SemiBold,
                    color = rowColors?.content ?: if (featured) PrimaryForestDark else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = rowColors?.secondary ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open",
                tint = rowColors?.content ?: Slate400,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
