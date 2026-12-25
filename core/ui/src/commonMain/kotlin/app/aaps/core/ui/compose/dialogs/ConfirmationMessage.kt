package app.aaps.core.ui.compose.dialogs

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.aaps.core.data.ui.ConfirmationLine
import app.aaps.core.data.ui.ConfirmationRole
import app.aaps.core.ui.compose.AapsTheme

/**
 * Render structured [ConfirmationLine]s into a themed [AnnotatedString]: each line's [ConfirmationRole] is
 * mapped to a theme color **here, at render time**, and the whole (already-localized) [ConfirmationLine.text]
 * is tinted with it — the renderer never assembles label/value/unit, so translation stays intact.
 * [primaryColor] colors [ConfirmationRole.PRIMARY] lines (pass the host dialog's element color). Lines are
 * newline-separated.
 */
@Composable
fun List<ConfirmationLine>.toAnnotatedString(primaryColor: Color): AnnotatedString {
    // Theme colors are resolved first: the build lambda below is not Composable
    val colors = ConfirmationRole.entries.associateWith { if (it == ConfirmationRole.PRIMARY) primaryColor else confirmationColor(it) }
    return buildAnnotatedString {
        this@toAnnotatedString.forEachIndexed { index, confirmationLine ->
            if (index > 0) append("\n")
            val tint = colors[confirmationLine.role]
            if (tint == null) append(confirmationLine.text)
            else withStyle(SpanStyle(color = tint)) { append(confirmationLine.text) }
        }
    }
}

/** The theme colour of a line. Null for [ConfirmationRole.NORMAL], and for [ConfirmationRole.PRIMARY], which has the colour of its dialog. */
@Composable
internal fun confirmationColor(role: ConfirmationRole): Color? = when (role) {
    ConfirmationRole.NORMAL, ConfirmationRole.PRIMARY -> null
    ConfirmationRole.BOLUS                            -> AapsTheme.elementColors.insulin
    ConfirmationRole.CARBS                            -> AapsTheme.elementColors.carbs
    ConfirmationRole.COB                              -> AapsTheme.elementColors.cob
    ConfirmationRole.WARNING                          -> MaterialTheme.colorScheme.error
    ConfirmationRole.INFO                             -> AapsTheme.elementColors.tempTarget
    ConfirmationRole.TEMP_TARGET                      -> AapsTheme.generalColors.inProgress
    ConfirmationRole.SCENE                            -> AapsTheme.elementColors.scene
    ConfirmationRole.LOOP_CLOSED                      -> AapsTheme.elementColors.loopClosed
    ConfirmationRole.LOOP_OPEN                        -> AapsTheme.elementColors.loopOpened
    ConfirmationRole.LOOP_LGS                         -> AapsTheme.elementColors.loopLgs
    // Suspend TEXT is yellow everywhere (belt graph, wear status header, confirm lines) so it
    // stays distinguishable from disabled red; only suspend ICONS are red.
    ConfirmationRole.LOOP_SUSPENDED                   -> AapsTheme.elementColors.loopSuspended
    ConfirmationRole.LOOP_DISABLED                    -> AapsTheme.elementColors.loopDisabled
    ConfirmationRole.LOOP_DISCONNECTED                -> AapsTheme.elementColors.loopDisconnected
}
