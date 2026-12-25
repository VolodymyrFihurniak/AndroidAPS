package app.aaps.core.ui.compose.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.aaps.core.data.ui.ConfirmationLine
import app.aaps.core.data.ui.ConfirmationRole
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.stringResource
import kotlin.math.max

/**
 * autoISF build: what a confirmation is about, read from its lines. Kept apart from the drawing, so it can be tested.
 *
 * The [amount] is only ever the one the producer of the lines put there (see [ConfirmationLine.amount]): the dose after
 * the limits and the rounding to the pump, made from the same number as the text of the line. It is never worked out
 * here, and never taken from what the user typed.
 */
data class ConfirmationSummary(
    val kind: Kind,
    /** The value the dialog shows large and the button names. Null when the lines carry none. */
    val amount: String?,
    /** The line [amount] is from. It is not repeated in the list when it says nothing more than the amount. */
    val main: ConfirmationLine?,
    /** What was limited or is only written down: shown right under the amount */
    val warnings: List<ConfirmationLine>,
    val others: List<ConfirmationLine>
) {

    enum class Kind {

        /** The pump gives insulin when the button is pressed */
        GIVE_INSULIN,

        /** Insulin from a pen: only written down */
        RECORD_INSULIN,
        RECORD_CARBS,

        /** Something else with a value: a temp basal */
        START,

        /** No value: the lines are all there is */
        OTHER
    }
}

fun confirmationSummaryOf(allLines: List<ConfirmationLine>): ConfirmationSummary {
    // Some producers put an empty line between groups
    val lines = allLines.filter { it.text.isNotBlank() }
    fun first(role: ConfirmationRole) = lines.firstOrNull { it.role == role && !it.amount.isNullOrBlank() }
    // Insulin comes first whatever the order of the lines: it is what cannot be taken back
    val main = first(ConfirmationRole.BOLUS) ?: first(ConfirmationRole.CARBS) ?: first(ConfirmationRole.PRIMARY)
    // A bolus line without a value (an older master): do not name the carbs on the button, the dose would be missed
    val bolusWithoutAmount = lines.any { it.role == ConfirmationRole.BOLUS && it.amount.isNullOrBlank() }
    if (main == null || (bolusWithoutAmount && main.role != ConfirmationRole.BOLUS))
        return ConfirmationSummary(
            ConfirmationSummary.Kind.OTHER, null, null,
            lines.filter { it.role == ConfirmationRole.WARNING }, lines.filter { it.role != ConfirmationRole.WARNING }
        )
    return ConfirmationSummary(
        kind = when {
            main.role == ConfirmationRole.BOLUS && main.recordedOnly -> ConfirmationSummary.Kind.RECORD_INSULIN
            main.role == ConfirmationRole.BOLUS                      -> ConfirmationSummary.Kind.GIVE_INSULIN
            main.role == ConfirmationRole.CARBS                      -> ConfirmationSummary.Kind.RECORD_CARBS
            else                                                     -> ConfirmationSummary.Kind.START
        },
        amount = main.amount,
        main = main,
        warnings = lines.filter { it.role == ConfirmationRole.WARNING },
        // "Bolus: 3.45 U (80 %)" says more than the amount, so it stays
        others = lines.filter { it.role != ConfirmationRole.WARNING && (it !== main || !it.text.trim().endsWith(it.amount.orEmpty())) }
    )
}

/** The question of the dialog. Null: the caller's own title is the question. */
private fun ConfirmationSummary.Kind.question(): TextRef? = when (this) {
    ConfirmationSummary.Kind.GIVE_INSULIN   -> CoreUiStrings.confirm_give_question
    ConfirmationSummary.Kind.RECORD_INSULIN -> CoreUiStrings.confirm_record_question
    ConfirmationSummary.Kind.RECORD_CARBS   -> CoreUiStrings.confirm_carbs_question
    else                                    -> null
}

/** The words of the button: what happens and how much. Never a bare "OK" when there is an amount. */
@Composable
fun ConfirmationSummary.buttonText(): String = when (kind) {
    ConfirmationSummary.Kind.GIVE_INSULIN                                                  -> stringResource(CoreUiStrings.confirm_give, amount.orEmpty())
    ConfirmationSummary.Kind.RECORD_INSULIN, ConfirmationSummary.Kind.RECORD_CARBS -> stringResource(CoreUiStrings.confirm_record, amount.orEmpty())
    ConfirmationSummary.Kind.START                                                         -> stringResource(CoreUiStrings.confirm_start, amount.orEmpty())
    ConfirmationSummary.Kind.OTHER                                                         -> stringResource(CoreUiStrings.confirm)
}

/**
 * autoISF build: the confirmation of an action. The amount stands large in the middle, a limit that changed it right
 * under it, and the button says what it does: "Give 3.45 U", not "OK". The buttons are wide and stand under each other
 * when the texts are long, and the one that acts looks different from Cancel. Before, both were small words in the
 * corner, and the dose was one of several lines in the same size.
 *
 * [title] is the name of the action. For a dose the question ("Give with the pump?") is the title and the name a small line over it.
 */
@Composable
fun ActionConfirmationDialog(
    title: String?,
    lines: List<ConfirmationLine>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    secondMessage: String? = null,
    /** False for insulin that does not go into the body as a dose (filling the cannula): the [title] stays the question */
    askAsDose: Boolean = true
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)) {
        ActionConfirmationContent(title, lines, onConfirm, onDismiss, icon, iconTint, secondMessage, askAsDose)
    }
}

/** The body of [ActionConfirmationDialog], apart from the window so a picture test can draw it. */
@Composable
fun ActionConfirmationContent(
    title: String?,
    lines: List<ConfirmationLine>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    secondMessage: String? = null,
    askAsDose: Boolean = true
) {
    val summary = confirmationSummaryOf(lines)
    val question = if (askAsDose) summary.kind.question()?.let { stringResource(it) } else null
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.large),
            modifier = Modifier.padding(AapsSpacing.xxLarge)
        ) {
            // The texts scroll, the buttons always stay on the screen
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium), modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                    if (icon != null) Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(28.dp))
                    Column {
                        if (question != null && !title.isNullOrBlank())
                            Text(text = title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        (question ?: title)?.let {
                            Text(text = it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                        }
                    }
                }
                summary.amount?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = summary.main?.role?.lineColor(iconTint) ?: MaterialTheme.colorScheme.onSurface
                    )
                }
                summary.warnings.forEach { Warning(it.text) }
                if (summary.others.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                    summary.others.forEach {
                        Text(text = it.text, style = MaterialTheme.typography.bodyLarge, color = it.role.lineColor(iconTint) ?: MaterialTheme.colorScheme.onSurface)
                    }
                }
                secondMessage?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            DialogButtons(confirmText = summary.buttonText(), onConfirm = onConfirm, onDismiss = onDismiss)
        }
    }
}

/** Cancel and the action, as wide as the dialog. Side by side while both texts fit, else under each other. */
@Composable
internal fun DialogButtons(confirmText: String, onConfirm: () -> Unit, onDismiss: () -> Unit, cancelText: String = stringResource(CoreUiStrings.cancel)) {
    Layout(
        content = {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.heightIn(min = BUTTON_HEIGHT)) { Text(cancelText, textAlign = TextAlign.Center) }
            Button(onClick = onConfirm, modifier = Modifier.heightIn(min = BUTTON_HEIGHT)) { Text(confirmText, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
        },
        modifier = Modifier.fillMaxWidth()
    ) { (cancel, confirm), constraints ->
        // Each button gets the width its words need and half of what is left. Fixed shares broke "Скасувати" into two lines.
        val width = constraints.maxWidth
        val gap = AapsSpacing.medium.roundToPx()
        val cancelNeeds = cancel.maxIntrinsicWidth(Constraints.Infinity)
        val left = width - gap - cancelNeeds - confirm.maxIntrinsicWidth(Constraints.Infinity)
        if (left >= 0) {
            val cancelWidth = cancelNeeds + left / 2
            val confirmWidth = width - gap - cancelWidth
            val height = max(cancel.maxIntrinsicHeight(cancelWidth), confirm.maxIntrinsicHeight(confirmWidth))
            val first = cancel.measure(Constraints(cancelWidth, cancelWidth, height))
            val second = confirm.measure(Constraints(confirmWidth, confirmWidth, height))
            layout(width, max(first.height, second.height)) {
                first.placeRelative(0, 0)
                second.placeRelative(cancelWidth + gap, 0)
            }
        } else {
            val first = cancel.measure(Constraints(width, width))
            val second = confirm.measure(Constraints(width, width))
            layout(width, first.height + gap + second.height) {
                first.placeRelative(0, 0)
                second.placeRelative(0, first.height + gap)
            }
        }
    }
}

@Composable
private fun Warning(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(AapsSpacing.medium)
    ) {
        val color = MaterialTheme.colorScheme.onErrorContainer
        Icon(imageVector = Icons.Default.WarningAmber, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(text = text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color)
    }
}

/** The colour of a line. Null for a plain one. */
@Composable
private fun ConfirmationRole.lineColor(primary: Color): Color? = when (this) {
    ConfirmationRole.PRIMARY -> primary
    else                     -> confirmationColor(this)
}

private val BUTTON_HEIGHT = 48.dp
