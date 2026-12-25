package app.aaps.ui.compose.profileManagement

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.aaps.core.data.model.EPS
import app.aaps.core.data.model.PS
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.formatMinutesAsDuration
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import kotlinx.coroutines.delay

/**
 * autoISF build: one profile in the list: its name, how much basal it gives in a day, and in words what is with it now.
 * On the running profile also its percentage, its shift and the time left.
 */
@Composable
internal fun ProfileRow(
    profileName: String,
    basalSum: Double,
    isActive: Boolean,
    hasErrors: Boolean,
    pumpIncompatible: Boolean,
    activeProfileSwitch: EPS?,
    nextProfileName: String?,
    formatBasalSum: (Double) -> String,
    modifier: Modifier = Modifier,
    /** The switch in force when it has a duration, for the progress: the EPS has no duration. Null when permanent. */
    temporarySwitch: PS? = null,
    orderButtons: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val dateUtil = LocalDateUtil.current
    var progress by remember { mutableFloatStateOf(0f) }
    var remainingMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isActive, temporarySwitch?.timestamp, temporarySwitch?.duration) {
        if (isActive && temporarySwitch != null) {
            while (true) {
                val elapsed = dateUtil.now() - temporarySwitch.timestamp
                val remaining = temporarySwitch.duration - elapsed
                progress = if (remaining > 0) (elapsed.toFloat() / temporarySwitch.duration.toFloat()).coerceIn(0f, 1f) else 1f
                remainingMs = remaining.coerceAtLeast(0L)
                delay(30_000L)
            }
        } else {
            progress = 0f
            remainingMs = 0L
        }
    }

    // A profile the pump cannot run is still valid and syncs, so that is a hint and not an error
    val state = when {
        hasErrors        -> stringResource(CoreUiStrings.invalid)
        pumpIncompatible -> stringResource(CoreUiStrings.profile_pump_incompatible_label)
        isActive         -> activeProfileSwitch?.changes(remainingMs)
        else             -> null
    }
    val next = if (isActive && temporarySwitch != null && nextProfileName != null) stringResource(UiStrings.profile_row_then, nextProfileName) else null
    ListRow(
        title = profileName,
        modifier = modifier,
        icon = when {
            hasErrors || pumpIncompatible -> Icons.Default.Warning
            isActive                      -> Icons.Default.CheckCircle
            else                          -> ElementType.PROFILE_MANAGEMENT.icon()
        },
        iconTint = when {
            hasErrors -> MaterialTheme.colorScheme.error
            isActive  -> MaterialTheme.colorScheme.onSurface
            else      -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        text = listOfNotNull(stringResource(UiStrings.profile_row_basal, formatBasalSum(basalSum)), state?.takeIf { it.isNotEmpty() }, next).joinToString(", "),
        textColor = if (hasErrors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        value = if (isActive) stringResource(UiStrings.row_in_use) else null,
        trailing = orderButtons,
        below = if (isActive && temporarySwitch != null && progress < 1f) {
            { RowProgress(progress) }
        } else null,
        onLongClick = onLongClick,
        onLongClickLabel = stringResource(CoreUiStrings.reorder),
        onClick = onClick
    )
}

/** "110% +2 h · 2 h 40 min" */
@Composable
private fun EPS.changes(remainingMs: Long): String {
    val timeshiftHours = T.msecs(originalTimeshift).hours().toInt()
    val timeshift = stringResource(
        CoreUiStrings.value_with_unit,
        if (timeshiftHours > 0) "+$timeshiftHours" else "$timeshiftHours",
        stringResource(InterfacesStrings.shorthour)
    )
    val percentage = stringResource(CoreUiStrings.units_format_percent, originalPercentage)
    val changes = when {
        originalPercentage != 100 && timeshiftHours != 0 -> stringResource(CoreUiStrings.value_with_unit, percentage, timeshift)
        originalPercentage != 100                        -> percentage
        timeshiftHours != 0                              -> timeshift
        else                                             -> ""
    }
    // Whole minutes, rounded down like the Overview chip, so both show the same number
    val remainingText = if (remainingMs > 0L) formatMinutesAsDuration(T.msecs(remainingMs).mins().toInt()) else null
    return when {
        remainingText != null && changes.isNotEmpty() -> stringResource(CoreUiStrings.value_with_remaining_time, changes, remainingText)
        remainingText != null                         -> remainingText
        else                                          -> changes
    }
}

/** How much of the time is over */
@Composable
internal fun RowProgress(progress: Float) {
    LinearProgressIndicator(
        progress = { progress },
        color = MaterialTheme.colorScheme.onSurface,
        trackColor = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AapsSpacing.medium)
            .height(AapsSpacing.small)
    )
}
