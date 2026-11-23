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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary=Color(0xFF82D39F), onPrimary=Color(0xFF143824),
    primaryContainer=Color(0xFF28543D), onPrimaryContainer=Color(0xFFD5F2DE),
    secondary=Color(0xFF76CFC8), onSecondary=Color(0xFF123B3B),
    secondaryContainer=Color(0xFF254C4B), onSecondaryContainer=Color(0xFFC8F1EA),
    tertiary=Color(0xFFC6A2EA), onTertiary=Color(0xFF332044),
    tertiaryContainer=Color(0xFF49345F), onTertiaryContainer=Color(0xFFEBD9FA),
    background=RideBossDarkBackground, onBackground=Color(0xFFEAF2F0),
    surface=RideBossDarkSurface, onSurface=Color(0xFFEAF2F0),
    surfaceVariant=RideBossDarkSurfaceVariant, onSurfaceVariant=Color(0xFFC3D1D6),
    outline=Color(0xFF718D99), error=Color(0xFFFF9D91),
    onError=Color(0xFF511D18), errorContainer=Color(0xFF69342F),
    onErrorContainer=Color(0xFFFFE0DA)
)

private val LightColorScheme = lightColorScheme(
    primary=PrimaryForest, onPrimary=Color.White,
    primaryContainer=ForestSubtle, onPrimaryContainer=PrimaryForestDark,
    secondary=Color(0xFF247A70), onSecondary=Color.White,
    secondaryContainer=Color(0xFFD8F1EB), onSecondaryContainer=Color(0xFF164D46),
    tertiary=Color(0xFF7046B5), onTertiary=Color.White,
    tertiaryContainer=Color(0xFFECE3FA), onTertiaryContainer=Color(0xFF4D2D80),
    background=RideBossLightBackground, onBackground=NaturalTextPrimary,
    surface=Color.White, onSurface=NaturalTextPrimary,
    surfaceVariant=RideBossLightSurfaceVariant, onSurfaceVariant=NaturalTextSecondary,
    outline=NaturalSageBorder, error=CrimsonRed, onError=Color.White,
    errorContainer=CrimsonRedLight, onErrorContainer=CrimsonRedDark
)

@Composable
fun isRideBossDarkTheme(): Boolean =
    MaterialTheme.colorScheme.background == RideBossDarkBackground

@Composable
fun rideBossOutlinedTextFieldColors(): TextFieldColors {
    val palette=rideBossSemanticPalette()
    val scheme=MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor=scheme.onSurface,
        unfocusedTextColor=scheme.onSurface,
        focusedContainerColor=palette.fieldSurface,
        unfocusedContainerColor=palette.fieldSurface,
        focusedLabelColor=scheme.primary,
        unfocusedLabelColor=scheme.onSurfaceVariant,
        focusedPlaceholderColor=scheme.onSurfaceVariant,
        unfocusedPlaceholderColor=scheme.onSurfaceVariant,
        focusedBorderColor=palette.fieldBorder,
        unfocusedBorderColor=palette.fieldBorder,
        cursorColor=scheme.primary
    )
}

@Composable
fun rideBossFilterCardBackground(enabled: Boolean): Color =
    if (enabled) rideBossSemanticPalette().goToSurface else MaterialTheme.colorScheme.surfaceVariant

@Composable
fun rideBossFilterBorder(enabled: Boolean): Color =
    if (enabled) rideBossSemanticPalette().fieldBorder else MaterialTheme.colorScheme.outline

@Composable
fun rideBossFilterAccent(): Color = MaterialTheme.colorScheme.primary

@Composable
fun rideBossFilterSecondaryText(): Color = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun rideBossSwitchColors(): SwitchColors {
    val scheme=MaterialTheme.colorScheme
    return SwitchDefaults.colors(
        checkedThumbColor=scheme.onPrimary,
        checkedTrackColor=scheme.primary,
        checkedBorderColor=scheme.primary,
        uncheckedThumbColor=scheme.onSurfaceVariant,
        uncheckedTrackColor=scheme.surfaceVariant,
        uncheckedBorderColor=scheme.outline
    )
}

@Composable
fun RideBossTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme=when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context=LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    MaterialTheme(colorScheme=colorScheme, typography=Typography, content=content)
}
