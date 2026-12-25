package app.aaps.ui.compose.treatments

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
 * can be removed. Decisions of the loop that follow each other are one row, a tap shows them.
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
    var opened by rememberSaveable { mutableStateOf(emptyList<String>()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = AapsSpacing.large, end = AapsSpacing.large, bottom = AapsSpacing.large)
    ) {
        days.forEach { (day, records) ->
            stickyHeader(key = "day $day") { JournalDayHeader(day, journalTotals(records)) }
            val rows = rowsOf(records, opened)
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                val shape = rowShape(first = index == 0, last = index == rows.lastIndex)
                val divider = index < rows.lastIndex
                if (row.loop != null) LoopRow(row.loop, row.key in opened, shape, divider) {
                    opened = if (row.key in opened) opened - row.key else opened + row.key
                }
                else if (row.entry != null) JournalRow(
                    entry = row.entry,
                    translator = translator,
                    shape = shape,
                    divider = divider,
                    onClick = { onOpen(row.entry.filter) }
                )
            }
        }
    }
}

/** What stands in one line of the list: a record or a group of the loop */
private class Line(val key: String, val entry: JournalEntry? = null, val loop: JournalItem.Loop? = null)

/** The records of a day as lines. Under an open group stand its records. */
private fun rowsOf(records: List<JournalEntry>, opened: List<String>): List<Line> = buildList {
    for (item in journalItems(records)) when (item) {
        is JournalItem.One  -> add(Line(item.entry.listKey(), entry = item.entry))
        is JournalItem.Loop -> {
            val key = "loop ${item.oldest.listKey()}"
            add(Line(key, loop = item))
            if (key in opened) item.entries.forEach { add(Line(it.listKey(), entry = it)) }
        }
    }
}

/** The loop between two other records in one row: how often it changed the basal, how many SMBs it gave, and how much insulin that was. */
@Composable
private fun LoopRow(loop: JournalItem.Loop, isOpen: Boolean, shape: Shape, divider: Boolean, onClick: () -> Unit) {
    val dateUtil = LocalDateUtil.current
    val basals = if (loop.basals > 0) stringResource(UiStrings.journal_loop_basals, loop.basals) else null
    val smbs = if (loop.smbs > 0) stringResource(UiStrings.journal_loop_smbs, loop.smbs) else null
    val span = stringResource(UiStrings.agp_range, dateUtil.timeString(loop.oldest.timestamp), dateUtil.timeString(loop.entries.first().timestamp))
    RowFrame(
        time = loop.entries.first().timestamp,
        icon = ElementType.LOOP.icon(),
        color = MaterialTheme.colorScheme.onSurface,
        shape = shape,
        divider = divider,
        clickLabel = stringResource(if (isOpen) UiStrings.journal_loop_close else UiStrings.journal_loop_open),
        onClick = onClick,
        end = { Icon(if (isOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(ROW_ICON_SIZE)) }
    ) {
        TitleAndValue(
            title = stringResource(CoreUiStrings.loop),
            value = if (loop.smbs > 0) stringResource(InterfacesStrings.format_insulin_units, loop.insulin) else ""
        )
        Detail(facts(facts(basals, smbs), span).orEmpty())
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
    val content = rowContent(entry, translator)
    RowFrame(
        time = entry.timestamp,
        icon = content.icon,
        color = content.color,
        shape = shape,
        divider = divider,
        clickLabel = stringResource(UiStrings.journal_open_list, stringResource(entry.filter.label())),
        onClick = onClick
    ) {
        TitleAndValue(content.title, content.value)
        content.detail?.let { Detail(it) }
        content.source?.let { TreatmentSourceLine(it) }
    }
}

/** The frame of every line: the time, an icon, and the words */
@Composable
private fun RowFrame(
    time: Long,
    icon: ImageVector,
    color: Color,
    shape: Shape,
    divider: Boolean,
    clickLabel: String,
    onClick: () -> Unit,
    end: (@Composable () -> Unit)? = null,
    words: @Composable ColumnScope.() -> Unit
) {
    val dateUtil = LocalDateUtil.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClickLabel = clickLabel, onClick = onClick)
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
                text = dateUtil.timeString(time),
                style = MaterialTheme.typography.bodyMedium,
                color = if (time > dateUtil.now()) Color(AapsTheme.generalColors.futureRecord.value) else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(ROW_ICON_SIZE))
            Column(modifier = Modifier.weight(1f), content = words)
            end?.invoke()
        }
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun Detail(text: String) = Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The value stands at the end of the title line, and goes below it when both do not fit, so no word is cut in two */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitleAndValue(title: String, value: String) {
    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = AapsSpacing.medium))
        if (value.isNotEmpty()) Text(text = value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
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
