package com.example.ui.screens.contact

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Send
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

@Composable
fun ContactScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("contact_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // App Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Contact Ride Boss",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Support Banner Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Driver Community & Support",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Need help setting up your pickup filters, adding area groups, or activating your membership? We are here to help.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                    lineHeight = 18.sp
                )
            }
        }

        // Official Channels
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Official Channels",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))

                ContactChannelRow(
                    title = "TELEGRAM SUPPORT",
                    handle = "@RideBossHelp",
                    icon = Icons.Default.Forum,
                    iconColor = PrimaryForest,
                    featured = true,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "tg://resolve?domain=RideBossHelp",
                            fallbackUri = "https://t.me/RideBossHelp",
                            preferredPackages = listOf("org.telegram.messenger")
                        )
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

                ContactChannelRow(
                    title = "Telegram Community",
                    handle = "@RideBossOfficial",
                    icon = Icons.Default.Send,
                    iconColor = PrimaryForestDark,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "tg://resolve?domain=RideBossOfficial",
                            fallbackUri = "https://t.me/RideBossOfficial",
                            preferredPackages = listOf("org.telegram.messenger")
                        )
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

                ContactChannelRow(
                    title = "Instagram Community",
                    handle = "@RideBossOfficial",
                    icon = Icons.Default.Forum,
                    iconColor = ForestAccent,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "instagram://user?username=RideBossOfficial",
                            fallbackUri = "https://www.instagram.com/RideBossOfficial/",
                            preferredPackages = listOf("com.instagram.android")
                        )
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

                ContactChannelRow(
                    title = "YouTube Channel",
                    handle = "@RideBossOfficial",
                    icon = Icons.Default.Send,
                    iconColor = PrimaryForestDark,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "https://www.youtube.com/@RideBossOfficial",
                            fallbackUri = "https://www.youtube.com/@RideBossOfficial",
                            preferredPackages = listOf("com.google.android.youtube")
                        )
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

                ContactChannelRow(
                    title = "Facebook Page",
                    handle = "@RideBossOfficial",
                    icon = Icons.Default.Forum,
                    iconColor = ForestAccent,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "https://www.facebook.com/RideBossOfficial",
                            fallbackUri = "https://www.facebook.com/RideBossOfficial",
                            preferredPackages = listOf("com.facebook.katana")
                        )
                    }
                )

            }
        }

        // Frequently Asked Questions
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant),
                width = 1.dp
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Frequently Asked Questions",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))

                FaqItem(
                    question = "How are ride rules evaluated?",
                    answer = "Ride Boss uses a local rule prioritization engine: NO GO areas are checked first, followed by platform filters, distance limits, and GO TO preferred areas."
                )

                FaqItem(
                    question = "Why does Ride Boss require an active membership?",
                    answer = "Active membership unlocks high-speed automated rule evaluation and background driver features."
                )

                FaqItem(
                    question = "How do I renew my plan?",
                    answer = "Go to 'My Membership' in the More menu or select a plan on the Home screen to renew using UPI."
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun ContactChannelRow(
    title: String,
    handle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    onClick: () -> Unit,
    featured: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (featured) ForestSubtle.copy(alpha = 0.55f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(if (featured) 10.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (featured) 44.dp else 40.dp)
                .clip(CircleShape)
                .background(if (featured) iconColor else iconColor.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (featured) Color.White else iconColor,
                modifier = Modifier.size(if (featured) 22.dp else 20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (featured) PrimaryForestDark else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = handle,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun FaqItem(question: String, answer: String) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Text(
            text = question,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = answer,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 16.sp
        )
    }
}


private fun openExternalLink(
    context: Context,
    primaryUri: String,
    fallbackUri: String,
    preferredPackages: List<String> = emptyList()
) {
    preferredPackages.forEach { packageName ->
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(primaryUri))
                    .setPackage(packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        } catch (_: ActivityNotFoundException) {
            // Try the next installed app, then fall back to a normal link.
        }
    }

    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(primaryUri))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: ActivityNotFoundException) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUri))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
