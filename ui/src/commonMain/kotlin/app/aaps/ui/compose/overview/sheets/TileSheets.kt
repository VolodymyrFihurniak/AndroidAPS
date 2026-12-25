package app.aaps.ui.compose.overview.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.overview.graph.BgInfoData
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.ButtonLabel
import app.aaps.core.ui.compose.StatusLevel
import app.aaps.core.ui.compose.icons.IcCannulaChange
import app.aaps.core.ui.compose.icons.IcCgmInsert
import app.aaps.core.ui.compose.icons.IcPluginInsulin
import app.aaps.core.ui.compose.icons.IcPumpBattery
import app.aaps.core.ui.compose.icons.IcSmb
import app.aaps.core.ui.compose.icons.IcTarget
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.statusLevelToColor
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.extensions.directionToIcon
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.insulinDialog.ModelAdviceKind
import app.aaps.ui.compose.insulinDialog.modelAdviceHeadline
import app.aaps.ui.compose.overview.chips.BolusRecommendation
import app.aaps.ui.compose.overview.chips.BolusRecommendationKind
import app.aaps.ui.compose.overview.chips.ExerciseModeUiState
import app.aaps.ui.compose.overview.chips.isWarning
import app.aaps.ui.compose.overview.chips.toColor
import app.aaps.ui.compose.overview.statusLights.StatusItem
import app.aaps.ui.compose.overview.statusLights.StatusUiState
import app.aaps.ui.compose.overview.toColor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/*
 * autoISF build: the sheets the overview tiles open (the design the user approved for every tile). Each sheet has a
 * "...Body" that draws it from a ready state, used by the screenshot tests, and a "...Sheet" that reads the state when
 * it opens and puts the body in a bottom sheet. A button closes the sheet and then calls its action, which asks for
 * the PIN and the confirmation (see TileSheetSource).
 */

/** How often an open sheet reads its state again, so the numbers, the ages and the time left follow the clock. */
internal const val SHEET_REFRESH_MS = 10_000L

/** What a sheet has read: the last state, or [failed] when there is none yet and the last read failed. */
private data class Loaded<T>(val state: T? = null, val failed: Boolean = false)

/**
 * Reads a sheet state when the sheet opens and again every [SHEET_REFRESH_MS] while it stays open. A read that fails
 * keeps the last state on the screen, and the next read tries again.
 */
@Composable
private fun <T> loaded(load: suspend () -> T): Loaded<T> = produceState(Loaded<T>()) {
    while (true) {
        try {
            value = Loaded(load())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The last state stays
            if (value.state == null) value = Loaded(failed = true)
        }
        delay(SHEET_REFRESH_MS)
    }
}.value

/**
 * autoISF build: the sheet opens only when there is something to show. Opened empty, it measured itself with no height
 * and could stay at the bottom edge of the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> LoadingSheet(load: suspend () -> T, onDismiss: () -> Unit, body: @Composable (T) -> Unit) {
    val read = loaded(load)
    val state = read.state
    if (state == null && !read.failed) return
    // In full height: opened to the half, the button at its end was under the edge of the screen
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        if (state != null) body(state)
        else Text(
            text = stringResource(UiStrings.sheet_load_failed),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(AapsSpacing.large)
        )
    }
}

private val PROFILE_PERCENT = listOf(80, 90, 100, 110, 120)
private val PROFILE_MINUTES = listOf(0, 60, 120, 240)
private val CARB_STEPS = listOf(5, 10, 20, 50)
private val CARB_TIMES = listOf(0, 15, 30, -15)
private val INSULIN_STEPS = listOf(0.5, 1.0, 2.0)

@Composable
internal fun durationText(minutes: Int): String = when {
    minutes == 0       -> stringResource(UiStrings.sheet_no_end)
    minutes % 60 == 0  -> stringResource(UiStrings.sheet_hours, minutes / 60)
    else               -> stringResource(CoreUiStrings.format_mins, minutes)
}

@Composable
private fun offsetText(minutes: Int): String = when {
    minutes == 0 -> stringResource(UiStrings.sheet_now)
    minutes > 0  -> stringResource(UiStrings.sheet_later, minutes)
    else         -> stringResource(UiStrings.sheet_earlier, -minutes)
}

private fun Double.roundTo(step: Double): Double = (this / step).roundToInt() * step

/**
 * The value with as many decimals as [step] needs, with the decimal sign of the language: 132, 7,2, 1,50. Digits
 * only, the unit is a resource.
 */
internal fun Double.sheetText(step: Double): String = when {
    step >= 1.0 -> NumberFormat.INTEGER
    step >= 0.1 -> NumberFormat.DECIMAL_1
    else        -> NumberFormat.DECIMAL_2
}.format(this)

/** The amount on a "+" chip: 1, 0,5. */
internal fun stepChipText(step: Double): String = step.sheetText(if (step % 1.0 == 0.0) 1.0 else 0.1)

// ----- BG

@Composable
internal fun BgSheetBody(
    bgInfo: BgInfoData?,
    timeAgoText: String,
    sensorName: String,
    state: BgSheetState,
    commandsAllowed: Boolean,
    onSave: (Double) -> Unit,
    onCalibrate: (Double) -> Unit,
    onHistory: () -> Unit
) {
    val color = bgInfo?.bgRange?.toColor() ?: MaterialTheme.colorScheme.outline
    var value by remember(state.units, state.step) { mutableDoubleStateOf(state.startValue) }
    val unit = stringResource(if (state.units == GlucoseUnit.MGDL) CoreUiStrings.mgdl else CoreUiStrings.mmol)
    TileSheetBody(
        icon = bgInfo?.trendArrow?.directionToIcon() ?: ElementType.BG_CHECK.icon(),
        iconColor = color,
        title = stringResource(UiStrings.sheet_bg_title),
        status = listOf(sensorName, timeAgoText).filter { it.isNotEmpty() }.joinToString(stringResource(UiStrings.sheet_separator))
    ) {
        SheetCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                Text(text = bgInfo?.bgText ?: "---", style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), color = color)
                SheetTitle(
                    title = listOfNotNull(unit, bgInfo?.trendDescription).joinToString(stringResource(UiStrings.sheet_separator)),
                    subtitle = bgInfo?.let { stringResource(UiStrings.bg_tile_deltas, it.deltaText ?: "-", it.shortAvgDeltaText ?: "-", it.longAvgDeltaText ?: "-") }.orEmpty(),
                    titleColor = color
                )
            }
            SheetSparkline(state.lastHourMgdl, color)
            SheetCaption(state.inRangePercent?.let { stringResource(UiStrings.sheet_bg_last_hour, it) } ?: stringResource(UiStrings.activity_last_hour))
        }
        SheetCard {
            SheetTitle(stringResource(UiStrings.sheet_bg_meter), stringResource(UiStrings.sheet_bg_meter_sub))
            SheetStepper(
                value = value.sheetText(state.step), unit = unit, enabled = commandsAllowed,
                onMinus = { value = (value - state.step).coerceAtLeast(state.step).roundTo(state.step) },
                onPlus = { value = (value + state.step).roundTo(state.step) }
            )
            SheetButtons {
                Button(onClick = { onSave(value) }, enabled = commandsAllowed, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(UiStrings.sheet_save)) }
                if (state.canCalibrate)
                    OutlinedButton(onClick = { onCalibrate(value) }, enabled = commandsAllowed, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(CoreUiStrings.calibration)) }
            }
        }
        SheetLink(stringResource(UiStrings.sheet_bg_history), onHistory)
    }
}

// ----- Target

@Composable
@Suppress("UNUSED_PARAMETER") // autoISF build: onCustom is now the same link as onAll
internal fun TargetSheetBody(
    state: TargetSheetState, commandsAllowed: Boolean, onStart: (String) -> Unit, onCancel: () -> Unit, onCustom: () -> Unit, onAll: () -> Unit,
    /** autoISF build: the exercise mode, which works only together with a high target. Null where the algorithm has none. */
    activity: ExerciseModeUiState? = null,
    onToggleActivity: () -> Unit = {}
) {
    TileSheetBody(
        icon = IcTarget,
        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(UiStrings.target_tile),
        status = if (state.profileTargetText.isNotEmpty()) stringResource(UiStrings.sheet_target_now, state.profileTargetText) else ""
    ) {
        if (state.runningText.isNotEmpty())
            SheetCard(MaterialTheme.colorScheme.primaryContainer) {
                SheetTitleRow(stringResource(UiStrings.sheet_target_running), state.runningText) {
                    Button(onClick = onCancel, enabled = commandsAllowed) { Text(stringResource(CoreUiStrings.cancel)) }
                }
            }
        SheetCard {
            SheetTitle(stringResource(UiStrings.sheet_target_temp), stringResource(UiStrings.sheet_target_temp_sub))
            // Two cards in a row: the first three presets. autoISF build (Ф11 of the UI review): "Custom" and
            // "All temp targets" opened the same screen, so they are one link at the end.
            val cards: List<Triple<String, String, () -> Unit>> = state.presets.take(PRESET_CARDS).map { Triple(it.name, it.text, { onStart(it.id) }) }
            val running = state.presets.take(PRESET_CARDS).indexOfFirst { it.running }
            cards.chunked(2).forEachIndexed { row, pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = Modifier.fillMaxWidth()) {
                    pair.forEachIndexed { col, (name, text, action) ->
                        val selected = row * 2 + col == running
                        OutlinedButton(onClick = action, enabled = commandsAllowed, shape = PRESET_SHAPE, contentPadding = PRESET_PADDING, modifier = Modifier.weight(1f)) {
                            SheetTitle(
                                name, text, Modifier.fillMaxWidth(),
                                titleColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (pair.size == 1) Row(Modifier.weight(1f)) {}
                }
            }
        }
        if (state.profileTargetText.isNotEmpty())
            SheetCard {
                SheetValue(stringResource(UiStrings.sheet_target_profile_now), state.profileTargetText)
                if (state.nextChangeTime != null && state.nextChangeText != null)
                    SheetValue(stringResource(UiStrings.sheet_target_from, state.nextChangeTime), state.nextChangeText)
            }
        if (activity != null && activity.visible) ActivityCard(activity, commandsAllowed, onToggleActivity)
        SheetLink(stringResource(UiStrings.sheet_target_own_and_all), onAll)
    }
}

/**
 * autoISF build: the exercise mode in the sheet of the target. It was a tile of its own, though it does nothing without a
 * high target. The switch, what it does to basal and ISF, and the steps and heart rate of the last hour when a watch
 * sends them. The activity target itself is one of the presets above.
 */
@Composable
private fun ActivityCard(activity: ExerciseModeUiState, commandsAllowed: Boolean, onToggle: () -> Unit) {
    SheetCard {
        SheetSwitch(stringResource(UiStrings.exercise_mode), stringResource(UiStrings.activity_mode_summary), activity.enabled, commandsAllowed) { onToggle() }
        val effect = when {
            !activity.enabled                                                       -> stringResource(UiStrings.activity_effect_off)
            activity.basalPercent != null && activity.effectTargetText.isNotEmpty() ->
                stringResource(UiStrings.activity_effect, activity.effectTargetText, activity.basalPercent, activity.isfFactorText)

            else                                                                    -> ""
        }
        SheetCaption(effect, MaterialTheme.colorScheme.onSurface)
        val lastHour = listOfNotNull(activity.steps?.let { stringResource(UiStrings.activity_steps, it) }, activity.heartRate?.let { stringResource(UiStrings.activity_heart_rate, it) })
        if (lastHour.isNotEmpty()) SheetValue(stringResource(UiStrings.activity_last_hour), lastHour.joinToString(", "))
    }
}

private const val PRESET_CARDS = 3

/** The card of a preset. Less than the padding of a button, so its name has room on a narrow screen. */
private val PRESET_PADDING = PaddingValues(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)

/** Not the round ends of a button: on a card of four lines they cut the first letters of the name and of the time. */
private val PRESET_SHAPE = RoundedCornerShape(AapsSpacing.extraLarge)

// ----- Bolus

/**
 * autoISF build (Ф19, Ф2, Ф7, Ф4 of the UI review): one "Give" button. The advice of the loop no longer gives its dose
 * at once: "Use" puts it into the amount, and the dose is given with the same button as a dose typed by hand (the user
 * chose this extra tap on 2026-12-20). Record only is a segment over the button, not a chip that looks like another
 * amount. The advice of the model is a line, as in the Insulin dialog. The highest amount is shown, and a link opens
 * the full Insulin dialog.
 */
@Composable
internal fun BolusSheetBody(
    advice: BolusRecommendation,
    state: BolusSheetState,
    commandsAllowed: Boolean,
    onGive: (Double, Boolean) -> Unit,
    onCalculator: () -> Unit,
    onFullDialog: () -> Unit = {}
) {
    var amount by remember(state.step) { mutableDoubleStateOf(0.0) }
    var recordOnly by remember { mutableStateOf(false) }
    val warning = AapsTheme.generalColors.statusWarning
    val units = stringResource(UiStrings.sheet_units)
    TileSheetBody(
        icon = ElementType.INSULIN.icon(),
        iconColor = ElementType.INSULIN.color(),
        title = stringResource(UiStrings.bolus_card),
        status = if (state.lastBolusText.isNotEmpty()) stringResource(UiStrings.sheet_last, state.lastBolusText) else ""
    ) {
        // The advice of the loop. Only open loop (or a loop without SMB) gets "Use": in closed loop the loop gives
        // the insulin itself, and a manual bolus on top would be given twice.
        val suggest = advice.kind == BolusRecommendationKind.SUGGEST
        SheetCard(if (suggest) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
            val (title, note) = when (advice.kind) {
                BolusRecommendationKind.SUGGEST       -> stringResource(UiStrings.sheet_advice, stringResource(InterfacesStrings.format_insulin_units, advice.dose)) to ""
                BolusRecommendationKind.LOOP_GIVES    ->
                    stringResource(UiStrings.sheet_advice, stringResource(InterfacesStrings.format_insulin_units, advice.insulinNeeded)) to stringResource(UiStrings.sheet_advice_loop)
                BolusRecommendationKind.NONE          -> stringResource(UiStrings.bolus_rec_card_none) to stringResource(UiStrings.bolus_rec_card_in_range)
                BolusRecommendationKind.CARBS         -> stringResource(UiStrings.bolus_rec_card_carbs) to stringResource(InterfacesStrings.format_carbs, advice.carbs)
                BolusRecommendationKind.LOW_NOW       -> stringResource(UiStrings.bolus_rec_card_no_bolus) to stringResource(UiStrings.bolus_rec_card_low_now)
                BolusRecommendationKind.LOW_PREDICTED -> stringResource(UiStrings.bolus_rec_card_no_bolus) to stringResource(UiStrings.bolus_rec_card_low_predicted)
                BolusRecommendationKind.NO_DATA       -> stringResource(UiStrings.bolus_rec_card_no_data) to ""
            }
            if (suggest)
                SheetTitleRow(title, state.reasonText) {
                    FilledTonalButton(onClick = { amount = advice.dose.coerceAtMost(state.maxBolus).roundTo(state.step) }, enabled = commandsAllowed) {
                        Text(stringResource(UiStrings.sheet_use))
                    }
                }
            else SheetTitle(title, state.reasonText, titleColor = if (advice.kind.isWarning()) warning else Color.Unspecified)
            SheetCaption(note, if (advice.kind.isWarning()) warning else MaterialTheme.colorScheme.primary)
            state.modelAdvice?.let { model ->
                val modelWarns = model.kind == ModelAdviceKind.LOW_NOW || model.kind == ModelAdviceKind.LOW_PREDICTED ||
                    model.kind == ModelAdviceKind.TOO_MUCH || model.kind == ModelAdviceKind.FALLING
                SheetCaption(
                    stringResource(UiStrings.sheet_model_line, modelAdviceHeadline(model)),
                    if (modelWarns) warning else null
                )
            }
        }
        SheetCard {
            SheetTitle(stringResource(UiStrings.sheet_other_dose))
            SheetStepper(
                value = amount.sheetText(state.step.coerceAtMost(0.01)),
                unit = units, enabled = commandsAllowed,
                onMinus = { amount = (amount - state.step).coerceAtLeast(0.0).roundTo(state.step) },
                onPlus = { amount = (amount + state.step).coerceAtMost(state.maxBolus).roundTo(state.step) }
            )
            SheetCaption(stringResource(UiStrings.sheet_max, stringResource(InterfacesStrings.format_insulin_units, state.maxBolus)))
            SheetChips(INSULIN_STEPS.map { stringResource(CoreUiStrings.value_with_plus_sign, stepChipText(it)) }, -1, commandsAllowed) { i ->
                amount = (amount + INSULIN_STEPS[i]).coerceAtMost(state.maxBolus).roundTo(state.step)
            }
            SheetSegments(
                listOf(stringResource(UiStrings.insulin_mode_give), stringResource(UiStrings.insulin_mode_record)),
                if (recordOnly) 1 else 0, commandsAllowed
            ) { recordOnly = it == 1 }
        }
        SheetButtons {
            OutlinedButton(onClick = onCalculator, enabled = commandsAllowed, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(UiStrings.sheet_calculator)) }
            val label = stringResource(if (recordOnly) UiStrings.sheet_record else UiStrings.sheet_give, stringResource(InterfacesStrings.format_insulin_units, amount))
            if (recordOnly)
                OutlinedButton(
                    onClick = { onGive(amount, true) },
                    enabled = commandsAllowed && amount > 0.0,
                    border = BorderStroke(2.dp, if (commandsAllowed && amount > 0.0) warning else MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = warning),
                    modifier = Modifier.weight(1f)
                ) { ButtonLabel(label) }
            else
                Button(onClick = { onGive(amount, false) }, enabled = commandsAllowed && amount > 0.0, modifier = Modifier.weight(1f)) { ButtonLabel(label) }
        }
        SheetLink(stringResource(UiStrings.sheet_full_dialog), onFullDialog)
    }
}

// ----- Carbs

/**
 * autoISF build (П7, Ф2, Ф7 of the UI review): the temp target is one chip of None / Hypo / Eating soon / Activity, the same
 * three targets as the Carbs dialog (there they are three switches that turn each other off). Only one or none is
 * set. The highest amount is shown, and the meal calculator of the Carbs dialog is one tap away.
 */
@Composable
internal fun CarbsSheetBody(
    state: CarbsSheetState,
    commandsAllowed: Boolean,
    onEnter: (Int, Int, TT.Reason?) -> Unit,
    onCalculator: () -> Unit,
    onMealCalculator: () -> Unit = {}
) {
    var grams by remember(state.maxCarbs) { mutableIntStateOf(0) }
    var offset by remember { mutableIntStateOf(0) }
    var target by remember { mutableIntStateOf(0) }
    val carbsColor = ElementType.CARBS.color()
    TileSheetBody(
        icon = ElementType.CARBS.icon(),
        iconColor = carbsColor,
        title = stringResource(InterfacesStrings.carbs),
        status = if (state.cobText.isNotEmpty()) stringResource(UiStrings.sheet_cob, state.cobText) else ""
    ) {
        if (state.cobGrams != null && state.lastMealGrams != null && state.lastMealGrams > 0) {
            SheetCard {
                SheetValue(
                    stringResource(UiStrings.sheet_carbs_absorbing),
                    stringResource(UiStrings.sheet_of, state.cobText, stringResource(InterfacesStrings.format_carbs, state.lastMealGrams))
                )
                SheetBar((state.cobGrams / state.lastMealGrams).toFloat(), carbsColor)
                SheetCaption(stringResource(UiStrings.sheet_carbs_last_meal, state.lastMealText))
            }
        }
        SheetCard {
            SheetTitle(stringResource(UiStrings.sheet_carbs_enter))
            SheetStepper(
                value = grams.toString(), unit = stringResource(UiStrings.sheet_grams), enabled = commandsAllowed,
                onMinus = { grams = (grams - 1).coerceAtLeast(0) },
                onPlus = { grams = (grams + 1).coerceAtMost(state.maxCarbs) }
            )
            SheetCaption(stringResource(UiStrings.sheet_max, stringResource(InterfacesStrings.format_carbs, state.maxCarbs)))
            SheetChips(CARB_STEPS.map { "+$it" }, -1, commandsAllowed) { grams = (grams + CARB_STEPS[it]).coerceAtMost(state.maxCarbs) }
            SheetCaption(stringResource(UiStrings.sheet_when))
            SheetChips(CARB_TIMES.map { offsetText(it) }, CARB_TIMES.indexOf(offset), commandsAllowed) { offset = CARB_TIMES[it] }
        }
        SheetCard {
            SheetTitle(stringResource(UiStrings.sheet_carbs_target))
            // Chips, not segments: four names do not fit in one row of segments in every language
            SheetChips(
                listOf(
                    stringResource(UiStrings.sheet_tt_none), stringResource(UiStrings.sheet_tt_hypo),
                    stringResource(UiStrings.sheet_tt_eating_soon), stringResource(UiStrings.sheet_tt_activity)
                ),
                target, commandsAllowed
            ) { target = it }
            val targetText = when (target) {
                1    -> state.hypoTargetText
                2    -> state.eatingSoonTargetText
                3    -> state.activityTargetText
                else -> ""
            }
            if (targetText.isNotEmpty()) SheetCaption(targetText)
        }
        SheetButtons {
            Button(onClick = { onEnter(grams, offset, CARB_TARGETS[target]) }, enabled = commandsAllowed && grams > 0, modifier = Modifier.weight(1f)) {
                ButtonLabel(stringResource(UiStrings.sheet_carbs_save, stringResource(InterfacesStrings.format_carbs, grams)))
            }
            OutlinedButton(onClick = onCalculator, enabled = commandsAllowed, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(UiStrings.sheet_calculator)) }
        }
        SheetLink(stringResource(UiStrings.sheet_meal_calculator), onMealCalculator)
    }
}

/** The temp target of each segment of the carbs sheet; the first is none */
private val CARB_TARGETS = listOf(null, TT.Reason.HYPOGLYCEMIA, TT.Reason.EATING_SOON, TT.Reason.ACTIVITY)

// ----- IOB

@Composable
internal fun IobSheetBody(state: IobSheetState, onDetails: () -> Unit) {
    val insulinColor = ElementType.INSULIN.color()
    TileSheetBody(
        icon = IcSmb,
        iconColor = AapsTheme.generalColors.iobPrediction,
        title = stringResource(UiStrings.sheet_iob_title),
        status = stringResource(UiStrings.sheet_iob_status, state.totalText)
    ) {
        SheetCard {
            SheetValue(stringResource(UiStrings.sheet_iob_bolus), state.bolusIobText, insulinColor)
            SheetValue(stringResource(UiStrings.sheet_iob_basal), state.basalIobText, AapsTheme.elementColors.tempBasal)
            SheetValue(stringResource(UiStrings.sheet_iob_activity_now), state.activityText)
            if (state.actsUntilText.isNotEmpty()) SheetValue(stringResource(UiStrings.sheet_iob_until), state.actsUntilText)
        }
        if (state.timeline.values.size > 1)
            SheetCard {
                SheetCaption(stringResource(UiStrings.sheet_iob_timeline))
                SheetTimelineChart(state.timeline, insulinColor)
            }
        if (state.lastDoses.isNotEmpty())
            SheetCard {
                SheetCaption(stringResource(UiStrings.sheet_iob_last))
                state.lastDoses.forEach { (dose, ago) -> SheetValue(dose, ago) }
            }
        SheetLink(stringResource(UiStrings.sheet_iob_details), onDetails)
    }
}

// ----- Basal

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BasalSheetBody(icon: ImageVector, state: BasalSheetState, commandsAllowed: Boolean, onStart: (Int, Int) -> Unit, onCancel: () -> Unit, onProfile: () -> Unit) {
    val basalColor = AapsTheme.elementColors.tempBasal
    val running = state.runningProgress != null
    TileSheetBody(
        icon = icon,
        iconColor = basalColor,
        title = stringResource(CoreUiStrings.basal),
        status = if (state.profileBasalText.isNotEmpty()) stringResource(UiStrings.sheet_basal_profile, state.profileBasalText) else ""
    ) {
        // Now: the rate large, the share of the profile, the time left and cancel
        SheetCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                        Text(state.rateText, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = if (running) basalColor else MaterialTheme.colorScheme.onSurface)
                        Text(stringResource(CoreUiStrings.units_insulin_rate), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (state.percentText.isNotEmpty())
                            Surface(color = basalColor.copy(alpha = BADGE_ALPHA), shape = MaterialTheme.shapes.small) {
                                Text(state.percentText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = basalColor, modifier = Modifier.padding(horizontal = AapsSpacing.small))
                            }
                    }
                    SheetCaption(state.detailText)
                    if (state.warningText.isNotEmpty()) SheetCaption(state.warningText, AapsTheme.generalColors.statusWarning)
                }
                if (running) Button(onClick = onCancel, enabled = commandsAllowed) { Text(stringResource(CoreUiStrings.cancel)) }
                else SheetCaption(state.nextChangeText)
            }
            state.runningProgress?.let { SheetBar(it, basalColor) }
        }
        // autoISF build (Ф6 of the UI review): the chart and the last changes are folded to one line with the sums of
        // today, so the sheet no longer takes two screens before the own temp basal. A tap opens them.
        if (state.chart.profile.size > 1 || state.changes.isNotEmpty()) {
            var open by rememberSaveable { mutableStateOf(false) }
            SheetCard {
                // With a big system font the button goes to its own line. In one row it left so little place that the
                // amounts were broken in the middle ("16.8" and "7 U").
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    BasalSum(stringResource(UiStrings.sheet_basal_today), state.todayGivenText, basalColor, Modifier.padding(end = AapsSpacing.medium))
                    BasalSum(stringResource(UiStrings.sheet_basal_today_profile), state.todayProfileText, null, Modifier.padding(end = AapsSpacing.medium))
                    TextButton(onClick = { open = !open }) {
                        Text(stringResource(UiStrings.sheet_basal_chart_and_changes))
                        Icon(
                            imageVector = if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null
                        )
                    }
                }
                if (open) {
                    if (state.chart.profile.size > 1) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                            SheetCaption(stringResource(UiStrings.sheet_basal_chart))
                            Spacer(Modifier.weight(1f))
                            SheetCaption(stringResource(UiStrings.sheet_basal_given), basalColor)
                            SheetCaption(stringResource(UiStrings.sheet_basal_profile_line))
                        }
                        SheetBasalChart(state.chart, basalColor)
                        BasalSum(stringResource(UiStrings.sheet_basal_difference), state.todayDifferenceText, null, Modifier.fillMaxWidth())
                    }
                    if (state.changes.isNotEmpty()) {
                        SheetCaption(stringResource(UiStrings.sheet_basal_changes))
                        state.changes.forEach { (change, duration) -> SheetValue(change, duration) }
                    }
                }
            }
        }
        if (state.canSetTempBasal) OwnTempBasalCard(state, commandsAllowed, onStart)
        SheetLink(stringResource(UiStrings.sheet_basal_profile_link), onProfile)
    }
}

@Composable
private fun BasalSum(label: String, value: String, color: Color?, modifier: Modifier) {
    Column(modifier = modifier) {
        SheetCaption(label)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color ?: MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
    }
}

/** The fill behind the share of the profile. */
private const val BADGE_ALPHA = 0.16f

// ----- Sensor and supplies

@Composable
internal fun SuppliesSheetBody(
    status: StatusUiState,
    onSensor: (() -> Unit)?,
    onCannula: (() -> Unit)?,
    onInsulin: (() -> Unit)?,
    onBattery: (() -> Unit)?,
    onSettings: () -> Unit
) {
    TileSheetBody(
        icon = IcCgmInsert,
        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(UiStrings.sheet_supplies),
        status = ""
    ) {
        status.sensorStatus?.let { SupplyCard(it, IcCgmInsert, onSensor) }
        status.cannulaStatus?.let { SupplyCard(it, IcCannulaChange, onCannula) }
        status.insulinStatus?.let { SupplyCard(it, IcPluginInsulin, onInsulin) }
        status.batteryStatus?.let { SupplyCard(it, IcPumpBattery, onBattery) }
        SheetLink(stringResource(CoreUiStrings.statuslights), onSettings)
    }
}

/** The colour of a value that needs a hand, null for the normal text colour. */
@Composable
private fun alarmColor(level: StatusLevel): Color? =
    level.takeIf { it == StatusLevel.WARNING || it == StatusLevel.CRITICAL }?.let { statusLevelToColor(it) }

/** The age of a supply. While no change is written down it is "-", and then the sheet says so. */
@Composable
private fun ageOrUnknown(age: String): String = if (age.any { it.isDigit() }) age else stringResource(UiStrings.sheet_supply_unknown)

/** One supply: its age (and level), a bar toward the time to change, and "Change". What is due is in the warning colour. */
@Composable
private fun SupplyCard(item: StatusItem, icon: ImageVector, onChange: (() -> Unit)?) {
    val due = item.ageStatus == StatusLevel.WARNING || item.ageStatus == StatusLevel.CRITICAL ||
        item.levelStatus == StatusLevel.WARNING || item.levelStatus == StatusLevel.CRITICAL
    val worst = if (item.ageStatus.ordinal >= item.levelStatus.ordinal) item.ageStatus else item.levelStatus
    val color = if (due) statusLevelToColor(worst) else AapsTheme.generalColors.bgInRange
    val parts = listOfNotNull(item.age.takeIf { age -> age.any { it.isDigit() } }, item.level).ifEmpty { listOf(stringResource(UiStrings.sheet_supply_unknown)) }
    val detail = parts.joinToString(stringResource(UiStrings.sheet_separator))
    SheetCard {
        SheetTitleRow(
            title = item.label,
            subtitle = if (due) stringResource(UiStrings.sheet_time_to_change, detail) else detail,
            subtitleColor = if (due) color else null
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = if (due) color else MaterialTheme.colorScheme.onSurfaceVariant)
            if (onChange != null) {
                if (due) Button(onClick = onChange) { Text(stringResource(UiStrings.sheet_change)) }
                else OutlinedButton(onClick = onChange) { Text(stringResource(UiStrings.sheet_change)) }
            }
        }
        val fraction = item.agePercent.takeIf { it >= 0f } ?: item.levelPercent.takeIf { it >= 0f }
        if (fraction != null) SheetBar(fraction, color)
    }
}

// ----- Profile

@Composable
internal fun ProfileSheetBody(state: ProfileSheetState, commandsAllowed: Boolean, onSwitch: (String, Int, Int) -> Unit, onView: () -> Unit) {
    var name by remember(state.names) { mutableStateOf(state.activeName) }
    // autoISF build (Ф16 of the UI review): a running percentage that is not one of the chips (70 %) gets a chip of
    // its own and is the one picked, so the sheet no longer shows 100 % while 70 % runs.
    val percents = remember(state.percentage) { (PROFILE_PERCENT + state.percentage).distinct().sorted() }
    var percent by remember(state.names, state.percentage) { mutableIntStateOf(percents.indexOf(state.percentage)) }
    var minutes by remember { mutableIntStateOf(0) }
    TileSheetBody(
        icon = ElementType.PROFILE_MANAGEMENT.icon(),
        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(CoreUiStrings.profile),
        status = if (state.isActive) listOf(state.activeName, state.activeText).filter { it.isNotEmpty() }.joinToString(stringResource(UiStrings.sheet_separator))
        else stringResource(UiStrings.sheet_profile_none)
    ) {
        SheetCard {
            SheetTitle(stringResource(UiStrings.sheet_profile_switch_to))
            state.names.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = item == name, onClick = { name = item }, enabled = commandsAllowed)
                    Text(text = item, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (item == state.activeName) SheetCaption(stringResource(UiStrings.sheet_profile_active))
                }
            }
        }
        SheetCard {
            SheetTitle(stringResource(UiStrings.sheet_profile_percent), stringResource(UiStrings.sheet_profile_percent_sub))
            val now = stringResource(UiStrings.sheet_now)
            SheetChips(
                percents.map { p -> stringResource(UiStrings.sheet_percent, p).let { if (state.isActive && p == state.percentage) stringResource(UiStrings.sheet_two_parts, it, now) else it } },
                percent, commandsAllowed
            ) { percent = it }
            SheetChips(PROFILE_MINUTES.map { durationText(it) }, minutes, commandsAllowed) { minutes = it }
        }
        SheetButtons {
            Button(
                onClick = { onSwitch(name, percents[percent], PROFILE_MINUTES[minutes]) },
                enabled = commandsAllowed && name.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) { ButtonLabel(stringResource(UiStrings.sheet_switch)) }
            OutlinedButton(onClick = onView, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(UiStrings.sheet_profile_view)) }
        }
    }
}

// ----- Pump

@Composable
internal fun PumpSheetBody(
    pumpName: String,
    pumpIcon: ImageVector?,
    status: StatusUiState,
    state: PumpSheetState,
    commandsAllowed: Boolean,
    onRefresh: () -> Unit,
    onHistory: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onPumpScreen: (() -> Unit)?
) {
    val insulinColor = ElementType.INSULIN.color()
    TileSheetBody(
        icon = pumpIcon ?: ElementType.PUMP.icon(),
        iconColor = ElementType.PUMP.color(),
        title = pumpName.ifEmpty { stringResource(CoreUiStrings.pump) },
        status = state.connectionText
    ) {
        SheetCard {
            status.insulinStatus?.level?.let { level ->
                SheetValue(stringResource(UiStrings.sheet_pump_reservoir), level, status.insulinStatus.levelStatus.takeIf { it != StatusLevel.UNSPECIFIED && it != StatusLevel.NORMAL }?.let { statusLevelToColor(it) })
                status.insulinStatus.levelPercent.takeIf { it >= 0f }?.let { SheetBar(1f - it, insulinColor) }
            }
            status.batteryStatus?.let { battery -> SheetValue(stringResource(UiStrings.sheet_pump_battery), battery.level ?: ageOrUnknown(battery.age)) }
            // autoISF build: the pump tile on the home screen has no place for these two ages
            status.cannulaStatus?.let { SheetValue(it.label, ageOrUnknown(it.age), alarmColor(it.ageStatus)) }
            status.insulinStatus?.let { SheetValue(it.label, ageOrUnknown(it.age), alarmColor(it.ageStatus)) }
            if (state.basalText.isNotEmpty()) SheetValue(stringResource(UiStrings.sheet_pump_basal), state.basalText)
            if (state.lastBolusText.isNotEmpty()) SheetValue(stringResource(UiStrings.sheet_pump_last_bolus), state.lastBolusText)
        }
        SheetButtons {
            if (state.canRefresh) OutlinedButton(onClick = onRefresh, enabled = commandsAllowed, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(UiStrings.sheet_pump_refresh)) }
            OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(UiStrings.sheet_pump_history)) }
        }
        if (state.disconnected != null)
            InEffectCard(RM.Mode.DISCONNECTED_PUMP, state.disconnected, canResume = true, commandsAllowed = commandsAllowed, onResume = onReconnect)
        else if (state.canDisconnect)
            // autoISF build (Ф11 of the UI review): the disconnect lives in one place, the card "Temporary" of the
            // Loop sheet, with the time to choose. This row leads there and says so.
            SheetCard {
                SheetTitleRow(stringResource(UiStrings.sheet_pump_disconnect), stringResource(UiStrings.sheet_pump_disconnect_in_loop)) {
                    OutlinedButton(onClick = onDisconnect, enabled = commandsAllowed) { Text(stringResource(UiStrings.sheet_open)) }
                }
            }
        if (onPumpScreen != null) SheetLink(stringResource(UiStrings.sheet_pump_screen), onPumpScreen)
    }
}

