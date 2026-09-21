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
            colors = CardDefaults.cardColors(containerColor = PrimaryForest)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Driver Community & Support",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Need help setting up your pickup filters, adding area groups, or activating your membership? We are here to help.",
                    fontSize = 13.sp,
                    color = ForestSubtle,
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
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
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
                    title = "Telegram Community",
                    handle = "@RideBossOfficial",
                    icon = Icons.Default.Send,
                    iconColor = PrimaryForest,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "tg://resolve?domain=RideBossOfficial",
                            fallbackUri = "https://t.me/RideBossOfficial",
                            preferredPackages = listOf("org.telegram.messenger")
                        )
                    }
                )

                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

                ContactChannelRow(
                    title = "Telegram Direct Support",
                    handle = "Private chat with Ride Boss",
                    icon = Icons.Default.Forum,
                    iconColor = PrimaryForestDark,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "https://t.me/RideBossOfficial?direct",
                            fallbackUri = "https://t.me/RideBossOfficial?direct",
                            preferredPackages = listOf("org.telegram.messenger")
                        )
                    }
                )

                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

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

                HorizontalDivider(color = Slate200, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

                ContactChannelRow(
                    title = "WhatsApp Channel",
                    handle = "Ride Boss",
                    icon = Icons.Default.Forum,
                    iconColor = PrimaryForestDark,
                    onClick = {
                        openExternalLink(
                            context = context,
                            primaryUri = "https://whatsapp.com/channel/0029VbDqEzP6WaKvHqLKRo2M",
                            fallbackUri = "https://whatsapp.com/channel/0029VbDqEzP6WaKvHqLKRo2M",
                            preferredPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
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
                brush = androidx.compose.ui.graphics.SolidColor(NaturalSageBorder),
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
    }
}

@Composable
private fun ContactChannelRow(
    title: String,
    handle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = handle,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryForest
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
            color = NaturalTextPrimary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = answer,
            fontSize = 12.sp,
            color = Slate600,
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
