package app.aaps.ui.compose.quickWizard

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.keys.interfaces.ClientRole
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsFab
import app.aaps.core.ui.compose.AapsFloatingToolbar
import app.aaps.core.ui.compose.AapsFloatingToolbarDeleteButton
import app.aaps.core.ui.compose.AapsFloatingToolbarRow
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.ScreenMode
import app.aaps.core.ui.compose.clearFocusOnTap
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.masterEditingEnabled
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.ContentContainer
import app.aaps.ui.compose.components.ListReorderConfig
import app.aaps.ui.compose.components.ManagementList
import app.aaps.ui.compose.components.rememberListSelection
import app.aaps.ui.compose.quickWizard.viewmodels.QuickWizardManagementViewModel
import kotlinx.coroutines.launch

/**
 * Screen for managing QuickWizard entries.
 * Displays entries in a carousel with editor below and action buttons.
 *
 * @param viewModel ViewModel managing QuickWizard state and operations
 * @param onNavigateBack Callback to navigate back
 * @param onExecuteClick Callback to execute the current QuickWizard entry
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun QuickWizardManagementScreen(
    viewModel: QuickWizardManagementViewModel,
    initialMode: ScreenMode = ScreenMode.EDIT,
    onNavigateBack: () -> Unit = {},
    onRequestEditMode: () -> Unit = {},
    onExecuteClick: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    // On a client whose master is unreachable, force VIEW-ONLY so QuickWizard (synced config) edits can't be
    // made while they couldn't sync. DERIVED from current state (no setScreenMode side-effect) → deterministic
    // at startup and flips the instant reachability changes. Master is never gated. Both edits AND the
    // master-bound Execute FAB are gated by this on a client.
    val editingEnabled = masterEditingEnabled()
    // Running a QuickWizard is a caregiver's here (this screen needs one to open); changing the entries is an admin's.
    // Below admin the screen stays VIEW-ONLY, like an unreachable master.
    val canDefine = LocalClientRole.current.allows(ClientRole.Admin)
    val isPlayMode = uiState.screenMode == ScreenMode.PLAY || !editingEnabled || !canDefine

    // Set initial screen mode
    LaunchedEffect(initialMode) {
        viewModel.setScreenMode(initialMode)
    }

    // State to trigger pager scroll (set by navigation event, consumed by pager)
    var scrollToPage by remember { mutableStateOf<Int?>(null) }

    // Observe side effects
    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is QuickWizardManagementViewModel.SideEffect.ScrollToEntry -> {
                    scrollToPage = effect.index
                }
            }
        }
    }

    // autoISF build: the page of one quick bolus is open
    var opened by rememberSaveable { mutableStateOf(false) }

    // Dialog states
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showUnsavedChangesDialog by remember { mutableStateOf(false) }
    // From the page of one quick bolus back to the list, from the list back to where the user came from
    fun leave() {
        if (opened) opened = false else onNavigateBack()
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        val entry = uiState.entries.getOrNull(uiState.selectedIndex)
        OkCancelDialog(
            title = stringResource(CoreUiStrings.removerecord),
            message = stringResource(CoreUiStrings.value_question, stringResource(CoreUiStrings.value_with_unit, stringResource(CoreUiStrings.delete), entry?.buttonText() ?: "")),
            onConfirm = {
                viewModel.deleteCurrentEntry()
                showDeleteDialog = false
                opened = false
            },
            onDismiss = { showDeleteDialog = false }
        )
    }

    // Unsaved changes confirmation dialog
    if (showUnsavedChangesDialog) {
        OkCancelDialog(
            title = stringResource(CoreUiStrings.unsaved_changes),
            message = stringResource(UiStrings.save_changes_question),
            onConfirm = {
                viewModel.saveCurrentEntry()
                showUnsavedChangesDialog = false
                leave()
            },
            onDismiss = {
                showUnsavedChangesDialog = false
                // Not saved: the editor goes back to what is stored
                viewModel.selectEntry(uiState.selectedIndex)
                leave()
            }
        )
    }

    // Non-null working order == reorder ("sort") mode is on.
    val reorderOrder by viewModel.reorderOrder.collectAsStateWithLifecycle()
    val isReorderMode = reorderOrder != null
    val canEnterReorder = !isPlayMode && editingEnabled && viewModel.canReorder()
    val scope = rememberCoroutineScope()

    // Back leaves sort mode rather than the screen, so a reshuffle isn't silently discarded. Takes
    // precedence over the unsaved-changes handler below: sorting does not touch the editor.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = isReorderMode,
        onBackCompleted = { viewModel.cancelReorder() }
    )

    // Back button handler - check for unsaved changes (skip in PLAY mode)
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !isReorderMode,
        onBackCompleted = {
            if (!isPlayMode && viewModel.hasUnsavedChanges()) {
                showUnsavedChangesDialog = true
            } else {
                leave()
            }
        }
    )

    // The view model outlives the screen, so an uncommitted order would otherwise resurrect the mode.
    DisposableEffect(Unit) {
        onDispose { viewModel.cancelReorder() }
    }

    val showsEntry = opened && !isReorderMode && uiState.selectedIndex in uiState.entries.indices

    AapsTheme {
        Scaffold(
            topBar = {
                if (isReorderMode) {
                    AapsTopAppBar(
                        title = { Text(stringResource(CoreUiStrings.reorder)) },
                        navigationIcon = {
                            IconButton(onClick = { viewModel.cancelReorder() }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(CoreUiStrings.cancel)
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { scope.launch { viewModel.commitReorder() } }) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = stringResource(CoreUiStrings.ok)
                                )
                            }
                        }
                    )
                } else {
                    AapsTopAppBar(
                        title = { Text(if (showsEntry) uiState.entries[uiState.selectedIndex].buttonText().ifEmpty { "?" } else stringResourceOrNull(ElementType.QUICK_WIZARD_MANAGEMENT.label()) ?: "") },
                        navigationIcon = {
                            IconButton(onClick = {
                                if (!isPlayMode && viewModel.hasUnsavedChanges()) {
                                    showUnsavedChangesDialog = true
                                } else {
                                    leave()
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(CoreUiStrings.back)
                                )
                            }
                        },
                        actions = {
                            if (isPlayMode) {
                                // Edit mode button (shown in PLAY mode, to a role that may change the entries)
                                if (canDefine) IconButton(onClick = onRequestEditMode, enabled = editingEnabled) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = stringResource(CoreUiStrings.switch_to_edit)
                                    )
                                }
                            } else {
                                // Save button (shown when editor has unsaved changes in EDIT mode)
                                if (uiState.entries.isNotEmpty() && uiState.hasUnsavedChanges) {
                                    IconButton(onClick = {
                                        focusManager.clearFocus()
                                        viewModel.saveCurrentEntry()
                                    }) {
                                        Icon(
                                            imageVector = Icons.Default.Save,
                                            contentDescription = stringResource(CoreUiStrings.save),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (!showsEntry) {
                                    // A button as well as the long-press: the long-press is
                                    // undiscoverable on its own, and this is the only route a screen
                                    // reader can take.
                                    IconButton(
                                        onClick = {
                                            focusManager.clearFocus()
                                            viewModel.enterReorderMode()
                                        },
                                        enabled = canEnterReorder
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.SwapVert,
                                            contentDescription = stringResource(CoreUiStrings.reorder)
                                        )
                                    }
                                    IconButton(onClick = {
                                        viewModel.addNewEntry()
                                        opened = true
                                    }) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = stringResource(CoreUiStrings.add)
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }
        ) { paddingValues ->
            Column(modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)) {
                MasterOfflineBanner(editingEnabled = editingEnabled)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clearFocusOnTap(focusManager)
                ) {
                    ContentContainer(
                        isLoading = uiState.isLoading,
                        isEmpty = uiState.entries.isEmpty(),
                        emptyContent = {
                            QuickBolusEmpty(
                                onCreate = if (isPlayMode) null else {
                                    {
                                        viewModel.addNewEntry()
                                        opened = true
                                    }
                                }
                            )
                        }
                    ) {
                        val cardCount = uiState.entries.size

                        // Use saved card index from ViewModel (survives rotation via @Singleton)
                        val selection = rememberListSelection(
                            initialPage = uiState.currentCardIndex.coerceIn(0, (cardCount - 1).coerceAtLeast(0)),
                            pageCount = { cardCount }
                        )

                        // Handle scroll to page request (e.g., after adding new entry)
                        LaunchedEffect(scrollToPage, cardCount) {
                            scrollToPage?.let { page ->
                                if (page < cardCount && !isReorderMode) {
                                    selection.select(page)
                                    scrollToPage = null
                                }
                            }
                        }

                        // Settle on the card that was moved once sorting is over. Keyed on the stored
                        // index rather than the mode, so toggling the mode never starts or cancels a
                        // scroll of its own.
                        LaunchedEffect(uiState.currentCardIndex) {
                            if (!isReorderMode && selection.currentPage != uiState.currentCardIndex) {
                                selection.select(uiState.currentCardIndex.coerceIn(0, (cardCount - 1).coerceAtLeast(0)))
                            }
                        }

                        LaunchedEffect(selection.currentPage) {
                            if (isReorderMode) return@LaunchedEffect
                            viewModel.updateCurrentCardIndex(selection.currentPage)
                            viewModel.selectEntry(selection.currentPage)
                        }

                        Column(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val workingOrder = reorderOrder
                            val moveEarlierLabel = stringResource(CoreUiStrings.carousel_move_earlier)
                            val moveLaterLabel = stringResource(CoreUiStrings.carousel_move_later)

                            if (!showsEntry) Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = AapsSpacing.medium)
                            ) {
                                Text(
                                    text = stringResource(UiStrings.quick_intro),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = AapsSpacing.extraLarge, end = AapsSpacing.extraLarge, bottom = AapsSpacing.large)
                                )
                                ManagementList(
                                    selection = selection,
                                    itemCount = cardCount,
                                    reorder = workingOrder?.let { order ->
                                        ListReorderConfig(
                                            itemCount = order.size,
                                            itemKey = { page -> order[page] },
                                            onMove = viewModel::moveReorderItem,
                                            moveEarlierLabel = moveEarlierLabel,
                                            moveLaterLabel = moveLaterLabel,
                                            positionDescription = { page -> viewModel.rh.gs(CoreUiStrings.carousel_position_description, page + 1, order.size) }
                                        )
                                    }
                                ) { itemState ->
                                    // While sorting, the row shows the entry the working order puts there, not the one at
                                    // that index in the stored list.
                                    uiState.entries.getOrNull(workingOrder?.getOrNull(itemState.page) ?: itemState.page)?.let { entry ->
                                        QuickWizardRow(
                                            entry = entry,
                                            orderButtons = itemState.orderButtons,
                                            onClick = if (itemState.isReordering) null else {
                                                {
                                                    selection.select(itemState.page)
                                                    opened = true
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            else Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                ListGroup(modifier = Modifier.padding(top = AapsSpacing.medium)) { QuickWizardRow(uiState.entries[uiState.selectedIndex]) }
                                if (!isPlayMode) {
                                    QuickWizardEditor(
                                        mode = uiState.editorMode,
                                        buttonText = uiState.editorButtonText,
                                        insulin = uiState.editorInsulin,
                                        carbs = uiState.editorCarbs,
                                        carbTime = uiState.editorCarbTime,
                                        validFrom = uiState.editorValidFrom,
                                        validTo = uiState.editorValidTo,
                                        useBG = uiState.editorUseBG,
                                        useCOB = uiState.editorUseCOB,
                                        useIOB = uiState.editorUseIOB,
                                        usePositiveIOBOnly = uiState.editorUsePositiveIOBOnly,
                                        useTrend = uiState.editorUseTrend,
                                        useSuperBolus = uiState.editorUseSuperBolus,
                                        useTempTarget = uiState.editorUseTempTarget,
                                        useAlarm = uiState.editorUseAlarm,
                                        percentage = uiState.editorPercentage,
                                        devicePhone = uiState.editorDevicePhone,
                                        deviceWatch = uiState.editorDeviceWatch,
                                        useEcarbs = uiState.editorUseEcarbs,
                                        time = uiState.editorTime,
                                        duration = uiState.editorDuration,
                                        carbs2 = uiState.editorCarbs2,
                                        showSuperBolusOption = uiState.showSuperBolusOption,
                                        showWearOptions = uiState.showWearOptions,
                                        maxCarbs = viewModel.getMaxCarbs(),
                                        maxInsulin = viewModel.getMaxInsulin(),
                                        rh = viewModel.rh,
                                        onModeChange = viewModel::updateMode,
                                        onButtonTextChange = viewModel::updateButtonText,
                                        onInsulinChange = viewModel::updateInsulin,
                                        onCarbsChange = viewModel::updateCarbs,
                                        onCarbTimeChange = viewModel::updateCarbTime,
                                        onValidFromChange = viewModel::updateValidFrom,
                                        onValidToChange = viewModel::updateValidTo,
                                        onUseBGChange = viewModel::updateUseBG,
                                        onUseCOBChange = viewModel::updateUseCOB,
                                        onUseIOBChange = viewModel::updateUseIOB,
                                        onUsePositiveIOBOnlyChange = viewModel::updateUsePositiveIOBOnly,
                                        onUseTrendChange = viewModel::updateUseTrend,
                                        onUseSuperBolusChange = viewModel::updateUseSuperBolus,
                                        onUseTempTargetChange = viewModel::updateUseTempTarget,
                                        onUseAlarmChange = viewModel::updateUseAlarm,
                                        onPercentageChange = viewModel::updatePercentage,
                                        onDevicePhoneChange = viewModel::updateDevicePhone,
                                        onDeviceWatchChange = viewModel::updateDeviceWatch,
                                        onUseEcarbsChange = viewModel::updateUseEcarbs,
                                        onTimeChange = viewModel::updateTime,
                                        onDurationChange = viewModel::updateDuration,
                                        onCarbs2Change = viewModel::updateCarbs2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                // Extra space for floating toolbar
                                Spacer(modifier = Modifier.height(AapsSpacing.fabClearance))
                            }
                        }
                    }

                    // Floating Toolbar with FAB (M3 style) — both are absolutely positioned over the
                    // cards, so they are hidden while sorting rather than left floating over the sort controls.
                    if (showsEntry) AapsFloatingToolbarRow(modifier = Modifier.align(Alignment.BottomCenter)) {
                        // Floating Toolbar — hidden in PLAY mode
                        if (!isPlayMode) {
                            AapsFloatingToolbar {
                                // Clone button
                                IconButton(
                                    onClick = { viewModel.cloneCurrentEntry() },
                                    enabled = uiState.entries.isNotEmpty()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = stringResource(UiStrings.clone_label)
                                    )
                                }
                                AapsFloatingToolbarDeleteButton(
                                    onClick = { showDeleteDialog = true },
                                    enabled = uiState.entries.isNotEmpty(),
                                    contentDescription = stringResource(UiStrings.remove_label)
                                )
                            }
                        }

                        // FAB for Execute/Play. Hidden on a client whose master is unreachable — executing a
                        // QuickWizard is a (remote) action that couldn't be delivered.
                        if (editingEnabled && uiState.entries.isNotEmpty()) {
                            // Name the entry this will run. The button acts on whichever card the
                            // carousel has centred, and the carousel tells a screen reader nothing
                            // about which that is, so "Execute" alone asked the user to deliver a
                            // bolus without saying which one. Reads "Breakfast, Execute".
                            val selectedName = uiState.entries.getOrNull(uiState.selectedIndex)?.buttonText() ?: ""
                            AapsFab(
                                onClick = { onExecuteClick(uiState.selectedGuid) },
                                modifier = Modifier.semantics { contentDescription = selectedName }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(UiStrings.execute_label)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** autoISF build: says what a quick bolus is for and how to begin, where there was only "no records". */
@Composable
private fun QuickBolusEmpty(onCreate: (() -> Unit)?) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.large, Alignment.CenterVertically),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(AapsSpacing.xxLarge)
    ) {
        Icon(ElementType.QUICK_WIZARD.icon(), contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(UiStrings.quick_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(stringResource(UiStrings.quick_empty_text), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (onCreate != null) Button(onClick = onCreate) { Text(stringResource(UiStrings.quick_create)) }
    }
}
