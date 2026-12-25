package app.aaps.ui.compose.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.sp
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.overview.graph.BgInfoData
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.StatusLevel
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.icons.IcActivity
import app.aaps.core.ui.compose.icons.IcCgmInsert
import app.aaps.core.ui.compose.icons.IcQuestion
import app.aaps.core.ui.compose.icons.IcSmb
import app.aaps.core.ui.compose.icons.IcTarget
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.statusLevelToColor
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.extensions.directionToIcon
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.bgSpokenDescription
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.overview.chips.BasalUiState
import app.aaps.ui.compose.overview.chips.BolusRecommendation
import app.aaps.ui.compose.overview.chips.BolusRecommendationKind
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.ExerciseModeUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.chips.LoopUiState
import app.aaps.ui.compose.overview.chips.SceneBadge
import app.aaps.ui.compose.overview.chips.SensitivityUiState
import app.aaps.ui.compose.overview.chips.isWarning
import app.aaps.ui.compose.overview.chips.toColor
import app.aaps.ui.compose.overview.chips.toIcon
import app.aaps.ui.compose.overview.chips.toTbrState
import app.aaps.ui.compose.overview.chips.ttReasonIcon
import app.aaps.ui.compose.overview.chips.ttReasonIconColor
import app.aaps.ui.compose.overview.sheets.shortLabel
import app.aaps.ui.compose.overview.sheets.TileSheetActions
import app.aaps.ui.compose.overview.sheets.TileSheetHost
import app.aaps.ui.compose.overview.sheets.TileSheetKind
import app.aaps.ui.compose.overview.statusLights.StatusItem
import app.aaps.ui.compose.overview.statusLights.StatusUiState

/**
 * autoISF build: the top of the overview as tiles, the design the user chose ("variant C"). Every tile shows one value
 * with its icon and is the button for what belongs to it:
 *
 * - BG (wide): value, trend, age, the changes over 5, 15 and 40 minutes. Opens the BG check.
 * - Target: the temp target, or the profile target when none runs. Opens the temp targets.
 * - Bolus: the advice of the last loop run. Opens the Insulin dialog, where the dose is entered and confirmed.
 * - Carbs (COB), IOB, temp basal, loop (running mode), sensor.
 * - Profile, pump and activity: the profile with its change and time left; the pump with its reservoir and the
 *   age of cannula and insulin (the battery only when it is critical); the exercise mode with its effect on basal and
 *   ISF, which opens the activity sheet.
 *
 * The sensor tile opens the screen of the sensor when AAPS reads it itself, else the status sheet (sensor change, fill, battery change, status light settings), which were in
 * the status row before.
 */
@Composable
fun OverviewTiles(
    bgInfo: BgInfoData?,
    timeAgoText: String,
    profileName: String,
    isProfileModified: Boolean,
    profileProgress: Float,
    profileSceneManaged: Boolean,
    tempTargetText: String,
    tempTargetState: TempTargetChipState,
    tempTargetProgress: Float,
    tempTargetReason: TT.Reason?,
    tempTargetSceneManaged: Boolean,
    runningMode: RM.Mode?,
    runningModeText: String,
    runningModeSceneManaged: Boolean,
    iobUiState: IobUiState,
    cobUiState: CobUiState,
    basalUiState: BasalUiState,
    loopUiState: LoopUiState,
    sensitivityUiState: SensitivityUiState,
    bolusRecommendation: BolusRecommendation,
    exerciseModeUiState: ExerciseModeUiState,
    onExerciseModeClick: () -> Unit,
    onStartActivity: () -> Unit,
    onCancelTempTarget: () -> Unit,
    tileSheets: TileSheetActions,
    statusState: StatusUiState,
    pumpName: String,
    pumpIcon: ImageVector?,
    showPump: Boolean,
    statusLightsDef: PreferenceSubScreenDef,
    commandsAllowed: Boolean,
    onNavigate: (NavigationRequest) -> Unit,
    onIobClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val role = LocalClientRole.current
    fun allowed(element: ElementType) = commandsAllowed && role.allows(element.role)
    fun open(element: ElementType): (() -> Unit)? = if (allowed(element)) ({ onNavigate(NavigationRequest.Element(element)) }) else null
    // autoISF build: a tap opens the sheet of the tile, a long press the full screen as before
    var sheet by remember { mutableStateOf<TileSheetKind?>(null) }
    var showStatusLights by remember { mutableStateOf(false) }
    var showSensitivityDialog by remember { mutableStateOf(false) }
    var showActivitySheet by rememberSaveable { mutableStateOf(false) }
    val warning = AapsTheme.generalColors.statusWarning

    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium), modifier = modifier.fillMaxWidth()) {
        TileRow {
            BgTile(bgInfo, timeAgoText, onClick = { sheet = TileSheetKind.BG }, onLongClick = open(ElementType.BG_CHECK), modifier = Modifier.weight(2f))
            TargetTile(
                text = tempTargetText,
                state = tempTargetState,
                progress = tempTargetProgress,
                reason = tempTargetReason,
                sceneManaged = tempTargetSceneManaged,
                onClick = { sheet = TileSheetKind.TARGET },
                onLongClick = open(ElementType.TEMP_TARGET_MANAGEMENT),
                modifier = Modifier.weight(1f)
            )
        }
        // autoISF build: the rows of the redesign: insulin, then food and activity, then the devices and the profile
        TileRow {
            BolusTile(bolusRecommendation, onClick = { sheet = TileSheetKind.BOLUS }, onLongClick = open(ElementType.INSULIN), modifier = Modifier.weight(1f))
            Tile(
                // The insulin drop: the syringe is the Bolus tile
                icon = IcSmb, iconColor = AapsTheme.generalColors.iobPrediction,
                title = stringResource(CoreUiStrings.iob),
                onClick = { sheet = TileSheetKind.IOB }, onLongClick = onIobClick, modifier = Modifier.weight(1f)
            ) {
                TileValue(iobUiState.text.ifEmpty { stringResource(UiStrings.basal_unknown) })
                if (iobUiState.bolusText.isNotEmpty()) TileLine(stringResource(UiStrings.tile_iob_bolus, iobUiState.bolusText))
            }
            if (basalUiState.visible) {
                Tile(
                    icon = basalUiState.direction.toTbrState().toIcon(), iconColor = AapsTheme.elementColors.tempBasal,
                    // "Basal", not "Temp basal": the long title did not fit a third of a phone screen
                    title = stringResource(CoreUiStrings.basal),
                    onClick = { sheet = TileSheetKind.BASAL }, onLongClick = open(ElementType.TEMP_BASAL), modifier = Modifier.weight(1f)
                ) {
                    TileValue(basalUiState.rateText, AapsTheme.elementColors.tempBasal)
                    // The whole tile opens the basal sheet, also this line: a line of its own that opens something else
                    // showed the old details sheet instead of the new one
                    TileLine(basalUiState.shortText, if (basalUiState.isWarning) warning else null)
                }
            }
        }
        TileRow {
            Tile(
                icon = ElementType.CARBS.icon(), iconColor = ElementType.CARBS.color(),
                title = stringResource(InterfacesStrings.carbs),
                onClick = { sheet = TileSheetKind.CARBS }, onLongClick = open(ElementType.CARBS), modifier = Modifier.weight(1f)
            ) {
                TileValue(cobUiState.activeText.ifEmpty { stringResource(UiStrings.basal_unknown) })
                if (cobUiState.carbsReq > 0)
                    TileLine(stringResource(UiStrings.tile_carbs_needed, stringResource(InterfacesStrings.format_carbs, cobUiState.carbsReq)), warning)
                else TileLine(stringResource(UiStrings.tile_carbs_active))
            }
            // The exercise mode as a tile of its own, only where the algorithm reads it (the master with AutoISF or SMB)
            if (exerciseModeUiState.visible) ActivityTile(exerciseModeUiState, onClick = { showActivitySheet = true }, modifier = Modifier.weight(1f))
            LoopTile(
                runningMode = runningMode,
                runningModeText = runningModeText,
                loop = loopUiState,
                sceneManaged = runningModeSceneManaged,
                onClick = { sheet = TileSheetKind.LOOP },
                onLongClick = open(ElementType.RUNNING_MODE),
                modifier = Modifier.weight(1f)
            )
        }
        TileRow {
            PumpTile(
                icon = pumpIcon,
                insulin = statusState.insulinStatus,
                cannula = statusState.cannulaStatus,
                battery = statusState.batteryStatus,
                onClick = { sheet = TileSheetKind.PUMP },
                onLongClick = if (showPump) ({ onNavigate(NavigationRequest.Element(ElementType.PUMP)) }) else null,
                modifier = Modifier.weight(1f)
            )
            // autoISF build: a sensor that AAPS reads itself has a screen of its own. The sheet is then on the long press.
            val sensorScreen = statusState.sensorScreen
            SensorTile(
                statusState.sensorStatus,
                onClick = { if (sensorScreen != null) onNavigate(NavigationRequest.Plugin(sensorScreen)) else sheet = TileSheetKind.SUPPLIES },
                onLongClick = if (sensorScreen != null) ({ sheet = TileSheetKind.SUPPLIES }) else null,
                modifier = Modifier.weight(1f)
            )
            ProfileTile(
                name = profileName,
                isModified = isProfileModified,
                progress = profileProgress,
                sceneManaged = profileSceneManaged,
                // Stays clickable on an unpaired client: profile management opens read-only there
                onClick = { sheet = TileSheetKind.PROFILE },
                onLongClick = { onNavigate(NavigationRequest.Element(ElementType.PROFILE_MANAGEMENT)) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    TileSheetHost(
        kind = sheet,
        tileSheets = tileSheets,
        bgInfo = bgInfo,
        timeAgoText = timeAgoText,
        bolusRecommendation = bolusRecommendation,
        basalIcon = basalUiState.direction.toTbrState().toIcon(),
        sensitivityText = sensitivityUiState.asText,
        statusState = statusState,
        pumpName = pumpName,
        pumpIcon = pumpIcon,
        showPump = showPump,
        commandsAllowed = { element -> allowed(element) },
        onNavigate = onNavigate,
        onIobDetails = onIobClick,
        onStatusLights = { showStatusLights = true },
        onDismiss = { sheet = null },
        onOpenSheet = { sheet = it },
        onSensitivity = if (sensitivityUiState.dialogText.isNotEmpty()) ({ showSensitivityDialog = true }) else null
    )
    if (showStatusLights) StatusLightsSheet(statusLightsDef, onDismiss = { showStatusLights = false })
    if (showActivitySheet && exerciseModeUiState.visible) {
        ActivitySheet(
            state = exerciseModeUiState,
            commandsAllowed = commandsAllowed,
            onToggleMode = onExerciseModeClick,
            onStart = { showActivitySheet = false; onStartActivity() },
            onCancelTarget = { showActivitySheet = false; onCancelTempTarget() },
            onOpenTargets = { showActivitySheet = false; onNavigate(NavigationRequest.Element(ElementType.TEMP_TARGET_MANAGEMENT)) },
            onDismiss = { showActivitySheet = false }
        )
    }
    if (showSensitivityDialog) {
        OkCancelDialog(
            title = stringResource(CoreUiStrings.sensitivity),
            message = sensitivityUiState.dialogText,
            onConfirm = { showSensitivityDialog = false },
            onDismiss = { showSensitivityDialog = false }
        )
    }
}

/** One row of tiles, all as high as the highest. */
@Composable
private fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        content = content
    )
}

/**
 * One tile: a line with the icon and the title (and a ">" when it opens something), then its values. [tint] colours
 * the tile, for a state that needs to be seen (a running temp target, a changed profile).
 */
@Composable
private fun Tile(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    tint: Color? = null,
    sceneManaged: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val colors = CardDefaults.elevatedCardColors(containerColor = tint?.copy(alpha = TILE_TINT_ALPHA)?.compositeOver(base) ?: base)
    val body: @Composable ColumnScope.() -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall),
            modifier = Modifier.padding(TILE_PADDING)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(TITLE_ICON_SIZE))
                Spacer(Modifier.width(AapsSpacing.small))
                // Small grey title, as in the design: the value is what the eye looks for
                FitText(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (sceneManaged) SceneBadge()
                if (onClick != null) Chevron()
            }
            content()
        }
    }
    ElevatedCard(modifier = modifier.fillMaxHeight().tileClicks(onClick, onLongClick, haptic), colors = colors, content = body)
}

@Composable
private fun TileValue(text: String, color: Color? = null) {
    FitText(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
        color = color ?: MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun TileLine(text: String, color: Color? = null, modifier: Modifier = Modifier) {
    if (text.isEmpty()) return
    WordsText(text = text, style = MaterialTheme.typography.labelSmall, color = color ?: MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/**
 * autoISF build: a line of words that goes onto a second line when it does not fit. Where a single word is wider than
 * the tile (a narrow tile and a big system font) the letters get smaller until it fits: a word is not broken.
 */
@Composable
private fun WordsText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    // The share of the full size, and the width it was found for
    var share by remember(text, style) { mutableFloatStateOf(1f) }
    var width by remember(text, style) { mutableIntStateOf(0) }
    Text(
        text = text,
        color = color,
        style = style.copy(fontSize = style.fontSize * share, lineHeight = style.lineHeight * share),
        modifier = modifier,
        onTextLayout = { result ->
            val given = result.layoutInput.constraints.maxWidth
            when {
                // Another width: start again from the full size
                given != width && share != 1f                 -> share = 1f
                share > FIT_MIN_SHARE && result.breaksAWord() -> share -= FIT_STEP
            }
            width = given
        }
    )
}

/** A line ends between two letters or digits of one word. */
private fun TextLayoutResult.breaksAWord(): Boolean {
    val text = layoutInput.text
    return (0 until lineCount - 1).any { line ->
        val end = getLineEnd(line)
        end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()
    }
}

/**
 * autoISF build: the items side by side while they fit on a line, else each under the one before. The height it asks
 * for is the height it takes, which a flow row does not keep inside a row of tiles.
 */
@Composable
private fun SideBySideOrUnder(content: @Composable () -> Unit) {
    val gap = AapsSpacing.small
    Layout(content = content, measurePolicy = remember(gap) { SideBySideOrUnderPolicy(gap) })
}

private class SideBySideOrUnderPolicy(private val gap: Dp) : MeasurePolicy {

    private fun IntrinsicMeasureScope.fitsOnALine(measurables: List<IntrinsicMeasurable>, width: Int): Boolean =
        measurables.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap.roundToPx() * (measurables.size - 1) <= width

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val sideBySide = fitsOnALine(measurables, constraints.maxWidth)
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val gapPx = gap.roundToPx()
        val width = if (sideBySide) placeables.sumOf { it.width } + gapPx * (placeables.size - 1).coerceAtLeast(0)
        else placeables.maxOfOrNull { it.width } ?: 0
        val height = if (sideBySide) placeables.maxOfOrNull { it.height } ?: 0 else placeables.sumOf { it.height }
        return layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
            var x = 0
            var y = 0
            placeables.forEach {
                it.placeRelative(x, y)
                if (sideBySide) x += it.width + gapPx else y += it.height
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        if (fitsOnALine(measurables, width)) measurables.maxOfOrNull { it.minIntrinsicHeight(width) } ?: 0
        else measurables.sumOf { it.minIntrinsicHeight(width) }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        minIntrinsicHeight(measurables, width)
}

/**
 * The BG tile has no title line, as in the design: the value large, the trend beside it, and under the trend the age of
 * the reading with the changes over 5, 15 and 40 minutes.
 */
@Composable
private fun BgTile(bgInfo: BgInfoData?, timeAgoText: String, onClick: (() -> Unit)?, onLongClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val color = bgInfo?.bgRange?.toColor() ?: MaterialTheme.colorScheme.outline
    val unknown = stringResource(UiStrings.basal_unknown)
    val description = bgInfo?.let {
        // One stop for a screen reader: value, range, trend, delta and age in one sentence
        bgSpokenDescription(
            bgText = it.bgText,
            range = it.bgRange,
            trend = it.trendDescription,
            deltaText = it.deltaText,
            timeAgo = timeAgoText,
            isOutdated = it.isOutdated
        )
    } ?: stringResource(CoreUiStrings.no_data)
    val colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    val body: @Composable ColumnScope.() -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            modifier = Modifier
                .padding(TILE_PADDING)
                .semantics(mergeDescendants = true) { contentDescription = description }
        ) {
            val bgText = bgInfo?.bgText ?: "---"
            val bgStyle = AapsTheme.typography.bgValue.copy(
                color = color,
                textDecoration = if (bgInfo?.isOutdated == true) TextDecoration.LineThrough else TextDecoration.None
            )
            // autoISF build: the room of the full size, also for the width: the lines beside the value get what is left
            val bgFull = fullSize(bgText, bgStyle)
            BasicText(
                text = bgText,
                style = bgStyle,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = BG_MIN_SIZE, maxFontSize = AapsTheme.typography.bgValue.fontSize, stepSize = 2.sp),
                modifier = Modifier.widthIn(min = bgFull.width)
            )
            Column(modifier = Modifier.weight(1f)) {
                if (bgInfo == null) {
                    FitText(text = stringResource(CoreUiStrings.no_data), style = MaterialTheme.typography.titleSmall, color = color)
                } else {
                    // autoISF build: a long trend goes under its arrow and onto a second line, it is not cut
                    SideBySideOrUnder {
                        bgInfo.trendArrow?.let {
                            Icon(imageVector = it.directionToIcon(), contentDescription = null, tint = color, modifier = Modifier.size(AapsSpacing.chipIconSize))
                        }
                        WordsText(
                            text = bgInfo.trendDescription,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = color
                        )
                    }
                    // autoISF build: two short lines. The changes over 15 and 40 minutes are in the sheet.
                    TileLine(timeAgoText)
                    TileLine(stringResource(UiStrings.bg_tile_delta_5m, bgInfo.deltaText ?: unknown))
                }
            }
            if (onClick != null) Chevron(modifier = Modifier.align(Alignment.Top))
        }
    }
    ElevatedCard(modifier = modifier.fillMaxHeight().tileClicks(onClick, onLongClick, haptic), colors = colors, content = body)
}

@Composable
private fun Chevron(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(TITLE_ICON_SIZE)
    )
}

@Composable
private fun TargetTile(
    text: String,
    state: TempTargetChipState,
    progress: Float,
    reason: TT.Reason?,
    sceneManaged: Boolean,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val stateColor = when (state) {
        TempTargetChipState.Active   -> reason.ttReasonIconColor()
        TempTargetChipState.Adjusted -> AapsTheme.generalColors.adjusted
        TempTargetChipState.None     -> null
    }
    // "100 (35 min)": the value on the first line, the time left (in brackets) on the second
    val bracket = text.indexOf(" (")
    val value = if (bracket > 0) text.substring(0, bracket) else text
    val left = if (bracket > 0) text.substring(bracket + 2).removeSuffix(")") else ""
    Tile(
        icon = if (state == TempTargetChipState.Active) reason.ttReasonIcon() else IcTarget,
        iconColor = stateColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(UiStrings.target_tile),
        onClick = onClick,
        onLongClick = onLongClick,
        tint = stateColor,
        sceneManaged = sceneManaged,
        modifier = modifier
    ) {
        TileValue(value.ifEmpty { stringResource(UiStrings.basal_unknown) }, stateColor)
        TileLine(if (state == TempTargetChipState.None && value.isNotEmpty()) stringResource(UiStrings.tile_target_profile) else left)
        if (progress > 0f) TileProgress(progress, stateColor ?: MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun BolusTile(advice: BolusRecommendation, onClick: (() -> Unit)?, onLongClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val (value, label) = when (advice.kind) {
        BolusRecommendationKind.SUGGEST       -> stringResource(InterfacesStrings.format_insulin_units, advice.dose) to stringResource(UiStrings.bolus_rec_card_suggest)
        // autoISF build (Ф15 of the UI review): what the loop gives by itself is "about", and muted below, so it is
        // not read as a dose to give
        BolusRecommendationKind.LOOP_GIVES    ->
            stringResource(UiStrings.tile_about, stringResource(InterfacesStrings.format_insulin_units, advice.insulinNeeded)) to stringResource(UiStrings.tile_loop_gives_smb)
        BolusRecommendationKind.NONE          -> stringResource(UiStrings.bolus_rec_card_none) to stringResource(UiStrings.bolus_rec_card_in_range)
        BolusRecommendationKind.CARBS         -> stringResource(InterfacesStrings.format_carbs, advice.carbs) to stringResource(UiStrings.bolus_rec_card_carbs)
        BolusRecommendationKind.LOW_NOW       -> stringResource(UiStrings.bolus_rec_card_no_bolus) to stringResource(UiStrings.bolus_rec_card_low_now)
        BolusRecommendationKind.LOW_PREDICTED -> stringResource(UiStrings.bolus_rec_card_no_bolus) to stringResource(UiStrings.bolus_rec_card_low_predicted)
        BolusRecommendationKind.NO_DATA       -> stringResource(UiStrings.basal_unknown) to stringResource(UiStrings.bolus_rec_card_no_data)
    }
    Tile(
        icon = ElementType.INSULIN.icon(), iconColor = ElementType.INSULIN.color(),
        title = stringResource(UiStrings.bolus_card),
        onClick = onClick, onLongClick = onLongClick, modifier = modifier
    ) {
        TileValue(value, if (advice.kind == BolusRecommendationKind.LOOP_GIVES) MaterialTheme.colorScheme.onSurfaceVariant else null)
        TileLine(label, if (advice.kind.isWarning()) AapsTheme.generalColors.statusWarning else null)
    }
}

/** autoISF build: the mode of the loop, and under it what is left of a temporary mode, or else when the loop ran. */
@Composable
private fun LoopTile(
    runningMode: RM.Mode?,
    runningModeText: String,
    loop: LoopUiState,
    sceneManaged: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    // "Suspended (45 min)": the mode on the first line, the time left (in brackets) on the second
    val bracket = runningModeText.indexOf(" (")
    val mode = if (bracket > 0) runningModeText.substring(0, bracket) else runningModeText
    val left = if (bracket > 0) runningModeText.substring(bracket + 2).removeSuffix(")") else ""
    Tile(
        icon = runningMode?.toIcon() ?: IcQuestion, iconColor = runningMode?.toColor() ?: MaterialTheme.colorScheme.outline,
        title = stringResource(CoreUiStrings.loop),
        onClick = onClick,
        onLongClick = onLongClick,
        sceneManaged = sceneManaged,
        modifier = modifier
    ) {
        // The short name of the sheet ("Closed", not "Closed Loop": the title says Loop). It wraps and is never cut.
        val name = when (runningMode) {
            RM.Mode.CLOSED_LOOP, RM.Mode.OPEN_LOOP, RM.Mode.CLOSED_LOOP_LGS, RM.Mode.DISABLED_LOOP -> runningMode.shortLabel()
            else                                                                                   -> mode
        }
        WordsText(
            text = name.ifEmpty { stringResource(UiStrings.basal_unknown) },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = runningMode?.toColor() ?: MaterialTheme.colorScheme.onSurface
        )
        TileLine(left.ifEmpty { loop.lastRunText }, if (left.isEmpty() && loop.isOld) AapsTheme.generalColors.statusWarning else null)
    }
}

@Composable
private fun SensorTile(sensor: StatusItem?, onClick: () -> Unit, onLongClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val tile = sensor?.tile
    if (tile != null) {
        val color = if (tile.status.isAlarm()) statusColor(tile.status) else null
        Tile(
            icon = IcCgmInsert, iconColor = color ?: MaterialTheme.colorScheme.onSurfaceVariant,
            title = sensor.label, onClick = onClick, onLongClick = onLongClick, tint = color, modifier = modifier
        ) {
            // Words, as "No signal", go onto a second line; the age is short
            WordsText(tile.value, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium), color ?: MaterialTheme.colorScheme.onSurface)
            TileLine(tile.line, color)
        }
        return
    }
    Tile(
        icon = IcCgmInsert, iconColor = sensor?.let { statusColor(it.ageStatus) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
        title = sensor?.label ?: stringResource(CoreUiStrings.sensor_label),
        onClick = onClick, onLongClick = onLongClick, modifier = modifier
    ) {
        TileValue(sensor?.age?.ifEmpty { null } ?: stringResource(UiStrings.basal_unknown), sensor?.let { statusColor(it.ageStatus) })
        if (sensor?.level != null) TileLine(sensor.level, statusColor(sensor.levelStatus))
    }
}

@Composable
private fun ProfileTile(name: String, isModified: Boolean, progress: Float, sceneManaged: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val noProfile = name.isEmpty()
    val stateColor = when {
        noProfile  -> MaterialTheme.colorScheme.error
        isModified -> AapsTheme.generalColors.inProgress
        else       -> null
    }
    // "Profile A(110%) (1h 20min)": the name on the first line, the time left on the second
    val bracket = name.lastIndexOf(" (")
    val value = if (bracket > 0 && name.endsWith(")")) name.substring(0, bracket) else name
    val left = if (bracket > 0 && name.endsWith(")")) name.substring(bracket + 2).removeSuffix(")") else ""
    Tile(
        icon = ElementType.PROFILE_MANAGEMENT.icon(),
        iconColor = stateColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(CoreUiStrings.profile),
        onClick = onClick,
        onLongClick = onLongClick,
        tint = stateColor,
        sceneManaged = sceneManaged,
        modifier = modifier
    ) {
        // "No profile" in normal letters: the all-caps "NO PROFILE SET" filled the whole tile
        TileValue(value.ifEmpty { stringResource(UiStrings.basal_no_profile) }, stateColor)
        // autoISF build (П6 of the UI review): a changed profile is said in words, not only by the colour
        TileLine(
            when {
                isModified && left.isNotEmpty() -> stringResource(UiStrings.tile_profile_temporary_left, left)
                isModified                      -> stringResource(UiStrings.tile_profile_temporary)
                noProfile || left.isNotEmpty()  -> left
                else                            -> stringResource(UiStrings.sheet_percent, PERCENT_UNCHANGED)
            },
            stateColor
        )
        if (progress > 0f) TileProgress(progress, stateColor ?: MaterialTheme.colorScheme.primary)
    }
}

/**
 * autoISF build: the pump: what is left in the reservoir, and one line under it: what needs a hand (insulin, cannula,
 * battery), or else the age of the cannula. The model of the pump and all ages are in the sheet the tile opens.
 */
@Composable
private fun PumpTile(
    icon: ImageVector?,
    insulin: StatusItem?,
    cannula: StatusItem?,
    battery: StatusItem?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Tile(
        icon = icon ?: ElementType.PUMP.icon(), iconColor = ElementType.PUMP.color(),
        title = stringResource(CoreUiStrings.pump),
        onClick = onClick, onLongClick = onLongClick, modifier = modifier
    ) {
        TileValue(insulin?.level ?: stringResource(UiStrings.basal_unknown), insulin?.let { statusColor(it.levelStatus) })
        // Only a critical battery: the AAPS warning level is 51 %, so a half full battery was always on the tile
        val batteryLow = battery != null && (battery.levelStatus == StatusLevel.CRITICAL || battery.ageStatus == StatusLevel.CRITICAL)
        when {
            insulin?.levelStatus?.isAlarm() == true -> TileLine(stringResource(UiStrings.tile_low_insulin), statusColor(insulin.levelStatus))
            cannula?.ageStatus?.isAlarm() == true   -> TileLine(stringResource(UiStrings.tile_change_cannula), statusColor(cannula.ageStatus))
            batteryLow                              -> TileLine(
                stringResource(UiStrings.tile_battery, battery!!.level ?: battery.age),
                statusColor(if (battery.levelStatus == StatusLevel.CRITICAL) battery.levelStatus else battery.ageStatus)
            )

            // No age ("-") while no cannula change was recorded: then there is nothing to say
            cannula != null && cannula.age.any { it.isDigit() } -> TileLine(stringResource(UiStrings.tile_cannula_age, cannula.age))
        }
    }
}

@Composable
private fun TileProgress(progress: Float, color: Color) {
    LinearProgressIndicator(
        progress = { progress },
        color = color,
        trackColor = color.copy(alpha = 0.3f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AapsSpacing.extraSmall)
    )
}

private fun StatusLevel.isAlarm() = this == StatusLevel.WARNING || this == StatusLevel.CRITICAL

/** The colour of a status, or null for the normal one (the tile then uses its own). */
@Composable
private fun statusColor(level: StatusLevel): Color? = if (level.isAlarm()) statusLevelToColor(level) else null

/**
 * A text that always stays on one line and gets smaller when it does not fit, down to half of its size. With a big
 * system font on a narrow screen (Samsung "font size" and "display size") texts broke into several lines before.
 */
@Composable
internal fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    // No line height of its own: with the theme's line height the box was a pixel lower than the text once the
    // text got smaller, and the text was cut at the bottom
    val fitStyle = style.copy(color = color, lineHeight = TextUnit.Unspecified)
    val full = fullSize(text, fitStyle)
    BasicText(
        text = text,
        style = fitStyle,
        maxLines = 1,
        softWrap = false,
        // Past the smallest size the end is marked with "…", it is never cut in the middle of a letter
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * FIT_MIN_SHARE, maxFontSize = style.fontSize, stepSize = 1.sp),
        // autoISF build: always as high as at the full size, see [fullSize]
        modifier = modifier
            .heightIn(min = full.height)
            .wrapContentHeight(Alignment.CenterVertically)
    )
}

/**
 * autoISF build: the size of [text] on one line at the full size of [style]. A row of tiles asks its texts how high
 * they are before it places them, and a text that shrinks to fit answers with the size it had last. The row then got
 * too low and the lines under such a text lost their bottom. So these texts keep the room of their full size.
 */
@Composable
private fun fullSize(text: String, style: TextStyle): DpSize {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, density, text, style) {
        val pixels = measurer.measure(text = text, style = style, softWrap = false, maxLines = 1).size
        with(density) { DpSize(pixels.width.toDp(), pixels.height.toDp()) }
    }
}

/**
 * The exercise mode of autoISF ("a high temp target raises sensitivity"). Off: grey. On: what it does, which needs a
 * high temp target. While one runs, the tile is in the primary colour and shows the basal share and the ISF factor.
 */
@Composable
private fun ActivityTile(state: ExerciseModeUiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val active = MaterialTheme.colorScheme.primary
    val color = if (state.effectNow) active else null
    Tile(
        icon = IcActivity,
        iconColor = if (state.enabled) active else MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(UiStrings.activity_tile),
        onClick = onClick,
        tint = color,
        modifier = modifier
    ) {
        when {
            !state.enabled  -> {
                TileValue(stringResource(UiStrings.exercise_mode_off), MaterialTheme.colorScheme.onSurfaceVariant)
                TileLine(stringResource(UiStrings.activity_no_effect))
            }

            state.effectNow -> {
                TileValue(stringResource(UiStrings.activity_basal, state.basalPercent ?: 100), active)
                TileLine(stringResource(UiStrings.activity_isf, state.isfFactorText))
            }

            else            -> {
                TileValue(stringResource(UiStrings.exercise_mode_on))
                TileLine(stringResource(UiStrings.activity_waiting))
            }
        }
    }
}

/**
 * The activity sheet: the exercise mode switch, the activity target (start it from the preset, or cancel the running
 * target), the effect on basal and ISF, and the steps and heart rate of the last hour when a source sends them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivitySheet(
    state: ExerciseModeUiState,
    commandsAllowed: Boolean,
    onToggleMode: () -> Unit,
    onStart: () -> Unit,
    onCancelTarget: () -> Unit,
    onOpenTargets: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        ActivitySheetContent(state, commandsAllowed, onToggleMode, onStart, onCancelTarget, onOpenTargets)
    }
}

/** The body of [ActivitySheet], apart from the sheet so a screenshot test can draw it. */
@Composable
internal fun ActivitySheetContent(
    state: ExerciseModeUiState,
    commandsAllowed: Boolean,
    onToggleMode: () -> Unit,
    onStart: () -> Unit,
    onCancelTarget: () -> Unit,
    onOpenTargets: () -> Unit
) {
    val boxColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier.padding(start = AapsSpacing.large, end = AapsSpacing.large, bottom = AapsSpacing.large)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            Icon(imageVector = IcActivity, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(text = stringResource(UiStrings.activity_tile), style = MaterialTheme.typography.titleLarge)
        }
        // The mode itself
        SheetBox(boxColor) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(UiStrings.exercise_mode), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = stringResource(UiStrings.activity_mode_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = state.enabled, onCheckedChange = { onToggleMode() }, enabled = commandsAllowed)
            }
        }
        // The target: the running one, or the activity preset
        SheetBox(if (state.effectNow) MaterialTheme.colorScheme.primaryContainer else boxColor) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(UiStrings.activity_target_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = when {
                            state.targetRunning           -> state.runningTargetText
                            state.presetText.isNotEmpty() -> state.presetText
                            else                          -> stringResource(UiStrings.activity_no_preset)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                when {
                    state.targetRunning           -> Button(onClick = onCancelTarget, enabled = commandsAllowed) { Text(stringResource(CoreUiStrings.cancel)) }
                    state.presetText.isNotEmpty() -> Button(onClick = onStart, enabled = commandsAllowed) { Text(stringResource(UiStrings.activity_start)) }
                    else                          -> TextButton(onClick = onOpenTargets) { Text(stringResource(UiStrings.activity_open_targets)) }
                }
            }
            val effect = when {
                !state.enabled                                                 -> stringResource(UiStrings.activity_effect_off)
                state.basalPercent != null && state.effectTargetText.isNotEmpty() ->
                    stringResource(UiStrings.activity_effect, state.effectTargetText, state.basalPercent, state.isfFactorText)

                else                                                           -> ""
            }
            if (effect.isNotEmpty()) Text(text = effect, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        // The last hour, only with a step or heart rate source
        if (state.steps != null || state.heartRate != null) {
            SheetBox(boxColor) {
                Text(text = stringResource(UiStrings.activity_last_hour), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                    state.steps?.let { Text(text = stringResource(UiStrings.activity_steps, it), style = MaterialTheme.typography.bodyMedium) }
                    state.heartRate?.let { Text(text = stringResource(UiStrings.activity_heart_rate, it), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun SheetBox(color: Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = color, shape = MaterialTheme.shapes.medium) {
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = Modifier.fillMaxWidth().padding(AapsSpacing.medium), content = content)
    }
}

/** The status sheet: what the status row showed when opened (sensor, insulin, cannula, battery, their buttons). */
/** The settings of the status lights (when a supply is due), opened from the supplies sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusLightsSheet(statusLightsDef: PreferenceSubScreenDef, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)) {
            StatusLightsSettingsContent(statusLightsDef)
        }
    }
}

/**
 * A tap and a long press on a tile, with the click feel of the phone. autoISF build (Ф4 of the UI review): the long
 * press says what it does to a screen reader, "Open full screen".
 */
@Composable
private fun Modifier.tileClicks(onClick: (() -> Unit)?, onLongClick: (() -> Unit)?, haptic: HapticFeedback): Modifier {
    if (onClick == null && onLongClick == null) return this
    val longClickLabel = stringResource(UiStrings.tile_long_click_label)
    return this
        .clip(CardDefaults.elevatedShape)
        .combinedClickable(
            onLongClickLabel = if (onClick != null && onLongClick != null) longClickLabel else null,
            onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick?.invoke() ?: onLongClick?.invoke() },
            onLongClick = onLongClick?.let { { haptic.performHapticFeedback(HapticFeedbackType.LongPress); it() } }
        )
}

/** How strongly a state colours its tile. */
private const val TILE_TINT_ALPHA = 0.18f

/** The percentage of a profile that runs as it is stored. */
private const val PERCENT_UNCHANGED = 100

/** How small a [FitText] or a [WordsText] may get, as a share of its normal size. */
private const val FIT_MIN_SHARE = 0.5f

/** The share a [WordsText] loses at a time while a word does not fit. */
private const val FIT_STEP = 0.1f

private val BG_MIN_SIZE = 24.sp
private val TITLE_ICON_SIZE = AapsSpacing.chipIconSize * 0.75f
private val TILE_PADDING = PaddingValues(horizontal = AapsSpacing.medium, vertical = AapsSpacing.small)
