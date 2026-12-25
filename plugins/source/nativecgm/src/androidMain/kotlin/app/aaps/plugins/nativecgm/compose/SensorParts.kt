package app.aaps.plugins.nativecgm.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aaps.core.data.time.T
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.plugins.nativecgm.R

/** What a card says at a glance. */
internal enum class Tone { PLAIN, INFO, WARNING, BAD }

@Composable
internal fun Tone.container(): Color = when (this) {
    Tone.PLAIN   -> MaterialTheme.colorScheme.surfaceContainerHigh
    Tone.INFO    -> MaterialTheme.colorScheme.primaryContainer
    Tone.WARNING -> AapsTheme.generalColors.statusWarning.copy(alpha = WARNING_ALPHA).compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh)
    Tone.BAD     -> MaterialTheme.colorScheme.errorContainer
}

@Composable
internal fun Tone.accent(): Color = when (this) {
    Tone.PLAIN   -> MaterialTheme.colorScheme.onSurfaceVariant
    Tone.INFO    -> MaterialTheme.colorScheme.primary
    Tone.WARNING -> AapsTheme.generalColors.statusWarning
    Tone.BAD     -> MaterialTheme.colorScheme.error
}

/** A page: the cards scroll, [buttons] stay at the bottom. */
@Composable
internal fun SensorPage(buttons: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AapsSpacing.extraLarge, vertical = AapsSpacing.medium),
            content = content
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.small),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AapsSpacing.extraLarge, vertical = AapsSpacing.medium),
            content = buttons
        )
    }
}

@Composable
internal fun SensorCard(tone: Tone = Tone.PLAIN, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val body = @Composable {
        Column(
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            modifier = Modifier
                .fillMaxWidth()
                .padding(CARD_PADDING),
            content = content
        )
    }
    if (onClick == null) Surface(color = tone.container(), shape = MaterialTheme.shapes.large, modifier = modifier, content = body)
    else Surface(onClick = onClick, color = tone.container(), shape = MaterialTheme.shapes.large, modifier = modifier, content = body)
}

/** What is going on, and what to do about it. Read out when it changes. */
@Composable
internal fun StateCard(tone: Tone, icon: ImageVector?, title: String, text: String, leading: (@Composable () -> Unit)? = null) {
    SensorCard(tone, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
            leading?.invoke()
            if (icon != null) Icon(imageVector = icon, contentDescription = null, tint = tone.accent(), modifier = Modifier.size(STATE_ICON))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                if (text.isNotEmpty()) Text(text = text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A card that opens something: its title and what it says now. */
@Composable
internal fun LinkCard(title: String, text: String, onClick: () -> Unit) {
    SensorCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A name on the left, its value on the right. The value goes under the name when both are long. */
@Composable
internal fun ValueRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large), modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            text = value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = valueColor,
            textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
internal fun MainButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = BUTTON_HEIGHT)) { Text(text, textAlign = TextAlign.Center) }
}

@Composable
internal fun OtherButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = BUTTON_HEIGHT)) { Text(text, textAlign = TextAlign.Center) }
}

/** A length of time in the two units that matter: days and hours, hours and minutes, or minutes. */
@Composable
internal fun durationText(ms: Long): String {
    val minutes = (ms / T.mins(1).msecs()).coerceAtLeast(0)
    return when {
        minutes < 60      -> stringResource(R.string.native_cgm_minutes, minutes.toInt())
        minutes < 24 * 60 -> stringResource(R.string.native_cgm_hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
        else              -> stringResource(R.string.native_cgm_days_hours, (minutes / (24 * 60)).toInt(), (minutes / 60 % 24).toInt())
    }
}

/** A time that is left, rounded up: "0 min left" would be wrong until it is over. */
internal fun leftMs(untilMs: Long, now: Long): Long = (untilMs - now).let { if (it <= 0) 0 else it + T.mins(1).msecs() - 1 }

private const val WARNING_ALPHA = 0.18f
private val CARD_PADDING = 14.dp
private val STATE_ICON = 34.dp
private val BUTTON_HEIGHT = 48.dp
