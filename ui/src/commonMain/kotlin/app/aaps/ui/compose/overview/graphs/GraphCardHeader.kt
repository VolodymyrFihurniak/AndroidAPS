package app.aaps.ui.compose.overview.graphs

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.ListHeading
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/** autoISF build: the ranges the graph card offers, in minutes. 24 h is the whole loaded range. */
internal val GRAPH_CARD_RANGES_MINUTES = listOf(180.0, 360.0, 720.0, 1440.0)

/** autoISF build: the layers of the BG graph and of the strip under it, in the order of the switches of the graph card. */
internal val GRAPH_CARD_LAYERS = listOf(
    SeriesType.PREDICTIONS, SeriesType.BG_PARABOLA, SeriesType.LEARNED_EXPECTED, SeriesType.LEARNED_PREDICTION,
    SeriesType.IOB, SeriesType.COB, SeriesType.BASAL, SeriesType.ACTIVITY
)

/**
 * autoISF build: the top of the graph card on a phone: the buttons for the time range and one button "Layers". It opens
 * a sheet with a switch for every layer. A switch is the legend of its layer too: it has the colour and the line of the layer.
 * The sheet stays open, so several layers can be switched one after another. The history browser is in the bottom bar.
 */
@Composable
internal fun GraphCardHeader(
    rangeMinutes: Double,
    onRangeSelected: (Double) -> Unit,
    bgOverlays: List<SeriesType>,
    modifier: Modifier = Modifier,
    /** autoISF build: true while the personal prediction plugin is on; only then its two layers have switches */
    learnedAvailable: Boolean = false,
    /** autoISF build: shows or hides a layer. Null in simple mode: the switches then only show what is drawn. */
    onToggleLayer: ((SeriesType) -> Unit)? = null
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // With a big font on a narrow screen the word would take the room of the ranges
        val showLabel = maxWidth >= LAYERS_LABEL_MIN_CARD_WIDTH * LocalDensity.current.fontScale.coerceAtLeast(1f)
        Row(
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RANGE_BAND_SHAPE)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(AapsSpacing.extraSmall)
            ) {
                for (minutes in GRAPH_CARD_RANGES_MINUTES) RangeButton(
                    label = stringResource(UiStrings.graph_range_hours, (minutes / 60).toInt()),
                    selected = minutes == rangeMinutes,
                    onClick = { onRangeSelected(minutes) },
                    modifier = Modifier.weight(1f)
                )
            }
            LayersButton(showLabel, bgOverlays, learnedAvailable, onToggleLayer)
        }
    }
}

/** The narrowest card, at the normal font size, where the Layers button still has its word. */
private val LAYERS_LABEL_MIN_CARD_WIDTH = 260.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayersButton(
    showLabel: Boolean,
    bgOverlays: List<SeriesType>,
    learnedAvailable: Boolean,
    onToggleLayer: ((SeriesType) -> Unit)?
) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val label = stringResource(UiStrings.graph_layers)
    Box {
        Surface(
            onClick = { open = true },
            shape = FilterChipDefaults.shape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier
                .heightIn(min = FilterChipDefaults.Height)
                .semantics { role = Role.Button }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small),
                modifier = Modifier.padding(horizontal = AapsSpacing.medium, vertical = AapsSpacing.small)
            ) {
                Icon(
                    imageVector = Icons.Filled.Layers,
                    contentDescription = if (showLabel) null else label,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(AapsSpacing.chipIconSize)
                )
                if (showLabel) Text(text = label, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
        if (open) ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = AapsSpacing.large)
            ) {
                ListHeading(stringResource(UiStrings.graph_layers_title))
                // Grey switches need a reason
                if (onToggleLayer == null) Text(
                    text = stringResource(UiStrings.graph_layers_simple_mode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = AapsSpacing.extraLarge, end = AapsSpacing.extraLarge, bottom = AapsSpacing.medium)
                )
                ListGroup {
                    for (layer in GRAPH_CARD_LAYERS) {
                        if (layer in LEARNED_LAYERS && !learnedAvailable) continue
                        LayerSwitch(
                            style = layerStyle(layer),
                            label = layerLabel(layer),
                            selected = layer in bgOverlays,
                            onClick = onToggleLayer?.let { toggle -> { toggle(layer) } }
                        )
                    }
                }
            }
        }
    }
}

private val LEARNED_LAYERS = setOf(SeriesType.LEARNED_EXPECTED, SeriesType.LEARNED_PREDICTION)

private data class LayerStyle(val color: Color, val mark: LegendMark)

@Composable
private fun layerStyle(layer: SeriesType): LayerStyle = when (layer) {
    SeriesType.PREDICTIONS        -> LayerStyle(AapsTheme.generalColors.iobPrediction, LegendMark.DASHED)
    SeriesType.BG_PARABOLA        -> LayerStyle(AapsTheme.generalColors.bgParabola, LegendMark.LINE)
    SeriesType.LEARNED_EXPECTED   -> LayerStyle(AapsTheme.generalColors.learnedPrediction, LegendMark.LINE)
    SeriesType.LEARNED_PREDICTION -> LayerStyle(AapsTheme.generalColors.learnedPrediction, LegendMark.DASHED)
    SeriesType.IOB                -> LayerStyle(AapsTheme.generalColors.iobPrediction, LegendMark.SQUARE)
    SeriesType.COB                -> LayerStyle(AapsTheme.generalColors.cobPrediction, LegendMark.SQUARE)
    SeriesType.BASAL              -> LayerStyle(AapsTheme.elementColors.tempBasal, LegendMark.SQUARE)
    SeriesType.ACTIVITY           -> LayerStyle(AapsTheme.elementColors.activity, LegendMark.LINE)
    else                          -> LayerStyle(MaterialTheme.colorScheme.onSurfaceVariant, LegendMark.LINE)
}

@Composable
private fun layerLabel(layer: SeriesType): String = when (layer) {
    SeriesType.PREDICTIONS        -> stringResource(UiStrings.graph_layer_predictions)
    SeriesType.BG_PARABOLA        -> stringResource(UiStrings.graph_layer_parabola)
    SeriesType.LEARNED_EXPECTED   -> stringResource(UiStrings.graph_layer_gru)
    SeriesType.LEARNED_PREDICTION -> stringResource(UiStrings.graph_layer_linear)
    SeriesType.IOB                -> stringResource(CoreUiStrings.iob)
    SeriesType.COB                -> stringResource(CoreUiStrings.cob)
    SeriesType.BASAL              -> stringResource(UiStrings.basal_card)
    SeriesType.ACTIVITY           -> stringResource(UiStrings.graph_layer_activity)
    else                          -> layer.name
}

/** autoISF build: one switch of a layer. Off, its mark is faded, so the sheet still reads as the legend of what is drawn. */
@Composable
private fun LayerSwitch(style: LayerStyle, label: String, selected: Boolean, onClick: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = selected, enabled = onClick != null, role = Role.Switch) { onClick?.invoke() }
            .heightIn(min = LAYER_MIN_HEIGHT)
            .padding(horizontal = AapsSpacing.large)
    ) {
        LegendMarkIcon(if (selected) style.color else style.color.copy(alpha = FADED_MARK_ALPHA), style.mark)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        // The press is on the row
        Switch(checked = selected, onCheckedChange = null, enabled = onClick != null)
    }
}

private val LAYER_MIN_HEIGHT = 52.dp

/** How strong the mark of a layer that is off stays. */
private const val FADED_MARK_ALPHA = 0.35f

/**
 * autoISF build: one range button ("3 h"). Not a FilterChip: a chip keeps about 32 dp of padding around its label,
 * so with a big system font on a narrow screen (Samsung "display size" and "font size") "12 h" broke into two lines.
 * Here the label always stays on one line and gets smaller when it does not fit.
 */
@Composable
private fun RangeButton(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelLarge
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RANGE_SHAPE,
        // autoISF build: the chosen range is ink on a grey band: the light grey before was hard to tell from the others
        color = if (selected) colors.primary else colors.surfaceContainerHighest,
        modifier = modifier
            .heightIn(min = FilterChipDefaults.Height)
            .semantics { role = Role.RadioButton }
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = AapsSpacing.small)) {
            BasicText(
                text = label,
                style = labelStyle.copy(
                    color = if (selected) colors.onPrimary else colors.onSurface,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = RANGE_LABEL_MIN_SIZE, maxFontSize = labelStyle.fontSize, stepSize = 1.sp)
            )
        }
    }
}

/** The smallest size a range label shrinks to before it is cut. */
private val RANGE_LABEL_MIN_SIZE = 9.sp
private val RANGE_BAND_SHAPE = RoundedCornerShape(14.dp)
private val RANGE_SHAPE = RoundedCornerShape(10.dp)

private enum class LegendMark { LINE, DASHED, SQUARE }

@Composable
private fun LegendMarkIcon(color: Color, mark: LegendMark) {
    Canvas(modifier = Modifier.size(width = 16.dp, height = 10.dp)) {
        val y = size.height / 2
        when (mark) {
            LegendMark.SQUARE -> drawRect(color)
            LegendMark.LINE   -> drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
            LegendMark.DASHED -> drawLine(
                color, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
            )
        }
    }
}
