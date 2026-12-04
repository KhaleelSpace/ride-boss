package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.NaturalCanvas
import com.example.ui.theme.NaturalTextPrimary
import com.example.ui.theme.NaturalTextSecondary
import com.example.ui.theme.PrimaryForest
import com.example.ui.theme.RideAccentLavender
import com.example.ui.theme.RideAccentAmber
import com.example.ui.theme.RideAccentBlue
import com.example.ui.theme.RideHistorySkippedBlue
import com.example.ui.theme.RideSoftAmber
import com.example.ui.theme.RideSoftLavender
import com.example.ui.theme.RideSoftLavenderDark
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate800
import org.junit.Assert.assertTrue
import org.junit.Test

class RideBossThemeContrastTest {

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun contrast(foreground: Color, background: Color): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun lightThemeTextAndActionColorsMeetReadableContrast() {
        assertTrue(contrast(NaturalTextPrimary, NaturalCanvas) >= 7.0)
        assertTrue(contrast(NaturalTextSecondary, NaturalCanvas) >= 4.5)
        assertTrue(contrast(Color.White, PrimaryForest) >= 4.5)
        assertTrue(contrast(RideAccentLavender, RideSoftLavender) >= 4.5)
        assertTrue(contrast(RideAccentAmber, RideSoftAmber) >= 4.5)
        assertTrue(contrast(RideAccentBlue, RideHistorySkippedBlue) >= 4.5)
    }

    @Test
    fun darkThemeTextAndSectionAccentsMeetReadableContrast() {
        assertTrue(contrast(Color(0xFFF2F5F9), Slate800) >= 7.0)
        assertTrue(contrast(Color(0xFFC5D0DC), Slate700) >= 4.5)
        assertTrue(contrast(Color(0xFFD0C3FF), RideSoftLavenderDark) >= 4.5)
    }
}
