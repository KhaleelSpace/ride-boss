package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 20 fixed darker colors for default light-theme cards; no animated or random re-coloring.
 * Color slots are stable across reopen and reorder; repeat only beyond 20 cards.
 * Existing dark-theme variants and ride-outcome colors are unchanged.
 */
data class RideCardColors(
    val background: Color,
    val border: Color,
    val chip: Color,
    val content: Color = Color.White,
    val secondary: Color = Color(0xFFE8EDF2)
)

private data class RideCardTone(
    val lightBackground: Color,
    val darkBackground: Color,
    val lightBorder: Color,
    val darkBorder: Color,
    val lightChip: Color,
    val darkChip: Color
)

private val rideCardTones = listOf(
    // 1. Blue (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF235579), Color(0xFF1F3548), Color(0xFF7F9CB1), Color(0xFF527DA3), Color(0xFF356384), Color(0xFF304C65)),
    // 2. Sky Blue (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF0D6574), Color(0xFF203A47), Color(0xFF73A6AE), Color(0xFF5799B2), Color(0xFF20717F), Color(0xFF315569)),
    // 3. Green (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF24684D), Color(0xFF20382A), Color(0xFF80A798), Color(0xFF57916D), Color(0xFF36745B), Color(0xFF315743)),
    // 4. Orange (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF88512F), Color(0xFF413123), Color(0xFFBA9A86), Color(0xFFB58C57), Color(0xFF925F40), Color(0xFF60412A)),
    // 5. Purple (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF593D83), Color(0xFF302841), Color(0xFF9F8EB7), Color(0xFF8C70C4), Color(0xFF664D8D), Color(0xFF483866)),
    // 6. Pink (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF793E66), Color(0xFF422B38), Color(0xFFB18FA6), Color(0xFFB77D9E), Color(0xFF844D72), Color(0xFF634257)),
    // 7. Hot Pink (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF883D58), Color(0xFF432836), Color(0xFFBA8E9E), Color(0xFFB77497), Color(0xFF924D65), Color(0xFF683F57)),
    // 8. Brown (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF654633), Color(0xFF392D28), Color(0xFFA69489), Color(0xFF9C806E), Color(0xFF715543), Color(0xFF554037)),
    // 9. Gray (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF435566), Color(0xFF2B333D), Color(0xFF929CA6), Color(0xFF8493A6), Color(0xFF526372), Color(0xFF404C5A)),
    // 10. Yellow (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF726222), Color(0xFF403A25), Color(0xFFADA47F), Color(0xFFA99D64), Color(0xFF7D6F34), Color(0xFF66582B)),
    // 11. Red (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF8D3C43), Color(0xFF422A30), Color(0xFFBD8E92), Color(0xFFB87984), Color(0xFF964C52), Color(0xFF613D45)),
    // 12. Turquoise (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF176A70), Color(0xFF1F3D3C), Color(0xFF78A9AC), Color(0xFF579E9A), Color(0xFF2A767B), Color(0xFF2E5B58)),
    // 13. Lilac (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF684585), Color(0xFF332A41), Color(0xFFA793B8), Color(0xFF9177BA), Color(0xFF74548F), Color(0xFF504064)),
    // 14. Gold (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF785624), Color(0xFF413623), Color(0xFFB19D80), Color(0xFFB3924E), Color(0xFF836436), Color(0xFF66512E)),
    // 15. Teal (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF276A60), Color(0xFF1E3938), Color(0xFF82A9A3), Color(0xFF51978D), Color(0xFF38766D), Color(0xFF315854)),
    // 16. Maroon (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF75394E), Color(0xFF402932), Color(0xFFAF8C98), Color(0xFF9E647E), Color(0xFF80495C), Color(0xFF603D4E)),
    // 17. Denim (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF35517A), Color(0xFF263344), Color(0xFF8A9AB2), Color(0xFF607FAD), Color(0xFF455F85), Color(0xFF3A4F6B)),
    // 18. Silver (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF485967), Color(0xFF30353B), Color(0xFF959FA7), Color(0xFF858D98), Color(0xFF576673), Color(0xFF484F56)),
    // 19. Crimson (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF85354F), Color(0xFF432831), Color(0xFFB88A99), Color(0xFFB66C84), Color(0xFF8F455D), Color(0xFF663E4E)),
    // 20. Peach (high-contrast deep tone for default light theme)
    RideCardTone(Color(0xFF8D5440), Color(0xFF41322D), Color(0xFFBD9C90), Color(0xFFAF8574), Color(0xFF96624F), Color(0xFF62473C))
)

/**
 * Dedicated 21st card color. Main Filter must not duplicate any of the
 * twenty named filter/group colors in the default system light theme.
 * The pre-existing dark-theme main surface is left unchanged.
 */
private val MainFilterLightBackground = Color(0xFF3B427B) // Deep Indigo

@Composable
fun rideBossMainFilterCardColors(): RideCardColors = RideCardColors(
    background = rideBossSoftSurface(MainFilterLightBackground, RideSoftBlueDark),
    border = rideBossSoftSurface(Color(0xFFA5B2F3), Color(0xFF76BCE9)),
    chip = rideBossSoftSurface(Color(0xFF4D5791), Color(0xFF304C65))
)

/** Pure index selection keeps the same color order across recompositions and app restarts. */
internal fun rideCardToneCount(): Int = rideCardTones.size

@Composable
fun rideBossCardColors(index: Int): RideCardColors {
    val tone = rideCardTones[((index % rideCardTones.size) + rideCardTones.size) % rideCardTones.size]
    return RideCardColors(
        background = rideBossSoftSurface(tone.lightBackground, tone.darkBackground),
        border = rideBossSoftSurface(tone.lightBorder, tone.darkBorder),
        chip = rideBossSoftSurface(tone.lightChip, tone.darkChip)
    )
}
