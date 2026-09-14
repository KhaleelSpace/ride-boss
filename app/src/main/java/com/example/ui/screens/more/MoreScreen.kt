package com.example.ui.screens.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.example.network.model.PaymentAdminAccessDto
import com.example.ui.theme.ForestAccent
import com.example.ui.theme.NaturalSageBorder
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.PrimaryForestDark
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate700

@Composable
fun MoreScreen(
    onNavigateToMembership: () -> Unit,
    onNavigateToPaymentHistory: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToContact: () -> Unit,
    onNavigateToTutorial: () -> Unit,
    onNavigateToNativeInfo: () -> Unit,
    paymentAdminAccess: PaymentAdminAccessDto? = null,
    onNavigateToAdminPayments: () -> Unit = {},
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Menu, contentDescription = "More Menu", tint = PrimaryForest, modifier = Modifier.size(28.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text("More Options", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Text("Account, plans, support & settings", fontSize = 13.sp, color = Slate600)
            }
        }

        paymentAdminAccess?.let { access ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder), width = 1.dp
                )
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = PrimaryForest)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("${access.displayRole} access", fontWeight = FontWeight.Bold, color = PrimaryForestDark, modifier = Modifier.weight(1f))
                        Text("Admin", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryForest)
                    }
                    HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    MoreMenuItem(
                        title = "Payment Review",
                        subtitle = "Pending / Approved / Rejected • verify receiving records",
                        icon = Icons.Default.Security,
                        iconColor = PrimaryForest,
                        onClick = onNavigateToAdminPayments
                    )
                    Text(
                        "Admin access is separate from paid membership.",
                        fontSize = 11.sp,
                        color = Slate500,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder), width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem("My Membership", "View current plan, remaining days & renewals", Icons.Default.CardMembership, PrimaryForest, onNavigateToMembership)
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem("Payment History", "Past UPI transactions & order receipts", Icons.Default.Payment, PrimaryForestDark, onNavigateToPaymentHistory)
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder), width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem("My Account", "Google profile, device binding & sign out", Icons.Default.AccountCircle, PrimaryForest, onNavigateToAccount)
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem("Settings", "App preferences, platforms & permissions", Icons.Default.Settings, Slate700, onNavigateToSettings)
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder), width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                MoreMenuItem("Contact Ride Boss", "Telegram community (@RideBossSupport) & support", Icons.Default.ContactSupport, PrimaryForest, onNavigateToContact)
                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                MoreMenuItem("Driver Tutorial", "3-step guide to filters & areas", Icons.Default.School, ForestAccent, onNavigateToTutorial)
            }
        }

        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Ride Boss", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Slate600)
            Text("Version 1.0 • Native Android Foundation", fontSize = 12.sp, color = Slate500)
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
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(iconColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = iconColor, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, fontSize = 12.sp, color = Slate600, lineHeight = 16.sp)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = "Open", tint = Slate400, modifier = Modifier.size(20.dp))
        }
    }
}
