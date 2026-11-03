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
import androidx.compose.material.icons.filled.Help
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
            colors = CardDefaults.cardColors(containerColor = rideBossCardColors(0).background),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(rideBossCardColors(0).border),
                width = 1.dp
            )
        ) {
            MoreMenuItem(
                title = "CONTACT RIDE BOSS",
                subtitle = "Priority support • Telegram, Instagram, YouTube & Facebook",
                icon = Icons.Default.Help,
                iconColor = PrimaryForest,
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
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "My Profile",
                    subtitle = "View and edit your driver details",
                    icon = Icons.Default.Person,
                    iconColor = RideAccentBlue,
                    onClick = onNavigateToAccount
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "My Membership",
                    subtitle = "View current plan, remaining days & renewals",
                    icon = Icons.Default.CardMembership,
                    iconColor = RideAccentAmber,
                    onClick = onNavigateToMembership
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem(
                    title = "Payment History",
                    subtitle = "Past UPI transactions & order receipts",
                    icon = Icons.Default.Payment,
                    iconColor = RideAccentLavender,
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
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem(
                    title = "Settings",
                    subtitle = "App preferences, platforms & permissions",
                    icon = Icons.Default.Settings,
                    iconColor = RideAccentBlue,
                    onClick = onNavigateToSettings
                )
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                if (isAdmin) {
                    MoreMenuItem(
                        title = "Admin Settings",
                        subtitle = "Admin Flex, Pickup Guard & Pickup Rejection",
                        icon = Icons.Default.Security,
                        iconColor = PrimaryForest,
                        onClick = onNavigateToAdminSettings
                    )
                    HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                }
                MoreMenuItem(
                    title = "Driver Tutorial",
                    subtitle = "3-step guide to filters & areas",
                    icon = Icons.Default.School,
                    iconColor = RideAccentOrange,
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
    onClick: () -> Unit,
    featured: Boolean = false
) {
    // Stable deep colors for outer More items. Inside Contact Ride Boss remains unchanged.
    val rowColors = when (title) {
        "CONTACT RIDE BOSS" -> rideBossCardColors(0)
        "My Profile" -> rideBossCardColors(2)
        "My Membership" -> rideBossCardColors(13)
        "Payment History" -> rideBossCardColors(12)
        "Settings" -> rideBossCardColors(16)
        "Admin Settings" -> rideBossCardColors(4).copy(
            background = rideBossSoftSurface(Color(0xFFDFEDF5), Color(0xFF31475A))
        ) // Unique icy blue-grey
        "Driver Tutorial" -> rideBossCardColors(3)
        else -> rideBossCardColors(15)
    }
    val rowSurface = rowColors.background
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(0.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(rowSurface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (featured) 44.dp else 40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (featured) iconColor else iconColor.copy(alpha = 0.10f)),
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
                    color = rowColors.content
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = rowColors.secondary,
                    lineHeight = 16.sp
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open",
                tint = rowColors.content,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
