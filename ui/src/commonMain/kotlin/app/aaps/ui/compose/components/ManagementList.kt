package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.aaps.core.ui.compose.ListGroup

/**
 * autoISF build: which row of a [ManagementList] is chosen. Hoisted, because each screen decides itself whether a choice
 * holds: with unsaved changes it goes back to the row it was on.
 */
@Stable
class ListSelection(initialPage: Int, private val pageCount: () -> Int) {

    private var chosen by mutableIntStateOf(initialPage)

    /** Never past the end, also in the moment after a row was deleted */
    val currentPage: Int get() = chosen.coerceIn(0, (pageCount() - 1).coerceAtLeast(0))

    fun select(page: Int) {
        chosen = page
    }
}

@Composable
fun rememberListSelection(initialPage: Int, pageCount: () -> Int): ListSelection {
    val count by rememberUpdatedState(pageCount)
    return remember { ListSelection(initialPage) { count() } }
}

/**
 * What a row of [ManagementList] has to know.
 *
 * @param page the place of the row. While the rows are put in order this is the place in the *working* order, which is
 *        not the index of the data.
 * @param isSelected the row is the chosen one
 * @param isReordering the rows are being put in order: a row has no click of its own then
 * @param orderButtons the buttons that move the row up and down, null when the rows are not being put in order
 */
data class ListItemState(
    val page: Int,
    val isSelected: Boolean,
    val isReordering: Boolean = false,
    val orderButtons: (@Composable () -> Unit)? = null
)

/**
 * The mode in which the rows are put in order.
 *
 * The caller owns the working order and saves it once the mode is left, so a long reshuffle costs one write rather than
 * one per step.
 *
 * @param itemCount rows in the working order. The list of data can grow while the mode is open, and a move past the end
 *        of the *working* order would be refused.
 * @param itemKey tells a row from the others while it moves, so the buttons under the finger stay with it
 * @param onMove moves one step. False when the move was refused.
 * @param positionDescription for a screen reader, "Position 3 of 7"
 * @param canMove false for a pinned row: it can neither be moved nor displaced
 */
data class ListReorderConfig(
    val itemCount: Int,
    val itemKey: (page: Int) -> Any,
    val onMove: (fromPage: Int, toPage: Int) -> Boolean,
    val moveEarlierLabel: String,
    val moveLaterLabel: String,
    val positionDescription: (page: Int) -> String,
    val canMove: (page: Int) -> Boolean = { true }
)

/**
 * autoISF build: the profiles, insulins, temporary targets or quick boluses, all in sight, one under the other.
 *
 * They were cards in a carousel. It showed one card and slivers of two others, so nobody saw how many there are, and to
 * find one meant to swipe through all.
 */
@Composable
fun ManagementList(
    selection: ListSelection,
    itemCount: Int,
    modifier: Modifier = Modifier,
    reorder: ListReorderConfig? = null,
    row: @Composable (ListItemState) -> Unit
) {
    ListGroup(modifier = modifier) {
        val count = reorder?.itemCount ?: itemCount
        for (page in 0 until count) key(reorder?.itemKey?.invoke(page) ?: page) {
            row(
                ListItemState(
                    page = page,
                    isSelected = selection.currentPage == page,
                    isReordering = reorder != null,
                    orderButtons = reorder?.let { config -> { OrderButtons(page, config) { selection.select(it) } } }
                )
            )
        }
    }
}

@Composable
private fun OrderButtons(page: Int, config: ListReorderConfig, onMoved: (Int) -> Unit) {
    fun move(target: Int) {
        if (config.onMove(page, target)) onMoved(target)
    }
    // A move needs both ends free: a pinned row cannot be moved, and cannot be displaced either
    val movable = config.canMove(page)
    val position = config.positionDescription(page)
    Row(modifier = Modifier.semantics { stateDescription = position }) {
        IconButton(onClick = { move(page - 1) }, enabled = movable && page > 0 && config.canMove(page - 1)) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = config.moveEarlierLabel)
        }
        IconButton(onClick = { move(page + 1) }, enabled = movable && page < config.itemCount - 1 && config.canMove(page + 1)) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = config.moveLaterLabel)
        }
    }
}
