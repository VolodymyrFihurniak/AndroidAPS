package app.aaps.ui.compose.stats

import androidx.collection.LongSparseArray
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import app.aaps.core.data.aps.AverageTDD
import app.aaps.core.data.model.TDD
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import kotlin.math.roundToInt

/**
 * Data class containing TDD (Total Daily Dose) statistics for profile calculations.
 * Used in Tab 1 of ProfileHelperActivity to display insulin usage statistics.
 *
 * @param tdds Historical TDD data indexed by date (LongSparseArray key is timestamp)
 * @param averageTdd Calculated average TDD over a period (weighted and exponential averages)
 * @param todayTdd Today's TDD data (may be incomplete if day is ongoing)
 */
data class TddStatsData(
    val tdds: LongSparseArray<TDD>?,
    val averageTdd: AverageTDD?,
    val todayTdd: TDD?
)

/** Both are insulin, so both are blue: the basal full, the bolus light. */
@Composable
internal fun basalBarColor(): Color = AapsTheme.elementColors.insulin

@Composable
internal fun bolusBarColor(): Color = AapsTheme.elementColors.insulin.copy(alpha = 0.4f)

/**
 * autoISF build: insulin by day. On top the average and of how many days it is, then a row for each day: a bar of basal
 * and bolus, the total, and the parts in words. Today is not over, so it says so and is not in the average.
 *
 * It was a table with five columns of small numbers, in which a day that stands out could not be seen.
 */
@Composable
fun TddStatsCompose(
    tddStatsData: TddStatsData,
    modifier: Modifier = Modifier
) {
    val dateUtil = LocalDateUtil.current
    // Newest first
    val days = tddStatsData.tdds?.let { all -> (0 until all.size()).map { all.valueAt(it) } }.orEmpty().sortedByDescending { it.timestamp }
    val today = tddStatsData.todayTdd
    val highest = (days + listOfNotNull(today)).maxOfOrNull { it.totalAmount } ?: 0.0
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
        tddStatsData.averageTdd?.takeIf { days.isNotEmpty() }?.let { Average(it.data, days.size) }
        today?.let { TddDay(stringResource(UiStrings.tdd_today), it, highest) }
        for (day in days) TddDay(
            name = stringResource(UiStrings.tdd_day, dateUtil.dayNameString(day.timestamp), dateUtil.dateStringShort(day.timestamp)),
            day = day,
            highest = highest
        )
        if (days.isEmpty() && today == null)
            Text(stringResource(UiStrings.stats_no_insulin), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Average(average: TDD, days: Int) {
    Column {
        Text(
            text = stringResource(UiStrings.stats_insulin_average, stringResource(InterfacesStrings.format_insulin_units, average.totalAmount), days),
            style = MaterialTheme.typography.titleMedium
        )
        Share(stringResource(CoreUiStrings.basal), average.basalAmount, average.totalAmount, basalBarColor())
        Share(stringResource(InterfacesStrings.bolus), average.bolusAmount, average.totalAmount, bolusBarColor())
        Text(
            text = stringResource(UiStrings.tdd_carbs, stringResource(InterfacesStrings.format_carbs, average.carbs.roundToInt())),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Share(name: String, amount: Double, total: Double, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AapsSpacing.small)
            .semantics(mergeDescendants = true) {}
    ) {
        Box(
            Modifier
                .size(AapsSpacing.large)
                .clip(CircleShape)
                .background(color)
        )
        Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            text = stringResource(
                UiStrings.tdd_share,
                stringResource(InterfacesStrings.format_insulin_units, amount),
                if (total > 0) (amount * 100 / total).roundToInt() else 0
            ),
            style = MaterialTheme.typography.titleSmall
        )
    }
}

@Composable
private fun TddDay(name: String, day: TDD, highest: Double) {
    Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(stringResource(InterfacesStrings.format_insulin_units, day.totalAmount), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        }
        if (highest > 0) Row(
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall),
            modifier = Modifier
                .fillMaxWidth((day.totalAmount / highest).toFloat().coerceIn(0f, 1f))
                .padding(vertical = AapsSpacing.small)
                .height(AapsSpacing.large)
                .clip(MaterialTheme.shapes.extraSmall)
        ) {
            if (day.basalAmount > 0) Box(Modifier.weight(day.basalAmount.toFloat()).fillMaxHeight().background(basalBarColor()))
            if (day.bolusAmount > 0) Box(Modifier.weight(day.bolusAmount.toFloat()).fillMaxHeight().background(bolusBarColor()))
        }
        Text(
            text = stringResource(
                UiStrings.tdd_day_parts,
                stringResource(InterfacesStrings.format_insulin_units, day.basalAmount),
                stringResource(InterfacesStrings.format_insulin_units, day.bolusAmount),
                stringResource(InterfacesStrings.format_carbs, day.carbs.roundToInt())
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
