package com.example.ui.screens.contact

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.PrimaryForest

private val SupportGreen = Color(0xFF007C42)
private val TelegramBlue = Color(0xFF139BD4)
private val InstagramPink = Color(0xFFB62292)
private val YoutubeRed = Color(0xFFE92031)
private val FacebookBlue = Color(0xFF0866FF)
private const val TutorialVideoUrl = "https://www.youtube.com/shorts/PEt3C4bNvwk"

private data class ContactChannel(
    val title: String,
    val handle: String,
    val action: String,
    @DrawableRes val logo: Int,
    val brand: Color,
    val lightRow: Color,
    val darkRow: Color,
    val logoTint: Color,
    val logoBackground: Color,
    val preferredPackage: String,
    val appUri: String,
    val webUri: String,
    val tag: String,
    val instagramGradient: Boolean = false
)

private val officialChannels = listOf(
    ContactChannel("Telegram Support", "@RideBossHelp", "OPEN",
        R.drawable.ic_brand_telegram, SupportGreen, Color(0xFFE8F7EE), Color(0xFF1F382A),
        TelegramBlue, Color.White, "org.telegram.messenger",
        "tg://resolve?domain=RideBossHelp", "https://t.me/RideBossHelp", "telegram_support"),
    ContactChannel("Telegram Community", "@RideBossOfficial", "JOIN",
        R.drawable.ic_brand_telegram, Color(0xFF087CEC), Color(0xFFE8F4FF), Color(0xFF1D3546),
        TelegramBlue, Color.White, "org.telegram.messenger",
        "tg://resolve?domain=RideBossOfficial", "https://t.me/RideBossOfficial", "telegram_community"),
    ContactChannel("Instagram Community", "@RideBossOfficial", "OPEN",
        R.drawable.ic_brand_instagram, InstagramPink, Color(0xFFFFEAF4), Color(0xFF39283A),
        Color.White, InstagramPink, "com.instagram.android",
        "instagram://user?username=RideBossOfficial", "https://www.instagram.com/RideBossOfficial/", "instagram",
        instagramGradient = true),
    ContactChannel("YouTube Channel", "@RideBossOfficial", "SUBSCRIBE",
        R.drawable.ic_brand_youtube, YoutubeRed, Color(0xFFFFEBED), Color(0xFF38282C),
        YoutubeRed, Color(0xFFFFE1E7), "com.google.android.youtube",
        "https://www.youtube.com/@RideBossOfficial", "https://www.youtube.com/@RideBossOfficial", "youtube"),
    ContactChannel("Facebook Page", "@RideBossOfficial", "VISIT",
        R.drawable.ic_brand_facebook, FacebookBlue, Color(0xFFE7F1FF), Color(0xFF1B3349),
        Color.White, FacebookBlue, "com.facebook.katana",
        "https://www.facebook.com/RideBossOfficial", "https://www.facebook.com/RideBossOfficial", "facebook")
)

@Composable
fun ContactScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val textColor = MaterialTheme.colorScheme.onSurface
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("contact_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(Modifier.width(5.dp))
            Text("Contact Ride Boss", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground)
        }

        Card(
            modifier = Modifier.fillMaxWidth().testTag("contact_support_hero"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = SupportGreen)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().background(
                    Brush.linearGradient(listOf(Color(0xFF00653B), SupportGreen, Color(0xFF35C956)))
                ).padding(17.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Driver Community & Support", fontWeight = FontWeight.Bold,
                        fontSize = 18.sp, lineHeight = 22.sp, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text("Need help setting up pickup filters, area groups, or your membership? We are here to help.",
                        fontSize = 12.sp, lineHeight = 17.sp, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    Text("Get Help  •  Learn Tips  •  Join Community",
                        fontSize = 10.sp, lineHeight = 14.sp, color = Color(0xFFE4FFEE))
                }
                Box(
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                        .background(Color.White.copy(alpha = 0.17f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Forum, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().testTag("contact_tutorial_card"),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, YoutubeRed.copy(alpha = 0.36f)),
            colors = CardDefaults.cardColors(
                containerColor = if (dark) Color(0xFF36262B) else Color(0xFFFFF0F4)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.size(41.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (dark) Color(0xFF57383E) else Color(0xFFFFDCE4)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(painterResource(R.drawable.ic_brand_youtube), contentDescription = "YouTube",
                        modifier = Modifier.size(28.dp), colorFilter = ColorFilter.tint(YoutubeRed))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("TUTORIAL VIDEO", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = if (dark) Color(0xFFFFA5AC) else YoutubeRed)
                    Text("Watch Tutorial Video", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        lineHeight = 16.sp, maxLines = 2, color = textColor)
                    Text("Quick Ride Boss setup guide", fontSize = 10.sp,
                        lineHeight = 13.sp, maxLines = 2, color = secondaryColor)
                }
                Button(
                    onClick = {
                        openExternalLink(context, TutorialVideoUrl, TutorialVideoUrl,
                            listOf("com.google.android.youtube"))
                    },
                    modifier = Modifier.heightIn(min = 44.dp).testTag("tutorial_watch"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = YoutubeRed),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(15.dp))
                    Text("WATCH", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().testTag("contact_official_channels"),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Official Channels", fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    color = textColor)
                Text("Updates, tips and support from our official channels.",
                    fontSize = 11.sp, lineHeight = 15.sp, color = secondaryColor)
                officialChannels.forEach { channel ->
                    OfficialChannelRow(channel, dark) {
                        openExternalLink(context, channel.appUri, channel.webUri,
                            listOf(channel.preferredPackage))
                    }
                }
            }
        }

        // Keep the existing FAQ content, with theme-aware colors.
        Card(
            modifier = Modifier.fillMaxWidth().testTag("contact_faq"),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Frequently Asked Questions", fontSize = 15.sp,
                    fontWeight = FontWeight.Bold, color = textColor)
                Spacer(Modifier.height(12.dp))
                FaqItem("How are ride rules evaluated?",
                    "Ride Boss uses a local rule prioritization engine: NO GO areas are checked first, followed by platform filters, distance limits, and GO TO preferred areas.")
                FaqItem("Why does Ride Boss require an active membership?",
                    "Active membership unlocks high-speed automated rule evaluation and background driver features.")
                FaqItem("How do I renew my plan?",
                    "Go to 'My Membership' in the More menu or select a plan on the Home screen to renew using UPI.")
            }
        }
    }
}

@Composable
private fun OfficialChannelRow(channel: ContactChannel, dark: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (dark) channel.darkRow else channel.lightRow)
            .padding(horizontal = 9.dp, vertical = 8.dp)
            .heightIn(min = 54.dp).testTag("contact_channel_" + channel.tag),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val iconBrush = if (channel.instagramGradient) {
            Brush.linearGradient(listOf(Color(0xFFFFAF42), Color(0xFFF52E62), Color(0xFF802EE6)))
        } else Brush.linearGradient(listOf(channel.logoBackground, channel.logoBackground))
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(iconBrush),
            contentAlignment = Alignment.Center
        ) {
            Image(painterResource(channel.logo), contentDescription = channel.title + " logo",
                colorFilter = ColorFilter.tint(channel.logoTint),
                modifier = Modifier.size(27.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(channel.title, fontSize = 12.sp, lineHeight = 15.sp,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(channel.handle, fontSize = 10.sp, lineHeight = 13.sp,
                color = if (dark) Color(0xFFADE5BC) else PrimaryForest,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = onClick, modifier = Modifier.heightIn(min = 44.dp)
                .testTag("contact_action_" + channel.tag),
            shape = RoundedCornerShape(11.dp),
            colors = ButtonDefaults.buttonColors(containerColor = channel.brand),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(channel.action, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                color = Color.White, maxLines = 1)
        }
    }
}

@Composable
private fun FaqItem(question: String, answer: String) {
    Column(modifier = Modifier.padding(vertical = 7.dp)) {
        Text(question, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(3.dp))
        Text(answer, fontSize = 12.sp, lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Try the installed app, then an Android resolver, then the official web address. */
private fun openExternalLink(
    context: Context,
    primaryUri: String,
    fallbackUri: String,
    preferredPackages: List<String> = emptyList()
) {
    preferredPackages.forEach { packageName ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(primaryUri))
                .setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
            // Try another app, then the normal resolver.
        }
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(primaryUri))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUri))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
