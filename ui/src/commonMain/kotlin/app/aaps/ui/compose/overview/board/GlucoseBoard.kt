package app.aaps.ui.compose.overview.board

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SensorsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.model.RM
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.notifications.NotificationLevel
import app.aaps.core.interfaces.overview.graph.BgRange
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.FieldColor
import app.aaps.core.ui.compose.icons.IcQuestion
import app.aaps.core.ui.compose.icons.IcSettingsOff
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.extensions.directionToIcon
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.bgSpokenDescription
import app.aaps.ui.compose.notificationsSheet.NotificationBell
import app.aaps.ui.compose.overview.chips.SceneBadge
import app.aaps.ui.compose.overview.chips.toIcon

/** The texts of the board that need the units or the clock of the user. Made in `ChipsViewModel`. */
@Immutable
data class GlucoseBoardUiState(
    val board: GlucoseBoardState = GlucoseBoardState(),
    val lowText: String = "",
    val highText: String = "",
    val forecastText: String = "",
    /** Clock time of the newest reading */
    val lastTimeText: String = "",
    /** When the loop last ran, "2 min ago"; empty when it never did */
    val loopRanText: String = "",
    val loopRanMinutes: Int = 0,
    val loopRunIsOld: Boolean = true
)

/** What the top line of the board does. Null on a screen that is not the home screen: then there is no such line. */
@Immutable
data class BoardHeaderActions(
    val notificationCount: Int,
    val highestLevel: NotificationLevel?,
    val isSimpleMode: Boolean,
    val onSearch: () -> Unit,
    val onNotifications: () -> Unit
)

/** The colour of the board. The bar of the system over it has the same one. */
@Composable
fun BoardKind.fieldColor(): FieldColor = AapsTheme.glucoseFieldColors.let {
    when (this) {
        BoardKind.IN_RANGE                                       -> it.inRange
        BoardKind.HIGH                                           -> it.high
        BoardKind.LOW                                            -> it.low
        BoardKind.NO_DATA, BoardKind.LOST, BoardKind.STALE -> it.noSignal
    }
}

/**
 * autoISF build: the glucose board: the whole top of the home screen in the colour of the state. It says the glucose,
 * the state in a word, where it goes, how old it is, the place in the range, what is expected in 30 minutes and what
 * the basal does. Without a signal there is no large number: the board is grey with hatch lines, says since when, and
 * what the pump does meanwhile.
 */
@Composable
fun GlucoseBoard(
    state: GlucoseBoardUiState,
    header: BoardHeaderActions?,
    loopMode: RM.Mode?,
    loopModeText: String,
    onLoopClick: () -> Unit,
    onGlucoseClick: () -> Unit,
    /** The mode of the loop was set by a scene */
    loopSceneManaged: Boolean = false,
    modifier: Modifier = Modifier
) {
    val board = state.board
    val colors = board.kind.fieldColor()
    val hatch = if (board.kind.isLive) null else AapsTheme.glucoseFieldColors.hatch
    // The biggest system fonts grow only to here on the board: at 200 % it filled the whole screen, and the graph and
    // the tiles with the insulin were out of sight
    val density = LocalDensity.current
    val boardDensity = Density(density.density, density.fontScale.coerceAtMost(MAX_FONT_SCALE))
    CompositionLocalProvider(LocalContentColor provides colors.content, LocalDensity provides boardDensity) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(BOARD_SHAPE)
                .background(colors.container)
                .then(if (hatch != null) Modifier.drawBehind { drawHatch(hatch) } else Modifier)
        ) {
            if (header != null) BoardHeader(state, header, loopMode, loopModeText, loopSceneManaged, colors, onLoopClick)
            Column(
                verticalArrangement = Arrangement.spacedBy(AapsSpacing.small),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = stringResource(UiStrings.board_open_glucose), role = Role.Button, onClick = onGlucoseClick)
                    .padding(start = AapsSpacing.large, end = AapsSpacing.large, top = if (header == null) AapsSpacing.medium else 0.dp, bottom = AapsSpacing.large)
            ) {
                // Texts on hatch lines are hard to read: they get a plain ground of the same colour
                val ground = if (hatch != null) Modifier
                    .clip(GROUND_SHAPE)
                    .background(colors.container)
                    .padding(AapsSpacing.medium)
                else Modifier
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = Modifier.fillMaxWidth().then(ground)) {
                    when (board.kind) {
                        BoardKind.NO_DATA, BoardKind.LOST -> LostSignal(state)
                        BoardKind.STALE                   -> {
                            ValueRow(state)
                            BasalLines(state)
                        }

                        else                              -> {
                            ValueRow(state)
                            Scale(state, colors)
                            BasalLines(state)
                        }
                    }
                }
            }
        }
    }
}

/** The loop with its state, the search and the bell. */
@Composable
private fun BoardHeader(state: GlucoseBoardUiState, header: BoardHeaderActions, mode: RM.Mode?, modeText: String, sceneManaged: Boolean, colors: FieldColor, onLoopClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AapsSpacing.medium, end = AapsSpacing.small, top = AapsSpacing.extraSmall)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            val openLoop = stringResource(UiStrings.board_open_loop)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small),
                modifier = Modifier
                    // 48 dp to tap, the pill in it is lower
                    .clip(PILL_SHAPE)
                    .clickable(onClickLabel = openLoop, role = Role.Button, onClick = onLoopClick)
                    .heightIn(min = TOUCH_SIZE)
                    .padding(vertical = AapsSpacing.small)
                    .clip(PILL_SHAPE)
                    .background(colors.container)
                    .background(colors.content.copy(alpha = PILL_ALPHA))
                    .padding(start = AapsSpacing.medium, end = AapsSpacing.small, top = AapsSpacing.extraSmall, bottom = AapsSpacing.extraSmall)
            ) {
                Icon(imageVector = mode?.toIcon() ?: IcQuestion, contentDescription = null, modifier = Modifier.size(SMALL_ICON))
                Text(
                    text = loopText(state, mode, modeText),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (sceneManaged) SceneBadge()
                Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(SMALL_ICON))
            }
        }
        // In simple mode the app hides things: say so, as the crossed gear of the old header did
        if (header.isSimpleMode) Icon(
            imageVector = IcSettingsOff,
            contentDescription = stringResource(UiStrings.a11y_simple_mode),
            modifier = Modifier.padding(horizontal = AapsSpacing.small)
        )
        IconButton(onClick = header.onSearch) { Icon(imageVector = Icons.Default.Search, contentDescription = stringResource(CoreUiStrings.search)) }
        NotificationBell(
            notificationCount = header.notificationCount, highestLevel = header.highestLevel, onClick = header.onNotifications,
            // Black and white on the board: its colour already means the glucose
            badgeColor = colors.content, badgeContentColor = colors.container
        )
    }
}

@Composable
private fun loopText(state: GlucoseBoardUiState, mode: RM.Mode?, modeText: String): String {
    val name = modeText.ifEmpty { stringResource(UiStrings.basal_unknown) }
    return when (boardLoopOf(mode, state.board.kind, state.loopRunIsOld)) {
        BoardLoop.MODE_ONLY -> name
        BoardLoop.RAN       -> stringResource(UiStrings.board_loop_ran, name, state.loopRanText)
        BoardLoop.NO_DATA   -> {
            // Since when: the older of the two reasons, no glucose or no run
            val minutes = maxOf(if (state.board.kind == BoardKind.LOST) state.board.ageMinutes else 0, if (state.loopRunIsOld) state.loopRanMinutes else 0)
            if (minutes > 0) stringResource(UiStrings.board_loop_no_data, name, minutesText(minutes))
            else stringResource(UiStrings.board_loop_waits, name)
        }
    }
}

@Composable
private fun ValueRow(state: GlucoseBoardUiState) {
    val board = state.board
    val bg = board.bg ?: return
    val live = board.kind.isLive
    val age = if (board.ageMinutes < 1) stringResource(UiStrings.board_now) else stringResource(InterfacesStrings.minago, board.ageMinutes)
    val word = stringResource(
        when (board.kind) {
            BoardKind.HIGH  -> UiStrings.board_high
            BoardKind.LOW   -> UiStrings.board_low
            BoardKind.STALE -> UiStrings.board_old_value
            else            -> UiStrings.board_in_range
        }
    )
    // One stop for a screen reader: value, state, trend, change and age in one sentence
    val spoken = bgSpokenDescription(bg.bgText, bg.bgRange, bg.trendDescription, bg.deltaText, age, isOutdated = !live)
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        // The number is large already: it follows the system font only a little. The words follow it fully, and go
        // under the number when there is no room for them beside it.
        val valueSize = ((if (live) VALUE_SIZE else OLD_VALUE_SIZE) * (density.fontScale.coerceIn(1f, MAX_VALUE_GROWTH) / density.fontScale)).sp
        val under = maxWidth / density.fontScale < SIDE_BY_SIDE_MIN_WIDTH
        val number = @Composable {
            BasicText(
                text = bg.bgText,
                style = TextStyle(
                    fontFamily = MaterialTheme.typography.displayLarge.fontFamily, fontWeight = FontWeight.ExtraBold,
                    fontSize = valueSize, lineHeight = valueSize, letterSpacing = VALUE_SPACING.sp, color = LocalContentColor.current
                ),
                maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = valueSize / 2, maxFontSize = valueSize, stepSize = 2.sp)
            )
        }
        val words = @Composable {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                    if (live) bg.trendArrow?.let { Icon(imageVector = it.directionToIcon(), contentDescription = null, modifier = Modifier.size(TREND_ICON)) }
                    else Icon(imageVector = Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(TREND_ICON))
                    Text(text = word, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                // An old trend says nothing about now, and with one reading there is none yet
                if (live) Text(
                    text = listOfNotNull(bg.trendDescription.takeIf { it.isNotBlank() && (bg.trendArrow ?: TrendArrow.NONE) != TrendArrow.NONE }, bg.deltaText).joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(text = age, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (under) Column { number(); words() }
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            number()
            Box(Modifier.weight(1f)) { words() }
        }
    }
}

/** The range as an outlined part of a line, the glucose as a full dot on it, and the forecast as a ring. */
@Composable
private fun Scale(state: GlucoseBoardUiState, colors: FieldColor) {
    val board = state.board
    val value = board.valuePlace ?: return
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(SCALE_HEIGHT)
    ) {
        val inset = DOT_RADIUS.toPx()
        val middle = size.height / 2
        fun x(place: Float) = inset + place * (size.width - 2 * inset)
        drawLine(colors.content.copy(alpha = LINE_ALPHA), Offset(0f, middle), Offset(size.width, middle), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        val rangeHeight = RANGE_HEIGHT.toPx()
        val topLeft = Offset(x(board.lowPlace), middle - rangeHeight / 2)
        val rangeSize = Size(x(board.highPlace) - x(board.lowPlace), rangeHeight)
        val corner = CornerRadius(rangeHeight / 2)
        drawRoundRect(colors.container, topLeft, rangeSize, corner)
        drawRoundRect(colors.content.copy(alpha = RANGE_ALPHA), topLeft, rangeSize, corner)
        drawRoundRect(colors.content, topLeft, rangeSize, corner, style = Stroke(2.dp.toPx()))
        board.forecastPlace?.let { forecast ->
            drawLine(colors.content, Offset(x(value), middle), Offset(x(forecast), middle), strokeWidth = 2.5.dp.toPx())
            drawCircle(colors.container, RING_RADIUS.toPx(), Offset(x(forecast), middle))
            drawCircle(colors.content, RING_RADIUS.toPx(), Offset(x(forecast), middle), style = Stroke(2.5.dp.toPx()))
        }
        // A rim of the board colour keeps the dot apart from the range line
        drawCircle(colors.container, DOT_RADIUS.toPx() + 2.dp.toPx(), Offset(x(value), middle))
        drawCircle(colors.content, DOT_RADIUS.toPx(), Offset(x(value), middle))
    }
    FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
        Text(text = stringResource(UiStrings.board_range, state.lowText, state.highText), style = style, modifier = Modifier.padding(end = AapsSpacing.medium))
        if (board.forecastPlace != null) Text(
            text = stringResource(
                when (board.forecastRange) {
                    BgRange.LOW  -> UiStrings.board_forecast_low
                    BgRange.HIGH -> UiStrings.board_forecast_high
                    else         -> UiStrings.board_forecast
                },
                BoardRules.FORECAST_MINUTES, state.forecastText
            ),
            style = style
        )
    }
}

@Composable
private fun BasalLines(state: GlucoseBoardUiState) {
    val board = state.board
    board.basal?.let { basal ->
        val kind = boardBasalOf(basal)
        BoardLine(
            icon = when (kind) {
                BoardBasal.PROFILE, BoardBasal.TEMP         -> Icons.Default.CheckCircleOutline
                BoardBasal.RAISED                           -> Icons.AutoMirrored.Filled.TrendingUp
                BoardBasal.LOWERED                          -> Icons.AutoMirrored.Filled.TrendingDown
                BoardBasal.STOPPED                          -> Icons.Default.PanTool
                else                                        -> Icons.Default.ErrorOutline
            },
            text = basalText(kind, basal.rate, basal.tbrRemainingMinutes)
        )
    }
    if (board.carbsNeeded > 0)
        BoardLine(Icons.Default.ErrorOutline, stringResource(UiStrings.board_carbs, stringResource(InterfacesStrings.format_carbs, board.carbsNeeded)))
}

@Composable
private fun BoardLine(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(SMALL_ICON))
        Text(text = text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun basalText(kind: BoardBasal, rate: Double?, minutesLeft: Int?): String {
    val rateText = stringResource(CoreUiStrings.pump_base_basal_rate, rate ?: 0.0)
    val left = minutesText(minutesLeft ?: 0)
    return when (kind) {
        BoardBasal.PROFILE           -> stringResource(UiStrings.board_basal_profile, rateText)
        BoardBasal.RAISED            -> stringResource(UiStrings.board_basal_raised, rateText, left)
        BoardBasal.LOWERED           -> stringResource(UiStrings.board_basal_lowered, rateText, left)
        BoardBasal.STOPPED           -> stringResource(UiStrings.board_basal_stopped, left)
        BoardBasal.TEMP              -> stringResource(UiStrings.board_basal_temp, rateText, left)
        BoardBasal.SUSPENDED_BY_PUMP -> stringResource(UiStrings.basal_suspended_by_pump)
        BoardBasal.PUMP_DISCONNECTED -> stringResource(UiStrings.basal_pump_disconnected)
        BoardBasal.NO_RECENT_DATA    -> stringResource(UiStrings.basal_no_recent_data)
        BoardBasal.NO_PROFILE        -> stringResource(UiStrings.basal_no_profile)
    }
}

/** No glucose now: since when, the last value with its time, what the pump does until the signal is back, and what to do. */
@Composable
private fun LostSignal(state: GlucoseBoardUiState) {
    val board = state.board
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
        Icon(imageVector = Icons.Default.SensorsOff, contentDescription = null, modifier = Modifier.size(LOST_ICON))
        Column {
            Text(
                text = if (board.kind == BoardKind.LOST) stringResource(UiStrings.board_lost, minutesText(board.ageMinutes)) else stringResource(UiStrings.board_no_data),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            board.bg?.let { Text(text = stringResource(UiStrings.board_last_value, it.bgText, state.lastTimeText), style = MaterialTheme.typography.bodyLarge) }
        }
    }
    val basal = board.basal?.let {
        val kind = boardBasalOf(it)
        val rateText = stringResource(CoreUiStrings.pump_base_basal_rate, it.rate ?: 0.0)
        when (kind) {
            BoardBasal.PROFILE                                                              -> stringResource(UiStrings.board_lost_profile, rateText)
            BoardBasal.RAISED, BoardBasal.LOWERED, BoardBasal.STOPPED, BoardBasal.TEMP -> stringResource(UiStrings.board_lost_temp, rateText, minutesText(it.tbrRemainingMinutes ?: 0))
            else                                                                            -> basalText(kind, it.rate, null) + "."
        }
    }
    Text(
        text = listOfNotNull(basal, stringResource(UiStrings.board_check_finger)).joinToString(" "),
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
    )
}

/** 45 min, 1 h 45 min, 4 h */
@Composable
internal fun minutesText(minutes: Int): String = when {
    minutes < 60      -> stringResource(CoreUiStrings.format_mins, minutes)
    minutes % 60 == 0 -> stringResource(CoreUiStrings.format_hours_only, minutes / 60)
    else              -> stringResource(CoreUiStrings.format_hour_minute, minutes / 60, minutes % 60)
}

/** Wide slanted lines: a board without a signal looks different also to who sees no colours. */
internal fun DrawScope.drawHatch(color: Color) {
    val step = HATCH_STEP.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = step * HATCH_SHARE)
        x += step
    }
}

/** The number, in sp at the normal system font */
private const val VALUE_SIZE = 76f
private const val OLD_VALUE_SIZE = 48f
private const val VALUE_SPACING = -2f

/** How much the number grows at most with a big system font */
private const val MAX_VALUE_GROWTH = 1.3f

/** Below this width (at the normal font) the words go under the number */
private val SIDE_BY_SIDE_MIN_WIDTH: Dp = 260.dp

/** How much the texts of the board grow at most with the system font */
private const val MAX_FONT_SCALE = 1.5f

private const val PILL_ALPHA = 0.14f
private const val LINE_ALPHA = 0.35f
private const val RANGE_ALPHA = 0.25f
private const val HATCH_SHARE = 0.32f
private val HATCH_STEP = 22.dp
private val TOUCH_SIZE = 48.dp
private val SMALL_ICON = 20.dp
private val TREND_ICON = 26.dp
private val LOST_ICON = 40.dp
private val SCALE_HEIGHT = 24.dp
private val RANGE_HEIGHT = 14.dp
private val DOT_RADIUS = 9.dp
private val RING_RADIUS = 6.dp
private val PILL_SHAPE = RoundedCornerShape(50)
private val GROUND_SHAPE = RoundedCornerShape(16.dp)
private val BOARD_SHAPE = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
