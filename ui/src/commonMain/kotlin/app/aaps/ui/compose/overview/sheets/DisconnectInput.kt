package app.aaps.ui.compose.overview.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.inkSegmentColors
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/*
 * autoISF build: the line "Disconnect the pump" (or "Extend the disconnect") of the card "Temporary" with a field for the
 * time (approved design, variant C). The user types a time in minutes or hours, or takes a quick chip that fills the field.
 * The button says what it will do and the line under the field says when it ends. The start still asks for the PIN and
 * the confirmation as before (see TileSheetHost).
 */

/** The quick choices in minutes */
internal val DISCONNECT_CHIPS = listOf(15, 30, 60, 120, 180)

/** The longest time of a disconnect the field takes */
internal const val DISCONNECT_MAX_MINUTES = 24 * 60

private const val MAX_TYPED_LENGTH = 4
private const val CHIPS_NORMAL = 5
private const val CHIPS_BIG_FONT = 3
private const val BIG_FONT_SCALE = 1.15f
private val ICON_LINE = 20.dp
private val ICON_BUTTON = 20.dp

/** What the user typed, in minutes. Null while the field is empty or has no time in it. */
internal fun disconnectMinutes(text: String, hours: Boolean): Int? {
    val value = text.toIntOrNull()?.takeIf { it > 0 } ?: return null
    return value * if (hours) 60 else 1
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DisconnectInput(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    extend: Boolean,
    enabled: Boolean,
    untilText: (Int) -> String,
    onStart: (Int) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf(false) }
    val minutes = disconnectMinutes(text, hours)
    val tooLong = minutes != null && minutes > DISCONNECT_MAX_MINUTES
    val ok = minutes?.takeIf { !tooLong }
    val gap = AapsSpacing.medium - AapsSpacing.extraSmall

    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(ICON_LINE))
            Text(title, style = MaterialTheme.typography.titleSmall)
        }
        val bigFont = LocalDensity.current.fontScale > BIG_FONT_SCALE
        val field = @Composable { modifier: Modifier ->
            OutlinedTextField(
                value = text,
                onValueChange = { new -> if (new.length <= MAX_TYPED_LENGTH && new.all { it.isDigit() }) text = new },
                modifier = modifier,
                enabled = enabled,
                singleLine = true,
                isError = tooLong,
                textStyle = MaterialTheme.typography.titleMedium,
                placeholder = { Text(stringResource(UiStrings.sheet_loop_dis_placeholder)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
        val units = @Composable { modifier: Modifier ->
            SingleChoiceSegmentedButtonRow(modifier = modifier) {
                SegmentedButton(
                    colors = inkSegmentColors(),
                    selected = !hours, onClick = { hours = false }, enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2), icon = {}
                ) { Text(stringResource(UiStrings.sheet_loop_dis_unit_min), maxLines = 1) }
                SegmentedButton(
                    colors = inkSegmentColors(),
                    selected = hours, onClick = { hours = true }, enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2), icon = {}
                ) { Text(stringResource(UiStrings.sheet_loop_dis_unit_h), maxLines = 1) }
            }
        }
        // With a big font the switch would not fit beside the field: it goes under it, as wide as the card
        if (bigFont) {
            field(Modifier.fillMaxWidth())
            units(Modifier.fillMaxWidth())
        } else
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                field(Modifier.weight(1f))
                units(Modifier.width(112.dp))
            }
        val perRow = if (bigFont) CHIPS_BIG_FONT else CHIPS_NORMAL
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            DISCONNECT_CHIPS.chunked(perRow).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                    line.forEach { chip ->
                        TimeChip(durationText(chip), enabled, Modifier.weight(1f)) {
                            // A chip fills the field in the unit that fits it, so "2 h" shows as 2 in hours
                            val inHours = chip % 60 == 0 && chip >= 60
                            hours = inHours
                            text = (if (inHours) chip / 60 else chip).toString()
                        }
                    }
                    repeat(perRow - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        when {
            tooLong -> SheetCaption(stringResource(UiStrings.sheet_loop_dis_max), MaterialTheme.colorScheme.error)
            ok != null -> SheetCaption(stringResource(if (extend) UiStrings.sheet_loop_dis_ends_extend else UiStrings.sheet_loop_dis_ends, untilText(ok)))
            else -> SheetCaption(stringResource(UiStrings.sheet_loop_dis_hint))
        }
        Button(
            onClick = { ok?.let(onStart) },
            enabled = enabled && ok != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AapsSpacing.extraSmall)
        ) {
            Text(
                when {
                    ok == null -> stringResource(if (extend) UiStrings.sheet_loop_dis_go_extend_empty else UiStrings.sheet_loop_dis_go_empty)
                    extend     -> stringResource(UiStrings.sheet_loop_dis_go_extend, durationText(ok))
                    else       -> stringResource(UiStrings.sheet_loop_dis_go, durationText(ok))
                }
            )
        }
    }
}
