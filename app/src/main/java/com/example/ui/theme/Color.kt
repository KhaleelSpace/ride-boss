package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val RideBossLightBackground = Color(0xFFF5FAF5)
val RideBossLightSurfaceVariant = Color(0xFFEAF3EC)
val RideBossDarkBackground = Color(0xFF15252F)
val RideBossDarkSurface = Color(0xFF1D303A)
val RideBossDarkSurfaceVariant = Color(0xFF29414C)

val PrimaryForest = Color(0xFF286B43)
val PrimaryForestDark = Color(0xFF17442C)
val ForestAccent = Color(0xFF287A68)
val ForestSubtle = Color(0xFFD6EFE0)
val ForestSubtleDark = Color(0xFF80B995)
val PrimaryNavy = Color(0xFF1D3C35)
val PrimaryNavyLight = Color(0xFF31584B)
val NavyAccent = Color(0xFF286B43)
val NavyBlueSubtle = Color(0xFFE3EDF6)

val AmberGold = Color(0xFFB9780B)
val AmberGoldDark = Color(0xFF805300)
val AmberGoldLight = Color(0xFFFFF0D1)
val EmeraldGreen = Color(0xFF286B43)
val EmeraldGreenDark = Color(0xFF1B5E20)
val EmeraldGreenLight = Color(0xFFD7EFDF)
val CrimsonRed = Color(0xFFA61B29)
val CrimsonRedDark = Color(0xFF7F1824)
val CrimsonRedLight = Color(0xFFFCE9ED)

val NaturalCanvas = RideBossLightBackground
val NaturalSageContainer = RideBossLightSurfaceVariant
val NaturalSageBorder = Color(0xFFD0E0D4)
val NaturalSageMuted = Color(0xFFEEF5EF)
val NaturalTextPrimary = Color(0xFF1B2E22)
val NaturalTextSecondary = Color(0xFF4B6152)

val Slate50 = Color(0xFFF5FAF5)
val Slate100 = Color(0xFFEEF5EF)
val Slate200 = Color(0xFFE1EADF)
val Slate300 = Color(0xFFD0DCD2)
val Slate400 = Color(0xFFA0AEA3)
val Slate500 = Color(0xFF6E7E72)
val Slate600 = Color(0xFF4B6152)
val Slate700 = Color(0xFF2D3C32)
val Slate800 = Color(0xFF212F28)
val Slate900 = Color(0xFF191C19)

val StatusActiveBg = Color(0xFFD7EFDF)
val StatusActiveText = Color(0xFF174D2D)
val StatusPendingBg = Color(0xFFFFF0D1)
val StatusPendingText = Color(0xFF754800)
val StatusLockedBg = Color(0xFFFCE9ED)
val StatusLockedText = Color(0xFF7F1824)

data class RideBossSemanticPalette(
    val acceptedSurface: Color, val acceptedForeground: Color,
    val filteredSurface: Color, val filteredForeground: Color,
    val notConfirmedSurface: Color, val notConfirmedForeground: Color,
    val skippedSurface: Color, val skippedForeground: Color,
    val accentGreen: Color, val accentRose: Color, val accentAmber: Color,
    val accentBlue: Color, val accentPurple: Color, val accentTeal: Color,
    val featureSurface: Color, val featureBorder: Color, val featureForeground: Color,
    val fieldSurface: Color, val fieldBorder: Color, val divider: Color,
    val automationSurface: Color, val automationBorder: Color,
    val automationTitle: Color, val automationBody: Color,
    val automationOff: Color, val automationOn: Color, val automationWaiting: Color,
    val startButtonTop: Color, val startButtonMiddle: Color, val startButtonBottom: Color,
    val startButtonText: Color,
    val goToSurface: Color, val goToForeground: Color,
    val noGoSurface: Color, val noGoForeground: Color,
    val primaryText: Color, val secondaryText: Color
)

val RideBossLightSemanticPalette = RideBossSemanticPalette(
    acceptedSurface=Color(0xFFE9F8EF), acceptedForeground=Color(0xFF1B5E20),
    filteredSurface=Color(0xFFFCEDEF), filteredForeground=Color(0xFFA61B29),
    notConfirmedSurface=Color(0xFFFFF4E2), notConfirmedForeground=Color(0xFF7A4B00),
    skippedSurface=Color(0xFFD4EAFF), skippedForeground=Color(0xFF164E82),
    accentGreen=Color(0xFF1B6B3A), accentRose=Color(0xFFA61B29),
    accentAmber=Color(0xFF805300), accentBlue=Color(0xFF1E5D91),
    accentPurple=Color(0xFF7046B5), accentTeal=Color(0xFF116B70),
    featureSurface=Color(0xFFE8F2FF), featureBorder=Color(0xFF63836C),
    featureForeground=Color(0xFF244B69),
    fieldSurface=Color(0xFFEEF5F1), fieldBorder=Color(0xFF63836C),
    divider=Color(0xFFD4E1D7),
    automationSurface=Color(0xFFF0DFD8), automationBorder=Color(0xFF9F6E5C),
    automationTitle=Color(0xFF61392D), automationBody=Color(0xFF704B40),
    automationOff=Color(0xFFB42318), automationOn=Color(0xFF176B39),
    automationWaiting=Color(0xFF805300),
    startButtonTop=Color(0xFFBFFFCB), startButtonMiddle=Color(0xFFB0FBC0),
    startButtonBottom=Color(0xFFA4F0B9), startButtonText=Color(0xFF093921),
    goToSurface=Color(0xFFE3F4E8), goToForeground=Color(0xFF205D36),
    noGoSurface=Color(0xFFFCE9ED), noGoForeground=Color(0xFF9C3243),
    primaryText=Color(0xFF1B2E22), secondaryText=Color(0xFF4B6152)
)

val RideBossDarkSemanticPalette = RideBossSemanticPalette(
    acceptedSurface=Color(0xFF20392D), acceptedForeground=Color(0xFFB8E9C7),
    filteredSurface=Color(0xFF3B282D), filteredForeground=Color(0xFFF2A8BC),
    notConfirmedSurface=Color(0xFF3A3020), notConfirmedForeground=Color(0xFFF2D28C),
    skippedSurface=Color(0xFF274E68), skippedForeground=Color(0xFFB9DCFA),
    accentGreen=Color(0xFF8CE0A7), accentRose=Color(0xFFF2A8BC),
    accentAmber=Color(0xFFF2D28C), accentBlue=Color(0xFFA8D5FA),
    accentPurple=Color(0xFFC6A2EA), accentTeal=Color(0xFF7DD7D0),
    featureSurface=Color(0xFF223B50), featureBorder=Color(0xFF8FAEB9),
    featureForeground=Color(0xFFD7EAF6),
    fieldSurface=Color(0xFF2C424C), fieldBorder=Color(0xFF8FAEB9),
    divider=Color(0xFF3B505B),
    automationSurface=Color(0xFF352B28), automationBorder=Color(0xFF9F8077),
    automationTitle=Color(0xFFF4D3C5), automationBody=Color(0xFFD9B9AD),
    automationOff=Color(0xFFFF968B), automationOn=Color(0xFF9BE1B0),
    automationWaiting=Color(0xFFF1CD83),
    startButtonTop=Color(0xFF24563C), startButtonMiddle=Color(0xFF2A6D4B),
    startButtonBottom=Color(0xFF31815A), startButtonText=Color(0xFFF1FFF5),
    goToSurface=Color(0xFF244B3D), goToForeground=Color(0xFFBCE6CB),
    noGoSurface=Color(0xFF4A2D3A), noGoForeground=Color(0xFFF4B5C4),
    primaryText=Color(0xFFEAF2F0), secondaryText=Color(0xFFC3D1D6)
)

@Composable
fun rideBossSemanticPalette(): RideBossSemanticPalette =
    if (isRideBossDarkTheme()) RideBossDarkSemanticPalette else RideBossLightSemanticPalette
