package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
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
