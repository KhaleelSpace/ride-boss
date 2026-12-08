package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 20 distinct soft light colors for the default system light theme; no randomized color changes.
 * Color slots are stable across reopen and reorder; repeat only beyond 20 cards.
 * Paired dark-theme variants and ride-outcome colors are preserved.
 */
data class RideCardColors(
    val background: Color,
    val border: Color,
    val chip: Color,
    val content: Color = Color(0xFF1E2D38),
    val secondary: Color = Color(0xFF425363)
)

/** Preview B identity: deep teal structure, emerald actions and restrained semantic red. */
object RideBossPreviewBPalette {
    val DeepTeal = Color(0xFF123F38)
    val Emerald = Color(0xFF207A4B)
    val EmeraldDark = Color(0xFF9BE2B0)
    val EmeraldSurface = Color(0xFFEAF4EC)
    val EmeraldBorder = Color(0xFFAACDB5)
    val NoGoRed = Color(0xFFB94B57)
}

@Composable
fun rideBossPreviewBAccent(): Color =
    if (rideBossIsDarkTheme()) RideBossPreviewBPalette.EmeraldDark
    else RideBossPreviewBPalette.Emerald

/** Normal and Extra Amount filter cards use related emerald surfaces with stable slots. */
@Composable
fun rideBossDynamicFilterColors(index: Int, extra: Boolean): RideCardColors {
    val variant = ((index % 3) + 3) % 3
    val lightBackgrounds = if (extra) listOf(Color(0xFFE8F2F0), Color(0xFFE6F0EC), Color(0xFFEDF5F0))
        else listOf(Color(0xFFEAF4EC), Color(0xFFE5F1E8), Color(0xFFEEF6EF))
    val darkBackgrounds = if (extra) listOf(Color(0xFF263E3C), Color(0xFF29443C), Color(0xFF263D35))
        else listOf(Color(0xFF243D30), Color(0xFF284432), Color(0xFF263F35))
    val lightBorders = listOf(Color(0xFFA7CDB1), Color(0xFF9FC4AE), Color(0xFFB4D2BC))
    val darkBorders = listOf(Color(0xFF527C60), Color(0xFF4F7968), Color(0xFF547A62))
    val lightChips = listOf(Color(0xFFD2E8D8), Color(0xFFCFE4D7), Color(0xFFDCEDE0))
    val darkChips = listOf(Color(0xFF355A40), Color(0xFF345A4B), Color(0xFF365842))
    return RideCardColors(
        background = rideBossSoftSurface(lightBackgrounds[variant], darkBackgrounds[variant]),
        border = rideBossSoftSurface(lightBorders[variant], darkBorders[variant]),
        chip = rideBossSoftSurface(lightChips[variant], darkChips[variant]),
        content = rideBossSoftSurface(Color(0xFF1F3C2D), Color(0xFFF0F7F1)),
        secondary = rideBossSoftSurface(Color(0xFF496452), Color(0xFFC7DCCB))
    )
}

private data class RideCardTone(
    val lightBackground: Color,
    val darkBackground: Color,
    val lightBorder: Color,
    val darkBorder: Color,
    val lightChip: Color,
    val darkChip: Color
)

private val rideCardTones = listOf(
    // 1. Blue — light, legible card for the default system theme
    RideCardTone(Color(0xFFE3F0FF), Color(0xFF1F3548), Color(0xFF85AFCF), Color(0xFF527DA3), Color(0xFFC4D8E8), Color(0xFF304C65)),
    // 2. Sky Blue — light, legible card for the default system theme
    RideCardTone(Color(0xFFDAF4FF), Color(0xFF203A47), Color(0xFF7AC5DB), Color(0xFF5799B2), Color(0xFFBFE3ED), Color(0xFF315569)),
    // 3. Green — light, legible card for the default system theme
    RideCardTone(Color(0xFFDDF5E6), Color(0xFF20382A), Color(0xFF87C4A6), Color(0xFF57916D), Color(0xFFC5E3D4), Color(0xFF315743)),
    // 4. Orange — light, legible card for the default system theme
    RideCardTone(Color(0xFFFFEDD9), Color(0xFF413123), Color(0xFFE9B584), Color(0xFFB58C57), Color(0xFFF4DBC3), Color(0xFF60412A)),
    // 5. Purple — light, legible card for the default system theme
    RideCardTone(Color(0xFFECE4FF), Color(0xFF302841), Color(0xFFB89DE3), Color(0xFF8C70C4), Color(0xFFDCD0F1), Color(0xFF483866)),
    // 6. Pink — light, legible card for the default system theme
    RideCardTone(Color(0xFFFBE3F0), Color(0xFF422B38), Color(0xFFDB9DC2), Color(0xFFB77D9E), Color(0xFFEED0E2), Color(0xFF634257)),
    // 7. Hot Pink — light, legible card for the default system theme
    RideCardTone(Color(0xFFFFDDEA), Color(0xFF432836), Color(0xFFE88AAD), Color(0xFFB77497), Color(0xFFF4C6D7), Color(0xFF683F57)),
    // 8. Brown — light, legible card for the default system theme
    RideCardTone(Color(0xFFF0E3D6), Color(0xFF392D28), Color(0xFFBA9C8B), Color(0xFF9C806E), Color(0xFFDDCFC7), Color(0xFF554037)),
    // 9. Gray — light, legible card for the default system theme
    RideCardTone(Color(0xFFE3E9F0), Color(0xFF2B333D), Color(0xFFA1ADBC), Color(0xFF8493A6), Color(0xFFD2D7DE), Color(0xFF404C5A)),
    // 10. Yellow — light, legible card for the default system theme
    RideCardTone(Color(0xFFFFF4C4), Color(0xFF403A25), Color(0xFFE1CA7A), Color(0xFFA99D64), Color(0xFFF1E5BF), Color(0xFF66582B)),
    // 11. Red — light, legible card for the default system theme
    RideCardTone(Color(0xFFFBE2E5), Color(0xFF422A30), Color(0xFFDB8B91), Color(0xFFB87984), Color(0xFFEEC7CA), Color(0xFF613D45)),
    // 12. Turquoise — light, legible card for the default system theme
    RideCardTone(Color(0xFFDAF5F4), Color(0xFF1F3D3C), Color(0xFF74C6C4), Color(0xFF579E9A), Color(0xFFBBE3E3), Color(0xFF2E5B58)),
    // 13. Lilac — light, legible card for the default system theme
    RideCardTone(Color(0xFFF2E7FF), Color(0xFF332A41), Color(0xFFC8ABE1), Color(0xFF9177BA), Color(0xFFE4D6F1), Color(0xFF504064)),
    // 14. Gold — light, legible card for the default system theme
    RideCardTone(Color(0xFFF8E9C7), Color(0xFF413623), Color(0xFFD2B87F), Color(0xFFB3924E), Color(0xFFE9DDC1), Color(0xFF66512E)),
    // 15. Teal — light, legible card for the default system theme
    RideCardTone(Color(0xFFDCF4EA), Color(0xFF1E3938), Color(0xFF7FBFAD), Color(0xFF51978D), Color(0xFFC1E0D7), Color(0xFF315854)),
    // 16. Maroon — light, legible card for the default system theme
    RideCardTone(Color(0xFFF5DFE8), Color(0xFF402932), Color(0xFFC48BA2), Color(0xFF9E647E), Color(0xFFE2C7D2), Color(0xFF603D4E)),
    // 17. Denim — light, legible card for the default system theme
    RideCardTone(Color(0xFFE3ECFC), Color(0xFF263344), Color(0xFF8EADCF), Color(0xFF607FAD), Color(0xFFC8D7E8), Color(0xFF3A4F6B)),
    // 18. Silver — light, legible card for the default system theme
    RideCardTone(Color(0xFFEDF2F6), Color(0xFF30353B), Color(0xFFB2BDC8), Color(0xFF858D98), Color(0xFFDADFE4), Color(0xFF484F56)),
    // 19. Crimson — light, legible card for the default system theme
    RideCardTone(Color(0xFFFAE1EB), Color(0xFF432831), Color(0xFFD58DA5), Color(0xFFB66C84), Color(0xFFEBC8D3), Color(0xFF663E4E)),
    // 20. Peach — light, legible card for the default system theme
    RideCardTone(Color(0xFFFFE7DC), Color(0xFF41322D), Color(0xFFE9BAA8), Color(0xFFAF8574), Color(0xFFF4DED5), Color(0xFF62473C))
)

/**
 * Dedicated 21st card color. Main Filter must not duplicate any of the
 * twenty named filter/group colors in the default system light theme.
 * The pre-existing dark-theme main surface is left unchanged.
 */
private val MainFilterLightBackground = Color(0xFFE5F2E8) // Preview B emerald surface

@Composable
fun rideBossMainFilterCardColors(): RideCardColors = RideCardColors(
    background = rideBossSoftSurface(MainFilterLightBackground, RideSoftBlueDark),
    border = rideBossSoftSurface(Color(0xFF9FC8AA), Color(0xFF527C60)),
    chip = rideBossSoftSurface(Color(0xFFD3E8D8), Color(0xFF355A40)),
    content = rideBossSoftSurface(Color(0xFF1E2D38), Color.White),
    secondary = rideBossSoftSurface(Color(0xFF425363), Color(0xFFE8EDF2))
)

/** Pure index selection keeps the same color order across recompositions and app restarts. */
internal fun rideCardToneCount(): Int = rideCardTones.size

@Composable
fun rideBossCardColors(index: Int): RideCardColors {
    val tone = rideCardTones[((index % rideCardTones.size) + rideCardTones.size) % rideCardTones.size]
    return RideCardColors(
        background = rideBossSoftSurface(tone.lightBackground, tone.darkBackground),
        border = rideBossSoftSurface(tone.lightBorder, tone.darkBorder),
        chip = rideBossSoftSurface(tone.lightChip, tone.darkChip),
        content = rideBossSoftSurface(Color(0xFF1E2D38), Color.White),
        secondary = rideBossSoftSurface(Color(0xFF425363), Color(0xFFE8EDF2))
    )
}

/**
 * Semantic area palette: GO TO remains forest/sage and NO GO remains restrained rose.
 * Two subtle alternates distinguish adjacent groups without rainbow styling.
 */
@Composable
fun rideBossAreaGroupColors(noGo: Boolean, paletteIndex: Int = 0): RideCardColors {
    val alternate = paletteIndex % 2 != 0
    return if (noGo) {
        RideCardColors(
            background = rideBossSoftSurface(if (alternate) Color(0xFFFCEDEF) else Color(0xFFFFF2F3),
                if (alternate) Color(0xFF3D2A30) else Color(0xFF39272C)),
            border = rideBossSoftSurface(Color(0xFFE4BFC5), Color(0xFF80515D)),
            chip = rideBossSoftSurface(Color(0xFFF6DDE2), Color(0xFF50343D)),
            content = rideBossSoftSurface(Color(0xFF482A31), Color(0xFFF4E2E6)),
            secondary = rideBossSoftSurface(Color(0xFF78515A), Color(0xFFD9BFC7))
        )
    } else {
        RideCardColors(
            background = rideBossSoftSurface(if (alternate) Color(0xFFE8F3EB) else Color(0xFFEEF7F0),
                if (alternate) Color(0xFF223B2D) else Color(0xFF20382B)),
            border = rideBossSoftSurface(Color(0xFFBBD7C2), Color(0xFF4D795C)),
            chip = rideBossSoftSurface(Color(0xFFD9EBDD), Color(0xFF304F3A)),
            content = rideBossSoftSurface(Color(0xFF243B2B), Color(0xFFE4F1E8)),
            secondary = rideBossSoftSurface(Color(0xFF506A57), Color(0xFFC4D8C9))
        )
    }
}
