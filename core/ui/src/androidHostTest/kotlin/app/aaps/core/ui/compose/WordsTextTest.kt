package app.aaps.core.ui.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: a word that is wider than its place gets smaller, it is not broken in the middle. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class WordsTextTest {

    @get:Rule
    val compose = createComposeRule()

    private fun layout(label: String, width: Dp): TextLayoutResult {
        compose.setContent {
            WithFontScale(BIG_FONT_SCALE) {
                MaterialTheme {
                    Box(Modifier.width(width)) { ExpandableRowHeader(label = label, expanded = true, onExpand = {}) {} }
                }
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("$label:").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }

    @Test
    fun aLongWordInARowHeaderStaysInOnePiece() {
        val layout = layout("Correctionpercentage", 160.dp)

        assertThat(layout.lineCount).isEqualTo(1)
        assertThat(layout.isLineEllipsized(0)).isFalse()
    }

    @Test
    fun wordsGoOntoTheNextLineAndKeepTheirSize() {
        val layout = layout("Carb time offset", 130.dp)

        assertThat(layout.lineCount).isGreaterThan(1)
        assertThat(layout.layoutInput.text.text[layout.getLineEnd(0) - 1]).isEqualTo(' ')
    }

    /** The names of the number fields have space between the letters. It has to get smaller with the letters. */
    @Test
    fun aWordWithSpaceBetweenItsLettersStaysInOnePieceAtAnyWidth() {
        var width by mutableStateOf(200.dp)
        compose.setContent {
            WithFontScale(1.3f) {
                MaterialTheme { Box(Modifier.width(width)) { WordsText("заповнення", MaterialTheme.typography.bodyLarge.copy(letterSpacing = 0.5.sp), Color.Black) } }
            }
        }

        // Not narrower: half of the size is the smallest text
        val broken = (72..160 step 2).filter { dp ->
            width = dp.dp
            compose.waitForIdle()
            val results = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText("заповнення").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
            results.single().lineCount > 1
        }

        assertThat(broken).isEmpty()
    }
}
