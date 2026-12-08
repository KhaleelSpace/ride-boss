package com.example.ui.screens.home

import android.view.Gravity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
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
import com.example.model.DirectFilterToggle
import com.example.model.DirectNumericField
import com.example.model.DirectSaveText
import com.example.model.DynamicFilterRule
import com.example.model.DynamicFilterRules
import com.example.ui.components.DynamicFilterSection
import com.example.model.FilterMode
import com.example.model.RidePeriodStats
import com.example.model.UserProfile
import com.example.rules.AccessManager
import com.example.service.MissingPermissionType
import com.example.ui.components.PlanCard
import com.example.ui.components.RideFilterSettingsCard
import com.example.ui.components.isCompletedMainFilterNumberDraft
import com.example.ui.components.SectionHeader
import com.example.ui.components.SectionHeaderStyle
import com.example.ui.components.StatusBadge
import com.example.ui.screens.settings.HomeRideControlFeatures
import com.example.ui.theme.*

const val OFFICIAL_UPDATE_TELEGRAM_URL = "https://t.me/RideBossOfficial"

@Composable
fun HomeScreen(
    user: UserProfile?,
    plans: List<MembershipPlan>,
    isRideBossRunning: Boolean,
    filterConfig: RideFilterConfig,
    onSetToggle: (DirectFilterToggle, Boolean) -> Unit,
    onCommitNumber: (DirectNumericField, String) -> Unit,
    onPersistDynamic: (Boolean, List<DynamicFilterRule>, String, List<DynamicFilterRule>) -> Unit,
    onValidationError: (String) -> Unit,
    actionSnackbarHost: SnackbarHostState,
    isEngineEnabled: Boolean = true,
    updateAvailable: Boolean = false,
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
    requestedRunning: Boolean = isRideBossRunning,
    themeMode: String = "SYSTEM",
    onThemeModeChanged: (String) -> Unit = {},
    onSetAdminFlexEnabled: (Boolean) -> Unit = {},
    onSaveAdminFlex: (String, String, String) -> Unit = { _, _, _ -> },
    onSetPickupGuardEnabled: (Boolean) -> Unit = {},
    onSavePickupGuardMax: (String) -> Unit = {},
    onSetAdminPickupRejectEnabled: (Boolean) -> Unit = {},
    onSaveAdminPickupBlockedLocations: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val premiumAccessAllowed = user != null && AccessManager.isPremiumAccessAllowed(user)
    var missingPermissionDialog by remember { mutableStateOf<MissingPermissionType?>(null) }
    var showDriverProfileSummary by remember { mutableStateOf(false) }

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
                        .clickable { showDriverProfileSummary = true }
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

        Card(
            modifier = Modifier.fillMaxWidth().testTag("home_theme_selector"),
            shape = RoundedCornerShape(14.dp),
            // Appearance controls share the Ride Boss forest/sage identity.
            colors = CardDefaults.cardColors(containerColor = rideBossSoftSurface(Color(0xFFEAF4EC), Color(0xFF23392B))),
            border = androidx.compose.foundation.BorderStroke(1.dp, rideBossSoftSurface(Color(0xFFC3D9C8), Color(0xFF45664D)))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Appearance",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose your app theme",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = themeMode == "SYSTEM",
                        onClick = { onThemeModeChanged("SYSTEM") },
                        label = { Text("System") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    FilterChip(
                        selected = themeMode == "LIGHT",
                        onClick = { onThemeModeChanged("LIGHT") },
                        label = { Text("Light") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    FilterChip(
                        selected = themeMode == "DARK",
                        onClick = { onThemeModeChanged("DARK") },
                        label = { Text("Dark") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }
        }

        // Optional Telegram update notice. Existing app-config is fetched on launch/foreground;
        // no additional request, service stop, or Rapido event-path work is involved.
        if (updateAvailable) {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("home_update_notice"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "New Ride Boss Update Available",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Please update to the latest version.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            val telegram = Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_UPDATE_TELEGRAM_URL))
                            runCatching { context.startActivity(telegram) }
                                .onFailure { Toast.makeText(context, "Could not open Telegram channel.", Toast.LENGTH_SHORT).show() }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("home_update_app_btn")
                    ) {
                        Text("UPDATE APP")
                    }
                }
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
                onSetToggle = onSetToggle,
                onCommitNumber = onCommitNumber,
                onPersistDynamic = onPersistDynamic,
                onValidationError = onValidationError,
                actionSnackbarHost = actionSnackbarHost,
                onSetAdminFlexEnabled = onSetAdminFlexEnabled,
                onSaveAdminFlex = onSaveAdminFlex,
                onSetPickupGuardEnabled = onSetPickupGuardEnabled,
                onSavePickupGuardMax = onSavePickupGuardMax,
                onSetAdminPickupRejectEnabled = onSetAdminPickupRejectEnabled,
                onSaveAdminPickupBlockedLocations = onSaveAdminPickupBlockedLocations,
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

        // Bottom of Home (for all account types), independent of both filter save buttons.
        SupportedPlatformsCard(
            config = filterConfig,
            onRapidoToggle = { enabled ->
                onSetToggle(DirectFilterToggle.RAPIDO, enabled)
            }
        )
    }

    if (showDriverProfileSummary && user != null) {
        DriverProfileSummaryDialog(
            user = user,
            onDismiss = { showDriverProfileSummary = false }
        )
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
                    tint = MaterialTheme.colorScheme.primary,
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
                    color = MaterialTheme.colorScheme.onSurface,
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


/**
 * Compact read-only driver summary opened by the Ride Boss logo on Home.
 * Editing stays exclusively in More -> My Profile.
 */
@Composable
private fun DriverProfileSummaryDialog(
    user: UserProfile,
    onDismiss: () -> Unit
) {
    val isAdmin = user.isAdminAccount()
    val badgeLabel = when {
        isAdmin -> "ADMIN"
        user.isLifetimeFree -> "FREE USER"
        user.membershipStatus == MembershipStatus.EXPIRED -> "EXPIRED"
        user.membershipSource.equals("FREE_TRIAL", ignoreCase = true) &&
            user.membershipStatus == MembershipStatus.ACTIVE -> "FREE TRIAL"
        user.membershipStatus == MembershipStatus.ACTIVE -> "ACTIVE"
        else -> "FREE USER"
    }
    val planName = when {
        isAdmin -> user.currentPlanName?.takeIf { it.isNotBlank() } ?: "Ride Boss Admin"
        user.isLifetimeFree -> user.currentPlanName?.takeIf { it.isNotBlank() } ?: "Free User"
        else -> user.currentPlanName?.takeIf { it.isNotBlank() } ?: "No Active Plan"
    }
    val remaining = when {
        isAdmin || user.isLifetimeFree -> "No Expiry"
        user.membershipStatus == MembershipStatus.EXPIRED -> "Expired"
        user.membershipStatus == MembershipStatus.ACTIVE &&
            (user.expiryDate != null || user.membershipSource.equals("FREE_TRIAL", ignoreCase = true)) -> {
            val days = user.remainingDays
            if (days > 0) "$days ${if (days == 1) "Day" else "Days"}" else "Expired"
        }
        else -> "—"
    }

    Dialog(onDismissRequest = onDismiss) {
        // Keep Home content and the safety reminder unchanged behind this overlay.
        // The existing dialog stays dismissible but opens near the TOP, not the bottom.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_driver_profile_summary"),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = user.displayName.ifBlank { "Driver" },
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = user.email.ifBlank { "Email not available" },
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(30.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f),
                    thickness = 1.dp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DriverProfileSummaryValue(
                        title = "Current Plan",
                        value = planName,
                        modifier = Modifier.weight(1.4f)
                    )
                    DriverProfileSummaryValue(
                        title = "Remaining",
                        value = remaining,
                        modifier = Modifier.weight(1f)
                    )
                    DriverProfileSummaryValue(
                        title = "Vehicle",
                        value = user.vehicleType.displayName,
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DriverProfileSummaryValue(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
            maxLines = 1
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SupportedPlatformsCard(
    config: RideFilterConfig,
    onRapidoToggle: (Boolean) -> Unit
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth().testTag("home_supported_platforms"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(Slate300),
            width = 1.dp
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "Supported Platforms",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactPlatformItem(
                    name = "Rapido",
                    isEnabled = config.rapidoEnabled,
                    onToggle = onRapidoToggle,
                    modifier = Modifier.weight(1f)
                )
                CompactPlatformItem(
                    name = "Uber — Coming Soon",
                    statusBadge = "Experimental",
                    isEnabled = false,
                    isLocked = true,
                    onToggle = {
                        Toast.makeText(context, "Uber live automation is experimental and paused for MVP (Coming Soon)", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
                CompactPlatformItem(
                    name = "Ola — Coming Soon",
                    statusBadge = "Experimental",
                    isEnabled = false,
                    isLocked = true,
                    onToggle = {
                        Toast.makeText(context, "Ola live automation is experimental and paused for MVP (Coming Soon)", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }


}

@Composable
private fun CompactPlatformItem(
    name: String,
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    statusBadge: String? = null,
    isLocked: Boolean = false
) {
    Surface(
        onClick = { onToggle(!isEnabled) },
        shape = RoundedCornerShape(12.dp),
        color = if (isEnabled) NaturalSageContainer else Slate100,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isEnabled) PrimaryForest else Slate300
        ),
        modifier = modifier
            .height(84.dp)
            .testTag("toggle_platform_${name.lowercase().split(" ")[0].trim()}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                fontSize = if (statusBadge != null) 11.sp else 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isEnabled) PrimaryForestDark else Slate700,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = 14.sp,
                maxLines = 2
            )
            if (statusBadge != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = statusBadge,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isLocked) Slate500 else PrimaryForestDark,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Switch(
                checked = isEnabled,
                onCheckedChange = { if (!isLocked) onToggle(it) else onToggle(!isEnabled) },
                enabled = !isLocked,
                modifier = Modifier.scale(0.75f),
                colors = rideBossSwitchColors()
            )
        }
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
    onSetToggle: (DirectFilterToggle, Boolean) -> Unit,
    onCommitNumber: (DirectNumericField, String) -> Unit,
    onPersistDynamic: (Boolean, List<DynamicFilterRule>, String, List<DynamicFilterRule>) -> Unit,
    onValidationError: (String) -> Unit,
    actionSnackbarHost: SnackbarHostState,
    onSetAdminFlexEnabled: (Boolean) -> Unit,
    onSaveAdminFlex: (String, String, String) -> Unit,
    onSetPickupGuardEnabled: (Boolean) -> Unit,
    onSavePickupGuardMax: (String) -> Unit,
    onSetAdminPickupRejectEnabled: (Boolean) -> Unit,
    onSaveAdminPickupBlockedLocations: (String) -> Unit,
    isEngineEnabled: Boolean = true,
    dashboardStats: RideDashboardStats,
    onToggleRideBoss: () -> Unit,
    onNavigateToFilters: () -> Unit,
    onNavigateToAreas: () -> Unit,
    onNavigateToNativeInfo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Always show this safety reminder before the Home automation controls.
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_safety_reminder"),
            color = rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark),
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, rideBossSoftSurface(Color(0xFFE6D8B7), Color(0xFF796441)))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Traffic-safety amber/black badge replaces only the reminder icon.
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFFFA627), Color(0xFFFFD452), Color(0xFFFFA627))
                            )
                        )
                        .border(1.dp, Color(0xFF202420), RoundedCornerShape(6.dp))
                        .testTag("home_traffic_safety_badge"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 3.dp)
                            .size(width = 3.dp, height = 28.dp)
                            .rotate(28f)
                            .background(Color(0xFF202420))
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 3.dp)
                            .size(width = 3.dp, height = 28.dp)
                            .rotate(28f)
                            .background(Color(0xFF202420))
                    )
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color(0xFF202420),
                        modifier = Modifier.size(19.dp)
                    )
                }
                Text(
                    text = "Set your Ride Boss preferences before starting your trip. Do not change settings while driving.",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Single top Automation card: replace the older RIDE CONTROL header/button,
        // reusing the exact existing START / PAUSE action and its permission handling.
        val automationStatus = when {
            !requestedRunning -> "OFF"
            runtimeHealth == com.example.service.RuntimeHealth.HEALTHY -> "ON"
            else -> runtimeHealth.label
        }
        // Soft Emerald presentation refresh; runtime status semantics stay unchanged.
        val automationStatusColor = when {
            !requestedRunning -> Color(0xFFC62828)
            runtimeHealth == com.example.service.RuntimeHealth.HEALTHY -> Color(0xFF18834B)
            else -> Color(0xFF8A5A00)
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_automation_card"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = rideBossSoftSurface(RideSoftMint, RideSoftMintDark)
            ),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                rideBossSoftSurface(Color(0xFF9AC9A9), Color(0xFF4E8666))
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Ride Boss Automation",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = rideBossSoftSurface(Color(0xFF1F4D32), Color(0xFFE8F4E9)),
                    textAlign = TextAlign.Center
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(automationStatusColor)
                    )
                    Text(
                        text = automationStatus,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = automationStatusColor,
                        modifier = Modifier.testTag("home_automation_status")
                    )
                }

                Text(
                    text = when {
                        !requestedRunning -> "Start Ride Boss to apply your distance, fare & area preferences."
                        runtimeHealth == com.example.service.RuntimeHealth.HEALTHY ->
                            "Ride Boss is applying your distance, fare & area preferences."
                        runtimeHealth == com.example.service.RuntimeHealth.STARTING ->
                            "Android is connecting Ride Boss Accessibility. Automation is not ready yet."
                        runtimeHealth == com.example.service.RuntimeHealth.ACCESSIBILITY_REQUIRED ->
                            "Accessibility is enabled but has not connected. Check Android Accessibility Settings."
                        else -> "Ride Boss is starting or needs attention. Check service status."
                    },
                    fontSize = 12.sp,
                    lineHeight = 20.sp,
                    color = rideBossSoftSurface(Color(0xFF42634B), Color(0xFFD1E3D6)),
                    textAlign = TextAlign.Center
                )

                Button(
                    onClick = onToggleRideBoss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        // Only START gets the light mint finish. PAUSE stays unchanged.
                        .then(
                            if (requestedRunning) Modifier
                            else Modifier
                                .shadow(
                                    elevation = 5.dp,
                                    shape = RoundedCornerShape(12.dp),
                                    ambientColor = Color(0xFFA8F5BA).copy(alpha = 0.18f),
                                    spotColor = Color(0xFFA8F5BA).copy(alpha = 0.24f)
                                )
                                .background(
                                    brush = Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFFBFFFCB),
                                            Color(0xFFB0FBC0),
                                            Color(0xFFA4F0B9)
                                        )
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .border(
                                    width = 1.dp,
                                    color = Color(0xFFD6FFE0).copy(alpha = 0.82f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                        )
                        .testTag("toggle_ride_boss_btn"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (requestedRunning) CrimsonRed else Color.Transparent,
                        contentColor = if (requestedRunning) Color.White else Color(0xFF093921)
                    )
                ) {
                    Icon(
                        imageVector = if (requestedRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (requestedRunning) "Pause" else "Start",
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
                        modifier = Modifier.fillMaxWidth(),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            rideBossSoftSurface(Color(0xFF2F7546), Color(0xFF91D3A7))
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = rideBossSoftSurface(Color(0xFF2F7546), Color(0xFFB8EBC8))
                        )
                    ) {
                        Text("Open Accessibility Settings")
                    }
                }
            }
        }

        // Read-only daily performance, sourced from the same accepted History records.
        val todayPerformance = dashboardStats.todayStats
        Card(
            modifier = Modifier.fillMaxWidth().testTag("home_todays_performance"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = rideBossSoftSurface(Color(0xFFF2F8F3), Color(0xFF243B30))
            ),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                rideBossSoftSurface(Color(0xFFC8DDCC), Color(0xFF456451))
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "Today's Performance",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Accepted order fare • not wallet earnings",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = rideBossSoftSurface(RideSoftLavender, RideSoftLavenderDark),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "${todayPerformance.ridesDetected} Orders",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "ACCEPTED FARE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "₹${String.format(java.util.Locale.US, "%.0f", todayPerformance.totalAcceptedFareRupees)}",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            color = if (rideBossIsDarkTheme()) Color(0xFFA3F0BE) else PrimaryForestDark,
                            modifier = Modifier.testTag("home_today_accepted_fare")
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "${todayPerformance.accepted} accepted",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${todayPerformance.acceptanceRatePercent.toInt()}% acceptance",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Bento metrics: two balanced rows keep all four outcome categories readable.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PerformanceMiniStat("Accepted", todayPerformance.accepted.toString(), PrimaryForest, Modifier.weight(1f))
                        PerformanceMiniStat("Filtered", todayPerformance.filtered.toString(), CrimsonRed, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PerformanceMiniStat("Not Confirmed", todayPerformance.notConfirmed.toString(), RideAccentAmber, Modifier.weight(1f))
                        PerformanceMiniStat("Skipped", todayPerformance.skipped.toString(), RideAccentBlue, Modifier.weight(1f))
                    }
                }
            }
        }

        // Bento quick-access tiles reuse the existing navigation callbacks only.
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(
                text = "QUICK ACCESS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = rideBossFilterAccent()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeBentoQuickAction(
                    title = "Ride Filters",
                    description = "Manage your six filter slots",
                    icon = Icons.Default.Tune,
                    onClick = onNavigateToFilters,
                    modifier = Modifier.weight(1f).testTag("home_quick_action_filters")
                )
                HomeBentoQuickAction(
                    title = "Area Preferences",
                    description = "GO TO and NO GO groups",
                    icon = Icons.Default.LocationOn,
                    onClick = onNavigateToAreas,
                    modifier = Modifier.weight(1f).testTag("home_quick_action_areas")
                )
            }
        }

        CompactHomeFilters(
            config = filterConfig,
            onSetToggle = onSetToggle,
            onCommitNumber = onCommitNumber,
            onPersistDynamic = onPersistDynamic,
            onValidationError = onValidationError,
            actionSnackbarHost = actionSnackbarHost,
            onSetAdminFlexEnabled = onSetAdminFlexEnabled,
            onSaveAdminFlex = onSaveAdminFlex,
            onSetPickupGuardEnabled = onSetPickupGuardEnabled,
            onSavePickupGuardMax = onSavePickupGuardMax,
            onSetAdminPickupRejectEnabled = onSetAdminPickupRejectEnabled,
            onSaveAdminPickupBlockedLocations = onSaveAdminPickupBlockedLocations
        )
    }
}

@Composable
private fun HomeBentoQuickAction(
    title: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = rideBossIsDarkTheme()
    Surface(
        onClick = onClick,
        modifier = modifier.height(124.dp),
        shape = RoundedCornerShape(22.dp),
        color = if (isDark) Color(0xFF263E32) else Color(0xFFEAF4EC),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isDark) Color(0xFF4B7058) else Color(0xFFC7DCCB)
        ),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) Color(0xFF345B42) else Color(0xFFD3E9D8)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFFB9F1C8) else Color(0xFF1B6740),
                        modifier = Modifier.size(19.dp)
                    )
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Open $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = description,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun PerformanceMiniStat(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val isDark = rideBossIsDarkTheme()
    val metricColor = when (label) {
        "Accepted" -> if (isDark) Color(0xFFA3F0BE) else PrimaryForest
        "Filtered" -> if (isDark) Color(0xFFFFA4AC) else CrimsonRed
        "Not Confirmed" -> if (isDark) Color(0xFFFFCE7A) else RideAccentAmber
        "Skipped" -> if (isDark) Color(0xFF98D4FF) else RideAccentBlue
        else -> accent
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(
                if (isDark) accent.copy(alpha = 0.16f)
                else accent.copy(alpha = 0.10f)
            )
            .padding(horizontal = 5.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
            color = metricColor
        )
        Text(
            text = label,
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CompactHomeFilters(
    config: RideFilterConfig,
    onSetToggle: (DirectFilterToggle, Boolean) -> Unit,
    onCommitNumber: (DirectNumericField, String) -> Unit,
    onPersistDynamic: (Boolean, List<DynamicFilterRule>, String, List<DynamicFilterRule>) -> Unit,
    onValidationError: (String) -> Unit,
    actionSnackbarHost: SnackbarHostState,
    onSetAdminFlexEnabled: (Boolean) -> Unit,
    onSaveAdminFlex: (String, String, String) -> Unit,
    onSetPickupGuardEnabled: (Boolean) -> Unit,
    onSavePickupGuardMax: (String) -> Unit,
    onSetAdminPickupRejectEnabled: (Boolean) -> Unit,
    onSaveAdminPickupBlockedLocations: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    fun Float.displayValue(): String = if (this % 1f == 0f) toInt().toString() else toString()

    // Keep drafts independent from async DataStore emissions while the user edits.
    // An earlier saved value must never replace a newer unsaved keystroke.
    var mainMinFare by remember { mutableStateOf(config.fareFilterConfig.minFareRupees?.displayValue() ?: "") }
    var mainMaxPickup by remember { mutableStateOf(config.distanceFilterConfig.maxPickupDistanceKm?.displayValue() ?: "") }
    var mainMaxDrop by remember { mutableStateOf(config.distanceFilterConfig.maxDropDistanceKm?.displayValue() ?: "") }
    var mainFareEdited by remember { mutableStateOf(false) }
    var mainPickupEdited by remember { mutableStateOf(false) }
    var mainDropEdited by remember { mutableStateOf(false) }
    LaunchedEffect(config.fareFilterConfig.minFareRupees) {
        val saved = config.fareFilterConfig.minFareRupees
        if (!mainFareEdited) mainMinFare = saved?.displayValue() ?: ""
        else if (isCompletedMainFilterNumberDraft(mainMinFare) &&
            DirectSaveText.safeNumber(mainMinFare) == saved) mainFareEdited = false
    }
    LaunchedEffect(config.distanceFilterConfig.maxPickupDistanceKm) {
        val saved = config.distanceFilterConfig.maxPickupDistanceKm
        if (!mainPickupEdited) mainMaxPickup = saved?.displayValue() ?: ""
        else if (isCompletedMainFilterNumberDraft(mainMaxPickup) &&
            DirectSaveText.safeNumber(mainMaxPickup) == saved) mainPickupEdited = false
    }
    LaunchedEffect(config.distanceFilterConfig.maxDropDistanceKm) {
        val saved = config.distanceFilterConfig.maxDropDistanceKm
        if (!mainDropEdited) mainMaxDrop = saved?.displayValue() ?: ""
        else if (isCompletedMainFilterNumberDraft(mainMaxDrop) &&
            DirectSaveText.safeNumber(mainMaxDrop) == saved) mainDropEdited = false
    }
    var showMainDuplicateDialog by remember { mutableStateOf(false) }
    fun commitMain(field: DirectNumericField, raw: String) {
        if (!isCompletedMainFilterNumberDraft(raw)) return
        val value = try { DirectSaveText.safeNumber(raw) }
        catch (_: IllegalArgumentException) {
            onValidationError("Enter a valid filter value.")
            return
        }
        val before = DynamicFilterRule("main-filter", config.isMainFilterEnabled,
            config.fareFilterConfig.minFareRupees,
            config.distanceFilterConfig.maxPickupDistanceKm,
            config.distanceFilterConfig.maxDropDistanceKm)
        val after = when (field) {
            DirectNumericField.MAIN_FARE -> before.copy(minimumRupees = value)
            DirectNumericField.MAIN_PICKUP -> before.copy(maxPickupKm = value)
            DirectNumericField.MAIN_DROP -> before.copy(maxDropKm = value)
            else -> before
        }
        if (before.normalizedCriteria() == after.normalizedCriteria()) return
        if (DynamicFilterRules.mainEditIntroducesDuplicate(before, after, config.effectiveNormalFilters())) {
            showMainDuplicateDialog = true
        } else onCommitNumber(field, raw)
    }



    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "RIDE FILTERS",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = rideBossFilterAccent(),
            letterSpacing = 0.6.sp
        )
        Text(
            text = "Choose the ride rules that suit you.",
            fontSize = 11.sp,
            color = rideBossFilterSecondaryText()
        )

        if (config.isFastestModeEnabled) {
            Surface(
                color = Slate100,
                shape = RoundedCornerShape(9.dp)
            ) {
                Text(
                    text = "Quick Random Mode ON • pickup-only mode is active",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        RideFilterSettingsCard(
            badge = "FILTER 1",
            title = "Main Filter",
            helper = "Primary ride rules",
            enabled = config.isMainFilterEnabled,
            onEnabledChange = { onSetToggle(DirectFilterToggle.MAIN, it) },
            minFare = mainMinFare,
            onMinFareChange = { mainMinFare = it; mainFareEdited = true },
            onMinFareCommit = { commitMain(DirectNumericField.MAIN_FARE, mainMinFare) },
            maxPickup = mainMaxPickup,
            onMaxPickupChange = { mainMaxPickup = it; mainPickupEdited = true },
            onMaxPickupCommit = { commitMain(DirectNumericField.MAIN_PICKUP, mainMaxPickup) },
            maxDrop = mainMaxDrop,
            onMaxDropChange = { mainMaxDrop = it; mainDropEdited = true },
            onMaxDropCommit = { commitMain(DirectNumericField.MAIN_DROP, mainMaxDrop) },
            tagPrefix = "home_main"
        )

        DynamicFilterSection(
            title = "Multiple Ride Filters",
            helper = "Additional independent normal fare/pickup/drop choices.",
            extra = false,
            rules = config.effectiveNormalFilters(),
            peerRules = listOf(
                DynamicFilterRule(
                    id = "main-filter",
                    enabled = config.isMainFilterEnabled,
                    minimumRupees = config.fareFilterConfig.minFareRupees,
                    maxPickupKm = config.distanceFilterConfig.maxPickupDistanceKm,
                    maxDropKm = config.distanceFilterConfig.maxDropDistanceKm
                )
            ),
            onPersistRules = { updated, message, before ->
                onPersistDynamic(false, updated, message, before)
            },
            onValidationError = onValidationError,
            actionSnackbarHost = actionSnackbarHost,
            masterEnabled = config.multipleFiltersMasterEnabled,
            onMasterEnabledChange = { enabled ->
                onSetToggle(DirectFilterToggle.MULTIPLE_MASTER, enabled)
            },
            modifier = Modifier.testTag("home_multiple_ride_filters")
        )

        HomeRideControlFeatures(
            config = config,
            onSetAdminFlexEnabled = onSetAdminFlexEnabled,
            onSaveAdminFlex = onSaveAdminFlex,
            onSetPickupGuardEnabled = onSetPickupGuardEnabled,
            onSavePickupGuardMax = onSavePickupGuardMax,
            onSetAdminPickupRejectEnabled = onSetAdminPickupRejectEnabled,
            onSaveAdminPickupBlockedLocations = onSaveAdminPickupBlockedLocations,
            onValidationError = onValidationError,
            modifier = Modifier.testTag("home_ride_control_features")
        )

        if (!config.isMainFilterEnabled &&
            config.effectiveNormalFilters().none { it.enabled } &&
            config.extraAmountFilters.none { it.enabled }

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

    }
    if (showMainDuplicateDialog) {
        AlertDialog(
            onDismissRequest = { showMainDuplicateDialog = false },
            title = { Text(DynamicFilterRules.DUPLICATE_DIALOG_TITLE) },
            text = {
                Text("Main Filter has the same Min Fare, Max Pickup and Max Drop as an existing Normal Filter.")
            },
            confirmButton = {
                Button(onClick = { showMainDuplicateDialog = false }) { Text("OK") }
            }
        )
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
                        color = MaterialTheme.colorScheme.onSurface,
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
                    color = MaterialTheme.colorScheme.primary,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                StatMetricTile(
                    label = "Skipped",
                    value = "$skipped",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val tileBackground = when (label) {
        "Accepted" -> rideBossSoftSurface(RideSoftMint, RideSoftMintDark)
        "Filtered" -> rideBossSoftSurface(RideSoftRose, RideSoftRoseDark)
        "Not Confirmed" -> rideBossSoftSurface(RideSoftAmber, RideSoftAmberDark)
        "Skipped" -> rideBossSoftSurface(RideSoftBlue, RideSoftBlueDark)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val metricTextColor = if (rideBossIsDarkTheme()) {
        when (label) {
            "Accepted" -> Color(0xFFA3F0BE)
            "Filtered" -> Color(0xFFFFA4AC)
            "Not Confirmed" -> Color(0xFFFFCE7A)
            "Skipped" -> Color(0xFF98D4FF)
            else -> MaterialTheme.colorScheme.onSurface
        }
    } else color
    Surface(
        modifier = modifier,
        color = tileBackground,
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
                color = metricTextColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        tint = MaterialTheme.colorScheme.primary,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                tint = MaterialTheme.colorScheme.primary,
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
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
