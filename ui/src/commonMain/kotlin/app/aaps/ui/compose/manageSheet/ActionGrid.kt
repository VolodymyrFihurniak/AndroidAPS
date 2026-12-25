package app.aaps.ui.compose.manageSheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.keys.interfaces.ClientRole
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.stringResource

/*
 * autoISF build: the parts the "Add" sheet and the "Manage" page are made of: a title of a group, a grid of two
 * columns and a card for one action.
 */

/**
 * A group of cards in two columns, the cards of a row of equal height. When a word of one card would not fit in half of
 * the width (a narrow phone, a big font, a long language), the cards of the group get the whole width instead, so a
 * word never breaks. Items this phone's role cannot use are left out before the layout (see [GridSectionScope.add]),
 * so no gap is left; [header] is drawn only when an item is left.
 */
@Composable
internal fun GridSection(
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    content: GridSectionScope.() -> Unit
) {
    val items = GridSectionScope(LocalClientRole.current).apply(content).items
    if (items.isEmpty()) return
    header?.invoke()
    val gap = AapsSpacing.medium
    Layout(
        content = { items.forEach { item -> item(Modifier) } },
        modifier = modifier.fillMaxWidth()
    ) { cards, constraints ->
        val gapPx = gap.roundToPx()
        val half = (constraints.maxWidth - gapPx) / 2
        // The minimal width of a card is that of its longest word with the icon and the padding
        val columns = if (cards.all { it.minIntrinsicWidth(Constraints.Infinity) <= half }) 2 else 1
        val cardWidth = if (columns == 2) half else constraints.maxWidth
        val rows = cards.chunked(columns).map { row ->
            val height = row.maxOf { it.maxIntrinsicHeight(cardWidth) }
            row.map { it.measure(Constraints.fixed(cardWidth, height)) }
        }
        layout(constraints.maxWidth, rows.sumOf { it.first().height } + gapPx * (rows.size - 1)) {
            var y = 0
            rows.forEach { row ->
                row.forEachIndexed { column, card -> card.placeRelative(column * (cardWidth + gapPx), y) }
                y += row.first().height + gapPx
            }
        }
    }
}

internal class GridSectionScope(private val role: ClientRole) {

    val items = mutableListOf<@Composable (Modifier) -> Unit>()

    /** Adds [item], unless it opens [elementType] and this phone's role cannot use that (the master would refuse it). */
    fun add(elementType: ElementType? = null, item: @Composable (Modifier) -> Unit) {
        if (elementType == null || role.allows(elementType.role)) items.add(item)
    }
}

/** The title of a group of actions. A heading, so a screen reader can jump between the groups. */
@Composable
internal fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .semantics { heading() }
            .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
    )
}

/**
 * One action: its icon and name. With [big] the icon stands in a circle and [sub] says in a few words what the action
 * does; the card is then higher.
 */
@Composable
internal fun ActionCard(
    text: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sub: String? = null,
    enabled: Boolean = true,
    big: Boolean = false
) {
    Card(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (big) BIG_CARD_HEIGHT else SMALL_CARD_HEIGHT)
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
        ) {
            if (big) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(ICON_CIRCLE)
                        .background(color = color.copy(alpha = CIRCLE_ALPHA), shape = CircleShape)
                ) {
                    Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(ICON_SIZE))
                }
            } else {
                Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(ICON_SIZE))
            }
            Column {
                Text(text = text, style = if (big) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                if (sub != null) Text(text = sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "This phone is in read-only mode on the main phone": a chosen state, so a calm colour instead of the error one. */
@Composable
internal fun ReadOnlyRoleBanner() {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = AapsSpacing.xxLarge, vertical = AapsSpacing.large),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
        ) {
            Icon(imageVector = Icons.Default.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                text = stringResource(CoreUiStrings.client_read_only_banner),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

private val BIG_CARD_HEIGHT = 72.dp
private val SMALL_CARD_HEIGHT = 48.dp
private val ICON_CIRCLE = 40.dp
private val ICON_SIZE = 20.dp
private const val CIRCLE_ALPHA = 0.14f

/** The alpha of an action that cannot be used now. */
internal const val DISABLED_ALPHA = 0.38f
