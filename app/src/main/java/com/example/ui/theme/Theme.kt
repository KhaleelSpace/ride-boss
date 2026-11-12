package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = ForestSubtle,
    onPrimary = Slate900,
    primaryContainer = PrimaryForestDark,
    onPrimaryContainer = ForestSubtle,
    secondary = ForestAccent,
    onSecondary = Color.White,
    tertiary = AmberGoldLight,
    onTertiary = Slate900,
    background = Slate900,
    onBackground = NaturalCanvas,
    surface = Slate800,
    onSurface = NaturalCanvas,
    surfaceVariant = Slate700,
    onSurfaceVariant = Slate200,
    outline = Slate500
)

private val LightColorScheme = lightColorScheme(
    primary = PrimaryForest,
    onPrimary = Color.White,
    primaryContainer = NaturalSageContainer,
    onPrimaryContainer = PrimaryForestDark,
    secondary = ForestAccent,
    onSecondary = Color.White,
    secondaryContainer = NaturalSageMuted,
    onSecondaryContainer = NaturalTextPrimary,
    tertiary = AmberGoldDark,
    onTertiary = Color.White,
    background = NaturalCanvas,
    onBackground = NaturalTextPrimary,
    surface = Color.White,
    onSurface = NaturalTextPrimary,
    surfaceVariant = NaturalSageMuted,
    onSurfaceVariant = NaturalTextSecondary,
    outline = NaturalSageBorder
)


private val DarkFilterCard = RideSoftBlueDark
private val DarkFilterBorder = Color(0xFF76BCE9)
private val DarkSwitchTrack = Color(0xFF347749)

@Composable
fun rideBossFilterCardBackground(enabled: Boolean): Color = when {
    MaterialTheme.colorScheme.background == Slate900 && enabled -> DarkFilterCard
    enabled -> RideSoftBlue
    else -> MaterialTheme.colorScheme.surface
}

@Composable
fun rideBossFilterBorder(enabled: Boolean): Color = when {
    MaterialTheme.colorScheme.background == Slate900 && enabled -> DarkFilterBorder
    enabled -> RideAccentBlue
    else -> MaterialTheme.colorScheme.outline
}

@Composable
fun rideBossFilterAccent(): Color =
    if (MaterialTheme.colorScheme.background == Slate900) ForestSubtle else PrimaryForest

@Composable
fun rideBossFilterSecondaryText(): Color =
    if (MaterialTheme.colorScheme.background == Slate900) Slate200 else Slate600

@Composable
fun rideBossSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = if (MaterialTheme.colorScheme.background == Slate900) DarkSwitchTrack else PrimaryForest,
    checkedBorderColor = if (MaterialTheme.colorScheme.background == Slate900) DarkFilterBorder else PrimaryForest,
    uncheckedThumbColor = if (MaterialTheme.colorScheme.background == Slate900) Slate200 else Slate500,
    uncheckedTrackColor = if (MaterialTheme.colorScheme.background == Slate900) Slate700 else Slate200,
    uncheckedBorderColor = if (MaterialTheme.colorScheme.background == Slate900) Slate400 else Slate500
)

@Composable
fun RideBossTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Keep branded consistent colors for driver clarity
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
