package app.aaps.core.ui.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/*
 * autoISF build: the actions of a page that has a list and an editor. They stand under the page and cover nothing, where a
 * floating pill and a floating "play" button lay over the last field. The main button says in words what it does.
 */

private val MAIN_HEIGHT = 56.dp
private val SIDE_SIZE = 48.dp
private const val DISABLED_ALPHA = 0.38f

/** The bar under a page. Put it in the `bottomBar` of the page, or under the content with [inScaffold] false. */
@Composable
fun PageActionBar(modifier: Modifier = Modifier, inScaffold: Boolean = true, content: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = (if (inScaffold) Modifier.bottomBarSafeArea() else Modifier)
                .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** The main action, as wide as the place that is left. [iconDescription] is the action for a screen reader when [text] does not name it. */
@Composable
fun RowScope.PageMainAction(text: String, onClick: () -> Unit, enabled: Boolean = true, icon: ImageVector? = null, iconDescription: String? = null) {
    Button(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium),
        modifier = Modifier
            .weight(1f)
            .heightIn(min = MAIN_HEIGHT)
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = iconDescription, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(AapsSpacing.medium))
        }
        Text(text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** An action beside the main one: an icon in a frame. [removes] paints it red. */
@Composable
fun PageSideAction(icon: ImageVector, contentDescription: String, onClick: () -> Unit, enabled: Boolean = true, removes: Boolean = false) {
    val color = if (removes) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val shown = if (enabled) color else MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = color, disabledContentColor = shown),
        border = BorderStroke(1.dp, shown),
        modifier = Modifier.size(SIDE_SIZE)
    ) { Icon(imageVector = icon, contentDescription = contentDescription) }
}
