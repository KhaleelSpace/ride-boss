package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R

/**
 * Scenic shoreline backdrop shared by the main Ride Boss pages.
 *
 * Light mode shows the daylight sea at a soft, airy strength. Dark mode keeps the
 * same nature image but layers it over a deep blue-slate base with a dark veil.
 * Page cards remain their own opaque theme-aware surfaces, preserving readable
 * text, field contrast, and each card's approved color identity.
 */
@Composable
fun Modifier.rideBossColorfulPageBackground(): Modifier {
    val isDark = rideBossIsDarkTheme()
    val base = if (isDark) Color(0xFF101827) else Color(0xFFF4F8F6)
    val scenicImage = painterResource(id = R.drawable.ride_boss_ocean_background)
    val imageAlpha = if (isDark) 0.82f else 0.92f
    val themeVeil = if (isDark) Color(0x990A1728) else Color(0x24FFFFFF)

    return this
        .drawBehind { drawRect(base) }
        .paint(
            painter = scenicImage,
            contentScale = ContentScale.Crop,
            alpha = imageAlpha
        )
        .drawBehind { drawRect(themeVeil) }
}
