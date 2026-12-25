package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the chips of the redesigned carbs and calculator screens */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class ChoiceChipsTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(width: Int, vararg texts: String) {
        compose.setContent {
            MaterialTheme {
                ChoiceChips(
                    choices = texts.map { Choice(text = it, selected = false, onClick = {}) },
                    modifier = Modifier.width(width.dp)
                )
            }
        }
    }

    /** The label node is inside the chip, so the unmerged tree is read. */
    private fun lines(text: String): Int {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().lineCount
    }

    @Test
    fun noLabelIsBrokenWhenTheChipsDoNotFitOneRow() {
        val texts = arrayOf("0", "1", "2", "3", "Carbohydrates")
        show(360, *texts)

        texts.forEach { assertThat(lines(it)).isEqualTo(1) }
    }

    @Test
    fun aLabelWiderThanARowTakesItsOwnRowAndGoesOnToTheNextLine() {
        val long = "A label that is too long for one row of this narrow box"
        show(200, "No", long)

        assertThat(lines(long)).isGreaterThan(1)
        assertThat(compose.onNodeWithText(long).getBoundsInRoot().top.value)
            .isAtLeast(compose.onNodeWithText("No").getBoundsInRoot().bottom.value)
    }
}
