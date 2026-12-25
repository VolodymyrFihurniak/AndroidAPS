package app.aaps.ui.compose.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.StatusLevel
import app.aaps.core.ui.compose.WordsText
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.overview.chips.BasalUiState
import app.aaps.ui.compose.overview.chips.BolusRecommendation
import app.aaps.ui.compose.overview.chips.BolusRecommendationKind
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.chips.SceneBadge
import app.aaps.ui.compose.overview.chips.isWarning
import app.aaps.ui.compose.overview.sheets.TileSheetKind
import app.aaps.ui.compose.overview.statusLights.StatusUiState

/**
 * autoISF build: what the home screen shows under the glucose board: six tiles and the row of the devices. A tile has a
 * name, one value and one line, and opens the sheet of what it shows. A long press opens the full screen.
 *
 * - IOB, COB, basal: what works in the body now. A dot in the colour of insulin or food, the same as on the graph.
 * - Bolus: the advice of the last loop run. - Target: with the activity mode in its sheet. - Profile.
 * - The devices in one row: the reservoir of the pump, the sensor, the cannula. A device that needs a hand is coloured.
 *
 * The glucose and the loop are on the board. The row changes with the room there is for the text: three tiles side by
 * side, two with a bigger font or on a narrow screen, and a list with a very big font. No word is broken then.
 */
@Composable
fun OverviewTiles(
    profileName: String,
    isProfileModified: Boolean,
    profileProgress: Float,
    profileSceneManaged: Boolean,
    tempTargetText: String,
    tempTargetState: TempTargetChipState,
    tempTargetProgress: Float,
    tempTargetReason: TT.Reason?,
    tempTargetSceneManaged: Boolean,
    iobUiState: IobUiState,
    cobUiState: CobUiState,
    basalUiState: BasalUiState,
    bolusRecommendation: BolusRecommendation,
    statusState: StatusUiState,
    showPump: Boolean,
    commandsAllowed: Boolean,
    onNavigate: (NavigationRequest) -> Unit,
    onIobClick: () -> Unit,
    onOpenSheet: (TileSheetKind) -> Unit,
    modifier: Modifier = Modifier
) {
    val role = LocalClientRole.current
    fun allowed(element: ElementType) = commandsAllowed && role.allows(element.role)
    fun open(element: ElementType): (() -> Unit)? = if (allowed(element)) ({ onNavigate(NavigationRequest.Element(element)) }) else null
    val unknown = stringResource(UiStrings.basal_unknown)
    val insulinColor = ElementType.INSULIN.color()

    val tiles: List<@Composable (TileShape, Modifier) -> Unit> = listOfNotNull(
        { shape, m ->
            Tile(
                shape = shape, title = stringResource(CoreUiStrings.iob), dot = insulinColor,
                value = iobUiState.text.ifEmpty { unknown },
                line = if (iobUiState.bolusText.isNotEmpty()) stringResource(UiStrings.tile_iob_bolus, iobUiState.bolusText) else "",
                onClick = { onOpenSheet(TileSheetKind.IOB) }, onLongClick = onIobClick, modifier = m
            )
        },
        { shape, m ->
            val needed = cobUiState.carbsReq > 0
            Tile(
                shape = shape, title = stringResource(CoreUiStrings.cob), dot = ElementType.CARBS.color(),
                value = cobUiState.activeText.ifEmpty { unknown },
                line = if (needed) stringResource(UiStrings.tile_carbs_needed, stringResource(InterfacesStrings.format_carbs, cobUiState.carbsReq))
                else stringResource(UiStrings.tile_carbs_active),
                look = if (needed) TileLook.ALARM else TileLook.NORMAL,
                onClick = { onOpenSheet(TileSheetKind.CARBS) }, onLongClick = open(ElementType.CARBS), modifier = m
            )
        },
        if (basalUiState.visible) { shape, m ->
            Tile(
                shape = shape, title = stringResource(CoreUiStrings.basal), dot = insulinColor,
                value = basalUiState.rateText, line = basalUiState.shortText,
                look = if (basalUiState.isWarning) TileLook.WARNING else TileLook.NORMAL,
                onClick = { onOpenSheet(TileSheetKind.BASAL) }, onLongClick = open(ElementType.TEMP_BASAL), modifier = m
            )
        } else null,
        { shape, m -> BolusTile(shape, bolusRecommendation, onClick = { onOpenSheet(TileSheetKind.BOLUS) }, onLongClick = open(ElementType.INSULIN), modifier = m) },
        { shape, m ->
            TargetTile(
                shape = shape, text = tempTargetText, state = tempTargetState, progress = tempTargetProgress, reason = tempTargetReason,
                sceneManaged = tempTargetSceneManaged,
                onClick = { onOpenSheet(TileSheetKind.TARGET) }, onLongClick = open(ElementType.TEMP_TARGET_MANAGEMENT), modifier = m
            )
        },
        { shape, m ->
            ProfileTile(
                shape = shape, name = profileName, isModified = isProfileModified, progress = profileProgress, sceneManaged = profileSceneManaged,
                // Stays clickable on an unpaired client: profile management opens read-only there
                onClick = { onOpenSheet(TileSheetKind.PROFILE) },
                onLongClick = { onNavigate(NavigationRequest.Element(ElementType.PROFILE_MANAGEMENT)) }, modifier = m
            )
        }
    )

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = tileColumns(maxWidth, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            if (columns == 1) tiles.forEach { it(TileShape.LINE, Modifier.fillMaxWidth()) }
            else tiles.chunked(columns).forEach { row ->
                // All as high as the highest one of the row
                Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEach { it(TileShape.CARD, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            DeviceRow(
                items = deviceItems(statusState),
                asList = columns < 3,
                onPump = { onOpenSheet(TileSheetKind.PUMP) },
                onPumpLong = if (showPump) ({ onNavigate(NavigationRequest.Element(ElementType.PUMP)) }) else null,
                // A sensor that AAPS reads itself has a screen of its own. The sheet is then on the long press.
                onSensor = { statusState.sensorScreen?.let { onNavigate(NavigationRequest.Plugin(it)) } ?: onOpenSheet(TileSheetKind.SUPPLIES) },
                onSensorLong = if (statusState.sensorScreen != null) ({ onOpenSheet(TileSheetKind.SUPPLIES) }) else null,
                onCannula = { onOpenSheet(TileSheetKind.SUPPLIES) }
            )
        }
    }
}

/** How many tiles stand side by side: by the room that a text of the normal size would have. */
internal fun tileColumns(width: Dp, fontScale: Float): Int = when {
    fontScale >= LIST_FONT_SCALE || width / fontScale < TWO_COLUMNS_MIN_WIDTH -> 1
    width / fontScale < THREE_COLUMNS_MIN_WIDTH                               -> 2
    else                                                                      -> 3
}

/** A tile is a card (name over value) or, with a very big font, a line of a list (name left, value right). */
private enum class TileShape { CARD, LINE }

/** The ground of a tile. Every state is also said in the line of the tile. */
private enum class TileLook { NORMAL, WARNING, ALARM, TARGET }

@Composable
private fun TileLook.container(): Color = when (this) {
    TileLook.NORMAL  -> MaterialTheme.colorScheme.surfaceContainerHigh
    TileLook.WARNING -> AapsTheme.glucoseFieldColors.high.container.copy(alpha = WARNING_TINT_ALPHA).compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh)
    TileLook.ALARM   -> MaterialTheme.colorScheme.errorContainer
    TileLook.TARGET  -> ElementType.TEMP_TARGET_MANAGEMENT.color().copy(alpha = TARGET_TINT_ALPHA).compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh)
}

@Composable
private fun Tile(
    shape: TileShape,
    title: String,
    value: String,
    line: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    dot: Color? = null,
    look: TileLook = TileLook.NORMAL,
    mutedValue: Boolean = false,
    sceneManaged: Boolean = false,
    progress: Float = 0f
) {
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val strong = if (look == TileLook.ALARM) scheme.onErrorContainer else scheme.onSurface
    val quiet = if (look == TileLook.ALARM) scheme.onErrorContainer else scheme.onSurfaceVariant
    val name = @Composable { m: Modifier ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = m) {
            if (dot != null) Box(Modifier.size(DOT_SIZE).background(dot, CircleShape))
            FitText(title, MaterialTheme.typography.labelMedium, quiet, Modifier.weight(1f, fill = false))
            if (sceneManaged) SceneBadge()
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall),
        modifier = modifier
            .tileClicks(onClick, onLongClick, haptic)
            .background(look.container())
            .padding(TILE_PADDING)
    ) {
        if (shape == TileShape.CARD) {
            name(Modifier)
            TileValue(value, if (mutedValue) quiet else strong)
        } else FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            name(Modifier.padding(end = AapsSpacing.medium))
            TileValue(value, if (mutedValue) quiet else strong)
        }
        if (line.isNotEmpty()) WordsText(text = line, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal), color = quiet)
        if (progress > 0f) TileProgress(progress, quiet)
    }
}

/** A number is large with its unit small beside it ("1,20 U"); words ("No bolus") may take two lines. */
@Composable
private fun TileValue(text: String, color: Color) {
    val style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = VALUE_SIZE)
    val number = NUMBER_WITH_UNIT.matchEntire(text)
    when {
        number != null           -> FitText(
            buildAnnotatedString {
                append(number.groupValues[1])
                if (number.groupValues[2].isNotEmpty()) withStyle(SpanStyle(fontSize = UNIT_SHARE.em, fontWeight = FontWeight.Medium)) { append("\u00A0" + number.groupValues[2]) }
            }, style, color
        )
        text.none { it == ' ' }  -> FitText(text, style, color)
        else                     -> WordsText(text = text, style = style, color = color)
    }
}

@Composable
private fun TargetTile(
    shape: TileShape,
    text: String,
    state: TempTargetChipState,
    progress: Float,
    reason: TT.Reason?,
    sceneManaged: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val (value, left) = splitBracket(text)
    val running = state == TempTargetChipState.Active
    Tile(
        shape = shape,
        title = stringResource(if (running) UiStrings.tile_temp_target else UiStrings.target_tile),
        value = value.ifEmpty { stringResource(UiStrings.basal_unknown) },
        line = when {
            running                                                   -> listOf(reason.ttReasonText(), left).filter { it.isNotEmpty() }.joinToString(", ")
            state == TempTargetChipState.None && value.isNotEmpty() -> stringResource(UiStrings.tile_target_profile)
            else                                                      -> left.ifEmpty { stringResource(UiStrings.tile_target_adjusted) }
        },
        look = if (state == TempTargetChipState.None) TileLook.NORMAL else TileLook.TARGET,
        sceneManaged = sceneManaged, progress = progress, onClick = onClick, onLongClick = onLongClick, modifier = modifier
    )
}

/** Why the temp target runs, in a word. Empty for one without a reason. */
@Composable
private fun TT.Reason?.ttReasonText(): String = when (this) {
    TT.Reason.HYPOGLYCEMIA -> stringResource(UiStrings.sheet_tt_hypo)
    TT.Reason.EATING_SOON  -> stringResource(UiStrings.sheet_tt_eating_soon)
    TT.Reason.ACTIVITY     -> stringResource(UiStrings.sheet_tt_activity)
    else                   -> ""
}

@Composable
private fun BolusTile(shape: TileShape, advice: BolusRecommendation, onClick: () -> Unit, onLongClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val (value, label) = when (advice.kind) {
        BolusRecommendationKind.SUGGEST       -> stringResource(InterfacesStrings.format_insulin_units, advice.dose) to stringResource(UiStrings.bolus_rec_card_suggest)
        // What the loop gives by itself is "about", and muted below, so it is not read as a dose to give
        BolusRecommendationKind.LOOP_GIVES    ->
            stringResource(UiStrings.tile_about, stringResource(InterfacesStrings.format_insulin_units, advice.insulinNeeded)) to stringResource(UiStrings.tile_loop_gives_smb)
        BolusRecommendationKind.NONE          -> stringResource(UiStrings.bolus_rec_card_none) to stringResource(UiStrings.bolus_rec_card_in_range)
        BolusRecommendationKind.CARBS         -> stringResource(InterfacesStrings.format_carbs, advice.carbs) to stringResource(UiStrings.bolus_rec_card_carbs)
        BolusRecommendationKind.LOW_NOW       -> stringResource(UiStrings.bolus_rec_card_no_bolus) to stringResource(UiStrings.bolus_rec_card_low_now)
        BolusRecommendationKind.LOW_PREDICTED -> stringResource(UiStrings.bolus_rec_card_no_bolus) to stringResource(UiStrings.bolus_rec_card_low_predicted)
        BolusRecommendationKind.NO_DATA       -> stringResource(UiStrings.basal_unknown) to stringResource(UiStrings.bolus_rec_card_no_data)
    }
    Tile(
        shape = shape, title = stringResource(UiStrings.bolus_card), value = value, line = label,
        mutedValue = advice.kind == BolusRecommendationKind.LOOP_GIVES, onClick = onClick, onLongClick = onLongClick, modifier = modifier
    )
}

@Composable
private fun ProfileTile(
    shape: TileShape, name: String, isModified: Boolean, progress: Float, sceneManaged: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier
) {
    val noProfile = name.isEmpty()
    val (value, left) = if (name.endsWith(")")) splitBracket(name, last = true) else name to ""
    Tile(
        shape = shape, title = stringResource(CoreUiStrings.profile),
        // "No profile" in normal letters: the all-caps "NO PROFILE SET" filled the whole tile
        value = value.ifEmpty { stringResource(UiStrings.basal_no_profile) },
        // A changed profile is said in words, not only by the colour
        line = when {
            isModified && left.isNotEmpty() -> stringResource(UiStrings.tile_profile_temporary_left, left)
            isModified                      -> stringResource(UiStrings.tile_profile_temporary)
            noProfile || left.isNotEmpty()  -> left
            else                            -> stringResource(UiStrings.sheet_percent, PERCENT_UNCHANGED)
        },
        look = when {
            noProfile  -> TileLook.ALARM
            isModified -> TileLook.WARNING
            else       -> TileLook.NORMAL
        },
        sceneManaged = sceneManaged, progress = progress, onClick = onClick, onLongClick = onLongClick, modifier = modifier
    )
}

/** "100 (35 min)": the value and what is in the brackets. "Profile A(110%) (1h 20min)" needs the [last] brackets. */
private fun splitBracket(text: String, last: Boolean = false): Pair<String, String> {
    val bracket = if (last) text.lastIndexOf(" (") else text.indexOf(" (")
    return if (bracket > 0) text.substring(0, bracket) to text.substring(bracket + 2).removeSuffix(")") else text to ""
}

/** One device of the row: its value, its name, and what it needs. */
private data class DeviceItem(val value: String, val label: String, val look: TileLook)

/** The pump, the sensor and the cannula. What needs a hand is said in the label and gives the colour. */
@Composable
private fun deviceItems(state: StatusUiState): List<DeviceItem> {
    val unknown = stringResource(UiStrings.basal_unknown)
    val insulin = state.insulinStatus
    val battery = state.batteryStatus
    val cannula = state.cannulaStatus
    val sensor = state.sensorStatus
    // Only a critical battery: the AAPS warning level is 51 %, so a half full battery was always shown
    val batteryLow = battery != null && (battery.levelStatus == StatusLevel.CRITICAL || battery.ageStatus == StatusLevel.CRITICAL)
    val pump = stringResource(UiStrings.device_pump)
    val insulinLevel = insulin?.levelStatus ?: StatusLevel.UNSPECIFIED
    val tile = sensor?.tile
    val sensorName = stringResource(UiStrings.device_sensor)
    val sensorLevel = tile?.status ?: listOf(sensor?.ageStatus, sensor?.levelStatus).let { if (StatusLevel.CRITICAL in it) StatusLevel.CRITICAL else if (StatusLevel.WARNING in it) StatusLevel.WARNING else StatusLevel.NORMAL }
    val cannulaLevel = cannula?.ageStatus ?: StatusLevel.UNSPECIFIED
    // No age ("-") while no change was recorded
    fun age(text: String?) = text?.takeIf { t -> t.any { it.isDigit() } }
    return listOf(
        when {
            insulinLevel.isAlarm() -> DeviceItem(insulin?.level ?: unknown, stringResource(UiStrings.device_pump_low), insulinLevel.look())
            batteryLow             -> DeviceItem(insulin?.level ?: unknown, stringResource(UiStrings.tile_battery, battery.level ?: battery.age), TileLook.ALARM)
            else                   -> DeviceItem(insulin?.level ?: unknown, pump, TileLook.NORMAL)
        },
        if (tile != null) DeviceItem(tile.value, tile.line.ifEmpty { sensorName }.let { if (it == sensorName) it else stringResource(UiStrings.device_with_note, sensorName, it) }, sensorLevel.look())
        else DeviceItem(age(sensor?.age) ?: unknown, if (sensorLevel.isAlarm()) stringResource(UiStrings.device_with_note, sensorName, stringResource(UiStrings.tile_sensor_replace)) else sensorName, sensorLevel.look()),
        DeviceItem(age(cannula?.age) ?: unknown, if (cannulaLevel.isAlarm()) stringResource(UiStrings.tile_change_cannula) else stringResource(UiStrings.device_cannula), cannulaLevel.look())
    )
}

private fun StatusLevel.look(): TileLook = when (this) {
    StatusLevel.WARNING  -> TileLook.WARNING
    StatusLevel.CRITICAL -> TileLook.ALARM
    else                 -> TileLook.NORMAL
}

/** The devices as one band of three, or as three lines under each other when the text is big. */
@Composable
private fun DeviceRow(
    items: List<DeviceItem>, asList: Boolean,
    onPump: () -> Unit, onPumpLong: (() -> Unit)?, onSensor: () -> Unit, onSensorLong: (() -> Unit)?, onCannula: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val clicks: List<Pair<() -> Unit, (() -> Unit)?>> = listOf(onPump to onPumpLong, onSensor to onSensorLong, onCannula to null)
    val band = Modifier.fillMaxWidth().clip(TILE_SHAPE).background(MaterialTheme.colorScheme.surfaceContainerHigh)
    val value = @Composable { item: DeviceItem, color: Color, m: Modifier ->
        WordsText(text = item.value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = color, modifier = m)
    }
    val label = @Composable { item: DeviceItem, color: Color, m: Modifier ->
        WordsText(text = item.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = color, modifier = m)
    }
    fun strong(item: DeviceItem, scheme: ColorScheme) = if (item.look == TileLook.ALARM) scheme.onErrorContainer else scheme.onSurface
    fun quiet(item: DeviceItem, scheme: ColorScheme) = if (item.look == TileLook.ALARM) scheme.onErrorContainer else scheme.onSurfaceVariant
    val scheme = MaterialTheme.colorScheme
    if (asList) Column(modifier = band) {
        items.forEachIndexed { i, item ->
            FlowRow(
                horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .tileClicks(clicks[i].first, clicks[i].second, haptic, RectangleShape)
                    .background(item.look.container())
                    .heightIn(min = TOUCH_SIZE)
                    .padding(TILE_PADDING)
                    .wrapContentHeight(Alignment.CenterVertically)
            ) {
                label(item, quiet(item, scheme), Modifier.padding(end = AapsSpacing.medium))
                value(item, strong(item, scheme), Modifier)
            }
        }
    } else Row(modifier = band.height(IntrinsicSize.Min)) {
        items.forEachIndexed { i, item ->
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .tileClicks(clicks[i].first, clicks[i].second, haptic, RectangleShape)
                    .background(item.look.container())
                    .heightIn(min = TOUCH_SIZE)
                    .padding(TILE_PADDING)
            ) {
                value(item, strong(item, scheme), Modifier)
                label(item, quiet(item, scheme), Modifier)
            }
        }
    }
}

@Composable
private fun TileProgress(progress: Float, color: Color) {
    LinearProgressIndicator(
        progress = { progress },
        color = color,
        trackColor = color.copy(alpha = 0.3f),
        drawStopIndicator = {},
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AapsSpacing.extraSmall)
    )
}

private fun StatusLevel.isAlarm() = this == StatusLevel.WARNING || this == StatusLevel.CRITICAL

/**
 * A text that always stays on one line and gets smaller when it does not fit, down to half of its size. With a big
 * system font on a narrow screen (Samsung "font size" and "display size") texts broke into several lines before.
 *
 * The box keeps the height of the full size. A row of tiles asks its texts how high they want to be, and a text that
 * was small a moment ago answers with that size: after a change of the system font the captions were cut off.
 */
@Composable
internal fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) = FitText(AnnotatedString(text), style, color, modifier)

@Composable
private fun FitText(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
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
        // The smallest size does not grow with the system font. With a big font it did, and the text did not fit any more.
        autoSize = TextAutoSize.StepBased(
            minFontSize = style.fontSize * FIT_MIN_SHARE / LocalDensity.current.fontScale.coerceAtLeast(1f),
            maxFontSize = style.fontSize,
            stepSize = 1.sp
        ),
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
private fun fullSize(text: AnnotatedString, style: TextStyle): DpSize {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, density, text, style) {
        val pixels = measurer.measure(text = text, style = style, softWrap = false, maxLines = 1).size
        with(density) { DpSize(pixels.width.toDp(), pixels.height.toDp()) }
    }
}

/** The settings of the status lights (when a supply is due), opened from the supplies sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatusLightsSheet(statusLightsDef: PreferenceSubScreenDef, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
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
private fun Modifier.tileClicks(onClick: () -> Unit, onLongClick: (() -> Unit)?, haptic: HapticFeedback, shape: Shape = TILE_SHAPE): Modifier {
    val longClickLabel = stringResource(UiStrings.tile_long_click_label)
    return this
        .clip(shape)
        .combinedClickable(
            role = Role.Button,
            onLongClickLabel = if (onLongClick != null) longClickLabel else null,
            onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
            onLongClick = onLongClick?.let { { haptic.performHapticFeedback(HapticFeedbackType.LongPress); it() } }
        )
}

/** "≈ 2,34 U", "0,80 U/h", "5.5 - 6.0", "8 g": a number, and its unit in the second group. */
private val NUMBER_WITH_UNIT = Regex("([≈<>]? ?[-−+]?[0-9][0-9.,]*(?:\\s?[-–]\\s?[0-9][0-9.,]*)?\\+?)\\s?(\\p{L}[^\\s]*)?")

/** The unit beside a number, as a share of its size */
private const val UNIT_SHARE = 0.75f
private const val WARNING_TINT_ALPHA = 0.50f
private const val TARGET_TINT_ALPHA = 0.20f

/** From this system font on the tiles are a list */
private const val LIST_FONT_SCALE = 1.5f
private val TWO_COLUMNS_MIN_WIDTH = 190.dp
private val THREE_COLUMNS_MIN_WIDTH = 270.dp

/** The percentage of a profile that runs as it is stored. */
private const val PERCENT_UNCHANGED = 100

/** How small a [FitText] may get, as a share of its normal size. */
private const val FIT_MIN_SHARE = 0.5f

private val VALUE_SIZE = 18.sp
private val DOT_SIZE = 9.dp
private val TOUCH_SIZE = 48.dp
private val TILE_SHAPE = RoundedCornerShape(14.dp)
private val TILE_PADDING = PaddingValues(horizontal = AapsSpacing.medium, vertical = AapsSpacing.medium)
