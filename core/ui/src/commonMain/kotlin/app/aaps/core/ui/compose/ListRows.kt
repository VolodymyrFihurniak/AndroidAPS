package app.aaps.core.ui.compose

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** autoISF build: the name of a group of rows. */
@Composable
fun ListHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(start = AapsSpacing.extraLarge, end = AapsSpacing.extraLarge, top = AapsSpacing.large, bottom = AapsSpacing.medium)
    )
}

/**
 * autoISF build: rows that belong together, on one flat rounded surface without a shadow. A group in which nothing is
 * drawn (a hidden setting draws nothing) takes no room at all.
 */
@Composable
fun ListGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = GROUP_SHAPE,
        modifier = modifier
            .goneWhenEmpty(AapsSpacing.medium)
            .padding(horizontal = AapsSpacing.large)
            .fillMaxWidth()
    ) {
        Column(content = content)
    }
}

/** Adds [gap] under the content, but only when the content is there. */
private fun Modifier.goneWhenEmpty(gap: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    if (placeable.height == 0) layout(0, 0) {}
    else layout(placeable.width, placeable.height + gap.roundToPx()) { placeable.placeRelative(0, 0) }
}

/**
 * autoISF build: one row of a list: what it is, under it the state it is in now, and on the right a short value. The
 * state is said in the row, so the page behind it often does not have to be opened.
 *
 * With a big font the value goes under the name, so neither is cut.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    value: String? = null,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxTextLines: Int = Int.MAX_VALUE,
    trailing: (@Composable () -> Unit)? = null,
    /** In place of [icon], for example a radio button */
    leading: (@Composable () -> Unit)? = null,
    /** Under the text, for example how much of the time is over */
    below: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    /** The row leads to a page. False when a press only chooses it. */
    opensPage: Boolean = true,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val valueBelow = LocalDensity.current.fontScale >= VALUE_BELOW_FROM
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large),
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.combinedClickable(enabled = enabled, role = Role.Button, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
    ) {
        if (leading != null) leading()
        else if (icon != null) Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!text.isNullOrEmpty())
                Text(text = text, style = MaterialTheme.typography.bodyMedium, color = textColor, maxLines = maxTextLines, overflow = TextOverflow.Ellipsis)
            if (valueBelow && !value.isNullOrEmpty()) Value(value)
            below?.invoke()
        }
        if (!valueBelow && !value.isNullOrEmpty()) Value(value)
        trailing?.invoke()
        if (onClick != null && opensPage && trailing == null)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Value(value: String) = Text(text = value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)

/**
 * autoISF build: a message inside a screen, with what to do about it. [strong] is for what needs an act of the user, it
 * is drawn in the colours of an error. The sign and the words say the same without the colour.
 */
@Composable
fun NoticeCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    strong: Boolean = false,
    /** Something to know before trusting what stands below, but nothing is wrong */
    warning: Boolean = false,
    action: (@Composable () -> Unit)? = null
) {
    Surface(
        color = when {
            strong  -> MaterialTheme.colorScheme.errorContainer
            warning -> warningContainerColor()
            else    -> MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = when {
            strong  -> MaterialTheme.colorScheme.onErrorContainer
            warning -> onWarningContainerColor()
            else    -> MaterialTheme.colorScheme.onSurface
        },
        shape = GROUP_SHAPE,
        modifier = modifier
            .goneWhenEmpty(AapsSpacing.medium)
            .padding(horizontal = AapsSpacing.large)
            .fillMaxWidth()
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large), modifier = Modifier.padding(AapsSpacing.large)) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (!text.isNullOrEmpty()) Text(text = text, style = MaterialTheme.typography.bodyMedium)
                action?.invoke()
            }
        }
    }
}

/** The corners of every group of rows and of a card that stands among them */
val GROUP_SHAPE = RoundedCornerShape(18.dp)
private const val VALUE_BELOW_FROM = 1.5f
private const val DISABLED_ALPHA = 0.38f
