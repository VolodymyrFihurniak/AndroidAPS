package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.aaps.core.ui.compose.inkChipColors

/**
 * autoISF build: one choice of a row of chips.
 *
 * @param description what a screen reader says, when [text] alone is not enough
 */
internal data class Choice(
    val text: String,
    val selected: Boolean,
    val enabled: Boolean = true,
    val description: String? = null,
    val onClick: () -> Unit
)

/** autoISF build: one of a few, as chips. A word is never broken: a chip that does not fit goes to the next row. */
@Composable
internal fun ChoiceChips(choices: List<Choice>, modifier: Modifier = Modifier) {
    WrapRows(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
    ) {
        choices.forEach { choice ->
            FilterChip(
                colors = inkChipColors(),
                selected = choice.selected,
                onClick = choice.onClick,
                enabled = choice.enabled,
                label = { Text(choice.text, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.semantics {
                    role = Role.RadioButton
                    choice.description?.let { contentDescription = it }
                }
            )
        }
    }
}
