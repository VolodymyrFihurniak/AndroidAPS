package app.aaps.ui.compose.overview.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.icons.IcTbrHigh
import app.aaps.core.ui.compose.icons.IcTbrLow
import app.aaps.core.ui.compose.inkSegmentColors
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.warningContainerColor
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.BolusRecommendationInput
import kotlin.math.abs

/*
 * autoISF build: the card "Own temp basal" of the basal sheet. The user types a value (in percent or in U/h) or takes a
 * chip, and the card shows what it comes to: the rate, the difference to the profile and the insulin over the chosen
 * time. On top is an advice from the last run of the algorithm (see BasalAdvice). The advice only fills the field, the
 * start button still asks for the confirmation and the PIN.
 */

/** The quick choices of the percent */
private val PERCENT_CHIPS = listOf(0, 50, 80, 120, 150)

/** The durations of a temp basal in minutes */
internal val TBR_MINUTES = listOf(30, 60, 120, 240)

/** The chip that is chosen at the start: 1 hour */
private const val DEFAULT_MINUTES_INDEX = 1

/** Longest text of the field */
private const val MAX_TYPED_LENGTH = 7

/** The weaker lines of the advice */
private const val SECONDARY_ALPHA = 0.8f

@Composable
internal fun OwnTempBasalCard(state: BasalSheetState, commandsAllowed: Boolean, onStart: (Int, Int) -> Unit) {
    val limits = state.limits
    val profileRate = state.profileRate
    val rateFormat = remember { NumberFormat.withDecimals(2) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val text = field.text
    // A value that the card sets (chip, step, advice, unit switch) puts the caret at the end, like typing would
    fun put(new: String) {
        field = TextFieldValue(new, TextRange(new.length))
    }
    // A pump that takes only an absolute rate starts in U/h
    var asRate by remember { mutableStateOf(!limits.isPercentPump && profileRate > 0.0) }
    var minutesIndex by remember { mutableIntStateOf(DEFAULT_MINUTES_INDEX) }
    val minutes = TBR_MINUTES[minutesIndex]
    val hours = minutes / 60.0

    val input = tbrInputOf(text, asRate, profileRate, limits)
    val ok = input as? TbrInput.Ok
    val facts = state.adviceFacts
    val advice = basalAdviceFor(facts ?: BasalAdviceFacts(), profileRate, limits, minutes)

    fun textOf(percent: Int, rate: Boolean): String = if (rate) rateFormat.format(profileRate * percent / 100.0) else percent.toString()
    // Where the step buttons start from
    fun currentPercent(): Int? = when (input) {
        is TbrInput.Ok      -> input.percent
        is TbrInput.TooHigh -> input.maxPercent
        else                -> null
    }

    SheetCard {
        SheetTitle(stringResource(UiStrings.sheet_basal_own), if (state.loopMayChange) stringResource(UiStrings.sheet_basal_own_sub) else "")
        // autoISF build: the advice is on top, where it is looked for. It names the time it is worked out for, so it changes
        // with the time picked under it.
        if (facts != null) AdviceBox(advice, facts, minutes, commandsAllowed) { put(textOf(advice.percent, asRate)) }
        SheetCaption(stringResource(UiStrings.own_step_duration))
        SheetChips(TBR_MINUTES.map { durationText(it) }, minutesIndex, commandsAllowed) { minutesIndex = it }
        // autoISF build: with a big font on a small screen the switch goes under the caption, beside it "U/h" was cut
        FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.align(Alignment.CenterVertically)) { SheetCaption(stringResource(UiStrings.own_step_value)) }
            UnitSwitch(asRate, commandsAllowed && profileRate > 0.0) { rate ->
                if (rate != asRate) {
                    put(if (ok != null) textOf(ok.percent, rate) else "")
                    asRate = rate
                }
            }
        }
        SheetChips(
            PERCENT_CHIPS.map { stringResource(UiStrings.sheet_percent, it) },
            ok?.percent?.let { PERCENT_CHIPS.indexOf(it) } ?: -1,
            commandsAllowed
        ) { put(textOf(PERCENT_CHIPS[it], asRate)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            OutlinedButton(onClick = { put(textOf(tbrStep(currentPercent(), -1, profileRate, limits), asRate)) }, enabled = commandsAllowed) { Text("−") }
            OutlinedTextField(
                value = field,
                onValueChange = { new -> if (new.text.length <= MAX_TYPED_LENGTH && isTypable(new.text, asRate)) field = new },
                modifier = Modifier.weight(1f),
                enabled = commandsAllowed,
                singleLine = true,
                isError = input is TbrInput.TooHigh || input is TbrInput.Invalid,
                textStyle = MaterialTheme.typography.titleMedium,
                placeholder = { Text("—") },
                suffix = { Text(if (asRate) stringResource(CoreUiStrings.units_insulin_rate) else "%") },
                keyboardOptions = KeyboardOptions(keyboardType = if (asRate) KeyboardType.Decimal else KeyboardType.Number)
            )
            OutlinedButton(onClick = { put(textOf(tbrStep(currentPercent(), 1, profileRate, limits), asRate)) }, enabled = commandsAllowed) { Text("+") }
        }
        InputHelp(input, asRate, hours, minutes, profileRate, limits, facts, advice)
        Button(onClick = { ok?.let { onStart(it.percent, minutes) } }, enabled = commandsAllowed && ok != null, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    ok != null              -> stringResource(UiStrings.sheet_basal_start_rate, ok.percent, durationText(minutes), stringResource(CoreUiStrings.pump_base_basal_rate, ok.rate))
                    input is TbrInput.Empty -> stringResource(UiStrings.own_start_pick)
                    else                    -> stringResource(UiStrings.own_start_fix)
                }
            )
        }
    }
}

/** Digits only in percent, digits and one separator in U/h */
private fun isTypable(value: String, asRate: Boolean): Boolean =
    if (asRate) value.all { it.isDigit() || it == '.' || it == ',' } && value.count { it == '.' || it == ',' } <= 1
    else value.all { it.isDigit() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitSwitch(asRate: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        SegmentedButton(
            colors = inkSegmentColors(),
            selected = !asRate, onClick = { onChange(false) }, enabled = enabled,
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2), icon = {}
        ) { Text("%") }
        SegmentedButton(
            colors = inkSegmentColors(),
            selected = asRate, onClick = { onChange(true) }, enabled = enabled,
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2), icon = {}
        ) {
            // The row asks for the narrowest width of the text, and "U/h" may break at the slash: without its full width the end was cut
            Text(stringResource(CoreUiStrings.units_insulin_rate), maxLines = 1, softWrap = false, modifier = Modifier.width(IntrinsicSize.Max))
        }
    }
}

/** The line under the field: a hint, an error, or what the value comes to, with a note when the pump rounds it and a warning. */
@Composable
private fun InputHelp(
    input: TbrInput,
    asRate: Boolean,
    hours: Double,
    minutes: Int,
    profileRate: Double,
    limits: TbrLimits,
    facts: BasalAdviceFacts?,
    advice: BasalAdvice
) {
    val error = MaterialTheme.colorScheme.error
    when (input) {
        TbrInput.Empty      -> SheetCaption(
            if (limits.isPercentPump) stringResource(UiStrings.own_hint_percent, limits.percentStep)
            else stringResource(UiStrings.own_hint_rate, stringResource(CoreUiStrings.pump_base_basal_rate, limits.absoluteStep))
        )

        TbrInput.Invalid    -> SheetCaption(stringResource(UiStrings.own_err_number), error)
        is TbrInput.TooHigh -> {
            val highest = if (asRate) stringResource(CoreUiStrings.pump_base_basal_rate, profileRate * input.maxPercent / 100.0)
            else stringResource(UiStrings.sheet_percent, input.maxPercent)
            val who = stringResource(if (input.maxIsPump) UiStrings.own_err_max_pump else UiStrings.own_err_max_settings)
            SheetCaption(stringResource(UiStrings.own_err_max, highest, who), error)
        }

        is TbrInput.Ok      -> {
            val rate = stringResource(CoreUiStrings.pump_base_basal_rate, input.rate)
            if (profileRate > 0.0) {
                val delta = input.rate - profileRate
                val effect = when {
                    abs(delta) < MIN_DELTA_RATE -> stringResource(UiStrings.own_effect_same, rate)
                    else                        -> stringResource(
                        if (delta > 0) UiStrings.own_effect_up else UiStrings.own_effect_down,
                        rate,
                        stringResource(CoreUiStrings.pump_base_basal_rate, abs(delta)),
                        stringResource(InterfacesStrings.format_insulin_units, abs(delta * hours)),
                        durationText(minutes)
                    )
                }
                val color = when {
                    abs(delta) < MIN_DELTA_RATE -> null
                    // These colours are fills at 40 % alpha. Text and icons take them whole, like the Loop sheet does.
                    delta > 0                   -> AapsTheme.generalColors.basalIncrease.copy(alpha = 1f)
                    else                        -> AapsTheme.generalColors.basalDecrease.copy(alpha = 1f)
                }
                SheetCaption(effect, color)
            }
            if (input.snapped)
                SheetCaption(
                    if (limits.isPercentPump) stringResource(UiStrings.own_snap_percent, limits.percentStep, input.percent)
                    else stringResource(UiStrings.own_snap_rate, stringResource(CoreUiStrings.pump_base_basal_rate, limits.absoluteStep), rate)
                )
            when (tbrWarningOf(input.percent, hours, profileRate, facts, advice)) {
                TbrWarning.LOW  -> SheetCaption(stringResource(UiStrings.own_warn_low, facts?.lowText.orEmpty()), AapsTheme.generalColors.statusWarning)
                TbrWarning.MORE -> SheetCaption(stringResource(UiStrings.own_warn_more, advice.percent), AapsTheme.generalColors.statusWarning)
                TbrWarning.LESS -> SheetCaption(stringResource(UiStrings.own_warn_less, advice.percent), AapsTheme.generalColors.statusWarning)
                TbrWarning.NONE -> Unit
            }
        }
    }
}

/** A difference below this (U/h) is "same as the profile" */
private const val MIN_DELTA_RATE = 0.005

/** The advice on top of the card. A button puts the percent of the advice into the field. */
@Composable
private fun AdviceBox(advice: BasalAdvice, facts: BasalAdviceFacts, minutes: Int, enabled: Boolean, onUse: () -> Unit) {
    val kind = advice.kind
    val quiet = kind == BasalAdviceKind.KEEP || kind == BasalAdviceKind.NONE
    val warns = kind == BasalAdviceKind.LOW || kind == BasalAdviceKind.HOLD
    val color = when {
        quiet -> Color.Transparent
        warns -> warningContainerColor()
        else  -> MaterialTheme.colorScheme.primaryContainer
    }
    val content = if (quiet || warns) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        color = color,
        contentColor = content,
        shape = MaterialTheme.shapes.medium,
        border = if (quiet) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        // The button has room of its own, so the box needs less padding under it
        Column(
            modifier = Modifier.padding(
                start = AapsSpacing.large, top = AapsSpacing.large, end = AapsSpacing.large,
                bottom = if (advice.hasPercent) AapsSpacing.small else AapsSpacing.large
            ),
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                AdviceIcon(kind)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                    Text(adviceHead(advice, minutes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    adviceDelta(advice)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = SECONDARY_ALPHA)) }
                    Text(adviceWhy(advice, facts), style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = SECONDARY_ALPHA))
                }
            }
            if (advice.hasPercent)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onUse, enabled = enabled) { Text(stringResource(UiStrings.own_adv_use, advice.percent)) }
                }
        }
    }
}

@Composable
private fun AdviceIcon(kind: BasalAdviceKind) {
    val modifier = Modifier.size(24.dp)
    when (kind) {
        BasalAdviceKind.RAISE -> Icon(IcTbrHigh, null, modifier, tint = AapsTheme.generalColors.basalIncrease.copy(alpha = 1f))
        BasalAdviceKind.LOWER -> Icon(IcTbrLow, null, modifier, tint = AapsTheme.generalColors.basalDecrease.copy(alpha = 1f))
        BasalAdviceKind.LOW,
        BasalAdviceKind.HOLD  -> Icon(Icons.Default.Warning, null, modifier, tint = AapsTheme.generalColors.statusWarning)

        BasalAdviceKind.KEEP  -> Icon(Icons.Default.CheckCircle, null, modifier, tint = AapsTheme.generalColors.bgInRange)
        BasalAdviceKind.NONE  -> Icon(Icons.Default.Schedule, null, modifier, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun adviceHead(advice: BasalAdvice, minutes: Int): String = when (advice.kind) {
    BasalAdviceKind.RAISE, BasalAdviceKind.LOWER, BasalAdviceKind.LOW -> stringResource(UiStrings.own_adv_head, advice.percent, durationText(minutes))
    BasalAdviceKind.KEEP                                              -> stringResource(UiStrings.own_adv_keep)
    BasalAdviceKind.HOLD                                              -> stringResource(UiStrings.own_adv_hold)
    BasalAdviceKind.NONE                                              -> stringResource(UiStrings.own_adv_none)
}

@Composable
private fun adviceDelta(advice: BasalAdvice): String? = when (advice.kind) {
    BasalAdviceKind.RAISE                       -> stringResource(
        UiStrings.own_adv_delta_up,
        stringResource(CoreUiStrings.pump_base_basal_rate, abs(advice.deltaRate)),
        stringResource(InterfacesStrings.format_insulin_units, abs(advice.deltaUnits))
    )

    BasalAdviceKind.LOWER, BasalAdviceKind.LOW -> stringResource(
        UiStrings.own_adv_delta_down,
        stringResource(CoreUiStrings.pump_base_basal_rate, abs(advice.deltaRate)),
        stringResource(InterfacesStrings.format_insulin_units, abs(advice.deltaUnits))
    )

    else                                        -> null
}

@Composable
private fun adviceWhy(advice: BasalAdvice, facts: BasalAdviceFacts): String {
    val needed = stringResource(InterfacesStrings.format_insulin_units, abs(facts.neededUnits))
    return when (advice.kind) {
        BasalAdviceKind.RAISE ->
            if (facts.smbUnits > 0.0)
                stringResource(UiStrings.own_adv_why_up_smb, facts.basisText, facts.targetText, needed, stringResource(InterfacesStrings.format_insulin_units, facts.smbUnits), facts.ageText)
            else stringResource(UiStrings.own_adv_why_up, facts.basisText, facts.targetText, needed, facts.ageText)

        BasalAdviceKind.LOWER -> stringResource(UiStrings.own_adv_why_down, facts.basisText, facts.targetText, needed, facts.ageText)
        BasalAdviceKind.LOW   ->
            if (facts.bgBelowLow) stringResource(UiStrings.own_adv_why_low_now, facts.lowText, needed)
            else stringResource(UiStrings.own_adv_why_low, facts.minPredictedText, facts.minPredictedInText, needed)

        BasalAdviceKind.HOLD  -> stringResource(UiStrings.own_adv_why_hold, facts.lowText)
        BasalAdviceKind.KEEP  -> stringResource(UiStrings.own_adv_why_keep, facts.basisText, facts.targetText, facts.ageText)
        BasalAdviceKind.NONE  ->
            if (facts.resultAgeMs > BolusRecommendationInput.MAX_RUN_AGE_MS && facts.ageText.isNotEmpty()) stringResource(UiStrings.own_adv_why_none_old, facts.ageText)
            else stringResource(UiStrings.own_adv_why_none)
    }
}
