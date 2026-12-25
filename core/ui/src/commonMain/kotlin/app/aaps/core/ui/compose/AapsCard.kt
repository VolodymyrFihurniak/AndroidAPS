package app.aaps.core.ui.compose

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

/**
 * AAPS card component that stands out from the background in light and dark mode.
 *
 * autoISF build: a flat card in the tone and with the corners of the groups of rows (see [ListGroup]). Before, it was an
 * elevated card. Its shadow could not be seen on a dark page and was a grey edge on a white one.
 *
 * @param modifier Modifier to be applied to the card
 * @param selected Whether the card is in selected state (uses secondaryContainer color)
 * @param onClick Makes the whole card one button; null for a card that is not clickable
 * @param content The content of the card
 *
 * @see AapsCardPreview
 * @see AapsCardSelectedPreview
 */
@Composable
fun AapsCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    // Selected was only the container colour. Said only when on: "not selected" on every card
    // of every list, outside remove mode, would bury the content.
    val cardModifier = if (selected) modifier.semantics { this.selected = true } else modifier
    val colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
    FlatCard(modifier = cardModifier, onClick = onClick, colors = colors, content = content)
}

/** autoISF build: a card without a shadow, in the tone and with the corners of the groups of rows. */
@Composable
fun FlatCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    colors: CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    content: @Composable ColumnScope.() -> Unit
) {
    if (onClick != null) Card(onClick = onClick, modifier = modifier, shape = GROUP_SHAPE, colors = colors, content = content)
    else Card(modifier = modifier, shape = GROUP_SHAPE, colors = colors, content = content)
}
