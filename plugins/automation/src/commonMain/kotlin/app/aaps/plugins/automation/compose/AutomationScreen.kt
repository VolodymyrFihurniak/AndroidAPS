package app.aaps.plugins.automation.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.compose.AapsFab
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.ListHeading
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.icons.IcAutomation
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.rowAction
import app.aaps.core.ui.compose.stringResource
import app.aaps.plugins.automation.AutomationStrings

/**
 * autoISF build: the rules, each read out as a sentence, "If ..., then ...". What is on stands first, what is off under
 * its own heading. A press opens the rule, the switch turns it on or off, and the order is changed in a mode of its own.
 */
@Composable
fun AutomationScreen(
    state: AutomationUiState,
    onToggleEnabled: (position: Int, checked: Boolean) -> Unit,
    onEditEvent: (position: Int) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onMoveFinished: () -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
    // When false (client whose master is unreachable) the whole list is greyed out and
    // non-interactive and the add FAB is hidden — edits couldn't sync to the master right now.
    editingEnabled: Boolean = true
) {
    var ordering by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                MasterOfflineBanner(editingEnabled = editingEnabled)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = AapsSpacing.medium, bottom = FAB_ROOM)
                ) {
                    when {
                        state.events.isEmpty()       -> EmptyState(onAddClick.takeIf { editingEnabled })
                        ordering && editingEnabled -> RulesInOrder(state.events, onMove) { ordering = false; onMoveFinished() }
                        else                         -> {
                            val (on, off) = state.events.partition { it.isEnabled }
                            Rules(on, editingEnabled, onToggleEnabled, onEditEvent)
                            if (off.isNotEmpty()) {
                                ListHeading(stringResource(AutomationStrings.rules_off))
                                Rules(off, editingEnabled, onToggleEnabled, onEditEvent)
                            }
                            if (editingEnabled && state.events.count { !it.readOnly } > 1)
                                TextButton(onClick = { ordering = true }, modifier = Modifier.padding(horizontal = AapsSpacing.medium)) {
                                    Text(stringResource(AutomationStrings.rules_order))
                                }
                        }
                    }
                    if (state.events.isNotEmpty() && !ordering) RulesJournal(state.log)
                }
            }
            if (editingEnabled && !ordering && state.events.isNotEmpty()) {
                AapsFab(
                    onClick = onAddClick,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(AapsSpacing.extraLarge)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(AutomationStrings.add_automation)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onAdd: (() -> Unit)?) {
    Column(modifier = Modifier.padding(horizontal = AapsSpacing.large), verticalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
        Text(
            text = stringResource(AutomationStrings.automation_empty_desc),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (onAdd != null) Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text(stringResource(AutomationStrings.rule_first)) }
    }
}

@Composable
private fun Rules(
    events: List<AutomationEventUi>,
    editingEnabled: Boolean,
    onToggleEnabled: (Int, Boolean) -> Unit,
    onEditEvent: (Int) -> Unit
) {
    ListGroup {
        for (event in events) key(event.key) {
            ListRow(
                title = event.title,
                text = event.words,
                enabled = editingEnabled,
                trailing = {
                    // A rule of the system is not the user's to change
                    if (event.readOnly) Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = stringResource(AutomationStrings.system_automation),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // The title is a separate Text, so a screen reader heard only "switch, on"
                    else Switch(
                        checked = event.isEnabled,
                        onCheckedChange = { onToggleEnabled(event.position, it) },
                        enabled = editingEnabled,
                        modifier = Modifier.semantics { contentDescription = event.title }
                    )
                },
                below = if (event.actionsValid) null else {
                    {
                        Text(
                            text = stringResource(AutomationStrings.rule_action_gone),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                onClick = { onEditEvent(event.position) }
            )
        }
    }
}

/** All rules in the order in which they are checked, each with a button up and a button down. */
@Composable
private fun RulesInOrder(events: List<AutomationEventUi>, onMove: (Int, Int) -> Unit, onDone: () -> Unit) {
    ListHeading(stringResource(AutomationStrings.rules_order_hint))
    ListGroup {
        events.forEachIndexed { index, event ->
            key(event.key) {
                ListRow(
                    title = event.title,
                    trailing = {
                        Row {
                            IconButton(onClick = { onMove(index, index - 1) }, enabled = !event.readOnly && index > 0) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = rowAction(AutomationStrings.rule_up, event.title))
                            }
                            IconButton(onClick = { onMove(index, index + 1) }, enabled = !event.readOnly && index < events.lastIndex) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = rowAction(AutomationStrings.rule_down, event.title))
                            }
                        }
                    }
                )
            }
        }
    }
    Button(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(horizontal = AapsSpacing.large)) {
        Text(stringResource(AutomationStrings.rules_order_done))
    }
}

/** The newest entry of the journal in one row. A press shows all of them. */
@Composable
private fun RulesJournal(log: AnnotatedString) {
    var open by rememberSaveable { mutableStateOf(false) }
    val entries = log.text.trim()
    ListGroup {
        ListRow(
            title = stringResource(AutomationStrings.rules_last_run),
            text = if (entries.isEmpty()) stringResource(AutomationStrings.rules_no_run) else entries.lineSequence().first().takeIf { !open },
            icon = Icons.Default.History,
            trailing = if (entries.isEmpty()) null else {
                { Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            },
            below = if (!open) null else {
                { Text(text = log, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            },
            onClick = if (entries.isEmpty()) null else {
                { open = !open }
            }
        )
    }
}

/** Room under the list, so the last row can be scrolled clear of the + button */
private val FAB_ROOM = 96.dp

// ---------- Previews ----------

private fun sampleState() =
    AutomationUiState(
        events = listOf(
            AutomationEventUi(
                key = 0,
                position = 0,
                title = "Morning wakeup TT",
                words = "If time is between 06:00 and 08:00, then start temp target: 5.0 mmol/L",
                isEnabled = true,
                readOnly = false,
                userAction = false,
                systemAction = false,
                actionsValid = true,
                triggerIcons = listOf(AutomationIcon(IcAutomation)),
                actionIcons = listOf(AutomationIcon(IcAutomation))
            ),
            AutomationEventUi(
                key = 1,
                position = 1,
                title = "User: Snack reminder",
                isEnabled = true,
                readOnly = false,
                userAction = true,
                systemAction = false,
                actionsValid = true,
                triggerIcons = listOf(AutomationIcon(IcAutomation)),
                actionIcons = listOf(AutomationIcon(IcAutomation))
            ),
            AutomationEventUi(
                key = 2,
                position = 2,
                title = "Broken rule (invalid actions)",
                isEnabled = false,
                readOnly = true,
                userAction = false,
                systemAction = true,
                actionsValid = false,
                triggerIcons = listOf(AutomationIcon(IcAutomation)),
                actionIcons = listOf(AutomationIcon(IcAutomation))
            )
        ),
        log = AnnotatedString("12:00 Morning wakeup TT triggered\n12:05 Snack reminder dismissed")
    )

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 380, heightDp = 640)
@Composable
private fun PreviewAutomationScreen() {
    MaterialTheme {
        AutomationScreen(
            state = sampleState(),
            onToggleEnabled = { _, _ -> },
            onEditEvent = {},
            onMove = { _, _ -> },
            onMoveFinished = {},
            onAddClick = {}
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 380, heightDp = 640)
@Composable
private fun PreviewAutomationScreenEmpty() {
    MaterialTheme {
        AutomationScreen(
            state = AutomationUiState(),
            onToggleEnabled = { _, _ -> },
            onEditEvent = {},
            onMove = { _, _ -> },
            onMoveFinished = {},
            onAddClick = {}
        )
    }
}
