package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val RideSoftMint=Color(0xFFE9F8EF)
val RideSoftBlue=Color(0xFFEAF3FF)
val RideHistorySkippedBlue=Color(0xFFD4EAFF)
val RideSoftAmber=Color(0xFFFFF4E2)
val RideSoftRose=Color(0xFFFCEDEF)
val RideSoftLavender=Color(0xFFF1EAFF)

val RideSoftMintDark=Color(0xFF20392D)
val RideSoftBlueDark=Color(0xFF213B52)
val RideHistorySkippedBlueDark=Color(0xFF274E68)
val RideSoftAmberDark=Color(0xFF3A3020)
val RideSoftRoseDark=Color(0xFF3B282D)
val RideSoftLavenderDark=Color(0xFF3C3155)

val RideHistoryTodayMint=Color(0xFFF2FCF6)
val RideHistoryTodayRose=Color(0xFFFFF2F4)
val RideHistoryTodayAmber=Color(0xFFFFF8EB)
val RideHistoryTodayBlue=Color(0xFFEEF7FF)
val RideHistoryTodayMintDark=Color(0xFF20392F)
val RideHistoryTodayRoseDark=Color(0xFF402B37)
val RideHistoryTodayAmberDark=Color(0xFF443824)
val RideHistoryTodayBlueDark=Color(0xFF21394B)

val RideHistoryRapidoCream=Color(0xFFFFF8D6)
val RideHistoryRapidoCreamDark=Color(0xFF493C24)
val RideHistoryUberGray=Color(0xFFE9EDF2)
val RideHistoryUberGrayDark=Color(0xFF293B47)
val RideHistoryOlaLime=Color(0xFFF1F8DF)
val RideHistoryOlaLimeDark=Color(0xFF2B412D)

val RideAreaGoChip=Color(0xFFD6F2E2)
val RideAreaNoGoChip=Color(0xFFFDE0E5)
val RideAreaGoChipDark=Color(0xFF244B3D)
val RideAreaNoGoChipDark=Color(0xFF4A2D3A)

val RideAccentBlue=Color(0xFF1E5D91)
val RideAccentAmber=Color(0xFF805300)
val RideAccentLavender=Color(0xFF7046B5)
val RideAccentOrange=Color(0xFFBD6100)

@Composable
fun rideBossSoftSurface(light: Color, dark: Color): Color =
    if (isRideBossDarkTheme()) dark else light
