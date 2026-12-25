package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.DateTimeSection
import app.aaps.core.ui.compose.TimeOffsetRow
import app.aaps.core.ui.compose.bottomBarSafeArea
import app.aaps.core.ui.compose.clearFocusOnTap
import app.aaps.core.ui.compose.consumeOverscroll
import app.aaps.core.ui.compose.stringResource

/**
 * autoISF build: the one form for everything that is written into the journal by hand: a new sensor, cannula, insulin or
 * battery, a meter check, a note, an exercise, a question. They were seven screens, each laid out in its own way.
 *
 * From top to bottom: what it is, its value, the time, a note. The button says what will be done.
 */
@Composable
internal fun RecordForm(
    title: String,
    confirmText: String,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    banner: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val focusManager = LocalFocusManager.current
    Scaffold(
        topBar = {
            Column {
                AapsTopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = stringResource(CoreUiStrings.close)) }
                    },
                    actions = actions
                )
                banner()
            }
        },
        bottomBar = {
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onConfirm()
                },
                enabled = confirmEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomBarSafeArea()
                    .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(AapsSpacing.medium))
                Text(confirmText, textAlign = TextAlign.Center)
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeOverscroll()
                .verticalScroll(rememberScrollState())
                .clearFocusOnTap(focusManager)
                .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            content = content
        )
    }
}

/** When it happened: "now", or some minutes ago with -/+, or a date and a time. */
@Composable
internal fun RecordTime(
    offsetMinutes: Int,
    dateString: String,
    timeString: String,
    changed: Boolean,
    offsetRange: IntRange,
    onOffsetChange: (Int) -> Unit,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit
) = DialogBlock {
    TimeOffsetRow(
        labelRef = CoreUiStrings.time,
        offsetMinutes = offsetMinutes,
        onOffsetChange = onOffsetChange,
        resolvedTimeText = if (offsetMinutes != 0) stringResource(CoreUiStrings.value_with_unit, dateString, timeString) else null,
        offsetRange = offsetRange,
        dateTimeContent = {
            DateTimeSection(
                dateString = dateString,
                timeString = timeString,
                eventTimeChanged = changed,
                onDateClick = onDateClick,
                onTimeClick = onTimeClick
            )
        }
    )
}

/** A note of the user's own */
@Composable
internal fun RecordNotes(notes: String, onNotesChange: (String) -> Unit) = DialogBlock {
    TextField(
        value = notes,
        onValueChange = onNotesChange,
        label = { Text(stringResource(CoreUiStrings.notes_label)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = false,
        maxLines = 3
    )
}
