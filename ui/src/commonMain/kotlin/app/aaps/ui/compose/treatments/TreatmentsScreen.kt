package app.aaps.ui.compose.treatments

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.ToolbarConfig
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.ContentContainer
import app.aaps.ui.compose.treatments.viewmodels.TreatmentsViewModel

/**
 * The journal: one list of every record, and filter chips for the list of each kind, where records are removed and
 * removed records can be shown.
 *
 * @param viewModel ViewModel containing all dependencies and child ViewModels
 * @param onNavigateBack Callback when back navigation is requested
 * @param bottomBar autoISF build: the bar of the home screen, it stays under this page
 */
@Composable
fun TreatmentsScreen(
    viewModel: TreatmentsViewModel,
    onNavigateBack: () -> Unit,
    bottomBar: @Composable () -> Unit = {}
) {
    val showExtendedBolus = viewModel.showExtendedBolusTab()
    val filters = remember(showExtendedBolus) { JournalFilter.entries.filter { it != JournalFilter.EXTENDED || showExtendedBolus } }
    var selectedName by rememberSaveable { mutableStateOf(JournalFilter.ALL.name) }
    val selected = JournalFilter.valueOf(selectedName)

    val defaultToolbarConfig = remember {
        ToolbarConfig(
            title = "",
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(CoreUiStrings.back)
                    )
                }
            },
            actions = { }
        )
    }
    // The list of a kind sets its own toolbar (selection, show removed); the list of every record has none
    var listToolbar by remember(selected) { mutableStateOf<ToolbarConfig?>(null) }
    val activeToolbar = listToolbar ?: defaultToolbarConfig
    val setToolbarConfig: (ToolbarConfig) -> Unit = { listToolbar = it }

    fun select(filter: JournalFilter) {
        // The bolus and the carbs chips show one list: what was selected on one must not be removed from the other
        if (filter != selected && (selected == JournalFilter.BOLUS || selected == JournalFilter.CARBS)) {
            viewModel.bolusCarbsViewModel.exitSelectionMode()
        }
        selectedName = filter.name
    }

    Scaffold(
        topBar = {
            AapsTopAppBar(
                title = { Text(activeToolbar.title.ifEmpty { stringResource(UiStrings.nav_treatments_log) }) },
                navigationIcon = { activeToolbar.navigationIcon() },
                actions = { activeToolbar.actions(this) }
            )
        },
        bottomBar = bottomBar
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            JournalFilterRow(filters, selected, ::select)

            key(selected) {
                when (selected) {
                    JournalFilter.ALL      -> {
                        val state by viewModel.journalViewModel.uiState.collectAsStateWithLifecycle()
                        ContentContainer(isLoading = state.isLoading, isEmpty = state.entries.isEmpty()) {
                            JournalList(state.entries, viewModel.rh, viewModel.translator, onOpen = ::select)
                        }
                    }

                    JournalFilter.BOLUS,
                    JournalFilter.CARBS    ->
                        BolusCarbsScreen(
                            viewModel = viewModel.bolusCarbsViewModel,
                            carbsOnly = selected == JournalFilter.CARBS,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )

                    JournalFilter.BASAL    ->
                        TempBasalScreen(
                            viewModel = viewModel.tempBasalViewModel,
                            profileFunction = viewModel.profileFunction,
                            activePlugin = viewModel.activePlugin,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )

                    JournalFilter.EXTENDED ->
                        ExtendedBolusScreen(
                            viewModel = viewModel.extendedBolusViewModel,
                            profileFunction = viewModel.profileFunction,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )

                    JournalFilter.TARGET   ->
                        TempTargetScreen(
                            viewModel = viewModel.tempTargetViewModel,
                            translator = viewModel.translator,
                            decimalFormatter = viewModel.decimalFormatter,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )

                    JournalFilter.PROFILE  ->
                        ProfileSwitchScreen(
                            viewModel = viewModel.profileSwitchViewModel,
                            decimalFormatter = viewModel.decimalFormatter,
                            uel = viewModel.uel,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )

                    JournalFilter.EVENTS   ->
                        CareportalScreen(
                            viewModel = viewModel.careportalViewModel,
                            translator = viewModel.translator,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )

                    JournalFilter.MODE     ->
                        RunningModeScreen(
                            viewModel = viewModel.runningModeViewModel,
                            translator = viewModel.translator,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )

                    JournalFilter.ACTIONS  ->
                        UserEntryScreen(
                            viewModel = viewModel.userEntryViewModel,
                            userEntryPresentationHelper = viewModel.userEntryPresentationHelper,
                            translator = viewModel.translator,
                            importExportPrefs = viewModel.importExportPrefs,
                            uel = viewModel.uel,
                            setToolbarConfig = setToolbarConfig,
                            onNavigateBack = onNavigateBack
                        )
                }
            }
        }
    }
}
