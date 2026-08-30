package com.example.ui.screens.welcome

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MembershipPlan
import com.example.ui.components.FeatureCard
import com.example.ui.components.PlanCard
import com.example.ui.components.RideBossLogo
import com.example.ui.theme.*

// Production flag: Set to false to hide the preview notice in production releases
private const val SHOW_PREVIEW_NOTICE = true

@Composable
fun WelcomeScreen(
    plans: List<MembershipPlan>,
    onContinueWithGoogle: () -> Unit,
    onSelectPlanBeforeLogin: (MembershipPlan) -> Unit,
    onContactClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSignInPromptDialog by remember { mutableStateOf(false) }
    var selectedPendingPlan by remember { mutableStateOf<MembershipPlan?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(NaturalCanvas)
            .testTag("welcome_screen"),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Hero / Header Banner with Ride Boss Branding and Google Sign-In
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
                colors = CardDefaults.cardColors(containerColor = PrimaryForestDark),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    RideBossLogo(sizeDp = 76, showText = false)

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Ride Boss",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Smart Ride Preferences. Your Rules.",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ForestSubtle,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Set your pickup & drop limits, protect unwanted locations, and filter incoming ride offers effortlessly.",
                        fontSize = 13.5.sp,
                        color = ForestSubtle.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    // Primary Google Sign-In Button (Large & High Contrast)
                    Button(
                        onClick = onContinueWithGoogle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("welcome_google_signin_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = NaturalTextPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "Google Sign In",
                            tint = PrimaryForest,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Continue with Google",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = NaturalTextPrimary
                        )
                    }
                }
            }
        }

        // Optional Preview Notice Banner (Toggleable for testing / production)
        if (SHOW_PREVIEW_NOTICE) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = NaturalSageMuted),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                        width = 1.dp
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Campaign,
                            contentDescription = "Announcement",
                            tint = PrimaryForest,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Phase 1 Preview Release",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = NaturalTextPrimary
                            )
                            Text(
                                text = "Configure custom distance rules and preferred area groups. Ready for Phase 2 background automation.",
                                fontSize = 12.sp,
                                color = Slate600,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        // 3. Main Features Section (Light Sage Surfaces with High Contrast)
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Main Features",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NaturalTextPrimary
                )

                FeatureCard(
                    title = "Smart Ride Filters",
                    description = "Configure custom minimum and maximum pickup distance, drop distance, and fare amount rules.",
                    icon = Icons.Default.Tune,
                    iconColor = PrimaryForest
                )

                FeatureCard(
                    title = "GO TO / Home Areas",
                    description = "Create preferred destination groups like Home, Airport, or Station with custom distance limits.",
                    icon = Icons.Default.LocationOn,
                    iconColor = PrimaryForestDark
                )

                FeatureCard(
                    title = "NO GO / Danger Areas",
                    description = "Mark areas where you want Ride Boss to reject, skip, or ignore requests automatically.",
                    icon = Icons.Default.Warning,
                    iconColor = CrimsonRed
                )

                FeatureCard(
                    title = "Fast Rule Processing",
                    description = "Evaluates user-configured rules locally and deterministically with zero external cloud latency.",
                    icon = Icons.Default.Bolt,
                    iconColor = ForestAccent
                )

                FeatureCard(
                    title = "Ride History & Summary",
                    description = "Keep track of detected ride decisions, acceptance rates, and weekly earnings after real integration.",
                    icon = Icons.Default.History,
                    iconColor = PrimaryForest
                )
            }
        }

        // 4. How It Works Section
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                    width = 1.dp
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "How It Works",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = NaturalTextPrimary
                    )

                    HowItWorksStep(
                        stepNumber = "1",
                        title = "Sign In",
                        description = "Continue with Google."
                    )

                    HowItWorksStep(
                        stepNumber = "2",
                        title = "Choose a Plan",
                        description = "Select 3, 15, or 30 Days Access."
                    )

                    HowItWorksStep(
                        stepNumber = "3",
                        title = "Pay",
                        description = "Complete payment using PhonePe / UPI."
                    )

                    HowItWorksStep(
                        stepNumber = "4",
                        title = "Activate Ride Boss",
                        description = "After secure payment verification, membership becomes Active and protected Ride Boss features unlock."
                    )

                    Surface(
                        color = NaturalSageMuted,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, NaturalSageBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Locked Notice",
                                tint = PrimaryForest,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Ride Boss remains locked until your membership is Active.",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NaturalTextPrimary,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }
        }

        // 5. Membership Plans Section (Show Before Login)
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Membership Plans",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NaturalTextPrimary
                )
                Text(
                    text = "Choose the right access pass for your daily driving schedule:",
                    fontSize = 13.5.sp,
                    color = Slate600
                )
            }
        }

        items(plans, key = { it.id }) { plan ->
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                PlanCard(
                    plan = plan,
                    onSelectPlan = {
                        selectedPendingPlan = it
                        showSignInPromptDialog = true
                        onSelectPlanBeforeLogin(it)
                    }
                )
            }
        }

        // 6. Payment Information Section
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                    width = 1.dp
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CreditCard,
                            contentDescription = "Payment Information",
                            tint = PrimaryForest,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Payment Information",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = NaturalTextPrimary
                        )
                    }

                    Text(
                        text = "Membership access passes are paid via PhonePe and all standard UPI apps (Google Pay, Paytm, BHIM). Once payment is received and confirmed, membership is activated for your device.",
                        fontSize = 13.5.sp,
                        color = Slate600,
                        lineHeight = 19.sp
                    )

                    Surface(
                        color = NaturalSageMuted,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, NaturalSageBorder)
                    ) {
                        Text(
                            text = "Supported: UPI Intent • PhonePe • GPay • UPI ID: BHARATPE2U0J0T1J8G45363@unitype",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NaturalTextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // 7. Contact Ride Boss / Community Section
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
                    width = 1.dp
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .padding(18.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ForestSubtle),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SupportAgent,
                                contentDescription = "Support",
                                tint = PrimaryForest,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Contact Ride Boss",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = NaturalTextPrimary
                            )
                            Text(
                                text = "Telegram community & driver support",
                                fontSize = 13.sp,
                                color = Slate600
                            )
                        }
                    }

                    Button(
                        onClick = onContactClick,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Text(
                            text = "Contact",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Bottom Footer Call to Action
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = onContinueWithGoogle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Continue with Google",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Ride Boss v1.0 • Native Android Foundation",
                    fontSize = 11.5.sp,
                    color = Slate500
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Google Sign-In Requirement Prompt Dialog
    if (showSignInPromptDialog) {
        AlertDialog(
            onDismissRequest = { showSignInPromptDialog = false },
            title = {
                Text(
                    text = "Sign in Required",
                    fontWeight = FontWeight.Bold,
                    color = NaturalTextPrimary,
                    fontSize = 18.sp
                )
            },
            text = {
                Text(
                    text = "Sign in with your Google account to proceed with the ${selectedPendingPlan?.name ?: "selected"} plan.",
                    color = Slate600,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignInPromptDialog = false
                        onContinueWithGoogle()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryForest),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Continue with Google", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showSignInPromptDialog = false },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancel", color = Slate600)
                }
            },
            containerColor = Color.White,
            shape = RoundedCornerShape(18.dp)
        )
    }
}

@Composable
private fun HowItWorksStep(
    stepNumber: String,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(PrimaryForest),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stepNumber,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$stepNumber. $title",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = NaturalTextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 13.5.sp,
                color = Slate600,
                lineHeight = 19.sp
            )
        }
    }
}
