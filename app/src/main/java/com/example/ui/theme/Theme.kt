package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val DarkColorScheme = darkColorScheme(
    primary = ForestSubtleDark,
    onPrimary = Slate900,
    primaryContainer = Color(0xFF23452F),
    onPrimaryContainer = Color(0xFFD9F1DF),
    secondary = Color(0xFFD0C3FF),
    onSecondary = Color(0xFF302451),
    secondaryContainer = Color(0xFF3A3154),
    onSecondaryContainer = Color(0xFFEAE3FF),
    tertiary = AmberGoldLight,
    onTertiary = Color(0xFF3C2B08),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    background = Slate900,
    onBackground = Color(0xFFF2F5F9),
    surface = Slate800,
    onSurface = Color(0xFFF2F5F9),
    surfaceVariant = Slate700,
    onSurfaceVariant = Color(0xFFC5D0DC),
    outline = Color(0xFF718196),
    outlineVariant = Color(0xFF3C4C5B)
)

private val LightColorScheme = lightColorScheme(
    primary = PrimaryForest,
    onPrimary = Color.White,
    primaryContainer = ForestSubtle,
    onPrimaryContainer = PrimaryForestDark,
    secondary = RideAccentLavender,
    onSecondary = Color.White,
    secondaryContainer = RideSoftLavender,
    onSecondaryContainer = Color(0xFF332650),
    tertiary = AmberGoldDark,
    onTertiary = Color.White,
    error = CrimsonRed,
    onError = Color.White,
    background = NaturalCanvas,
    onBackground = NaturalTextPrimary,
    surface = Color.White,
    onSurface = NaturalTextPrimary,
    surfaceVariant = NaturalSageMuted,
    onSurfaceVariant = NaturalTextSecondary,
    outline = Color(0xFFB8C4D2),
    outlineVariant = Color(0xFFD8E5DC)
)

private val RideBossShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(15.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val DarkFilterCard = RideSoftLavenderDark
private val DarkFilterBorder = Color(0xFF8D7AC8)
private val DarkSwitchTrack = Color(0xFF347749)

@Composable
fun rideBossFilterCardBackground(enabled: Boolean): Color = when {
    MaterialTheme.colorScheme.background == Slate900 && enabled -> DarkFilterCard
    enabled -> RideSoftLavender
    else -> MaterialTheme.colorScheme.surface
}

@Composable
fun rideBossFilterBorder(enabled: Boolean): Color = when {
    MaterialTheme.colorScheme.background == Slate900 && enabled -> DarkFilterBorder
    enabled -> Color(0xFFC8B8F0)
    else -> MaterialTheme.colorScheme.outline
}

@Composable
fun rideBossFilterAccent(): Color =
    if (MaterialTheme.colorScheme.background == Slate900) Color(0xFFD0C3FF) else RideAccentLavender

@Composable
fun rideBossFilterSecondaryText(): Color = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun rideBossSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = if (MaterialTheme.colorScheme.background == Slate900) DarkSwitchTrack else PrimaryForest,
    checkedBorderColor = if (MaterialTheme.colorScheme.background == Slate900) DarkFilterBorder else PrimaryForest,
    uncheckedThumbColor = if (MaterialTheme.colorScheme.background == Slate900) Slate200 else Slate500,
    uncheckedTrackColor = if (MaterialTheme.colorScheme.background == Slate900) Slate700 else Slate200,
    uncheckedBorderColor = if (MaterialTheme.colorScheme.background == Slate900) Slate400 else Slate500
)

/** Uses the active app palette so LIGHT/DARK overrides stay consistent with text accents. */
@Composable
fun rideBossIsDarkTheme(): Boolean =
    MaterialTheme.colorScheme.background == Slate900

@Composable
fun RideBossTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = RideBossShapes,
        content = content
    )
}
