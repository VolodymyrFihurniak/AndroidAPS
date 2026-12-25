package app.aaps.core.ui.compose.preference

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.SliderWithButtons
import app.aaps.core.ui.compose.dialogs.ValueInputDialog
import app.aaps.core.ui.compose.formatSliderDisplayValue
import app.aaps.core.ui.compose.stringResource

private const val MAX_SLIDER_STEPS = 200.0

/**
 * Preference-row variant of [SliderWithButtons]. Forwards to [SliderWithButtons] when the
 * value range has at most [MAX_SLIDER_STEPS] discrete steps; otherwise renders a single
 * tap-to-edit value row that opens [ValueInputDialog]. Preferences are rarely touched, so
 * above the threshold the slider's drag affordance offers no precision benefit and the
 * step-size +/- buttons would only nudge by a tiny fraction of the range — typing is the
 * only sensible input.
 *
 * autoISF build: the lowest and the highest value stand under the value, so the limits are known without trying.
 */
@Composable
fun PreferenceSliderWithButtons(
    value: Double,
    onValueChange: (Double) -> Unit,
    valueRange: ClosedFloatingPointRange<Double>,
    step: Double = 0.1,
    showValue: Boolean = false,
    valueFormatRef: TextRef? = null,
    formatAsInt: Boolean = false,
    valueFormat: NumberFormat = NumberFormat.DECIMAL_1,
    unitLabel: TextRef? = null,
    asDuration: Boolean = false,
    dialogLabel: String? = null,
    dialogSummary: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tooManySteps = (valueRange.endInclusive - valueRange.start) / step > MAX_SLIDER_STEPS
    val lowest = formatSliderDisplayValue(valueRange.start, unitLabel, valueFormatRef, formatAsInt, valueFormat, asDuration)
    val highest = formatSliderDisplayValue(valueRange.endInclusive, unitLabel, valueFormatRef, formatAsInt, valueFormat, asDuration)
    if (!tooManySteps) Column(modifier = modifier) {
        SliderWithButtons(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            step = step,
            showValue = showValue,
            valueFormatRef = valueFormatRef,
            formatAsInt = formatAsInt,
            valueFormat = valueFormat,
            unitLabel = unitLabel,
            asDuration = asDuration,
            dialogLabel = dialogLabel,
            dialogSummary = dialogSummary,
            enabled = enabled,
            // Save once when the finger is lifted. On a client every save is sent to the master,
            // and a pause in the middle of a drag must not start that.
            commitOnRelease = true
        )
        Limits(lowest, highest)
    }
    if (!tooManySteps) return

    var showDialog by remember { mutableStateOf(false) }

    val displayText = if (showValue) formatSliderDisplayValue(
        value = value,
        unitLabel = unitLabel,
        valueFormatRef = valueFormatRef,
        formatAsInt = formatAsInt,
        valueFormat = valueFormat,
        asDuration = asDuration
    ) else ""

    // The row holds only the value; the setting's name is a separate text above it. Without this a
    // screen reader said "3 U, double-tap to activate" with nothing saying which setting it was.
    val labelledValueText = dialogLabel?.let { stringResource(InterfacesStrings.confirmation_line, it, displayText) }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (enabled) Modifier.clickable(role = Role.Button) { showDialog = true } else Modifier)
                .then(if (labelledValueText != null) Modifier.semantics { contentDescription = labelledValueText } else Modifier)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            if (showValue) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Limits(lowest, highest)
    }

    if (showDialog && enabled) {
        ValueInputDialog(
            currentValue = value,
            valueRange = valueRange,
            step = step,
            label = dialogLabel,
            summary = dialogSummary,
            unitLabel = unitLabel,
            asDuration = asDuration,
            valueFormat = valueFormat,
            onValueConfirm = onValueChange,
            onDismiss = { showDialog = false }
        )
    }
}

/** autoISF build: "0.1 U to 25 U", on the right under the value */
@Composable
private fun Limits(lowest: String, highest: String) {
    Text(
        text = stringResource(CoreUiStrings.value_from_to, lowest, highest),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth()
    )
}
