package app.aaps.ui.compose.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.interfaces.overview.graph.BgRange
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalAapsScale
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.extensions.directionToDescription
import app.aaps.core.ui.extensions.directionToIcon
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.board.BoardKind
import app.aaps.ui.compose.overview.board.drawHatch
import app.aaps.ui.compose.overview.board.fieldColor
import app.aaps.ui.compose.overview.board.isLive
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.graphs.BgInfoUiState
import kotlinx.coroutines.flow.StateFlow

/**
 * The glucose, IOB and COB over a screen or a sheet where a dose is entered.
 *
 * autoISF build: a strip as wide as the screen in the colour of the glucose board, so the state is seen in the same way
 * everywhere. It stays at the top while the page under it scrolls. A state out of range is said in a word too, and an
 * old value has hatch lines and its age, never the colour of a range.
 */
@Composable
fun DialogStatusBar(
    bgInfo: BgInfoUiState,
    iob: IobUiState,
    cob: CobUiState,
    modifier: Modifier = Modifier
) {
    val bg = bgInfo.bgInfo
    val kind = when {
        bg == null                 -> BoardKind.NO_DATA
        bg.isOutdated              -> BoardKind.STALE
        bg.bgRange == BgRange.LOW  -> BoardKind.LOW
        bg.bgRange == BgRange.HIGH -> BoardKind.HIGH
        else                       -> BoardKind.IN_RANGE
    }
    val colors = kind.fieldColor()
    val hatch = AapsTheme.glucoseFieldColors.hatch
    CompositionLocalProvider(LocalContentColor provides colors.content) {
        // The parts go onto a second line when they do not fit. In one row the COB was cut off on a narrow screen with a
        // big font, and these numbers are what the dose is decided on.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge),
            itemVerticalAlignment = Alignment.CenterVertically,
            // Read the whole strip as one item instead of up to nine separate stops. No contentDescription here on
            // purpose: merging keeps the texts of the children, and setting one would drop them all.
            modifier = modifier
                .fillMaxWidth()
                .background(colors.container)
                .then(if (kind.isLive) Modifier else Modifier.clipToBounds().drawBehind { drawHatch(hatch) })
                .semantics(mergeDescendants = true) { }
                .padding(horizontal = AapsSpacing.extraLarge, vertical = AapsSpacing.small)
        ) {
            if (bg != null) {
                // The value speaks the whole reading, the arrow and the words beside it are part of it and stay quiet
                val bgSpoken = bgSpokenDescription(
                    bgText = bg.bgText,
                    range = bg.bgRange,
                    trend = bg.trendArrow?.let { stringResource(it.directionToDescription()) },
                    deltaText = bg.deltaText,
                    timeAgo = bgInfo.timeAgoText,
                    isOutdated = bg.isOutdated
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small), verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = bgSpoken }
                ) {
                    Text(
                        text = bg.bgText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        textDecoration = if (bg.isOutdated) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 1
                    )
                    // Draw the icon, not TrendArrow.symbol: that has no glyph for NONE or for the triple arrows. An old
                    // trend says nothing about now, so it is left out.
                    if (!bg.isOutdated) bg.trendArrow?.let {
                        Icon(
                            imageVector = it.directionToIcon(),
                            contentDescription = null,
                            // Scale with the text beside it, as the Text this replaced did.
                            modifier = Modifier.size(AapsSpacing.trendArrowSize * LocalAapsScale.current)
                        )
                    }
                    val word = when (kind) {
                        BoardKind.LOW   -> stringResource(UiStrings.board_low)
                        BoardKind.HIGH  -> stringResource(UiStrings.board_high)
                        BoardKind.STALE -> stringResource(UiStrings.board_old_value)
                        else            -> null
                    }
                    Text(text = listOfNotNull(word, bgInfo.timeAgoText.takeIf { it.isNotEmpty() }).joinToString(", "), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
            } else Text(text = stringResource(UiStrings.board_no_data), style = MaterialTheme.typography.bodyMedium)
            if (iob.text.isNotEmpty()) Value(Modifier.align(Alignment.CenterVertically), stringResource(CoreUiStrings.iob), iob.text)
            if (cob.text.isNotEmpty()) Value(Modifier.align(Alignment.CenterVertically), stringResource(CoreUiStrings.cob), cob.text)
        }
    }
}

/** A name and its value on one line. */
@Composable
private fun Value(modifier: Modifier, name: String, value: String) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small), verticalAlignment = Alignment.CenterVertically) {
        Text(text = name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** autoISF build: what the strip shows, for a screen that does not get it as a parameter. */
@Immutable
data class GlucoseStripData(val bgInfo: BgInfoUiState, val iob: IobUiState, val cob: CobUiState)

/** autoISF build: null where nobody provides it (previews, tests, the history browser): then there is no strip. */
val LocalGlucoseStrip = compositionLocalOf<GlucoseStripData?> { null }

/** autoISF build: the strip from [LocalGlucoseStrip]. */
@Composable
fun GlucoseStrip(modifier: Modifier = Modifier) {
    LocalGlucoseStrip.current?.let { DialogStatusBar(it.bgInfo, it.iob, it.cob, modifier) }
}

/** autoISF build: gives [content] the values of the strip while it is shown. */
@Composable
fun ProvideGlucoseStrip(bgInfo: StateFlow<BgInfoUiState>, iob: StateFlow<IobUiState>, cob: StateFlow<CobUiState>, content: @Composable () -> Unit) {
    val bgState by bgInfo.collectAsStateWithLifecycle()
    val iobState by iob.collectAsStateWithLifecycle()
    val cobState by cob.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalGlucoseStrip provides GlucoseStripData(bgState, iobState, cobState), content = content)
}
