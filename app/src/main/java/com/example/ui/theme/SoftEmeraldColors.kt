package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Soft Emerald Colorful accents. These are presentation-only, with matching dark
 * surfaces so the light pastel panels never create white-on-white/black-on-dark text.
 * Contact Ride Boss retains its independently approved official-brand palette.
 */
val RideSoftMint = Color(0xFFE9F8EF)
val RideSoftBlue = Color(0xFFEAF5FF)
// Slightly stronger blue keeps SKIPPED tiles and badges distinct on blue History cards.
val RideHistorySkippedBlue = Color(0xFFD4EAFF)
val RideSoftAmber = Color(0xFFFFF4E2)
val RideSoftRose = Color(0xFFFCEDEF)
val RideSoftLavender = Color(0xFFF2EDFF)

// The History Today summary blends all four outcome colors without competing with the tiles.
val RideHistoryTodayMint = Color(0xFFF2FCF6)
val RideHistoryTodayRose = Color(0xFFFFF2F4)
val RideHistoryTodayAmber = Color(0xFFFFF8EB)
val RideHistoryTodayBlue = Color(0xFFEEF7FF)
val RideHistoryTodayMintDark = Color(0xFF23362C)
val RideHistoryTodayRoseDark = Color(0xFF36272E)
val RideHistoryTodayAmberDark = Color(0xFF362E23)
val RideHistoryTodayBlueDark = Color(0xFF223747)

// A platform identity color is separate from the ride-outcome card background.
// Rapido is active; Uber and Ola variants are reserved for future platform records.
val RideHistoryRapidoCream = Color(0xFFFFF8D6)
val RideHistoryRapidoCreamDark = Color(0xFF493C24)
val RideHistoryUberGray = Color(0xFFE9EDF2)
val RideHistoryUberGrayDark = Color(0xFF29323E)
val RideHistoryOlaLime = Color(0xFFF1F8DF)
val RideHistoryOlaLimeDark = Color(0xFF2B3926)

// Area name chips stay clearly distinguishable from blue group cards.
val RideAreaGoChip = Color(0xFFD6F2E2)
val RideAreaNoGoChip = Color(0xFFFDE0E5)

val RideSoftMintDark = Color(0xFF20392D)
val RideSoftBlueDark = Color(0xFF1F3445)
val RideHistorySkippedBlueDark = Color(0xFF274E68)
val RideSoftAmberDark = Color(0xFF3A3020)
val RideSoftRoseDark = Color(0xFF3B282D)
val RideSoftLavenderDark = Color(0xFF302841)
val RideAreaGoChipDark = Color(0xFF24513C)
val RideAreaNoGoChipDark = Color(0xFF50313C)

val RideAccentBlue = Color(0xFF166EC2)
val RideAccentAmber = Color(0xFFA65E00)
val RideAccentLavender = Color(0xFF7046B5)
val RideAccentOrange = Color(0xFFBD6100)

/** Use only for UI surfaces, not filtering or ride decisions. */
@Composable
fun rideBossSoftSurface(light: Color, dark: Color): Color =
    if (MaterialTheme.colorScheme.background == Slate900) dark else light
