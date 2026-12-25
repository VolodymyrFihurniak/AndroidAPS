package app.aaps.core.ui.compose

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit

/**
 * autoISF build: a line of words that goes onto a second line when it does not fit. Where a single word is wider than
 * its place (a narrow screen and a big system font) the letters get smaller until it fits: a word is not broken.
 */
@Composable
fun WordsText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    // The width of the last layout. It stays when the style changes, so a label that moves keeps its size.
    var width by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val longestWord = remember(text, style, density, measurer) {
        wordsOf(text).maxOfOrNull { measurer.measure(text = it, style = style, softWrap = false, density = density).size.width } ?: 0
    }
    val share = if (width in 1 until longestWord) (width * WORDS_ROOM / longestWord).coerceAtLeast(WORDS_MIN_SHARE) else 1f
    Text(
        text = text,
        color = color,
        // With the space between the letters: left at its size, it pushed the last letter of a long word onto a line of its own
        style = if (share == 1f) style else style.copy(
            fontSize = density.shareOf(style.fontSize, share),
            lineHeight = density.shareOf(style.lineHeight, share),
            letterSpacing = density.shareOf(style.letterSpacing, share)
        ),
        modifier = modifier,
        onTextLayout = { width = it.layoutInput.constraints.maxWidth }
    )
}

/** The words of a button in the middle of it, with no word broken. For buttons that share the width of the screen. */
@Composable
fun ButtonLabel(text: String) =
    WordsText(text = text, style = LocalTextStyle.current.copy(textAlign = TextAlign.Center), color = LocalContentColor.current)

/** The parts of [text] that a line break leaves whole. A line can end after a space, a slash and a hyphen. */
private fun wordsOf(text: String): List<String> {
    val words = mutableListOf(StringBuilder())
    text.forEach { char ->
        if (!char.isWhitespace()) words.last().append(char)
        if (char.isWhitespace() || char == '/' || char == '-') words.add(StringBuilder())
    }
    return words.map { it.toString() }.filter { it.isNotEmpty() }
}

/** By pixels: Android enlarges big fonts less than small ones, so a half of the sp is more than a half of the size. */
private fun Density.shareOf(size: TextUnit, share: Float): TextUnit = if (size.isSp) (size.toPx() * share).toSp() else size

/** How small the text may get, as a share of its normal size. */
private const val WORDS_MIN_SHARE = 0.5f

/** A little less than the place. Letters have whole pixels, so a small text is a bit wider than its share of the big one. */
private const val WORDS_ROOM = 0.97f
