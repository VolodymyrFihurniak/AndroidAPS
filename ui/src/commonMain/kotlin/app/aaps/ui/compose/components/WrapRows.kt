package app.aaps.ui.compose.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.compose.AapsSpacing

/**
 * autoISF build: items in rows. An item is at least as wide as its text on one line, and the items of a row share
 * what is left of it. A `FlowRow` with weights gives all items of a row the same width, and then a long word is broken.
 *
 * @param rowGap space between two rows. Chips need none, their touch size keeps them apart.
 */
@Composable
internal fun WrapRows(modifier: Modifier = Modifier, rowGap: Dp = 0.dp, content: @Composable () -> Unit) {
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
        val between = rowGap.roundToPx()

        layout(full, heights.sum() + between * (rows.size - 1)) {
            var y = 0
            placed.forEachIndexed { rowIndex, row ->
                var x = 0
                row.forEach { item ->
                    item.placeRelative(x, y)
                    x += item.width + space
                }
                y += heights[rowIndex] + between
            }
        }
    }
}
