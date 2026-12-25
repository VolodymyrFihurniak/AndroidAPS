package app.aaps.core.ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** autoISF build: a surface in one full colour, and what is written on it. The contrast is at least 5:1 in every pair. */
@Immutable
data class FieldColor(val container: Color, val content: Color)

/**
 * autoISF build: the colours of the glucose board, the coloured top of the home screen and of every screen where a dose
 * is entered. The three ranges differ in lightness too, not only in hue: with red-green colour blindness (deuteranopia)
 * in range and low are 28 apart in CIE Lab, before they were 9 in the dark and 15 in the light theme. The board also
 * says the state in a word and with the place of a dot, so nobody has to tell colours apart.
 *
 * @property warning Not of the board: a softer yellow for tiles and cards that warn.
 * @property noSignal The board when the glucose now is not known. Its [hatch] lines are seen without any colour.
 */
@Immutable
data class GlucoseFieldColors(
    val inRange: FieldColor,
    val high: FieldColor,
    val low: FieldColor,
    val noSignal: FieldColor,
    val warning: FieldColor,
    val hatch: Color
)

internal val LightGlucoseFieldColors = GlucoseFieldColors(
    inRange = FieldColor(Color(0xFF0A7A70), Color(0xFFFFFFFF)),
    high = FieldColor(Color(0xFFFFC22E), Color(0xFF231700)),
    low = FieldColor(Color(0xFF8A0A30), Color(0xFFFFFFFF)),
    noSignal = FieldColor(Color(0xFFDDE3E3), Color(0xFF0F1B1E)),
    warning = FieldColor(Color(0xFFFFE3A3), Color(0xFF2E1C00)),
    hatch = Color(0xFFC6CFCF)
)

internal val DarkGlucoseFieldColors = GlucoseFieldColors(
    inRange = FieldColor(Color(0xFF0A4F4A), Color(0xFFEAFBF8)),
    high = FieldColor(Color(0xFF3D2B00), Color(0xFFFFD36B)),
    // The brightest board of the dark theme: a low at night has to be seen from the bed
    low = FieldColor(Color(0xFFFF9DB2), Color(0xFF2B000D)),
    noSignal = FieldColor(Color(0xFF1D2426), Color(0xFFEEF3F3)),
    warning = FieldColor(Color(0xFF3D2B00), Color(0xFFFFE3A3)),
    hatch = Color(0xFF2F393C)
)

/** autoISF build: the ground of a tile or a card that warns. One yellow on every page. */
@Composable
fun warningContainerColor(): Color = AapsTheme.glucoseFieldColors.warning.container

/** What is written on [warningContainerColor]. */
@Composable
fun onWarningContainerColor(): Color = AapsTheme.glucoseFieldColors.warning.content

internal val LocalGlucoseFieldColors = compositionLocalOf { LightGlucoseFieldColors }
