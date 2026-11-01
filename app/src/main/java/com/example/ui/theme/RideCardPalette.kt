package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Presentation-only rotating pastel colors used by dynamic filter and area group cards.
 * The array order is fixed: existing cards retain their colors after a normal app restart.
 * Light and dark shades are paired; toggle and ride decision colors are not affected.
 */
data class RideCardColors(val background: Color, val border: Color, val chip: Color)

private data class RideCardTone(
    val lightBackground: Color,
    val darkBackground: Color,
    val lightBorder: Color,
    val darkBorder: Color,
    val lightChip: Color,
    val darkChip: Color
)

private val rideCardTones = listOf(
    // 1. Blue
    RideCardTone(Color(0xFFE8F3FF), Color(0xFF1F3548), Color(0xFF8DBDEB), Color(0xFF527DA3), Color(0xFFD5E9FD), Color(0xFF304C65)),
    // 2. Sky Blue
    RideCardTone(Color(0xFFE6F7FF), Color(0xFF203A47), Color(0xFF83D1ED), Color(0xFF5799B2), Color(0xFFCDF0FF), Color(0xFF315569)),
    // 3. Green
    RideCardTone(Color(0xFFE5F7EC), Color(0xFF20382A), Color(0xFF83CFA2), Color(0xFF57916D), Color(0xFFCBEDD9), Color(0xFF315743)),
    // 4. Light Green
    RideCardTone(Color(0xFFF0FBEB), Color(0xFF2B3D2A), Color(0xFFABDB9B), Color(0xFF789C72), Color(0xFFE0F5D7), Color(0xFF426143)),
    // 5. Orange
    RideCardTone(Color(0xFFFFF2E4), Color(0xFF413123), Color(0xFFEDBF86), Color(0xFFB58C57), Color(0xFFFFE4C8), Color(0xFF60412A)),
    // 6. Light Orange
    RideCardTone(Color(0xFFFFF6ED), Color(0xFF403328), Color(0xFFE8CAA9), Color(0xFFAB9376), Color(0xFFFFEAD9), Color(0xFF624B3A)),
    // 7. Purple
    RideCardTone(Color(0xFFF0EAFE), Color(0xFF302841), Color(0xFFBDA0EE), Color(0xFF8C70C4), Color(0xFFE2D4FA), Color(0xFF483866)),
    // 8. Pink
    RideCardTone(Color(0xFFFFEEF6), Color(0xFF422B38), Color(0xFFECA8CE), Color(0xFFB77D9E), Color(0xFFF9D9EA), Color(0xFF634257)),
    // 9. Baby Pink
    RideCardTone(Color(0xFFFFF1F8), Color(0xFF3D2C37), Color(0xFFE6BDD5), Color(0xFFAF869F), Color(0xFFFCE1F0), Color(0xFF604455)),
    // 10. Hot Pink
    RideCardTone(Color(0xFFFFE7F2), Color(0xFF432836), Color(0xFFE9A1BF), Color(0xFFB77497), Color(0xFFF9CADF), Color(0xFF683F57)),
    // 11. Brown
    RideCardTone(Color(0xFFF4EAE2), Color(0xFF392D28), Color(0xFFCEB19C), Color(0xFF9C806E), Color(0xFFE9D6C6), Color(0xFF554037)),
    // 12. Light Brown
    RideCardTone(Color(0xFFF8F1EA), Color(0xFF3B312A), Color(0xFFDBC6B4), Color(0xFFA99784), Color(0xFFEFE1D3), Color(0xFF594A3D)),
    // 13. Gray
    RideCardTone(Color(0xFFEFF2F6), Color(0xFF2B333D), Color(0xFFC3CDD8), Color(0xFF8493A6), Color(0xFFDEE4EB), Color(0xFF404C5A)),
    // 14. Yellow
    RideCardTone(Color(0xFFFFF9DC), Color(0xFF403A25), Color(0xFFE2CF81), Color(0xFFA99D64), Color(0xFFFFF1B3), Color(0xFF66582B)),
    // 15. Red
    RideCardTone(Color(0xFFFCEAEC), Color(0xFF422A30), Color(0xFFE8A2AA), Color(0xFFB87984), Color(0xFFF8D5D9), Color(0xFF613D45)),
    // 16. Turquoise
    RideCardTone(Color(0xFFE4F8F6), Color(0xFF1F3D3C), Color(0xFF86D3CD), Color(0xFF579E9A), Color(0xFFC8EEEA), Color(0xFF2E5B58)),
    // 17. Lilac
    RideCardTone(Color(0xFFF5EEFF), Color(0xFF332A41), Color(0xFFCBB0EB), Color(0xFF9177BA), Color(0xFFE8D9FB), Color(0xFF504064)),
    // 18. Gold
    RideCardTone(Color(0xFFFFF4D8), Color(0xFF413623), Color(0xFFE5C278), Color(0xFFB3924E), Color(0xFFF9E4AE), Color(0xFF66512E)),
    // 19. Tan
    RideCardTone(Color(0xFFF5EEE1), Color(0xFF3C332B), Color(0xFFD8C4A2), Color(0xFFA68E69), Color(0xFFEEE1C9), Color(0xFF5B4935)),
    // 20. Teal
    RideCardTone(Color(0xFFE5F5F2), Color(0xFF1E3938), Color(0xFF81C9BE), Color(0xFF51978D), Color(0xFFCAEBE5), Color(0xFF315854)),
    // 21. Maroon
    RideCardTone(Color(0xFFF7E8F0), Color(0xFF402932), Color(0xFFC98FA6), Color(0xFF9E647E), Color(0xFFECD1DD), Color(0xFF603D4E)),
    // 22. Denim
    RideCardTone(Color(0xFFE7EFFA), Color(0xFF263344), Color(0xFF8FB3D9), Color(0xFF607FAD), Color(0xFFD1E3F8), Color(0xFF3A4F6B)),
    // 23. Silver
    RideCardTone(Color(0xFFF1F3F5), Color(0xFF30353B), Color(0xFFBEC4CD), Color(0xFF858D98), Color(0xFFE0E4E8), Color(0xFF484F56)),
    // 24. Crimson
    RideCardTone(Color(0xFFFCE8ED), Color(0xFF432831), Color(0xFFE4A0B2), Color(0xFFB66C84), Color(0xFFF7D2DD), Color(0xFF663E4E)),
    // 25. Rose
    RideCardTone(Color(0xFFFFF0F1), Color(0xFF412D32), Color(0xFFE8ACB8), Color(0xFFAE7D8A), Color(0xFFF9DCE2), Color(0xFF61454C)),
    // 26. Peach
    RideCardTone(Color(0xFFFFF0E9), Color(0xFF41322D), Color(0xFFECB99E), Color(0xFFAF8574), Color(0xFFFADECE), Color(0xFF62473C))
)

/** Pure index selection keeps the same color order across recompositions and app restarts. */
internal fun rideCardToneCount(): Int = rideCardTones.size

@Composable
fun rideBossRotatingCardColors(index: Int): RideCardColors {
    val tone = rideCardTones[((index % rideCardTones.size) + rideCardTones.size) % rideCardTones.size]
    return RideCardColors(
        background = rideBossSoftSurface(tone.lightBackground, tone.darkBackground),
        border = rideBossSoftSurface(tone.lightBorder, tone.darkBorder),
        chip = rideBossSoftSurface(tone.lightChip, tone.darkChip)
    )
}
