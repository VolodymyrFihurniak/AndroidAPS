package app.aaps.ui.compose.tempTarget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.TT
import app.aaps.core.data.model.TTPreset
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.core.ui.compose.formatMinutesAsDuration
import app.aaps.core.ui.compose.icons.IcTtActivity
import app.aaps.core.ui.compose.icons.IcTtEatingSoon
import app.aaps.core.ui.compose.icons.IcTtHypo
import app.aaps.core.ui.compose.icons.IcTtManual
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.profileManagement.RowProgress
import kotlinx.coroutines.delay

/**
 * autoISF build: one target in the list: a preset, or the running target when it is not from a preset. The target and how
 * long it lasts are said in the row, for a running one how long is left.
 */
@Composable
fun TempTargetRow(
    preset: TTPreset?,
    activeTT: TT?,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onExpired: () -> Unit = {},
    orderButtons: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val dateUtil = LocalDateUtil.current
    val profileUtil = LocalProfileUtil.current
    val isActive = activeTT != null
    val reason = preset?.reason ?: activeTT?.reason ?: TT.Reason.CUSTOM

    var progress by remember(activeTT?.timestamp, activeTT?.duration) { mutableFloatStateOf(0f) }
    var minutesLeft by remember(activeTT?.timestamp, activeTT?.duration) { mutableIntStateOf(0) }
    LaunchedEffect(activeTT?.timestamp, activeTT?.duration) {
        if (activeTT != null) while (true) {
            val elapsed = dateUtil.now() - activeTT.timestamp
            val remaining = activeTT.duration - elapsed
            if (remaining <= 0) {
                progress = 1f
                onExpired()
                return@LaunchedEffect
            }
            progress = (elapsed.toFloat() / activeTT.duration.toFloat()).coerceIn(0f, 1f)
            minutesLeft = (remaining / 60_000L).toInt()
            delay(30_000L)
        }
    }

    val target = profileUtil.fromMgdlToStringInUnits(activeTT?.lowTarget ?: preset?.targetValue ?: 100.0)
    val durationMs = preset?.duration ?: activeTT?.duration
    // A target without an end has no time to show
    val text = when {
        activeTT != null && !activeTT.hasEnd -> target
        activeTT != null                     -> stringResource(UiStrings.tt_row_left, target, formatMinutesAsDuration(minutesLeft))
        durationMs != null                   -> stringResource(UiStrings.tt_row_for, target, formatMinutesAsDuration((durationMs / 60_000L).toInt()))
        else                                 -> target
    }
    ListRow(
        title = (preset?.displayName ?: preset?.name)?.takeIf { it.isNotEmpty() } ?: stringResource(getTTReasonStringRes(reason)),
        modifier = modifier.semantics { selected = isSelected },
        leading = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                if (orderButtons == null) RadioButton(selected = isSelected, onClick = null)
                Icon(imageVector = getTTReasonIcon(reason), contentDescription = null, modifier = Modifier.size(24.dp), tint = getTTReasonColor(reason))
            }
        },
        text = text,
        value = if (isActive) stringResource(UiStrings.row_in_use) else null,
        trailing = orderButtons,
        below = if (activeTT?.hasEnd == true && progress > 0f) {
            { RowProgress(progress) }
        } else null,
        opensPage = false,
        onLongClick = onLongClick,
        onLongClickLabel = stringResource(CoreUiStrings.reorder),
        onClick = onClick
    )
}

/**
 * Get color for TT reason badge based on reason type
 */
@Composable
private fun getTTReasonColor(reason: TT.Reason): Color {
    val colors = AapsTheme.generalColors
    return when (reason) {
        TT.Reason.EATING_SOON  -> colors.ttEatingSoon
        TT.Reason.ACTIVITY     -> colors.ttActivity
        TT.Reason.HYPOGLYCEMIA -> colors.ttHypoglycemia
        TT.Reason.CUSTOM,
        TT.Reason.AUTOMATION,
        TT.Reason.WEAR         -> colors.ttCustom
    }
}

/**
 * Get string resource ID for TT reason
 */
private fun getTTReasonStringRes(reason: TT.Reason): TextRef {
    return when (reason) {
        TT.Reason.EATING_SOON  -> CoreUiStrings.eatingsoon
        TT.Reason.ACTIVITY     -> CoreUiStrings.activity
        TT.Reason.HYPOGLYCEMIA -> CoreUiStrings.hypo
        TT.Reason.CUSTOM       -> CoreUiStrings.custom
        TT.Reason.AUTOMATION   -> CoreUiStrings.automation
        TT.Reason.WEAR         -> CoreUiStrings.wear
    }
}

/**
 * Get compose ImageVector for TT reason icon
 */
private fun getTTReasonIcon(reason: TT.Reason): ImageVector {
    return when (reason) {
        TT.Reason.EATING_SOON  -> IcTtEatingSoon
        TT.Reason.ACTIVITY     -> IcTtActivity
        TT.Reason.HYPOGLYCEMIA -> IcTtHypo
        TT.Reason.CUSTOM,
        TT.Reason.AUTOMATION,
        TT.Reason.WEAR         -> IcTtManual
    }
}
