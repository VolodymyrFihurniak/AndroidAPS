package app.aaps.ui.compose.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsCard
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.core.ui.compose.NoticeCard
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.Choice
import app.aaps.ui.compose.components.ChoiceChips
import app.aaps.ui.compose.components.labelRef
import app.aaps.ui.compose.stats.viewmodels.STATS_PERIOD_DAYS
import app.aaps.ui.compose.stats.viewmodels.StatsDetail
import app.aaps.ui.compose.stats.viewmodels.StatsUiState
import kotlin.math.roundToInt

/**
 * autoISF build: the first page of Statistics. One period for everything on it - time in range, mean
 * glucose, GMI and insulin per day - and links to the detailed pages.
 */
@Composable
internal fun StatsOverview(
    state: StatsUiState,
    onSelectPeriod: (Int) -> Unit,
    onOpen: (StatsDetail) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        ChoiceChips(
            STATS_PERIOD_DAYS.map { days ->
                Choice(
                    text = stringResource(UiStrings.stats_period_days, days),
                    selected = days == state.periodDays,
                    onClick = { onSelectPeriod(days) }
                )
            }
        )
        // A period that is only partly covered by readings must not look like a full one, so it is said before any number
        state.periodGlucose?.takeIf { it.readingCount > 0 && it.availableDays < state.periodDays * ENOUGH_DATA }?.let { data ->
            NoticeCard(
                icon = Icons.Default.Info,
                title = stringResource(UiStrings.stats_coverage, data.availableDays.roundToInt().coerceAtLeast(1), state.periodDays),
                text = stringResource(UiStrings.stats_coverage_detail),
                warning = true
            )
        }
        TimeInRangeCard(state, onOpen, onRetry)
        state.periodGlucose?.takeIf { it.readingCount > 0 }?.let {
            MeanAndGmi(it)
            Variation(it)
        }
        InsulinCard(state, onOpen)
        OverviewCard {
            PageLink(stringResource(UiStrings.stats_link_agp)) { onOpen(StatsDetail.GLUCOSE) }
            PageLink(stringResource(UiStrings.stats_link_cycle)) { onOpen(StatsDetail.CYCLE) }
        }
    }
}

@Composable
private fun TimeInRangeCard(state: StatsUiState, onOpen: (StatsDetail) -> Unit, onRetry: () -> Unit) {
    val profileUtil = LocalProfileUtil.current
    val colors = AapsTheme.generalColors
    val data = state.periodGlucose

    OverviewCard {
        if (data != null && data.readingCount > 0) {
            CardTitle(
                title = stringResource(
                    UiStrings.stats_in_range_title,
                    profileUtil.fromMgdlToStringInUnits(data.lowMgdl),
                    profileUtil.fromMgdlToStringInUnits(data.highMgdl)
                ),
                detail = stringResource(UiStrings.stats_for_days, state.periodDays)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                Text(
                    text = stringResource(UiStrings.stats_percent_whole, data.tir.inRange.roundToInt()),
                    style = MaterialTheme.typography.displayMedium,
                    modifier = Modifier.alignByBaseline()
                )
                Text(
                    text = stringResource(UiStrings.stats_in_range_goal),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline()
                )
            }
            // From very low to very high, the lines in the order of the bar
            val bands = listOf(
                Band(stringResource(UiStrings.stats_band_very_low), data.tir.veryLow, colors.bgVeryLow),
                Band(stringResource(UiStrings.stats_band_low), data.tir.low, colors.bandLow),
                Band(stringResource(UiStrings.stats_band_in_range), data.tir.inRange, colors.bgInRange),
                Band(stringResource(UiStrings.stats_band_high), data.tir.high, colors.bandHigh),
                Band(stringResource(UiStrings.stats_band_very_high), data.tir.veryHigh, colors.bgVeryHigh)
            )
            BandBar(bands)
            bands.forEach { BandLine(it) }
        } else {
            CardTitle(title = stringResource(CoreUiStrings.tir), detail = stringResource(UiStrings.stats_for_days, state.periodDays))
            when {
                state.periodGlucoseLoading -> LoadingSection(
                    title = stringResource(CoreUiStrings.tir),
                    message = stringResource(UiStrings.calculation_in_progress)
                )

                state.periodGlucoseError   -> {
                    Text(stringResource(UiStrings.stats_load_failed), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text(stringResource(CoreUiStrings.retry)) }
                }

                else                       -> Text(stringResource(UiStrings.agp_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        PageLink(stringResource(UiStrings.stats_link_tir_days)) { onOpen(StatsDetail.TIME_IN_RANGE) }
    }
}

private data class Band(val name: String, val percent: Double, val color: Color)

/** The bands side by side, each as wide as its share of the readings. */
@Composable
private fun BandBar(bands: List<Band>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(AapsSpacing.xxLarge)
            .clip(MaterialTheme.shapes.small),
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall)
    ) {
        bands.filter { it.percent > 0 }.forEach { band ->
            Box(
                Modifier
                    .weight(band.percent.toFloat())
                    .fillMaxHeight()
                    .background(band.color)
            )
        }
    }
}

@Composable
private fun BandLine(band: Band) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        Dot(band.color)
        // A share of a day in minutes and hours says more than a percent. With a big font it goes under the name, beside it
        // the name broke inside a word.
        val time: @Composable () -> Unit = { Text(timeOfDay(band.percent), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val isBigFont = LocalDensity.current.fontScale > BIG_FONT
        Column(modifier = Modifier.weight(1f)) {
            Text(band.name, style = MaterialTheme.typography.bodyMedium)
            if (isBigFont) time()
        }
        if (!isBigFont) time()
        Text(stringResource(UiStrings.agp_percent, band.percent), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun timeOfDay(percent: Double): String {
    val minutes = minutesOfDay(percent)
    return when {
        minutes < 60      -> stringResource(InterfacesStrings.mins, minutes)
        minutes % 60 == 0 -> stringResource(UiStrings.stats_hours, minutes / 60)
        else              -> stringResource(UiStrings.stats_hours_minutes, minutes / 60, minutes % 60)
    }
}

/** [percent] of a day in minutes. From three hours on in steps of ten, the readings are not more exact than that. */
internal fun minutesOfDay(percent: Double): Int {
    val minutes = (percent * 24 * 60 / 100).roundToInt()
    return if (minutes < 180) minutes else (minutes / 10.0).roundToInt() * 10
}

@Composable
private fun Dot(color: Color) {
    Box(
        Modifier
            .size(AapsSpacing.large)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun MeanAndGmi(data: AgpStatsData) {
    val profileUtil = LocalProfileUtil.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        NumberCard(
            name = stringResource(UiStrings.stats_mean_glucose, stringResource(profileUtil.units.labelRef)),
            value = profileUtil.fromMgdlToStringInUnits(data.averageMgdl),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        NumberCard(
            name = stringResource(UiStrings.stats_gmi),
            value = stringResource(UiStrings.agp_percent, data.gmiPercent),
            // Which unit a doctor uses depends on the country, not on the glucose units
            second = stringResource(UiStrings.hba1c_mmol_mol, hba1cMmolMol(data.gmiPercent)),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
    }
}

/** autoISF build: how much the glucose swings around its mean. The goal of 36 % is the one of the time in range consensus. */
@Composable
private fun Variation(data: AgpStatsData) = NumberCard(
    name = stringResource(UiStrings.stats_variation),
    value = stringResource(UiStrings.agp_percent, data.coefficientOfVariation),
    second = stringResource(UiStrings.stats_variation_goal),
    modifier = Modifier.fillMaxWidth()
)

@Composable
private fun NumberCard(name: String, value: String, modifier: Modifier = Modifier, second: String? = null) {
    AapsCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .padding(AapsSpacing.extraLarge)
                .semantics(mergeDescendants = true) {}
        ) {
            Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall)
            second?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun InsulinCard(state: StatsUiState, onOpen: (StatsDetail) -> Unit) {
    OverviewCard {
        CardTitle(title = stringResource(UiStrings.stats_insulin_per_day), detail = stringResource(UiStrings.stats_for_days, state.periodDays))
        val days = state.periodTdd?.tdds
        val average = state.periodTdd?.averageTdd
        when {
            state.periodTddLoading                             -> LoadingSection(
                title = stringResource(UiStrings.stats_insulin_per_day),
                message = stringResource(UiStrings.calculation_in_progress)
            )

            days == null || days.size() == 0 || average == null -> Text(
                stringResource(UiStrings.stats_no_insulin),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            else                                               -> {
                Text(
                    // Days without data are left out, so the number of days that are counted is said
                    text = stringResource(
                        UiStrings.stats_insulin_average,
                        stringResource(InterfacesStrings.format_insulin_units, average.data.totalAmount),
                        days.size()
                    ),
                    style = MaterialTheme.typography.titleSmall
                )
                InsulinBars((0 until days.size()).map { days.valueAt(it).let { day -> day.basalAmount to day.bolusAmount } })
                Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
                    Legend(stringResource(CoreUiStrings.basal), basalBarColor())
                    Legend(stringResource(InterfacesStrings.bolus), bolusBarColor())
                }
            }
        }
        PageLink(stringResource(UiStrings.stats_link_insulin_days)) { onOpen(StatsDetail.INSULIN) }
    }
}

/** One bar a day, oldest first: basal at the bottom, bolus on top of it. */
@Composable
private fun InsulinBars(days: List<Pair<Double, Double>>) {
    val basalColor = basalBarColor()
    val bolusColor = bolusBarColor()
    val highest = days.maxOf { (basal, bolus) -> basal + bolus }
    val description = stringResource(UiStrings.stats_insulin_chart)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(AapsSpacing.bgCircleSize)
            .semantics { contentDescription = description }
    ) {
        if (highest <= 0) return@Canvas
        val slot = size.width / days.size
        val width = slot * BAR_SHARE
        days.forEachIndexed { index, (basal, bolus) ->
            val left = slot * index + (slot - width) / 2
            val basalHeight = (basal / highest).toFloat() * size.height
            val bolusHeight = (bolus / highest).toFloat() * size.height
            drawRect(basalColor, topLeft = Offset(left, size.height - basalHeight), size = Size(width, basalHeight))
            drawRect(bolusColor, topLeft = Offset(left, size.height - basalHeight - bolusHeight), size = Size(width, bolusHeight))
        }
    }
}

@Composable
private fun Legend(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        Dot(color)
        Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun OverviewCard(content: @Composable ColumnScope.() -> Unit) {
    AapsCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(AapsSpacing.extraLarge),
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            content = content
        )
    }
}

@Composable
private fun CardTitle(title: String, detail: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PageLink(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .minimumInteractiveComponentSize(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

private const val ENOUGH_DATA = 0.9
private const val BAR_SHARE = 0.7f

private const val BIG_FONT = 1.15f
