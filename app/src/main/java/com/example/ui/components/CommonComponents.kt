package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.DirectSaveText
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AccountStatus
import com.example.model.MembershipPlan
import com.example.model.MembershipStatus
import com.example.ui.theme.rideBossOutlinedTextFieldColors
import com.example.ui.theme.*


/**
 * Compact branded header used by the six primary Preview B screens. It always
 * renders the original Ride Boss artwork; the optional trailing slot is reserved
 * for real screen actions such as account status, export, or Back.
 */
@Composable
fun RideBossBrandHeader(
    modifier: Modifier = Modifier,
    logoTestTag: String = "ride_boss_brand_logo",
    onLogoClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color.White)
                .border(1.dp, NaturalSageBorder, RoundedCornerShape(11.dp))
                .then(if (onLogoClick != null) Modifier.clickable(onClick = onLogoClick) else Modifier)
                .testTag(logoTestTag),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ride_boss_selected_icon),
                contentDescription = "Ride Boss logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(38.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Ride Boss",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1
            )
            Text(
                text = "DRIVER APP",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        trailing?.invoke()
    }
}

enum class SectionHeaderStyle {
    PILL,
    ICON_TILE,
    ACCENT_BAR,
    MINIMAL
}

@Composable
fun SectionHeader(
    title: String,
    helperText: String? = null,
    eyebrow: String,
    icon: ImageVector,
    style: SectionHeaderStyle,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    val helper = helperText?.takeIf { it.isNotBlank() }

    when (style) {
        SectionHeaderStyle.PILL -> {
            Column(
                modifier = modifier.fillMaxWidth(),
                horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = eyebrow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

                if (centered) {
                    Text(
                        text = title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    helper?.let {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = it,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    trailing?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        it()
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            helper?.let {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = it,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                        trailing?.let {
                            Spacer(modifier = Modifier.width(8.dp))
                            it()
                        }
                    }
                }
            }
        }

        SectionHeaderStyle.ICON_TILE -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            rideBossSoftSurface(
                                Color(0xFFE2F0E5),
                                Color(0xFF294635)
                            )
                        )
                        .border(
                            1.dp,
                            rideBossSoftSurface(Color(0xFFC7DDCC), Color(0xFF4A6D55)),
                            RoundedCornerShape(15.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = rideBossSoftSurface(PrimaryForestDark, Color(0xFFB9EBC6)),
                        modifier = Modifier.size(23.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = eyebrow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = rideBossSoftSurface(PrimaryForest, Color(0xFFA8DAB5))
                    )
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    helper?.let {
                        Text(
                            text = it,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
                trailing?.let {
                    Spacer(modifier = Modifier.width(8.dp))
                    it()
                }
            }
        }

        SectionHeaderStyle.ACCENT_BAR -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(if (helper == null) 38.dp else 50.dp)
                        .clip(RoundedCornerShape(50))
                        .background(PrimaryForest)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = eyebrow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryForest
                    )
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    helper?.let {
                        Text(
                            text = it,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
                trailing?.let {
                    Spacer(modifier = Modifier.width(8.dp))
                    it()
                }
            }
        }

        SectionHeaderStyle.MINIMAL -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = PrimaryForest,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        color = NaturalSageContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = eyebrow,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    helper?.let {
                        Text(
                            text = it,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
                trailing?.let {
                    Spacer(modifier = Modifier.width(8.dp))
                    it()
                }
            }
        }
    }
}

@Composable
fun RideBossLogo(
    modifier: Modifier = Modifier,
    sizeDp: Int = 72,
    showText: Boolean = true
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(sizeDp.dp / 3))
                .background(Color.White)
                .border(1.dp, NaturalSageBorder, RoundedCornerShape(sizeDp.dp / 3)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ride_boss_selected_icon),
                contentDescription = "Ride Boss Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size((sizeDp * 0.90f).dp)
            )
        }
        if (showText) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Ride Boss",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Smart Ride Preferences. Your Rules.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun PlanCard(
    plan: MembershipPlan,
    isSelected: Boolean = false,
    onSelectPlan: (MembershipPlan) -> Unit,
    modifier: Modifier = Modifier
) {
    val isHighlighted = isSelected || plan.isPopular

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("plan_card_${plan.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) ForestSubtle.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 2.dp else 1.dp),
        border = if (isSelected) {
            CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(PrimaryForest), width = 2.dp)
        } else if (plan.isPopular) {
            CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ForestAccent), width = 1.5.dp)
        } else {
            CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant), width = 1.dp)
        }
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = PrimaryForest,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = plan.name,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                if (plan.isPopular) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text(
                            text = "POPULAR",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "₹${plan.priceInRupees}",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    color = PrimaryForest
                )
                Text(
                    text = " / ${plan.durationDays} ${if (plan.durationDays == 1) "Day" else "Days"}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 5.dp, start = 4.dp)
                )
            }

            if (plan.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = plan.description,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = { onSelectPlan(plan) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .testTag("select_plan_btn_${plan.id}"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (isSelected) "Selected Plan" else "Select Plan",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
fun DriverSafetyBanner(
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
            width = 1.dp
        )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = "Driver Safety",
                tint = PrimaryForest,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Set your Ride Boss preferences before starting your trip. Do not change settings while driving.",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
fun StatusBadge(
    accountStatus: AccountStatus,
    membershipStatus: MembershipStatus,
    isLifetimeFree: Boolean = false,
    adminRole: String? = null,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val normalizedAdminRole = adminRole?.trim()?.uppercase()
    val isAdmin = normalizedAdminRole == "SUPER_ADMIN" || normalizedAdminRole == "ADMIN"
    val dark = MaterialTheme.colorScheme.background == Slate900
    val activeBg = rideBossSoftSurface(StatusActiveBg, RideSoftMintDark)
    val activeText = if (dark) Color(0xFFB7E9C5) else StatusActiveText
    val pendingBg = rideBossSoftSurface(StatusPendingBg, RideSoftAmberDark)
    val pendingText = if (dark) Color(0xFFFFD28A) else StatusPendingText
    val lockedBg = rideBossSoftSurface(StatusLockedBg, RideSoftRoseDark)
    val lockedText = if (dark) Color(0xFFFFB9B2) else StatusLockedText
    val (bgColor, textColor, label) = when {
        accountStatus == AccountStatus.LOCKED -> Triple(lockedBg, lockedText, "LOCKED")
        accountStatus == AccountStatus.DISABLED -> Triple(lockedBg, lockedText, "DISABLED")
        isAdmin -> Triple(activeBg, activeText, "ADMIN")
        isLifetimeFree -> Triple(activeBg, activeText, "FREE USER")
        accountStatus == AccountStatus.PAYMENT_PENDING || membershipStatus == MembershipStatus.PENDING_VERIFICATION ->
            Triple(pendingBg, pendingText, "PENDING")
        membershipStatus == MembershipStatus.ACTIVE -> Triple(activeBg, activeText, "ACTIVE")
        membershipStatus == MembershipStatus.EXPIRED || accountStatus == AccountStatus.EXPIRED ->
            Triple(lockedBg, lockedText, "INACTIVE")
        else -> Triple(lockedBg, lockedText, "INACTIVE")
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(50),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = if (compact) 10.sp else 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 3.dp else 4.dp
            ),
            maxLines = if (compact) 1 else Int.MAX_VALUE,
            softWrap = !compact
        )
    }
}

@Composable
fun FeatureCard(
    title: String,
    description: String,
    icon: ImageVector,
    iconColor: Color = PrimaryForest,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
            width = 1.dp
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp
                )
            }
        }
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    icon: ImageVector,
    buttonText: String? = null,
    onButtonClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Slate400,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )
        if (buttonText != null && onButtonClick != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onButtonClick,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("empty_state_action_btn"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest)
            ) {
                Text(
                    text = buttonText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}


@Composable
fun RideFilterSettingsCard(
    badge: String,
    title: String,
    helper: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    minFare: String,
    onMinFareChange: (String) -> Unit,
    onMinFareCommit: () -> Unit = {},
    maxPickup: String,
    onMaxPickupChange: (String) -> Unit,
    onMaxPickupCommit: () -> Unit = {},
    maxDrop: String,
    onMaxDropChange: (String) -> Unit,
    onMaxDropCommit: () -> Unit = {},
    minFarePlaceholder: String = "",
    maxPickupPlaceholder: String = "",
    maxDropPlaceholder: String = "",
    tagPrefix: String,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    pauseMessage: String = "FROZEN • Paused by the other filter family • Saved settings preserved",
    onActivate: (() -> Unit)? = null
) {
    val palette = rideBossMainFilterCardColors() // Dedicated 21st Deep Indigo, separate from 20 shared colors
    val secondaryText = palette.secondary
    Card(
        modifier = modifier.fillMaxWidth().alpha(if (paused) 0.55f else 1f),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = palette.background
        ),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(palette.border),
            width = if (enabled) 1.5.dp else 1.dp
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
                        color = palette.chip,
                        shape = RoundedCornerShape(7.dp)
                    ) {
                        Text(
                            text = badge,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.content,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.content
                    )
                    Text(
                        text = helper,
                        fontSize = 10.sp,
                        color = secondaryText
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (enabled) "ON" else "OFF",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) palette.content else secondaryText
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = onEnabledChange,
                        enabled = !paused,
                        colors = rideBossSwitchColors(),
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
                RideFilterNumberField(
                    value = minFare,
                    onValueChange = onMinFareChange,
                    onCommit = onMinFareCommit,
                    label = "Min Fare ₹",
                    placeholder = minFarePlaceholder,
                    testTag = "${tagPrefix}_min_fare",
                    enabled = !paused,
                    modifier = Modifier.weight(1f)
                )
                RideFilterNumberField(
                    value = maxPickup,
                    onValueChange = onMaxPickupChange,
                    onCommit = onMaxPickupCommit,
                    label = "Max Pickup",
                    placeholder = maxPickupPlaceholder,
                    testTag = "${tagPrefix}_max_pickup",
                    enabled = !paused,
                    modifier = Modifier.weight(1f)
                )
                RideFilterNumberField(
                    value = maxDrop,
                    onValueChange = onMaxDropChange,
                    onCommit = onMaxDropCommit,
                    label = "Max Drop",
                    placeholder = maxDropPlaceholder,
                    testTag = "${tagPrefix}_max_drop",
                    enabled = !paused,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (paused) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("${tagPrefix}_frozen_notice"),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = pauseMessage,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (onActivate != null) {
                    OutlinedButton(
                        onClick = onActivate,
                        modifier = Modifier.fillMaxWidth().testTag("${tagPrefix}_activate_family")
                    ) {
                        Text("Activate Standard Filters")
                    }
                }
            }
        }
    }
}

/** Only completed, nonempty decimal drafts may be auto-committed. */
internal fun isCompletedMainFilterNumberDraft(value: String): Boolean =
    value.isNotBlank() && !value.trim().endsWith(".") &&
        runCatching { DirectSaveText.safeNumber(value) }.getOrNull() != null

@Composable
private fun RideFilterNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit,
    label: String,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = ""
) {
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hadFocus by remember { mutableStateOf(false) }
    val currentValue = rememberUpdatedState(value)
    val currentOnCommit = rememberUpdatedState(onCommit)

    fun commitCompletedDraft() {
        if (enabled && isCompletedMainFilterNumberDraft(currentValue.value)) currentOnCommit.value()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && hadFocus) commitCompletedDraft()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (hadFocus) commitCompletedDraft()
        }
    }

    // Never save incomplete drafts such as "", "." or "0.".
    LaunchedEffect(value, hadFocus) {
        if (hadFocus && isCompletedMainFilterNumberDraft(value)) {
            delay(600)
            commitCompletedDraft()
        }
    }
    // A fixed label stays above the outlined box; no floating cutout or color bleed.
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        OutlinedTextField(
        enabled = enabled,
        value = value,
        onValueChange = { raw ->
            onValueChange(raw.filter { ch -> ch.isDigit() || ch == '.' })
        },
        placeholder = {
            if (placeholder.isNotBlank()) {
                Text(
                    text = placeholder,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                )
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        colors = rideBossOutlinedTextFieldColors(MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().onFocusChanged { state ->
            if (hadFocus && !state.isFocused) commitCompletedDraft()
            hadFocus = state.isFocused
        }.testTag(testTag)
        )
    }
}
