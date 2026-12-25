package app.aaps.core.ui.compose

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle

/**
 * autoISF build: a line of words that goes onto a second line when it does not fit. Where a single word is wider than
 * the tile (a narrow tile and a big system font) the letters get smaller until it fits: a word is not broken.
 */
@Composable
fun WordsText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    // The share of the full size, and the width it was found for
    var share by remember(text, style) { mutableFloatStateOf(1f) }
    var width by remember(text, style) { mutableIntStateOf(0) }
    Text(
        text = text,
        color = color,
        style = style.copy(fontSize = style.fontSize * share, lineHeight = style.lineHeight * share),
        modifier = modifier,
        onTextLayout = { result ->
            val given = result.layoutInput.constraints.maxWidth
            when {
                // Another width: start again from the full size
                given != width && share != 1f                 -> share = 1f
                share > WORDS_MIN_SHARE && result.breaksAWord() -> share -= WORDS_STEP
            }
            width = given
        }
    )
}

/** A line ends between two letters or digits of one word. */
private fun TextLayoutResult.breaksAWord(): Boolean {
    val text = layoutInput.text
    return (0 until lineCount - 1).any { line ->
        val end = getLineEnd(line)
        end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()
    }
}

/** How small the text may get, as a share of its normal size. */
private const val WORDS_MIN_SHARE = 0.5f

/** The share the text loses at a time while a word does not fit. */
private const val WORDS_STEP = 0.1f
