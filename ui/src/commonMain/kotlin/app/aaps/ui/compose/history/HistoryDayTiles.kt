package app.aaps.ui.compose.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsCard
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.WrapRows
import app.aaps.ui.compose.components.labelRef
import kotlin.math.roundToInt

/**
 * autoISF build: the shown day in three numbers - time in range (3.9 to 10 mmol/l), mean glucose and insulin.
 *
 * @param summary `null` while the day is counted
 */
@Composable
internal fun HistoryDayTiles(summary: HistoryDaySummary?, modifier: Modifier = Modifier) {
    val profileUtil = LocalProfileUtil.current
    val loading = stringResource(UiStrings.history_loading_value)
    val none = stringResource(UiStrings.history_no_value)
    val glucose = summary?.glucose?.takeIf { it.readingCount > 0 }

    val inRange = when {
        summary == null -> loading
        glucose == null -> none
        else            -> stringResource(UiStrings.stats_percent_whole, glucose.tir.inRange.roundToInt())
    }
    val mean = when {
        summary == null -> loading
        glucose == null -> none
        else            -> profileUtil.fromMgdlToStringInUnits(glucose.averageMgdl)
    }
    val insulin = when {
        summary == null         -> loading
        summary.insulin == null -> none
        else                    -> stringResource(InterfacesStrings.format_insulin_units, summary.insulin)
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        WrapRows(modifier = Modifier.fillMaxWidth(), rowGap = AapsSpacing.small) {
            Tile(
                name = stringResource(UiStrings.stats_band_in_range),
                value = inRange,
                color = if (glucose != null) AapsTheme.generalColors.bgInRange else MaterialTheme.colorScheme.onSurface
            )
            Tile(name = stringResource(UiStrings.stats_mean_glucose, stringResource(profileUtil.units.labelRef)), value = mean)
            Tile(name = stringResource(CoreUiStrings.insulin_label), value = insulin)
        }
        // Readings for only a part of the day must not look like a full day
        if (summary != null && glucose != null && glucose.availableDays * HOURS_IN_DAY < summary.hours * ENOUGH_DATA) {
            Text(
                text = stringResource(UiStrings.history_coverage, (glucose.availableDays * HOURS_IN_DAY).roundToInt(), summary.hours),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Tile(name: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    AapsCard {
        Column(
            modifier = Modifier
                .padding(AapsSpacing.large)
                .semantics(mergeDescendants = true) {}
        ) {
            Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, color = color)
        }
    }
}

private const val HOURS_IN_DAY = 24
private const val ENOUGH_DATA = 0.7
