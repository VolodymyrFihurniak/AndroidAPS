package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.stringResource

/**
 * autoISF build: the main number of a screen, large, with its name above the row. Above the row a long word
 * is not broken. The field itself says the name to a screen reader, so the name above is hidden from it.
 *
 * @param showName off for a screen whose title already says the name
 */
@Composable
internal fun BigNumberRow(
    labelRef: TextRef,
    value: Double,
    onValueChange: (Double) -> Unit,
    valueRange: ClosedFloatingPointRange<Double>,
    step: Double,
    modifier: Modifier = Modifier,
    unitLabel: TextRef? = null,
    valueFormat: NumberFormat? = null,
    showName: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showName) Text(
            text = stringResource(labelRef),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { hideFromAccessibility() }
        )
        NumberInputRow(
            labelRef = labelRef,
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            step = step,
            unitLabel = unitLabel,
            valueFormat = valueFormat,
            big = true
        )
    }
}
