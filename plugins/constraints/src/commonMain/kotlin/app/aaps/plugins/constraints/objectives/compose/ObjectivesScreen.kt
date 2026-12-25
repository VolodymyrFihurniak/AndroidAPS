package app.aaps.plugins.constraints.objectives.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.GROUP_SHAPE
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.stringResource
import app.aaps.plugins.constraints.ConstraintsStrings

@Composable
fun ObjectivesScreen(
    state: ObjectivesUiState,
    onFakeModeToggle: (Boolean) -> Unit,
    onReset: () -> Unit,
    onStart: (Int) -> Unit,
    onVerify: (Int) -> Unit,
    onRequestUnstart: (Int) -> Unit,
    onUnfinish: (Int) -> Unit,
    onShowLearned: (Int) -> Unit,
    onOpenExam: (objectiveIndex: Int, taskIndex: Int) -> Unit,
    onInvokeUITask: (objectiveIndex: Int, taskIndex: Int) -> Unit,
    scrollToIndex: Int,
    onScrollHandled: () -> Unit
) {
    val scroll = rememberScrollState()

    // The objective in work stands on top, whichever it is
    LaunchedEffect(scrollToIndex) {
        if (scrollToIndex >= 0) {
            scroll.animateScrollTo(0)
            onScrollHandled()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Debug controls
        if (state.showDebugControls) {
            DebugControls(
                isFakeMode = state.isFakeMode,
                onFakeModeToggle = onFakeModeToggle,
                onReset = onReset
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(vertical = AapsSpacing.medium)
        ) {
            val (done, left) = state.objectives.partition { it.state == ObjectiveState.ACCOMPLISHED }
            val (later, now) = left.partition { it.state == ObjectiveState.LOCKED }
            if (state.objectives.size > 1) Progress(done.size, state.objectives.size)
            for (objective in now) key(objective.index) {
                ObjectiveCard {
                    if (objective.state == ObjectiveState.STARTED) ActiveObjectiveContent(
                        objective = objective,
                        isFakeMode = state.isFakeMode,
                        onVerify = { onVerify(objective.index) },
                        onRequestUnstart = { onRequestUnstart(objective.index) },
                        onOpenExam = { taskIndex -> onOpenExam(objective.index, taskIndex) },
                        onInvokeUITask = { taskIndex -> onInvokeUITask(objective.index, taskIndex) }
                    )
                    else NotStartedObjectiveContent(objective = objective, onStart = { onStart(objective.index) })
                }
            }
            if (done.isNotEmpty()) ListGroup {
                for (objective in done) key(objective.index) {
                    AccomplishedObjectiveRow(objective, onShowLearned = { onShowLearned(objective.index) }, onUnfinish = { onUnfinish(objective.index) })
                }
            }
            if (later.isNotEmpty()) ListGroup {
                for (objective in later) key(objective.index) {
                    ListRow(
                        title = objective.title,
                        text = stringResource(ConstraintsStrings.objectives_state_locked),
                        trailing = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                    )
                }
            }
        }
    }
}

/** How much of the learning is behind, in words and as a bar. */
@Composable
private fun Progress(done: Int, all: Int) {
    Column(
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AapsSpacing.large)
            .padding(bottom = AapsSpacing.large)
    ) {
        Text(
            text = if (done == all) stringResource(ConstraintsStrings.objectives_done_all, all) else stringResource(ConstraintsStrings.objectives_done_of, done, all),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        LinearProgressIndicator(
            progress = { done.toFloat() / all },
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {},
            // The words above say the same
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clearAndSetSemantics {}
        )
    }
}

@Composable
private fun ObjectiveCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = GROUP_SHAPE,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AapsSpacing.large)
            .padding(bottom = AapsSpacing.medium)
    ) {
        Box(modifier = Modifier.padding(AapsSpacing.large)) { content() }
    }
}

@Composable
private fun DebugControls(
    isFakeMode: Boolean,
    onFakeModeToggle: (Boolean) -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Switch(
                checked = isFakeMode,
                onCheckedChange = onFakeModeToggle
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(ConstraintsStrings.objectives_enable_fake),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        OutlinedButton(onClick = onReset) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(CoreUiStrings.reset))
        }
    }
    HorizontalDivider()
}

/** A finished objective in one row. A press shows what it was about and what to remember. */
@Composable
private fun AccomplishedObjectiveRow(objective: ObjectiveUiItem, onShowLearned: () -> Unit, onUnfinish: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val done = stringResource(ConstraintsStrings.objectives_state_done)
    val learned = objective.learned.isNotEmpty()
    ListRow(
        title = objective.title,
        text = objective.accomplishedOn ?: done,
        // The tick says "done" only to the eye
        trailing = { Icon(Icons.Default.Check, contentDescription = done, modifier = Modifier.size(20.dp)) },
        below = if (!expanded) null else {
            {
                Column {
                    objective.description?.let {
                        Text(text = it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = AapsSpacing.medium))
                    }
                    if (learned) TextButton(onClick = onShowLearned, contentPadding = PaddingValues(0.dp)) { Text(stringResource(ConstraintsStrings.what_i_ve_learned)) }
                    TextButton(onClick = onUnfinish, contentPadding = PaddingValues(0.dp)) { Text(stringResource(ConstraintsStrings.objectives_button_unfinish)) }
                }
            }
        },
        onClick = { expanded = !expanded }
    )
}

@Composable
private fun ActiveObjectiveContent(
    objective: ObjectiveUiItem,
    isFakeMode: Boolean,
    onVerify: () -> Unit,
    onRequestUnstart: () -> Unit,
    onOpenExam: (taskIndex: Int) -> Unit,
    onInvokeUITask: (taskIndex: Int) -> Unit
) {
    Column {
        // Title
        Text(
            text = objective.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        // Description
        objective.description?.let { desc ->
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        // Gate
        objective.gate?.let { gate ->
            Text(
                text = gate,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // What is to be done
        Column(modifier = Modifier.fillMaxWidth()) {
            Column {
                objective.tasks.forEachIndexed { index, task ->
                    TaskRow(
                        task = task,
                        onOpenExam = { onOpenExam(task.index) },
                        onInvokeUITask = { onInvokeUITask(task.index) }
                    )
                    if (index < objective.tasks.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                }

                // Progress bar
                if (objective.totalTaskCount > 0) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LinearProgressIndicator(
                            progress = { objective.progress },
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp),
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            drawStopIndicator = {}
                        )
                        Text(
                            text = "${objective.completedTaskCount}/${objective.totalTaskCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Under each other: side by side their words break with a big font
                Button(
                    onClick = onVerify,
                    enabled = objective.progress >= 1f || isFakeMode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AapsSpacing.medium)
                ) {
                    Text(text = stringResource(ConstraintsStrings.objectives_button_verify), textAlign = TextAlign.Center)
                }
                TextButton(onClick = onRequestUnstart, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(ConstraintsStrings.objectives_button_unstart), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: TaskUiItem,
    onOpenExam: () -> Unit,
    onInvokeUITask: () -> Unit
) {
    var hintsExpanded by remember { mutableStateOf(false) }

    val completedColor = MaterialTheme.colorScheme.primary
    val pendingColor = MaterialTheme.colorScheme.outline

    val isInteractive = !task.isCompleted && (task.type == TaskType.EXAM || task.type == TaskType.UI_TASK)
    val rowModifier = if (isInteractive) {
        Modifier
            .fillMaxWidth()
            .clickable {
                when (task.type) {
                    TaskType.EXAM    -> onOpenExam()
                    TaskType.UI_TASK -> onInvokeUITask()
                }
            }
    } else {
        Modifier.fillMaxWidth()
    }

    // Whether a task is finished shows as a tick against a chevron and nothing else, on a screen
    // whose entire purpose is tracking what is still left to do. Only the finished case speaks: a
    // list where every remaining task announces "not completed" buries the ones that are done.
    val completedState = if (task.isCompleted) stringResource(CoreUiStrings.state_completed) else null

    Row(
        modifier = if (completedState != null) {
            rowModifier.semantics { stateDescription = completedState }
        } else {
            rowModifier
        },
        verticalAlignment = Alignment.Top
    ) {
        // Status icon
        Icon(
            imageVector = if (task.isCompleted) Icons.Default.Check else Icons.Default.ChevronRight,
            contentDescription = null,
            modifier = Modifier
                .size(20.dp)
                .padding(top = 2.dp),
            tint = if (task.isCompleted) completedColor else pendingColor
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            // Task name
            Text(
                text = task.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (task.isCompleted)
                    MaterialTheme.colorScheme.onSurface
                else
                    MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Progress text
            Text(
                text = task.progress,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (task.isCompleted) completedColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Hints (expandable, only when not completed)
            if (!task.isCompleted && task.hints.isNotEmpty()) {
                TextButton(
                    onClick = { hintsExpanded = !hintsExpanded },
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = if (hintsExpanded) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(ConstraintsStrings.objectives_show_hint),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                AnimatedVisibility(
                    visible = hintsExpanded,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    Column {
                        task.hints.forEach { hint ->
                            HintText(text = hint.text)
                        }
                    }
                }
            }
        }
        // Chevron indicator for interactive tasks
        if (isInteractive) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                modifier = Modifier
                    .size(20.dp)
                    .padding(top = 2.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HintText(text: String) {
    val uriHandler = LocalUriHandler.current
    // Extract URL if present
    val urlRegex = remember { Regex("https?://\\S+") }
    val url = urlRegex.find(text)?.value

    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (url != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (url != null) {
            Modifier
                .clickable { uriHandler.openUri(url) }
                .padding(vertical = 2.dp)
        } else {
            Modifier.padding(vertical = 2.dp)
        }
    )
}

@Composable
private fun NotStartedObjectiveContent(
    objective: ObjectiveUiItem,
    onStart: () -> Unit
) {
    Column {
        Text(
            text = objective.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        objective.description?.let { desc ->
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        objective.gate?.let { gate ->
            Text(
                text = gate,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(ConstraintsStrings.objectives_button_start),
                textAlign = TextAlign.Center
            )
        }
    }
}
