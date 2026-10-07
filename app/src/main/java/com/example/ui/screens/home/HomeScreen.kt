package com.example.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AccountStatus
import com.example.model.MembershipPlan
import com.example.model.MembershipStatus
import com.example.model.RideDashboardStats
import com.example.model.RideFilterConfig
import com.example.model.FareFilterConfig
import com.example.model.DistanceFilterConfig
import com.example.model.FilterMode
import com.example.model.RidePeriodStats
import com.example.model.UserProfile
import com.example.rules.AccessManager
import com.example.service.MissingPermissionType
import com.example.ui.components.PlanCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.components.StatusBadge
import com.example.ui.theme.*

@Composable
fun HomeScreen(
    user: UserProfile?,
    plans: List<MembershipPlan>,
    isRideBossRunning: Boolean,
    filterConfig: RideFilterConfig,
    onApplyMainFilter: (RideFilterConfig) -> Unit,
    isEngineEnabled: Boolean = true,
    dashboardStats: RideDashboardStats = RideDashboardStats(),
    onToggleRideBoss: (onMissingPermission: (MissingPermissionType) -> Unit) -> Unit,
    onOpenPermissionSettings: (MissingPermissionType) -> Unit = {},
    onNavigateToPlans: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToFilters: () -> Unit,
    onNavigateToAreas: () -> Unit,
    onNavigateToContact: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToNativeInfo: () -> Unit,
    onSelectPlanForPayment: (MembershipPlan) -> Unit,
    modifier: Modifier = Modifier,
    runtimeHealth: com.example.service.RuntimeHealth = com.example.service.RuntimeHealth.STOPPED,
    requestedRunning: Boolean = isRideBossRunning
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
                        .background(Color.White)
                        .clickable(onClick = onNavigateToProfile)
                        .testTag("home_profile_logo"),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ride_boss_selected_icon),
                        contentDescription = "Open Driver Profile",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(38.dp)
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
                    isLifetimeFree = user.isLifetimeFree,
                    adminRole = user.adminRole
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
                runtimeHealth = runtimeHealth,
                requestedRunning = requestedRunning,
                onReconnectAccessibility = { onOpenPermissionSettings(MissingPermissionType.ACCESSIBILITY) },
                filterConfig = filterConfig,
                onApplyMainFilter = onApplyMainFilter,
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
    runtimeHealth: com.example.service.RuntimeHealth,
    requestedRunning: Boolean,
    onReconnectAccessibility: () -> Unit,
    filterConfig: RideFilterConfig,
    onApplyMainFilter: (RideFilterConfig) -> Unit,
    isEngineEnabled: Boolean = true,
    dashboardStats: RideDashboardStats,
    onToggleRideBoss: () -> Unit,
    onNavigateToFilters: () -> Unit,
    onNavigateToAreas: () -> Unit,
    onNavigateToNativeInfo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            color = Slate100,
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = "RIDE CONTROL",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = PrimaryForest,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        Text(
            text = "Ride Boss Automation",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Button(
            onClick = onToggleRideBoss,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("toggle_ride_boss_btn"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRideBossRunning) CrimsonRed else PrimaryForest,
                contentColor = Color.White
            )
        ) {
            Icon(
                imageVector = if (isRideBossRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isRideBossRunning) "Pause" else "Start",
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (requestedRunning) "PAUSE RIDE BOSS" else "START RIDE BOSS",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (!isEngineEnabled && !isRideBossRunning) {
            Surface(
                color = Color(0xFFFFF3CD),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Ride Boss Engine is temporarily disabled by Admin.",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF856404),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (runtimeHealth == com.example.service.RuntimeHealth.ACCESSIBILITY_REQUIRED) {
            OutlinedButton(
                onClick = onReconnectAccessibility,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open Accessibility Settings")
            }
        }

        CompactHomeFilters(
            config = filterConfig,
            onApplyChanges = onApplyMainFilter
        )
    }
}

@Composable
private fun CompactHomeFilters(
    config: RideFilterConfig,
    onApplyChanges: (RideFilterConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    fun Float.displayValue(): String = if (this % 1f == 0f) toInt().toString() else toString()

    var mainEnabled by remember(config) { mutableStateOf(config.isMainFilterEnabled) }
    var mainMinFare by remember(config) {
        mutableStateOf(config.fareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var mainMaxPickup by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var mainMaxDrop by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var filter2Enabled by remember(config) { mutableStateOf(config.isFilter2Enabled) }
    var filter2MinFare by remember(config) {
        mutableStateOf(config.filter2FareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var filter2MaxPickup by remember(config) {
        mutableStateOf(config.filter2DistanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var filter2MaxDrop by remember(config) {
        mutableStateOf(config.filter2DistanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    var filter3Enabled by remember(config) { mutableStateOf(config.isFilter3Enabled) }
    var filter3MinFare by remember(config) {
        mutableStateOf(config.filter3FareFilterConfig.minFareRupees?.displayValue() ?: "")
    }
    var filter3MaxPickup by remember(config) {
        mutableStateOf(config.filter3DistanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "")
    }
    var filter3MaxDrop by remember(config) {
        mutableStateOf(config.filter3DistanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "")
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "RIDE FILTERS",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = PrimaryForest,
            letterSpacing = 0.6.sp
        )
        Text(
            text = "Choose the ride rules that suit you.",
            fontSize = 11.sp,
            color = Slate600
        )

        if (config.isFastestModeEnabled) {
            Surface(
                color = Slate100,
                shape = RoundedCornerShape(9.dp)
            ) {
                Text(
                    text = "Fastest Mode ON • pickup-only mode is active",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Slate700,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        HomeFilterCard(
            badge = "FILTER 1",
            title = "Main Filter",
            helper = "Primary ride rules",
            enabled = mainEnabled,
            onEnabledChange = { mainEnabled = it },
            minFare = mainMinFare,
            onMinFareChange = { mainMinFare = it },
            maxPickup = mainMaxPickup,
            onMaxPickupChange = { mainMaxPickup = it },
            maxDrop = mainMaxDrop,
            onMaxDropChange = { mainMaxDrop = it },
            tagPrefix = "home_main"
        )

        HomeFilterCard(
            badge = "FILTER 2",
            title = "Filter 2",
            helper = "Second ride option",
            enabled = filter2Enabled,
            onEnabledChange = { filter2Enabled = it },
            minFare = filter2MinFare,
            onMinFareChange = { filter2MinFare = it },
            maxPickup = filter2MaxPickup,
            onMaxPickupChange = { filter2MaxPickup = it },
            maxDrop = filter2MaxDrop,
            onMaxDropChange = { filter2MaxDrop = it },
            tagPrefix = "home_filter2"
        )

        HomeFilterCard(
            badge = "FILTER 3",
            title = "Filter 3",
            helper = "Third ride option",
            enabled = filter3Enabled,
            onEnabledChange = { filter3Enabled = it },
            minFare = filter3MinFare,
            onMinFareChange = { filter3MinFare = it },
            maxPickup = filter3MaxPickup,
            onMaxPickupChange = { filter3MaxPickup = it },
            maxDrop = filter3MaxDrop,
            onMaxDropChange = { filter3MaxDrop = it },
            tagPrefix = "home_filter3"
        )

        if (!mainEnabled && !filter2Enabled && !filter3Enabled &&
            !config.isFilter4Enabled && !config.isFilter5Enabled && !config.isFilter6Enabled
        ) {
            Surface(
                color = Color(0xFFFFF3CD),
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Turn on at least one filter",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF856404),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }

        Button(
            onClick = {
                onApplyChanges(
                    config.copy(
                        isMainFilterEnabled = mainEnabled,
                        fareFilterConfig = FareFilterConfig(
                            minFareRupees = mainMinFare.trim().toFloatOrNull(),
                            maxFareRupees = null
                        ),
                        distanceFilterConfig = DistanceFilterConfig(
                            maxPickupDistanceKm = mainMaxPickup.trim().toFloatOrNull(),
                            maxDropDistanceKm = mainMaxDrop.trim().toFloatOrNull()
                        ),
                        isFilter2Enabled = filter2Enabled,
                        filter2FareFilterConfig = FareFilterConfig(
                            minFareRupees = filter2MinFare.trim().toFloatOrNull(),
                            maxFareRupees = null
                        ),
                        filter2DistanceFilterConfig = DistanceFilterConfig(
                            maxPickupDistanceKm = filter2MaxPickup.trim().toFloatOrNull(),
                            maxDropDistanceKm = filter2MaxDrop.trim().toFloatOrNull()
                        ),
                        isFilter3Enabled = filter3Enabled,
                        filter3FareFilterConfig = FareFilterConfig(
                            minFareRupees = filter3MinFare.trim().toFloatOrNull(),
                            maxFareRupees = null
                        ),
                        filter3DistanceFilterConfig = DistanceFilterConfig(
                            maxPickupDistanceKm = filter3MaxPickup.trim().toFloatOrNull(),
                            maxDropDistanceKm = filter3MaxDrop.trim().toFloatOrNull()
                        )
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .testTag("home_btn_save_filters"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
        ) {
            Text("SAVE FILTERS", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomeFilterCard(
    badge: String,
    title: String,
    helper: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    minFare: String,
    onMinFareChange: (String) -> Unit,
    maxPickup: String,
    onMaxPickupChange: (String) -> Unit,
    maxDrop: String,
    onMaxDropChange: (String) -> Unit,
    tagPrefix: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(Slate300),
            width = 1.dp
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        color = Slate100,
                        shape = RoundedCornerShape(7.dp)
                    ) {
                        Text(
                            text = badge,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryForest,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = helper,
                        fontSize = 10.sp,
                        color = Slate600
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (enabled) "ON" else "OFF",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) PrimaryForest else Slate600
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = onEnabledChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .scale(0.78f)
                            .testTag("${tagPrefix}_toggle")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CompactNumberField(
                    value = minFare,
                    onValueChange = onMinFareChange,
                    label = "Min Fare ₹",
                    testTag = "${tagPrefix}_min_fare",
                    modifier = Modifier.weight(1f)
                )
                CompactNumberField(
                    value = maxPickup,
                    onValueChange = onMaxPickupChange,
                    label = "Max Pickup",
                    testTag = "${tagPrefix}_max_pickup",
                    modifier = Modifier.weight(1f)
                )
                CompactNumberField(
                    value = maxDrop,
                    onValueChange = onMaxDropChange,
                    label = "Max Drop",
                    testTag = "${tagPrefix}_max_drop",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CompactNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            onValueChange(raw.filter { ch -> ch.isDigit() || ch == '.' })
        },
        label = { Text(label, fontSize = 9.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PrimaryForest,
            focusedLabelColor = PrimaryForest,
            cursorColor = PrimaryForest
        ),
        modifier = modifier.testTag(testTag)
    )
}

@Composable
private fun RideStatsDashboardCard(
    dashboardStats: RideDashboardStats,
    modifier: Modifier = Modifier
) {
    val currentStats: RidePeriodStats = dashboardStats.todayStats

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
            SectionHeader(
                title = "Today's Ride Statistics",
                helperText = "Today's order outcomes at a glance.",
                eyebrow = "TODAY",
                icon = Icons.Default.QueryStats,
                style = SectionHeaderStyle.ICON_TILE
            )

            Spacer(modifier = Modifier.height(10.dp))

            val totalOrders = currentStats.ridesDetected
            val accepted = currentStats.accepted
            val filtered = currentStats.filtered
            val notConfirmed = currentStats.notConfirmed
            val skipped = currentStats.skipped

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    color = NaturalSageContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    val ordersLabel = if (totalOrders == 1) "1 Order" else "$totalOrders Orders"
                    Text(
                        text = ordersLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Four mutually-exclusive outcomes. Together they always equal Total Orders.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatMetricTile(
                    label = "Accepted",
                    value = "$accepted",
                    color = PrimaryForest,
                    modifier = Modifier.weight(1f)
                )
                StatMetricTile(
                    label = "Filtered",
                    value = "$filtered",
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
                    label = "Not Confirmed",
                    value = "$notConfirmed",
                    color = Slate600,
                    modifier = Modifier.weight(1f)
                )
                StatMetricTile(
                    label = "Skipped",
                    value = "$skipped",
                    color = Slate600,
                    modifier = Modifier.weight(1f)
                )
            }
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
                maxLines = 1,
                textAlign = TextAlign.Center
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
