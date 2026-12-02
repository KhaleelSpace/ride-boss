package com.example.ui.screens.membership

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MembershipPlan
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.network.model.FreeTrialStatusDto
import com.example.ui.components.PlanCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.ForestSubtle
import com.example.ui.theme.NaturalSageContainer
import com.example.ui.theme.NaturalTextPrimary
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.Slate600
import com.example.util.IndiaDateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun MembershipScreen(
    user: UserProfile?,
    plans: List<MembershipPlan>,
    freeTrialStatus: FreeTrialStatusDto?,
    freeTrialLoading: Boolean,
    freeTrialStarting: Boolean,
    freeTrialSyncedElapsedRealtime: Long?,
    onRefreshFreeTrial: () -> Unit,
    onStartFreeTrial: () -> Unit,
    onSelectPlan: (MembershipPlan) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = user?.membershipStatus == MembershipStatus.ACTIVE
    val isAdmin = user?.isAdminAccount() == true
    val hasActiveAccess = isAdmin || isActive
    var showTrialConfirmation by remember { mutableStateOf(false) }
    var trustedTrialRemaining by remember(
        freeTrialStatus?.remainingSeconds,
        freeTrialSyncedElapsedRealtime
    ) {
        mutableLongStateOf(freeTrialStatus?.remainingSeconds ?: 0L)
    }

    LaunchedEffect(Unit) {
        onRefreshFreeTrial()
    }

    LaunchedEffect(
        freeTrialStatus?.active,
        freeTrialStatus?.remainingSeconds,
        freeTrialSyncedElapsedRealtime
    ) {
        val status = freeTrialStatus
        val anchor = freeTrialSyncedElapsedRealtime
        if (status?.active == true && anchor != null) {
            while (true) {
                val elapsedSeconds =
                    ((SystemClock.elapsedRealtime() - anchor).coerceAtLeast(0L)) / 1000L
                trustedTrialRemaining =
                    (status.remainingSeconds - elapsedSeconds).coerceAtLeast(0L)
                if (trustedTrialRemaining <= 0L) break
                delay(1_000L)
            }
        } else {
            trustedTrialRemaining = status?.remainingSeconds ?: 0L
        }
    }

    if (showTrialConfirmation) {
        AlertDialog(
            onDismissRequest = {
                if (!freeTrialStarting) showTrialConfirmation = false
            },
            title = {
                Text(
                    text = "Start your 1-Day Free Trial?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Get full Ride Boss access for the next 24 hours.")
                    Text(
                        "No payment required. One free trial per eligible account/device.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTrialConfirmation = false },
                    enabled = !freeTrialStarting
                ) {
                    Text("CANCEL")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTrialConfirmation = false
                        onStartFreeTrial()
                    },
                    enabled = !freeTrialStarting
                ) {
                    Text("START FREE TRIAL")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
            .testTag("membership_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = NaturalTextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "My Membership",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("membership_current_status_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (hasActiveAccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Current Status",
                        fontSize = 11.sp,
                        color = if (hasActiveAccess) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val statusFontSize = when {
                            maxWidth < 270.dp -> 12.5.sp
                            maxWidth < 310.dp -> 14.sp
                            else -> 16.sp
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when {
                                    isAdmin -> "ADMIN ACCESS ACTIVE"
                                    isActive -> "ACTIVE MEMBERSHIP"
                                    else -> "MEMBERSHIP INACTIVE"
                                },
                                fontSize = statusFontSize,
                                fontWeight = FontWeight.Black,
                                color = if (hasActiveAccess) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                softWrap = false
                            )

                            if (user != null) {
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusBadge(
                                    accountStatus = user.accountStatus,
                                    membershipStatus = user.membershipStatus,
                                    isLifetimeFree = user.isLifetimeFree,
                                    adminRole = user.adminRole,
                                    compact = true
                                )
                            }
                        }
                    }

                    if (hasActiveAccess && user != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f).copy(alpha = 0.3f),
                            thickness = 1.dp
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = if (isAdmin) "Access Type" else "Active Plan",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                )
                                Text(
                                    text = when {
                                        isAdmin -> "Ride Boss Admin"
                                        user.isLifetimeFree -> user.currentPlanName ?: "Free User"
                                        else -> user.currentPlanName ?: "Membership Plan"
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("membership_active_plan_value"),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Remaining",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                )
                                Text(
                                    text = when {
                                        isAdmin || user.isLifetimeFree -> "No Expiry"
                                        user.membershipSource.equals("FREE_TRIAL", ignoreCase = true) &&
                                            freeTrialStatus?.active == true ->
                                            formatTrialRemaining(trustedTrialRemaining)
                                        else -> "${user.remainingDays} Days"
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("membership_remaining_value"),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Expires",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                )
                                val dateStr = if (isAdmin || user.isLifetimeFree) {
                                    "No Expiry"
                                } else {
                                    user.expiryDate?.let(IndiaDateTimeFormatter::formatEpochDate) ?: "N/A"
                                }
                                Text(
                                    text = dateStr,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("membership_expiry_value"),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Choose a membership plan below to unlock automated ride preferences and area filtering.",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }

        val showTrialCard =
            !isAdmin &&
                freeTrialStatus?.reasonCode != "ADMIN_ACCOUNT" &&
                freeTrialStatus?.reasonCode != "LIFETIME_FREE"

        if (!isAdmin && (showTrialCard || freeTrialLoading)) {
            item {
                FreeTrialCard(
                    status = freeTrialStatus,
                    isLoading = freeTrialLoading,
                    isStarting = freeTrialStarting,
                    trustedRemainingSeconds = trustedTrialRemaining,
                    onStart = { showTrialConfirmation = true }
                )
            }
        }

        if (!isAdmin) {
            item {
                Text(
                    text = if (isActive) "Extend or Renew Plan" else "Select a Membership Plan",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            items(plans, key = { it.id }) { plan ->
                PlanCard(
                    plan = plan,
                    onSelectPlan = onSelectPlan
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FreeTrialCard(
    status: FreeTrialStatusDto?,
    isLoading: Boolean,
    isStarting: Boolean,
    trustedRemainingSeconds: Long,
    onStart: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("free_trial_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = if (status?.active == true) "Free Trial Active" else "1 Day Free Trial",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black,
                        color = PrimaryForest
                    )
                    Text(
                        text = "24 hours full Ride Boss access",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "₹0",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = PrimaryForest
                )
            }

            when {
                isLoading && status == null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text("Checking Free Trial eligibility…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                status?.active == true -> {
                    Text(
                        text = formatTrialRemaining(trustedRemainingSeconds),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryForest
                    )
                    Text(
                        text = "Expires: ${formatTrialExpiry(status.expiresAt)}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                status?.eligible == true -> {
                    Text(
                        text = "No payment required. Start only when you are ready to use the next 24 hours.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("start_free_trial_button"),
                        enabled = !isStarting
                    ) {
                        if (isStarting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("START FREE TRIAL")
                    }
                }

                status?.claimed == true -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Free Trial Ended",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Choose a Paid Plan below",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    status.expiresAt?.let {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Expired on: ${formatTrialExpiry(it)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                status != null -> {
                    Text(
                        text = trialUnavailableMessage(status.reasonCode),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun formatTrialRemaining(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    return "${hours}h ${minutes}m remaining"
}

private fun formatTrialExpiry(raw: String?): String =
    IndiaDateTimeFormatter.formatIsoDateTime(raw)

private fun trialUnavailableMessage(reasonCode: String): String {
    return when (reasonCode) {
        "PREVIOUS_PAID_CUSTOMER" ->
            "Free Trial is available only to new customers who have never had a successful paid membership."
        "DEVICE_ALREADY_USED" ->
            "The one-time Free Trial has already been used on this device."
        "ACTIVE_MEMBERSHIP" ->
            "You already have active Ride Boss access. Paid plan renewal options remain available below."
        "DEVICE_NOT_AUTHORIZED" ->
            "This device is not currently authorized for Free Trial activation."
        "DEVICE_IDENTITY_REQUIRED" ->
            "A verified device identity is required before the Free Trial can start."
        else ->
            "Free Trial is not available for this account."
    }
}
