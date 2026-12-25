package app.aaps.ui.compose.treatments

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.inkChipColors
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/** autoISF build: the name on the chip of a filter */
internal fun JournalFilter.label(): TextRef = when (this) {
    JournalFilter.ALL      -> UiStrings.journal_filter_all
    JournalFilter.BOLUS    -> InterfacesStrings.bolus
    JournalFilter.CARBS    -> InterfacesStrings.carbs
    JournalFilter.BASAL    -> CoreUiStrings.basal
    JournalFilter.EXTENDED -> CoreUiStrings.extended_bolus
    JournalFilter.TARGET   -> UiStrings.journal_filter_target
    JournalFilter.PROFILE  -> CoreUiStrings.profile
    JournalFilter.EVENTS   -> UiStrings.journal_filter_events
    JournalFilter.MODE     -> UiStrings.journal_filter_mode
    JournalFilter.ACTIONS  -> UiStrings.journal_filter_actions
}

/** autoISF build: the filter chips of the journal, in one row that scrolls sideways */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun JournalFilterRow(filters: List<JournalFilter>, selected: JournalFilter, onSelect: (JournalFilter) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = AapsSpacing.large),
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        filters.forEach { filter ->
            val requester = remember { BringIntoViewRequester() }
            // A list can be opened from a record, so its chip may be out of sight
            LaunchedEffect(selected) { if (filter == selected) requester.bringIntoView() }
            FilterChip(
                colors = inkChipColors(),
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(stringResource(filter.label())) },
                modifier = Modifier.bringIntoViewRequester(requester)
            )
        }
    }
}
