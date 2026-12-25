package app.aaps.ui.compose.treatments

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.BS
import app.aaps.core.data.model.TE
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.utils.Translator
import app.aaps.core.objects.extensions.getCustomizedName
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.LocalDecimalFormatter
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.extensions.highValueToUnitsToString
import app.aaps.core.ui.extensions.lowValueToUnitsToString
import app.aaps.ui.UiStrings
import kotlin.math.roundToInt

private val ROW_MIN_HEIGHT = 52.dp
private val ROW_ICON_SIZE = 18.dp
private val CARD_CORNER = 16.dp

/**
 * autoISF build: every record of the journal in one list, grouped by day. A tap opens the list of its own kind, where it
 * can be removed.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun JournalList(
    entries: List<JournalEntry>,
    rh: TextResolver,
    translator: Translator,
    modifier: Modifier = Modifier,
    onOpen: (JournalFilter) -> Unit
) {
    val dateUtil = LocalDateUtil.current
    val days = remember(entries) { entries.groupBy { dateUtil.dateStringRelative(it.timestamp, rh) }.toList() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = AapsSpacing.large, end = AapsSpacing.large, bottom = AapsSpacing.large)
    ) {
        days.forEach { (day, records) ->
            stickyHeader(key = "day $day") { JournalDayHeader(day, journalTotals(records)) }
            itemsIndexed(records, key = { _, entry -> entry.listKey() }) { index, entry ->
                JournalRow(
                    entry = entry,
                    translator = translator,
                    shape = rowShape(first = index == 0, last = index == records.lastIndex),
                    divider = index < records.lastIndex,
                    onClick = { onOpen(entry.filter) }
                )
            }
        }
    }
}

/** A key that no other record has: the same record keeps its place when new ones arrive */
private fun JournalEntry.listKey(): String {
    // A temp basal made from an extended bolus carries the id of that bolus, which a real temp basal may have too
    val kind = if (this is JournalEntry.Basal) "${filter}_${tempBasal.type}" else filter.name
    return "${kind}_${timestamp}_$recordId"
}

/** The rows of one day look like one card, but stay single items so a long day stays fast */
private fun rowShape(first: Boolean, last: Boolean): Shape = when {
    first && last -> RoundedCornerShape(CARD_CORNER)
    first         -> RoundedCornerShape(topStart = CARD_CORNER, topEnd = CARD_CORNER)
    last          -> RoundedCornerShape(bottomStart = CARD_CORNER, bottomEnd = CARD_CORNER)
    else          -> RectangleShape
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JournalDayHeader(day: String, totals: JournalTotals) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = AapsSpacing.small, vertical = AapsSpacing.medium),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = day,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = AapsSpacing.medium)
        )
        Text(
            text = stringResource(
                UiStrings.journal_day_totals,
                stringResource(InterfacesStrings.format_insulin_units, totals.insulin),
                stringResource(InterfacesStrings.format_carbs, totals.carbs.roundToInt())
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** What one row says about its record */
private class RowContent(
    val icon: ImageVector,
    val color: Color,
    val title: String,
    val value: String = "",
    val detail: String? = null,
    val source: TreatmentSource? = null
)

@Composable
private fun JournalRow(entry: JournalEntry, translator: Translator, shape: Shape, divider: Boolean, onClick: () -> Unit) {
    val dateUtil = LocalDateUtil.current
    val content = rowContent(entry, translator)
    val openLabel = stringResource(UiStrings.journal_open_list, stringResource(entry.filter.label()))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClickLabel = openLabel, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ROW_MIN_HEIGHT)
                .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
        ) {
            Text(
                text = dateUtil.timeString(entry.timestamp),
                style = MaterialTheme.typography.bodySmall,
                color = if (entry.timestamp > dateUtil.now()) Color(AapsTheme.generalColors.futureRecord.value) else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(imageVector = content.icon, contentDescription = null, tint = content.color, modifier = Modifier.size(ROW_ICON_SIZE))
            Column(modifier = Modifier.weight(1f)) {
                TitleAndValue(content.title, content.value)
                content.detail?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                content.source?.let { TreatmentSourceLine(it) }
            }
        }
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** The value stands at the end of the title line, and goes below it when both do not fit, so no word is cut in two */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitleAndValue(title: String, value: String) {
    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = AapsSpacing.medium))
        if (value.isNotEmpty()) Text(text = value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun rowContent(entry: JournalEntry, translator: Translator): RowContent = when (entry) {
    is JournalEntry.Bolus         -> RowContent(
        icon = ElementType.INSULIN.icon(),
        color = ElementType.INSULIN.color(),
        title = stringResource(
            when (entry.bolus.type) {
                BS.Type.SMB     -> CoreUiStrings.smb_shortname
                BS.Type.NORMAL  -> InterfacesStrings.bolus
                BS.Type.PRIMING -> CoreUiStrings.prime_fill
            }
        ),
        value = stringResource(InterfacesStrings.format_insulin_units, entry.bolus.amount),
        source = entry.source
    )

    is JournalEntry.Carbs         -> RowContent(
        icon = ElementType.CARBS.icon(),
        color = ElementType.CARBS.color(),
        title = stringResource(InterfacesStrings.carbs),
        value = stringResource(InterfacesStrings.format_carbs, entry.carbs.amount.roundToInt()),
        detail = facts(minutes(entry.carbs.duration), entry.carbs.notes)
    )

    is JournalEntry.Basal         -> RowContent(
        icon = ElementType.TEMP_BASAL.icon(),
        color = ElementType.TEMP_BASAL.color(),
        title = stringResource(CoreUiStrings.tempbasal_label),
        value =
            if (entry.tempBasal.isAbsolute) stringResource(CoreUiStrings.pump_base_basal_rate, entry.tempBasal.rate)
            else stringResource(CoreUiStrings.units_format_percent, entry.tempBasal.rate.toInt()),
        detail = minutes(entry.tempBasal.duration),
        source = entry.source
    )

    is JournalEntry.Extended      -> RowContent(
        icon = ElementType.EXTENDED_BOLUS.icon(),
        color = ElementType.EXTENDED_BOLUS.color(),
        title = stringResource(CoreUiStrings.extended_bolus),
        value = stringResource(InterfacesStrings.format_insulin_units, entry.extendedBolus.amount),
        detail = minutes(entry.extendedBolus.duration)
    )

    is JournalEntry.Target        -> {
        val units = LocalProfileUtil.current.units
        val decimalFormatter = LocalDecimalFormatter.current
        val low = entry.target.lowValueToUnitsToString(units, decimalFormatter)
        RowContent(
            icon = ElementType.TEMP_TARGET_MANAGEMENT.icon(),
            color = AapsTheme.elementColors.tempTarget,
            title = stringResource(CoreUiStrings.temporary_target),
            value =
                if (entry.target.lowTarget == entry.target.highTarget) low
                else stringResource(UiStrings.agp_range, low, entry.target.highValueToUnitsToString(units, decimalFormatter)),
            detail = facts(translator.translate(entry.target.reason), minutes(entry.target.duration))
        )
    }

    is JournalEntry.ProfileChange -> RowContent(
        icon = ElementType.PROFILE_MANAGEMENT.icon(),
        color = AapsTheme.elementColors.profileSwitch,
        title = stringResource(CoreUiStrings.careportal_profileswitch),
        detail = facts(entry.profileSwitch.getCustomizedName(LocalDecimalFormatter.current), minutes(entry.profileSwitch.duration))
    )

    is JournalEntry.Event         -> {
        val glucose = entry.event.glucose.takeIf { entry.event.type == TE.Type.FINGER_STICK_BG_VALUE }
        RowContent(
            icon = ElementType.NOTE.icon(),
            color = AapsTheme.elementColors.careportal,
            title = translator.translate(entry.event.type),
            value = glucose?.let { LocalProfileUtil.current.stringInCurrentUnitsDetect(it) }.orEmpty(),
            detail = entry.event.note?.takeIf { it.isNotBlank() }
        )
    }

    is JournalEntry.Mode          -> RowContent(
        icon = ElementType.RUNNING_MODE.icon(),
        color = ElementType.RUNNING_MODE.color(),
        title = translator.translate(entry.mode.mode),
        detail = when {
            entry.mode.duration > T.months(12).msecs() -> stringResource(UiStrings.until_changed)
            else                                       -> minutes(entry.mode.duration)
        }
    )
}

/** A duration in minutes, or nothing for a record without one */
@Composable
private fun minutes(duration: Long): String? =
    if (duration > 0) stringResource(CoreUiStrings.format_mins, T.msecs(duration).mins()) else null

/** Two short facts for the second line, either of which may be missing */
@Composable
private fun facts(first: String?, second: String?): String? {
    val one = first?.takeIf { it.isNotBlank() }
    val two = second?.takeIf { it.isNotBlank() }
    return when {
        one == null -> two
        two == null -> one
        else        -> stringResource(UiStrings.journal_detail_pair, one, two)
    }
}
