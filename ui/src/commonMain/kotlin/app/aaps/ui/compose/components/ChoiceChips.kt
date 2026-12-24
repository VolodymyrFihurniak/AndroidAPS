package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import app.aaps.core.ui.compose.AapsSpacing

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
    ChipRows(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
    ) {
        choices.forEach { choice ->
            FilterChip(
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

/**
 * Chips in rows. A chip is at least as wide as its label on one line, and the chips of a row share what is left of it.
 * A `FlowRow` with weights gives all chips of a row the same width, and then a long word is broken.
 */
@Composable
private fun ChipRows(modifier: Modifier, content: @Composable () -> Unit) {
    val gap = AapsSpacing.small
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val space = gap.roundToPx()
        val full = constraints.maxWidth
        val wanted = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(full) }

        val rows = mutableListOf(mutableListOf<Int>())
        var used = 0
        wanted.forEachIndexed { index, width ->
            if (rows.last().isNotEmpty() && used + space + width > full) {
                rows.add(mutableListOf())
                used = 0
            }
            used += if (rows.last().isEmpty()) width else space + width
            rows.last().add(index)
        }

        val placed = rows.map { row ->
            val extra = (full - space * (row.size - 1) - row.sumOf { wanted[it] }) / row.size.coerceAtLeast(1)
            row.map { measurables[it].measure(Constraints.fixedWidth(wanted[it] + extra)) }
        }
        val heights = placed.map { row -> row.maxOfOrNull { it.height } ?: 0 }

        layout(full, heights.sum()) {
            var y = 0
            placed.forEachIndexed { rowIndex, row ->
                var x = 0
                row.forEach { chip ->
                    chip.placeRelative(x, y)
                    x += chip.width + space
                }
                y += heights[rowIndex]
            }
        }
    }
}
