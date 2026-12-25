package app.aaps.ui.compose.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.dialogs.DatePickerModal
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.GraphViewModel
import app.aaps.ui.compose.overview.graphs.GraphsSection

data class HistoryUiState(
    val dateText: String,
    val isAtNow: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = metroViewModel()
) {
    // viewModelFactory/initializer rather than an anonymous ViewModelProvider.Factory: the factory's
    // `create` takes a JVM `Class`, which does not exist in shared code. This form is also honest -
    // it drops the unchecked cast the old one needed.
    val graphViewModel: GraphViewModel = viewModel(
        factory = remember { viewModelFactory { initializer { viewModel.createGraphViewModel() } } }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val summary by viewModel.summary.collectAsStateWithLifecycle()

    // Stop any in-flight calculation when the screen pauses (backgrounding, etc.).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.onPause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            AapsTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(CoreUiStrings.back)
                        )
                    }
                },
                actions = {
                    TextButton(onClick = viewModel::jumpToNow, enabled = !uiState.isAtNow) {
                        Text(stringResource(UiStrings.history_now))
                    }
                }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            DateBar(
                uiState = uiState,
                onPreviousWindow = viewModel::previousWindow,
                onNextWindow = viewModel::nextWindow,
                onPickDate = { showDatePicker = true },
                modifier = Modifier.padding(horizontal = AapsSpacing.medium, vertical = AapsSpacing.medium)
            )

            HistoryDayTiles(
                summary = summary,
                modifier = Modifier.padding(start = AapsSpacing.medium, end = AapsSpacing.medium, bottom = AapsSpacing.medium)
            )

            AnimatedVisibility(
                visible = progress < 100,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }

            GraphsSection(
                graphViewModel = graphViewModel,
                isSimpleMode = false,
                modifier = Modifier.padding(horizontal = 8.dp),
                // Open on the whole selected day. The overview default is the last six hours, which
                // here would be that day's late evening - and for today, hours still to come.
                fitWholeWindow = true
            )
        }
    }

    if (showDatePicker) {
        val initial = remember { viewModel.selectedDateMillis() }
        DatePickerModal(
            onDateSelected = { millis -> millis?.let(viewModel::setDate) },
            onDismiss = { showDatePicker = false },
            initialDateMillis = initial
        )
    }
}

/** The shown day between the arrows to the day before and after it. A tap on the day opens the calendar. */
@Composable
private fun DateBar(
    uiState: HistoryUiState,
    onPreviousWindow: () -> Unit,
    onNextWindow: () -> Unit,
    onPickDate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        FilledIconButton(onClick = onPreviousWindow) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                contentDescription = stringResource(UiStrings.a11y_history_previous_window)
            )
        }
        OutlinedCard(onClick = onPickDate, modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AapsSpacing.medium, vertical = AapsSpacing.large),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(AapsSpacing.medium))
                Text(
                    text = uiState.dateText,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        FilledIconButton(onClick = onNextWindow, enabled = !uiState.isAtNow) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                contentDescription = stringResource(UiStrings.a11y_history_next_window)
            )
        }
    }
}
