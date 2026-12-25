package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.aaps.core.keys.interfaces.TextRef
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the big number of the redesigned carbs and calculator screens */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h700dp", fontScale = 1.6f)
class BigNumberRowTest {

    @get:Rule
    val compose = createComposeRule()

    private val name = "Carbohydrates"

    private fun show(showName: Boolean = true) {
        compose.setContent {
            MaterialTheme {
                BigNumberRow(
                    labelRef = TextRef.Literal(name),
                    value = 24.0,
                    onValueChange = {},
                    valueRange = 0.0..100.0,
                    step = 1.0,
                    modifier = Modifier.width(240.dp),
                    unitLabel = TextRef.Literal("g"),
                    showName = showName
                )
            }
        }
    }

    @Test
    fun theNameIsNotBroken() {
        show()

        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(name) and !hasSetTextAction(), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }

        assertThat(results.single().lineCount).isEqualTo(1)
    }

    /** For a screen whose title already says the name */
    @Test
    fun theNameAboveCanBeLeftOut() {
        show(showName = false)

        compose.onNode(hasText(name) and !hasSetTextAction(), useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText(name)).assertExists()
    }

    @Test
    fun theFieldStillCarriesTheNameForAScreenReader() {
        show()

        compose.onNode(hasSetTextAction() and hasText(name)).assertExists()
    }
}
