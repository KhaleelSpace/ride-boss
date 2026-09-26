package com.example.ui.screens.membership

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MembershipPlan
import com.example.model.MembershipStatus
import com.example.model.UserProfile
import com.example.ui.components.PlanCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MembershipScreen(
    user: UserProfile?,
    plans: List<MembershipPlan>,
    onSelectPlan: (MembershipPlan) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = user?.membershipStatus == MembershipStatus.ACTIVE
    val isAdmin = !user?.adminRole.isNullOrBlank()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
            .testTag("membership_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top App Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = NaturalTextPrimary)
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

        // Current Membership Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isActive) PrimaryForest else NaturalSageContainer
                )
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Current Status",
                                fontSize = 12.sp,
                                color = if (isActive) ForestSubtle else Slate600
                            )
                            Text(
                                text = if (isActive) "ACTIVE MEMBERSHIP" else "MEMBERSHIP INACTIVE",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isActive) Color.White else NaturalTextPrimary
                            )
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

                    if (isActive && user != null) {
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = ForestSubtle.copy(alpha = 0.3f), thickness = 1.dp)
                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(text = "Active Plan", fontSize = 11.sp, color = ForestSubtle)
                                Text(
                                    text = when {
                                        isAdmin -> "Ride Boss Admin"
                                        user.isLifetimeFree -> user.currentPlanName ?: "Free User"
                                        else -> user.currentPlanName ?: "Membership Plan"
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Column {
                                Text(text = "Remaining", fontSize = 11.sp, color = ForestSubtle)
                                Text(
                                    text = if (user.isLifetimeFree) "No Expiry" else "${user.remainingDays} Days",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ForestSubtle
                                )
                            }
                            Column {
                                Text(text = "Expires On", fontSize = 11.sp, color = ForestSubtle)
                                val dateStr = if (user.isLifetimeFree) "No Expiry" else user.expiryDate?.let {
                                    SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(it))
                                } ?: "N/A"
                                Text(
                                    text = dateStr,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Choose a membership plan below to unlock automated ride preferences and area filtering.",
                            fontSize = 13.sp,
                            color = Slate600,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }

        // Section Title: Available Plans / Renewals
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

        item {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
