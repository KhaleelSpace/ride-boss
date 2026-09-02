package com.example.ui.screens.home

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AccountStatus
import com.example.model.MembershipPlan
import com.example.model.MembershipStatus
import com.example.model.RideDashboardStats
import com.example.model.RidePeriodStats
import com.example.model.UserProfile
import com.example.rules.AccessManager
import com.example.service.MissingPermissionType
import com.example.ui.components.DriverSafetyBanner
import com.example.ui.components.PlanCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    user: UserProfile?,
    plans: List<MembershipPlan>,
    isRideBossRunning: Boolean,
    isEngineEnabled: Boolean = true,
    dashboardStats: RideDashboardStats = RideDashboardStats(),
    onToggleRideBoss: (onMissingPermission: (MissingPermissionType) -> Unit) -> Unit,
    onOpenPermissionSettings: (MissingPermissionType) -> Unit = {},
    onNavigateToPlans: () -> Unit,
    onNavigateToFilters: () -> Unit,
    onNavigateToAreas: () -> Unit,
    onNavigateToContact: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToNativeInfo: () -> Unit,
    onSelectPlanForPayment: (MembershipPlan) -> Unit,
    modifier: Modifier = Modifier
) {
    val premiumAccessAllowed = user != null && AccessManager.isPremiumAccessAllowed(user)
    var missingPermissionDialog by remember { mutableStateOf<MissingPermissionType?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // App Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PrimaryForest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Ride Boss",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Ride Boss",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Smart Ride Preferences",
                        fontSize = 12.sp,
                        color = Slate600
                    )
                }
            }

            if (user != null) {
                StatusBadge(
                    accountStatus = user.accountStatus,
                    membershipStatus = user.membershipStatus,
                    isLifetimeFree = user.isLifetimeFree
                )
            }
        }

        // Account status banner if Locked or Disabled
        if (user != null && AccessManager.isAccountLocked(user)) {
            AccountAlertCard(
                title = "Account Locked",
                message = "Your account is currently locked by the administrator. Please contact Ride Boss Support.",
                onActionClick = onNavigateToContact,
                actionText = "Contact Support"
            )
        } else if (user != null && AccessManager.isAccountDisabled(user)) {
            AccountAlertCard(
                title = "Account Disabled",
                message = "Your account has been disabled. Please contact Ride Boss Support.",
                onActionClick = onNavigateToContact,
                actionText = "Contact Support"
            )
        }

        // Check if user has active membership
        if (premiumAccessAllowed && user != null) {
            // ================= ACTIVE HOME DASHBOARD =================
            ActiveHomeDashboard(
                user = user,
                isRideBossRunning = isRideBossRunning,
                isEngineEnabled = isEngineEnabled,
                dashboardStats = dashboardStats,
                onToggleRideBoss = {
                    onToggleRideBoss { missing ->
                        missingPermissionDialog = missing
                    }
                },
                onNavigateToFilters = onNavigateToFilters,
                onNavigateToAreas = onNavigateToAreas,
                onNavigateToNativeInfo = onNavigateToNativeInfo
            )
        } else {
            // ================= LIMITED DASHBOARD BEFORE ACTIVE MEMBERSHIP =================
            LimitedHomeDashboard(
                user = user,
                plans = plans,
                onNavigateToPlans = onNavigateToPlans,
                onSelectPlanForPayment = onSelectPlanForPayment,
                onNavigateToContact = onNavigateToContact
            )
        }
    }

    if (missingPermissionDialog != null) {
        val permissionType = missingPermissionDialog!!
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { missingPermissionDialog = null },
            icon = {
                val icon = when (permissionType) {
                    MissingPermissionType.ACCESSIBILITY -> Icons.Default.Accessibility
                    MissingPermissionType.OVERLAY -> Icons.Default.Layers
                    MissingPermissionType.NOTIFICATION -> Icons.Default.Notifications
                }
                Icon(
                    imageVector = icon,
                    contentDescription = permissionType.title,
                    tint = PrimaryForest,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = permissionType.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            },
            text = {
                Text(
                    text = permissionType.description,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = Slate700,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = permissionType
                        missingPermissionDialog = null
                        onOpenPermissionSettings(target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(permissionType.actionText)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { missingPermissionDialog = null },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ActiveHomeDashboard(
    user: UserProfile,
    isRideBossRunning: Boolean,
    isEngineEnabled: Boolean = true,
    dashboardStats: RideDashboardStats,
    onToggleRideBoss: () -> Unit,
    onNavigateToFilters: () -> Unit,
    onNavigateToAreas: () -> Unit,
    onNavigateToNativeInfo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Driver Profile & Membership Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = PrimaryForest)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = user.displayName,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = user.email,
                            fontSize = 12.sp,
                            color = ForestSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        color = Color(0xFF00210A),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = if (user.isLifetimeFree) "FREE USER" else "ACTIVE",
                            color = ForestSubtle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = ForestAccent.copy(alpha = 0.5f), thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Current Plan",
                            fontSize = 11.sp,
                            color = ForestSubtle
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (user.isLifetimeFree) {
                                user.currentPlanName ?: "Free User"
                            } else {
                                user.currentPlanName ?: "Membership Plan"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            lineHeight = 16.sp,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(modifier = Modifier.weight(0.9f)) {
                        Text(
                            text = "Remaining",
                            fontSize = 11.sp,
                            color = ForestSubtle
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (user.isLifetimeFree) "No Expiry" else "${user.remainingDays} Days",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (user.isLifetimeFree) Color(0xFFC8E6C9) else ForestSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(modifier = Modifier.weight(1.1f)) {
                        Text(
                            text = "Vehicle",
                            fontSize = 11.sp,
                            color = ForestSubtle
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = user.vehicleType.displayName,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 2,
                            lineHeight = 16.sp,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Driver Safety Message Banner
        DriverSafetyBanner()

        // Ride Boss Big Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(
                    if (isRideBossRunning) PrimaryForest else Slate300
                ),
                width = if (isRideBossRunning) 2.dp else 1.dp
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Ride Boss Automation",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Slate600
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (isRideBossRunning) PrimaryForest else CrimsonRed)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isRideBossRunning) "RUNNING" else "OFF",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isRideBossRunning) PrimaryForest else Slate700
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isRideBossRunning) {
                        "Rules are active for configured platforms & areas."
                    } else {
                        "Start Ride Boss to apply your distance, fare & area preferences."
                    },
                    fontSize = 13.sp,
                    color = Slate600,
                    textAlign = TextAlign.Center
                )

                if (!isEngineEnabled && !isRideBossRunning) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3CD)),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(Color(0xFFFFC107)),
                            width = 1.dp
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "Engine Disabled",
                                tint = Color(0xFF856404),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Ride Boss Engine is temporarily disabled by Admin.",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF856404)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = onToggleRideBoss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("toggle_ride_boss_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRideBossRunning) CrimsonRed else PrimaryForest,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = if (isRideBossRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isRideBossRunning) "Pause" else "Start",
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isRideBossRunning) "PAUSE RIDE BOSS" else "START RIDE BOSS",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ================= RIDE STATS DASHBOARD =================
        RideStatsDashboardCard(dashboardStats = dashboardStats)

        // Quick Shortcuts
        Text(
            text = "Quick Controls",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShortcutCard(
                title = "Ride Filters",
                subtitle = "Distance & Fare Rules",
                icon = Icons.Default.Tune,
                onClick = onNavigateToFilters,
                modifier = Modifier.weight(1f)
            )

            ShortcutCard(
                title = "Areas",
                subtitle = "GO TO & NO GO",
                icon = Icons.Default.LocationOn,
                onClick = onNavigateToAreas,
                modifier = Modifier.weight(1f)
            )
        }

        // Native Architecture & Services
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Slate100),
            onClick = onNavigateToNativeInfo
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Architecture",
                    tint = PrimaryForest,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Native Engine & Services",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Slate900
                    )
                    Text(
                        text = "Foreground monitoring & Accessibility engine active.",
                        fontSize = 12.sp,
                        color = Slate600
                    )
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Open",
                    tint = Slate400
                )
            }
        }
    }
}

@Composable
private fun RideStatsDashboardCard(
    dashboardStats: RideDashboardStats,
    modifier: Modifier = Modifier
) {
    var selectedPeriodIndex by remember { mutableIntStateOf(0) }
    val currentStats: RidePeriodStats = if (selectedPeriodIndex == 0) dashboardStats.todayStats else dashboardStats.weekStats

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ride_stats_dashboard_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(Slate300),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.QueryStats,
                        contentDescription = "Ride Statistics",
                        tint = PrimaryForest,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Ride Statistics",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Today / This Week Tab Switcher
                Surface(
                    color = Slate100,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(modifier = Modifier.padding(2.dp)) {
                        StatsPeriodTab(
                            title = "Today",
                            isSelected = selectedPeriodIndex == 0,
                            onClick = { selectedPeriodIndex = 0 }
                        )
                        StatsPeriodTab(
                            title = "This Week",
                            isSelected = selectedPeriodIndex == 1,
                            onClick = { selectedPeriodIndex = 1 }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (currentStats.ridesDetected == 0) {
                // Real data is strictly enforced: No fake numbers
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Slate100,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = null,
                            tint = Slate400,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No ride data yet",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Slate700
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Real ride statistics will appear here automatically when rides are detected and processed by Ride Boss.",
                            fontSize = 12.sp,
                            color = Slate500,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )
                    }
                }
            } else {
                // Real statistics grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatMetricTile(
                        label = "Detected",
                        value = "${currentStats.ridesDetected}",
                        color = NaturalTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    StatMetricTile(
                        label = "Accepted",
                        value = "${currentStats.accepted}",
                        color = PrimaryForest,
                        modifier = Modifier.weight(1f)
                    )
                    StatMetricTile(
                        label = "Rejected",
                        value = "${currentStats.rejected}",
                        color = CrimsonRed,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatMetricTile(
                        label = "Skipped",
                        value = "${currentStats.skipped}",
                        color = ForestAccent,
                        modifier = Modifier.weight(1f)
                    )
                    StatMetricTile(
                        label = "Ignored",
                        value = "${currentStats.ignored}",
                        color = Slate600,
                        modifier = Modifier.weight(1f)
                    )
                    StatMetricTile(
                        label = "Accept Rate",
                        value = "${currentStats.acceptanceRatePercent.roundToInt()}%",
                        color = PrimaryForestDark,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Total Accepted Fare Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = ForestSubtle.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, PrimaryForest.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Total Accepted Fare",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NaturalTextPrimary
                            )
                            Text(
                                text = "Booking estimate • Not guaranteed earnings",
                                fontSize = 10.sp,
                                color = Slate600
                            )
                        }

                        Text(
                            text = "₹${currentStats.totalAcceptedFareRupees.roundToInt()}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF00210A)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsPeriodTab(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (isSelected) PrimaryForest else Color.Transparent,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clip(RoundedCornerShape(8.dp))
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("stats_tab_${title.lowercase().replace(" ", "_")}"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.White else Slate600
            )
        }
    }
}

@Composable
private fun StatMetricTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Slate100,
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                color = Slate600,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LimitedHomeDashboard(
    user: UserProfile?,
    plans: List<MembershipPlan>,
    onNavigateToPlans: () -> Unit,
    onSelectPlanForPayment: (MembershipPlan) -> Unit,
    onNavigateToContact: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Membership Required Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(PrimaryForest),
                width = 1.5.dp
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(ForestSubtle),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked",
                        tint = PrimaryForestDark,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (user?.accountStatus == AccountStatus.EXPIRED || user?.membershipStatus == MembershipStatus.EXPIRED) {
                        "Membership Expired"
                    } else {
                        "Membership Required"
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Active membership required to start Ride Boss and process automated ride preferences.",
                    fontSize = 13.sp,
                    color = Slate600,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onNavigateToPlans,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("view_plans_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "View Membership Plans",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        // Locked Features vs Available Features breakdown
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(Slate300),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Access Overview",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))

                FeatureStatusRow(
                    label = "Ride Filters & Fare Configuration",
                    isUnlocked = false
                )
                FeatureStatusRow(
                    label = "GO TO & NO GO Area Management",
                    isUnlocked = false
                )
                FeatureStatusRow(
                    label = "Ride History & Statistics",
                    isUnlocked = false
                )
                FeatureStatusRow(
                    label = "Start Ride Boss (Background Mode)",
                    isUnlocked = false
                )
                FeatureStatusRow(
                    label = "Automated Ride Actions",
                    isUnlocked = false
                )
                FeatureStatusRow(
                    label = "Driver Profile & Preferences",
                    isUnlocked = true
                )
            }
        }

        // Membership Plans Direct Selection
        Text(
            text = "Select a Plan to Activate",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        plans.forEach { plan ->
            PlanCard(
                plan = plan,
                onSelectPlan = onSelectPlanForPayment
            )
        }
    }
}

@Composable
private fun ShortcutCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(Slate300),
            width = 1.dp
        ),
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = PrimaryForest,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = Slate600
            )
        }
    }
}

@Composable
private fun FeatureStatusRow(
    label: String,
    isUnlocked: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (isUnlocked) Icons.Default.CheckCircle else Icons.Default.Lock,
                contentDescription = if (isUnlocked) "Available" else "Locked",
                tint = if (isUnlocked) PrimaryForest else Slate400,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                color = if (isUnlocked) Slate700 else Slate500
            )
        }
        Text(
            text = if (isUnlocked) "Available" else "Locked",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isUnlocked) PrimaryForest else CrimsonRed
        )
    }
}

@Composable
private fun AccountAlertCard(
    title: String,
    message: String,
    onActionClick: () -> Unit,
    actionText: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CrimsonRedLight),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(CrimsonRed),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = title,
                    tint = CrimsonRed,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = CrimsonRed
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                fontSize = 13.sp,
                color = Slate800,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onActionClick,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(text = actionText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
