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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Person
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
import com.example.BuildConfig
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.theme.*

@Composable
fun MoreScreen(
    onNavigateToMembership: () -> Unit,
    onNavigateToPaymentHistory: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAdminSettings: () -> Unit = {},
    isAdmin: Boolean = false,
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
        SectionHeader(
            title = "More Options",
            helperText = "Profile, membership, support and settings.",
            eyebrow = "ACCOUNT & SUPPORT",
            icon = Icons.Default.Settings,
            style = SectionHeaderStyle.PILL
        )

        // Priority support: always first for customers
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = rideBossSemanticPalette().featureSurface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideBossSemanticPalette().featureBorder),
                width = 1.dp
            )
        ) {
            MoreMenuItem(
                title = "CONTACT RIDE BOSS",
                subtitle = "Priority support • Telegram, Instagram, YouTube & Facebook",
                icon = Icons.Default.ContactSupport,
                iconColor = MaterialTheme.colorScheme.primary,
                onClick = onNavigateToContact,
                featured = true
            )
        }

        // Profile, Membership & Payments
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "My Profile",
                    subtitle = "View and edit your driver details",
                    icon = Icons.Default.Person,
                    iconColor = MaterialTheme.colorScheme.primary,
                    onClick = onNavigateToAccount
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "My Membership",
                    subtitle = "View current plan, remaining days & renewals",
                    icon = Icons.Default.CardMembership,
                    iconColor = MaterialTheme.colorScheme.primary,
                    onClick = onNavigateToMembership
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "Payment History",
                    subtitle = "Past UPI transactions & order receipts",
                    icon = Icons.Default.Payment,
                    iconColor = MaterialTheme.colorScheme.tertiary,
                    onClick = onNavigateToPaymentHistory
                )
            }
        }

        // App preferences & help
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "Settings",
                    subtitle = "App preferences, platforms & permissions",
                    icon = Icons.Default.Settings,
                    iconColor = MaterialTheme.colorScheme.secondary,
                    onClick = onNavigateToSettings
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                if (isAdmin) {
                    MoreMenuItem(
                        title = "Admin Settings",
                        subtitle = "Admin Flex, Pickup Guard & Pickup Rejection",
                        icon = Icons.Default.Security,
                        iconColor = MaterialTheme.colorScheme.primary,
                        onClick = onNavigateToAdminSettings
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                }
                MoreMenuItem(
                    title = "Driver Tutorial",
                    subtitle = "3-step guide to filters & areas",
                    icon = Icons.Default.School,
                    iconColor = MaterialTheme.colorScheme.tertiary,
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
    val uiPalette = rideBossSemanticPalette()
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
                    tint = if (featured) MaterialTheme.colorScheme.onPrimary else iconColor,
                    modifier = Modifier.size(if (featured) 24.dp else 22.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = if (featured) FontWeight.Bold else FontWeight.SemiBold,
                    color = rowColors?.content ?: if (featured) uiPalette.featureForeground else MaterialTheme.colorScheme.onSurface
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
                tint = rowColors?.content ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
