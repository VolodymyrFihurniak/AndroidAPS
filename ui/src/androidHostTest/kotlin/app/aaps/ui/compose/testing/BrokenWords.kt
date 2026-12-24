package app.aaps.ui.compose.testing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult

/** autoISF build: every text on the screen that goes to the next line in the middle of a word. */
fun ComposeContentTestRule.brokenWords(): List<String> =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.mapNotNull { result ->
                val text = result.layoutInput.text.text
                val broken = (0 until result.lineCount - 1).map { result.getLineEnd(it) }
                    .firstOrNull { end -> end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit() }
                broken?.let { "\"$text\" after \"${text.substring(0, it)}\"" }
            }
        }
