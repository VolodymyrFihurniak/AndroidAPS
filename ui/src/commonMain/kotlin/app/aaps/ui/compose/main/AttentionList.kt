package app.aaps.ui.compose.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.compose.AapsSpacing

/** autoISF build: something the user has to do now, with the place where it is done. */
@Immutable
data class AttentionItem(val icon: ImageVector, val title: String, val text: String, val onClick: () -> Unit)

/**
 * autoISF build: what needs the user, in words, under the glucose board: a request of the open loop, a problem of the
 * glucose source, missing permissions, a pump that is not set up. Before, these took turns on one button of the bottom
 * bar, and only the first of them was seen. With nothing to do the list takes no room.
 */
@Composable
fun AttentionList(items: List<AttentionItem>, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.small),
        modifier = modifier.padding(start = AapsSpacing.large, end = AapsSpacing.large, top = AapsSpacing.medium)
    ) {
        for (item in items) Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            modifier = Modifier
                .fillMaxWidth()
                .clip(SHAPE)
                .background(MaterialTheme.colorScheme.errorContainer)
                .clickable(role = Role.Button, onClick = item.onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
        ) {
            val color = MaterialTheme.colorScheme.onErrorContainer
            Icon(imageVector = item.icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color)
                if (item.text.isNotEmpty()) Text(text = item.text, style = MaterialTheme.typography.bodySmall, color = color)
            }
            Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        }
    }
}

private val SHAPE = RoundedCornerShape(14.dp)
