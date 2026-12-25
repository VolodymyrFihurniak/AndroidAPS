package app.aaps.ui.compose.overview.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.RM
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.icons.IcAs
import app.aaps.core.ui.compose.icons.IcLoopDisconnected
import app.aaps.core.ui.compose.icons.IcLoopPaused
import app.aaps.core.ui.compose.icons.IcLoopReconnect
import app.aaps.core.ui.compose.icons.IcSmb
import app.aaps.core.ui.compose.icons.IcTbrHigh
import app.aaps.core.ui.compose.icons.IcTbrLow
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.toColor
import app.aaps.ui.compose.overview.chips.toIcon
import kotlin.math.abs

/*
 * autoISF build: the Loop sheet (the design the user approved, version 3). From the top: what is in effect when it is a pause
 * or a pump that is off, with the one button that cancels it; the modes in one row (closed, open, LGS, off); a card "Temporary"
 * with one line for a pause and one for a pump off; and the last run with the runs of the last hour. Every button asks for the
 * PIN and the confirmation as before (see TileSheetSource). "Off" is the running mode "Loop disabled", which has no end.
 */

private val PAUSE_MINUTES = listOf(60, 120, 180)

private val ICON_ROW = 18.dp
private val ICON_LINE = 20.dp
private val ICON_TILE = 28.dp
private val ICON_BUTTON = 20.dp
private val ICON_PLAY = 16.dp
private val TILE_MIN_HEIGHT = 72.dp
private val CHIP_WIDTH = 56.dp
private val CHIP_HEIGHT = 36.dp

/** From this font scale on the mode tiles are two in a row, and the chips of a line go under its name. */
private const val BIG_FONT_SCALE = 1.15f
private const val TILES_NORMAL = 4
private const val TILES_BIG_FONT = 2

/** A control the user may not use (a client without the right) is drawn like a disabled one. */
private const val NOT_ALLOWED_ALPHA = 0.38f

/** The last run and its hour, when the loop does not run: the numbers are old. */
private const val OLD_RUN_ALPHA = 0.6f
private const val OLD_STRIP_ALPHA = 0.45f

/** The note under the title of the in-effect card. */
private const val NOTE_ALPHA = 0.75f

/** The strip of runs: the height, the profile line from the top, and the height of the bar for 50 % more or less. */
private val STRIP_HEIGHT = 56.dp
private val STRIP_PROFILE_Y = 30.dp
private val STRIP_REACH_50 = 18.dp
private val STRIP_REACH_MAX = 26.dp
private val STRIP_REACH_MIN = 2.dp
private val STRIP_SMB_Y = 6.dp
private val STRIP_SMB_RADIUS = 4.dp
private const val STRIP_BAR_ALPHA = 0.55f
private const val STRIP_FLAT_ALPHA = 0.5f

@Composable
private fun RM.Mode.label(): String = stringResource(
    when (this) {
        RM.Mode.CLOSED_LOOP       -> CoreUiStrings.closedloop
        RM.Mode.OPEN_LOOP         -> CoreUiStrings.openloop
        RM.Mode.CLOSED_LOOP_LGS   -> CoreUiStrings.lowglucosesuspend
        RM.Mode.DISABLED_LOOP     -> CoreUiStrings.disabled_loop
        RM.Mode.SUPER_BOLUS       -> CoreUiStrings.superbolus
        RM.Mode.DISCONNECTED_PUMP -> InterfacesStrings.pump_disconnected
        RM.Mode.SUSPENDED_BY_PUMP -> CoreUiStrings.pump_suspended
        RM.Mode.SUSPENDED_BY_USER -> InterfacesStrings.loopsuspended
        RM.Mode.SUSPENDED_BY_DST  -> CoreUiStrings.loop_suspended_by_dst
        RM.Mode.RESUME            -> CoreUiStrings.resumeloop
    }
)

/** The short name of a mode in its tile. */
@Composable
internal fun RM.Mode.shortLabel(): String = stringResource(
    when (this) {
        RM.Mode.CLOSED_LOOP     -> UiStrings.sheet_loop_short_closed
        RM.Mode.OPEN_LOOP       -> UiStrings.sheet_loop_short_open
        RM.Mode.CLOSED_LOOP_LGS -> UiStrings.sheet_loop_short_lgs
        else                    -> UiStrings.sheet_loop_short_off
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoopSheetBody(
    state: LoopSheetState,
    autosensText: String,
    commandsAllowed: Boolean,
    onMode: (RM.Mode, Int) -> Unit,
    onRunNow: () -> Unit,
    onDetails: () -> Unit,
    untilText: (Int) -> String = { "" },
    /** autoISF build: opens the explanation of the sensitivity; null when there is none */
    onAutosens: (() -> Unit)? = null
) {
    val mode = state.mode
    TileSheetBody(
        icon = mode?.toIcon() ?: ElementType.RUNNING_MODE.icon(),
        iconColor = mode?.toColor() ?: MaterialTheme.colorScheme.outline,
        title = stringResource(CoreUiStrings.loop),
        status = if (state.lastRunText.isNotEmpty()) stringResource(UiStrings.sheet_loop_run, state.lastRunText) else mode?.label().orEmpty()
    ) {
        if (mode != null && state.inEffect != null)
            InEffectCard(mode, state.inEffect, state.canResume, commandsAllowed) { onMode(RM.Mode.RESUME, 0) }
        if (state.loopModes.isNotEmpty() || state.canStop)
            SheetCard {
                SheetTitle(stringResource(UiStrings.sheet_loop_mode))
                ModeTiles(state, commandsAllowed, onMode)
            }
        if (state.canSuspend || state.canDisconnect)
            SheetCard {
                SheetTitle(stringResource(UiStrings.sheet_loop_temp))
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                    if (state.canSuspend)
                        TempLine(
                            icon = IcLoopPaused, iconColor = RM.Mode.DISABLED_LOOP.toColor(),
                            title = stringResource(if (mode == RM.Mode.SUSPENDED_BY_USER) UiStrings.sheet_loop_pause_more else UiStrings.sheet_loop_pause_group),
                            labels = PAUSE_MINUTES.map { stringResource(UiStrings.sheet_hours, it / 60) },
                            enabled = commandsAllowed,
                            onPick = { onMode(RM.Mode.SUSPENDED_BY_USER, PAUSE_MINUTES[it]) }
                        )
                    if (state.canSuspend && state.canDisconnect) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (state.canDisconnect)
                        DisconnectInput(
                            icon = IcLoopDisconnected, iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = stringResource(if (mode == RM.Mode.DISCONNECTED_PUMP) UiStrings.sheet_loop_disconnect_more else UiStrings.sheet_loop_disconnect_group),
                            extend = mode == RM.Mode.DISCONNECTED_PUMP,
                            enabled = commandsAllowed,
                            untilText = untilText,
                            onStart = { onMode(RM.Mode.DISCONNECTED_PUMP, it) }
                        )
                }
            }
        if (state.lastRun != null || state.canRunNow)
            LastRunCard(state, autosensText, commandsAllowed, onRunNow, onAutosens)
        SheetLink(stringResource(if (state.apsClassName != null) UiStrings.sheet_loop_details else UiStrings.sheet_loop_modes), onDetails)
    }
}

/**
 * What is in effect now instead of the loop: the mode, how long it lasts, and the one button that cancels it. Also used by
 * the Pump sheet while the pump is disconnected.
 */
@Composable
internal fun InEffectCard(mode: RM.Mode, inEffect: LoopInEffect, canResume: Boolean, commandsAllowed: Boolean, onResume: () -> Unit) {
    SheetCard(MaterialTheme.colorScheme.primaryContainer) {
        SheetTitle(mode.label(), inEffect.detailText, subtitleColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = NOTE_ALPHA))
        inEffect.leftFraction?.let { SheetBar(it, MaterialTheme.colorScheme.primary) }
        if (canResume)
            Button(onClick = onResume, enabled = commandsAllowed, modifier = Modifier
                .fillMaxWidth()
                .padding(top = AapsSpacing.medium)) {
                Icon(IcLoopReconnect, contentDescription = null, modifier = Modifier.size(ICON_BUTTON))
                Spacer(Modifier.width(AapsSpacing.medium))
                Text(
                    stringResource(
                        when (mode) {
                            RM.Mode.SUSPENDED_BY_USER -> UiStrings.sheet_loop_cancel_pause
                            RM.Mode.DISCONNECTED_PUMP -> UiStrings.sheet_loop_cancel_disconnect
                            else                      -> CoreUiStrings.resumeloop
                        }
                    )
                )
            }
    }
}

/**
 * The modes in one row: closed, open, LGS and off. The one in effect is filled. A mode the loop does not allow now is dimmed.
 * With a big font the tiles are two in a row, so no name has to break.
 */
@Composable
private fun ModeTiles(state: LoopSheetState, commandsAllowed: Boolean, onMode: (RM.Mode, Int) -> Unit) {
    val perRow = if (LocalDensity.current.fontScale > BIG_FONT_SCALE) TILES_BIG_FONT else TILES_NORMAL
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium - AapsSpacing.extraSmall)) {
        TILE_MODES.chunked(perRow).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium - AapsSpacing.extraSmall), modifier = Modifier.height(IntrinsicSize.Min)) {
                line.forEach { mode ->
                    val selected = mode == state.mode
                    val allowed = if (mode == RM.Mode.DISABLED_LOOP) state.canStop else mode in state.loopModes
                    ModeTile(mode, selected, commandsAllowed && (allowed || selected), Modifier.weight(1f)) { if (!selected) onMode(mode, 0) }
                }
                // The last row keeps the width of the tiles above it
                repeat(perRow - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val TILE_MODES = listOf(RM.Mode.CLOSED_LOOP, RM.Mode.OPEN_LOOP, RM.Mode.CLOSED_LOOP_LGS, RM.Mode.DISABLED_LOOP)

/** One mode: its icon (in the colour of the mode when it is in effect, and always for "off") and its short name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeTile(mode: RM.Mode, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = if (selected || mode == RM.Mode.DISABLED_LOOP) mode.toColor() else content
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = content,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = TILE_MIN_HEIGHT)
            .alpha(if (enabled) 1f else NOT_ALLOWED_ALPHA)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium - AapsSpacing.extraSmall),
            modifier = Modifier.padding(horizontal = AapsSpacing.extraSmall, vertical = AapsSpacing.medium + AapsSpacing.extraSmall)
        ) {
            Icon(mode.toIcon(), contentDescription = null, tint = iconTint, modifier = Modifier.size(ICON_TILE))
            Text(mode.shortLabel(), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

/**
 * One line of the card "Temporary": the icon and the name on the left, the time chips on the right. With a big font the chips
 * go under the name, in one row of equal width.
 */
@Composable
private fun TempLine(icon: ImageVector, iconColor: Color, title: String, labels: List<String>, enabled: Boolean, onPick: (Int) -> Unit) {
    val gap = AapsSpacing.medium - AapsSpacing.extraSmall
    if (LocalDensity.current.fontScale > BIG_FONT_SCALE)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(ICON_LINE))
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                labels.forEachIndexed { index, text -> TimeChip(text, enabled, Modifier.weight(1f)) { onPick(index) } }
            }
        }
    else
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(ICON_LINE))
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                labels.forEachIndexed { index, text -> TimeChip(text, enabled, Modifier.width(CHIP_WIDTH)) { onPick(index) } }
            }
        }
}

/** A chip that acts at once. It is plain (not a FilterChip), so that "15 min" fits in one line in a narrow chip. */
@Composable
internal fun TimeChip(text: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .heightIn(min = CHIP_HEIGHT)
            .alpha(if (enabled) 1f else NOT_ALLOWED_ALPHA)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = AapsSpacing.small)) {
            Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

/** The last run: what it asked for, the runs of the last hour, and the button to run now. The numbers are dimmed when the loop does not run. */
@Composable
private fun LastRunCard(state: LoopSheetState, autosensText: String, commandsAllowed: Boolean, onRunNow: () -> Unit, onAutosens: (() -> Unit)?) {
    val running = state.mode?.isLoopRunning() ?: true
    val last = state.lastRun
    SheetCard {
        SheetCaption(if (last != null && last.timeText.isNotEmpty()) stringResource(UiStrings.sheet_loop_last_at, last.timeText) else stringResource(UiStrings.sheet_loop_last))
        if (last != null)
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall), modifier = Modifier.alpha(if (running) 1f else OLD_RUN_ALPHA)) {
                if (last.tbrText.isNotEmpty())
                    RunValue(
                        icon = if (last.tbrAboveProfile == false) IcTbrLow else IcTbrHigh,
                        color = when (last.tbrAboveProfile) {
                            true  -> AapsTheme.generalColors.basalIncrease.copy(alpha = 1f)
                            false -> AapsTheme.generalColors.basalDecrease.copy(alpha = 1f)
                            null  -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        label = stringResource(UiStrings.sheet_loop_tbr), value = last.tbrText
                    )
                if (last.smbText.isNotEmpty())
                    RunValue(IcSmb, MaterialTheme.colorScheme.tertiary, stringResource(UiStrings.sheet_loop_smb), last.smbText)
                if (last.tbrText.isEmpty() && last.smbText.isEmpty())
                    RunValue(null, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(UiStrings.sheet_loop_decision), stringResource(UiStrings.sheet_no_change))
                if (autosensText.isNotEmpty())
                    RunValue(IcAs, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(UiStrings.sheet_loop_autosens), autosensText, onAutosens)
            }
        if (!state.runStrip.isEmpty) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = AapsSpacing.small))
            val more = AapsTheme.generalColors.basalIncrease.copy(alpha = 1f)
            val less = AapsTheme.generalColors.basalDecrease.copy(alpha = 1f)
            val smb = MaterialTheme.colorScheme.tertiary
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium + AapsSpacing.extraSmall)) {
                SheetCaption(stringResource(UiStrings.sheet_loop_last_hour))
                Spacer(Modifier.weight(1f))
                SheetCaption(stringResource(UiStrings.sheet_loop_more), more)
                SheetCaption(stringResource(UiStrings.sheet_loop_less), less)
                SheetCaption(stringResource(UiStrings.sheet_loop_smb), smb)
            }
            RunStrip(state.runStrip, dimmed = !running)
        }
        if (state.canRunNow)
            OutlinedButton(onClick = onRunNow, enabled = commandsAllowed, modifier = Modifier
                .fillMaxWidth()
                .padding(top = AapsSpacing.small)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(ICON_PLAY))
                Spacer(Modifier.width(AapsSpacing.medium))
                Text(stringResource(UiStrings.sheet_loop_run_now))
            }
    }
}

/** A value of the last run: [icon] (none keeps the place free), the name on the left and the value on the right. */
@Composable
private fun RunValue(icon: ImageVector?, color: Color, label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .heightIn(min = 24.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(ICON_ROW)) else Spacer(Modifier.size(ICON_ROW))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
    }
}

/**
 * The runs of the last hour, like the basal chart: a dashed line for the profile, a bar up (orange) where the algorithm
 * asked for more than the profile and down (blue) where it asked for less, and a diamond (teal) for an SMB.
 */
@Composable
private fun RunStrip(strip: LoopRunStrip, dimmed: Boolean) {
    val more = AapsTheme.generalColors.basalIncrease.copy(alpha = STRIP_BAR_ALPHA)
    val less = AapsTheme.generalColors.basalDecrease.copy(alpha = STRIP_BAR_ALPHA)
    val flat = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = STRIP_FLAT_ALPHA)
    val profile = MaterialTheme.colorScheme.onSurfaceVariant
    val smb = MaterialTheme.colorScheme.tertiary
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(STRIP_HEIGHT)
            .alpha(if (dimmed) OLD_STRIP_ALPHA else 1f)
    ) {
        val steps = strip.percent.size.coerceAtLeast(1)
        val slot = size.width / steps
        val gap = 1.dp.toPx()
        val line = STRIP_PROFILE_Y.toPx()
        val reach = STRIP_REACH_MAX.toPx()
        strip.percent.forEachIndexed { i, percent ->
            if (percent != null) {
                val shift = ((percent - 100) / 50f * STRIP_REACH_50.toPx()).coerceIn(-reach, reach)
                val height = maxOf(abs(shift), STRIP_REACH_MIN.toPx())
                drawRect(
                    color = if (percent > 100) more else if (percent < 100) less else flat,
                    topLeft = Offset(i * slot + gap / 2, if (shift >= 0) line - height else line),
                    size = Size(slot - gap, height)
                )
            }
        }
        strip.smb.forEachIndexed { i, units ->
            if (units > 0.0) {
                val centre = Offset(i * slot + slot / 2, STRIP_SMB_Y.toPx())
                val r = STRIP_SMB_RADIUS.toPx()
                val diamond = Path().apply {
                    moveTo(centre.x, centre.y - r)
                    lineTo(centre.x + r, centre.y)
                    lineTo(centre.x, centre.y + r)
                    lineTo(centre.x - r, centre.y)
                    close()
                }
                drawPath(diamond, smb)
            }
        }
        drawLine(profile, Offset(0f, line), Offset(size.width, line), strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
    }
    val span = strip.spanMinutes.coerceAtLeast(1)
    SheetTimeLabels(
        listOf(0f to strip.startText) + strip.hours.map { it.index.toFloat() / span to it.label } + (1f to strip.endText)
    )
}
