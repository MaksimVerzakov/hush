package io.github.maksimverzakov.hush.ui.theme

import androidx.compose.ui.graphics.Color

// One moonlit ink on midnight slate. Everything on screen is this ink at one of three strengths.
val DarkBackground = Color(0xFF0E1116)

/** Full strength: whatever is active or can be tapped. */
val DarkInk = Color(0xFFB8C9E2)

/** About a tenth of the ink on the background: the Play/Pause disc, playing or paused. */
val DarkInkFill = Color(0xFF1F242B)

/** The quiet strength, for the background animation and the next timer. */
const val QUIET_INK_ALPHA = 0.41f
