package com.example.ui.screens.home

import androidx.compose.foundation.Image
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
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ride_boss_selected_icon),
                        contentDescription = "Ride Boss",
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
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = ForestSubtle,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "DRIVER PROFILE",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ForestSubtle,
                                    letterSpacing = 0.4.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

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
                            text = if (user.isAdminAccount()) "ADMIN" else if (user.isLifetimeFree) "FREE USER" else "ACTIVE",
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
                            text = if (user.isAdminAccount()) {
                                "Admin"
                            } else if (user.isLifetimeFree) {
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
                            text = if (user.isAdminAccount() || user.isLifetimeFree) {
                                "No Expiry"
                            } else {
                                val days = user.remainingDays
                                if (days == 1) "1 Day" else "$days Days"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (user.isAdminAccount() || user.isLifetimeFree) Color(0xFFC8E6C9) else ForestSubtle,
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
                SectionHeader(
                    title = "Ride Boss Automation",
                    helperText = "Start, pause and monitor automation status.",
                    eyebrow = "AUTOMATION CONTROL",
                    icon = if (isRideBossRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                    style = SectionHeaderStyle.PILL,
                    centered = true
                )

                Spacer(modifier = Modifier.height(10.dp))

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
                        text = runtimeHealth.label,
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
                if (runtimeHealth == com.example.service.RuntimeHealth.ACCESSIBILITY_REQUIRED) {
                    Button(onClick = onReconnectAccessibility) {
                        Text("Open Accessibility Settings")
                    }
                }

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
                        text = if (requestedRunning) "PAUSE RIDE BOSS" else "START RIDE BOSS",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ================= MAIN FILTER / FILTER 1 =================
        MainFilterCard(
            config = filterConfig,
            onApplyChanges = onApplyMainFilter
        )
    }
}

@Composable
private fun MainFilterCard(
    config: RideFilterConfig,
    onApplyChanges: (RideFilterConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var filterMode by remember(config) { mutableStateOf(config.filterMode) }
    var minFareText by remember(config) {
        mutableStateOf(config.fareFilterConfig.minFareRupees?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: "")
    }
    var maxPickupText by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxPickupDistanceKm?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: "")
    }
    var maxDropText by remember(config) {
        mutableStateOf(config.distanceFilterConfig.maxDropDistanceKm?.let {
            if (it % 1f == 0f) it.toInt().toString() else it.toString()
        } ?: "")
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(Slate300),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionHeader(
                title = "Main Filter",
                helperText = "Primary rules. Filter 2 on Filters is an optional alternative.",
                eyebrow = "FILTER 1",
                icon = Icons.Default.Tune,
                style = SectionHeaderStyle.ACCENT_BAR
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Global Filter Mode",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Applies to Main Filter + Filter 2.",
                fontSize = 11.sp,
                color = Slate600
            )

            Spacer(modifier = Modifier.height(7.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filterMode == FilterMode.FARE,
                    onClick = { filterMode = FilterMode.FARE },
                    label = { Text("Fare Only", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryForest,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.weight(1f).testTag("home_chip_mode_fare")
                )
                FilterChip(
                    selected = filterMode == FilterMode.DISTANCE,
                    onClick = { filterMode = FilterMode.DISTANCE },
                    label = { Text("Distance", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryForest,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.weight(1f).testTag("home_chip_mode_distance")
                )
                FilterChip(
                    selected = filterMode == FilterMode.BOTH,
                    onClick = { filterMode = FilterMode.BOTH },
                    label = { Text("Both", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryForest,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier.weight(1f).testTag("home_chip_mode_both")
                )
            }

            if (filterMode == FilterMode.FARE || filterMode == FilterMode.BOTH) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = minFareText,
                    onValueChange = { minFareText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Minimum Fare (₹)", fontSize = 11.sp) },
                    placeholder = { Text("80", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_input_min_fare")
                )
            }

            if (config.isFastestModeEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Fastest Mode uses pickup only.",
                    fontSize = 11.sp,
                    color = Slate600
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = maxPickupText,
                    onValueChange = { maxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Fastest Max Pickup (km)", fontSize = 11.sp) },
                    placeholder = { Text("0.7", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryForest,
                        focusedLabelColor = PrimaryForest,
                        cursorColor = PrimaryForest
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_input_max_pickup")
                )
            } else if (filterMode == FilterMode.DISTANCE || filterMode == FilterMode.BOTH) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = maxPickupText,
                        onValueChange = { maxPickupText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Max Pickup (km)", fontSize = 11.sp) },
                        placeholder = { Text("0.7", fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryForest,
                            focusedLabelColor = PrimaryForest,
                            cursorColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_input_max_pickup")
                    )
                    OutlinedTextField(
                        value = maxDropText,
                        onValueChange = { maxDropText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Max Drop (km)", fontSize = 11.sp) },
                        placeholder = { Text("6", fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryForest,
                            focusedLabelColor = PrimaryForest,
                            cursorColor = PrimaryForest
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_input_max_drop")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = Slate100,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (config.isFilter2Enabled) {
                        "Match rule: Main Filter OR Filter 2"
                    } else {
                        "Filter 2 is OFF • Main Filter only"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Slate700,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    onApplyChanges(
                        config.copy(
                            filterMode = filterMode,
                            fareFilterConfig = FareFilterConfig(
                                minFareRupees = minFareText.trim().toFloatOrNull(),
                                maxFareRupees = null
                            ),
                            distanceFilterConfig = DistanceFilterConfig(
                                maxPickupDistanceKm = maxPickupText.trim().toFloatOrNull(),
                                maxDropDistanceKm = maxDropText.trim().toFloatOrNull()
                            )
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("home_btn_save_main_filter"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
            ) {
                Text(
                    text = "SAVE MAIN FILTER",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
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
