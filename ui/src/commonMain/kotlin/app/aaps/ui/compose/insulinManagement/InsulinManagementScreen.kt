package app.aaps.ui.compose.insulinManagement

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.ui.ConfirmationLine
import app.aaps.core.graph.InsulinGraphCompose
import app.aaps.core.interfaces.insulin.InsulinType
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.keys.interfaces.ClientRole
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsFab
import app.aaps.core.ui.compose.AapsFloatingToolbar
import app.aaps.core.ui.compose.AapsFloatingToolbarDeleteButton
import app.aaps.core.ui.compose.AapsFloatingToolbarRow
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.NoticeCard
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.ScreenMode
import app.aaps.core.ui.compose.clearFocusOnTap
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.dialogs.OkDialog
import app.aaps.core.ui.compose.icons.IcPluginInsulin
import app.aaps.core.ui.compose.insulin.ConcentrationDropdown
import app.aaps.core.ui.compose.masterEditingEnabled
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.ManagementList
import app.aaps.ui.compose.components.rememberListSelection

/**
 * Main insulin management screen with carousel and editor.
 * Follows the same carousel pattern as TempTargetManagementScreen and ProfileManagementScreen.
 *
 * @param viewModel ViewModel managing state and business logic
 * @param initialMode Initial screen mode (PLAY for activation, EDIT for management)
 * @param onNavigateBack Lambda to handle back navigation
 * @param onRequestEditMode Lambda to request switching to EDIT mode (triggers protection check)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsulinManagementScreen(
    viewModel: InsulinManagementViewModel,
    initialMode: ScreenMode = ScreenMode.EDIT,
    onNavigateBack: () -> Unit,
    onRequestEditMode: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    // On a client whose master is unreachable, force VIEW-ONLY so insulin (synced config) edits can't be made
    // while they couldn't sync. DERIVED from current state (no setScreenMode side-effect) → deterministic at
    // startup and flips the instant reachability changes. Master is never gated. Both edits AND the
    // master-bound Activate FAB (a client→master command) are gated by this on a client.
    val editingEnabled = masterEditingEnabled()
    // Activating an insulin needs a caregiver, which this screen already needs to open; changing the insulin list is an
    // admin's. Below admin the screen stays VIEW-ONLY, like an unreachable master.
    val canDefine = LocalClientRole.current.allows(ClientRole.Admin)
    val isPlayMode = uiState.screenMode == ScreenMode.PLAY || !editingEnabled || !canDefine

    // Set initial mode
    LaunchedEffect(initialMode) {
        viewModel.setScreenMode(initialMode)
    }

    val suffixDisplay = viewModel.insulinManager.buildDisplaySuffix(
        nickname = uiState.editorNickname.trim(),
        peak = uiState.editorPeakMinutes,
        dia = uiState.editorDiaHours,
        concentration = uiState.editorConcentration.value,
        excludeIndex = uiState.currentCardIndex
    )

    // Derived state (reactive — recomputed when uiState changes)
    val stored = uiState.insulins.getOrNull(uiState.currentCardIndex)
    val hasUnsavedChanges = viewModel.hasUnsavedChanges()
    val isCurrentActive = stored?.insulinLabel == uiState.activeInsulinLabel
    val canDelete = uiState.insulins.size > 1 && !isCurrentActive

    // Dialog states
    var showDeleteDialog by remember { mutableStateOf(false) }

    // The MASTER's prepared activation confirmation (bolusId + its lines), set via the ShowConfirmation side effect.
    var activationConfirmation by remember { mutableStateOf<Pair<Long, List<ConfirmationLine>>?>(null) }

    // Scroll-to-page state for programmatic scrolling
    var scrollToPage by remember { mutableStateOf<Int?>(null) }

    // Lifecycle-aware refresh
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshData()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Collect side effects
    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is InsulinManagementViewModel.SideEffect.ScrollToInsulin -> {
                    scrollToPage = effect.index
                }

                is InsulinManagementViewModel.SideEffect.NavigateBack -> {
                    onNavigateBack()
                }

                is InsulinManagementViewModel.SideEffect.ShowConfirmation -> {
                    activationConfirmation = effect.bolusId to effect.lines
                }
            }
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        val insulinName = uiState.insulins.getOrNull(uiState.currentCardIndex)?.insulinLabel ?: ""
        OkCancelDialog(
            title = stringResource(CoreUiStrings.removerecord),
            message = insulinName,
            onConfirm = {
                viewModel.deleteCurrentInsulin()
                showDeleteDialog = false
            },
            onDismiss = { showDeleteDialog = false }
        )
    }

    // Activate confirmation dialog — renders the MASTER's prepared lines (set via ShowConfirmation after prepare()).
    activationConfirmation?.let { (bolusId, lines) ->
        ElementConfirmationDialog(
            elementType = ElementType.INSULIN_MANAGEMENT,
            lines = lines,
            onConfirm = {
                viewModel.commit(bolusId)
                activationConfirmation = null
            },
            onDismiss = { activationConfirmation = null }
        )
    }

    // External (client→master sync) update arrived while the user has unsaved edits
    if (uiState.externalUpdatePending) {
        OkCancelDialog(
            title = stringResource(UiStrings.insulin_external_update_title),
            message = stringResource(UiStrings.insulin_external_update_message),
            icon = IcPluginInsulin,
            onConfirm = { viewModel.acceptExternalUpdate() },
            onDismiss = { viewModel.dismissExternalUpdate() }
        )
    }

    // Unsaved changes dialog
    if (uiState.pendingNavigation != null) {
        UnsavedChangesDialog(
            onSave = { viewModel.saveAndProceed() },
            onDiscard = { viewModel.discardAndProceed() },
            onCancel = { viewModel.dismissPendingNavigation() }
        )
    }

    Scaffold(
        topBar = {
            AapsTopAppBar(
                title = { Text(stringResource(CoreUiStrings.insulin_label)) },
                navigationIcon = {
                    IconButton(onClick = { viewModel.requestBack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(CoreUiStrings.back)
                        )
                    }
                },
                actions = {
                    if (isPlayMode) {
                        // Without this the screen is a dead end: it opens read only, and the caller
                        // hands down the mode it was itself in, so arriving from a screen in PLAY
                        // left no way to ask for EDIT and no way to reach the protection check.
                        // Only for a role that may change the insulin list.
                        if (canDefine) IconButton(onClick = onRequestEditMode, enabled = editingEnabled) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(CoreUiStrings.switch_to_edit)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.saveCurrentInsulin()
                            },
                            enabled = hasUnsavedChanges
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = stringResource(CoreUiStrings.save)
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            return@Scaffold
        }

        val insulins = uiState.insulins
        val cardCount = insulins.size

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .clearFocusOnTap(focusManager)
        ) {
            // The list and what is under it scroll together: a long list would leave no room for the rest
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = AapsSpacing.medium)
            ) {
                MasterOfflineBanner(editingEnabled = editingEnabled)
                if (cardCount > 0) {
                    val selection = rememberListSelection(
                        initialPage = uiState.currentCardIndex.coerceIn(0, (cardCount - 1).coerceAtLeast(0)),
                        pageCount = { cardCount }
                    )

                    LaunchedEffect(selection.currentPage) { viewModel.updateCurrentCardIndex(selection.currentPage) }

                    // Back to the insulin with the unsaved changes when the question about them was answered with Cancel
                    LaunchedEffect(uiState.pendingNavigation, uiState.currentCardIndex) {
                        if (uiState.pendingNavigation == null) selection.select(uiState.currentCardIndex)
                    }

                    // Handle programmatic scroll
                    LaunchedEffect(scrollToPage, cardCount) {
                        scrollToPage?.let { page ->
                            if (page < cardCount) {
                                selection.select(page)
                                scrollToPage = null
                            }
                        }
                    }

                    ManagementList(selection = selection, itemCount = cardCount) { itemState ->
                        val iCfg = insulins[itemState.page]
                        InsulinRow(
                            iCfg = iCfg,
                            isActive = iCfg.insulinLabel == uiState.activeInsulinLabel,
                            isSelected = itemState.isSelected,
                            onClick = { selection.select(itemState.page) }
                        )
                    }

                    // autoISF build: how the chosen insulin acts, also where nothing can be changed. The insulin in use
                    // cannot be changed at all, so instead of a row of grey fields it says so and offers a copy.
                    val readOnly = isPlayMode || isCurrentActive
                    if (readOnly) {
                        val shown = viewModel.buildEditorICfg()
                        ListGroup {
                            Column(modifier = Modifier.padding(AapsSpacing.large), verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                                Text(
                                    text = stringResource(UiStrings.insulin_how_it_acts, stored?.insulinLabel ?: ""),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                InsulinGraphCompose(iCfg = shown, modifier = Modifier.fillMaxWidth().height(200.dp))
                            }
                        }
                        if (!isPlayMode) NoticeCard(
                            icon = Icons.Default.Lock,
                            title = stringResource(UiStrings.insulin_active_locked),
                            text = stringResource(UiStrings.insulin_active_locked_text)
                        ) {
                            OutlinedButton(onClick = { viewModel.addNewInsulin() }) { Text(stringResource(UiStrings.insulin_make_copy)) }
                        }
                        Spacer(modifier = Modifier.height(AapsSpacing.fabClearance))
                    }

                    // Editor section (only in EDIT mode)
                    if (!readOnly) {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                        ) {
                            Spacer(modifier = Modifier.height(8.dp))

                            // Name field
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = uiState.editorNickname,
                                    onValueChange = { viewModel.updateEditorNickname(it) },
                                    label = { Text(stringResource(CoreUiStrings.insulin_nickname_label)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = suffixDisplay,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }

                            if (viewModel.concentrationEnabled) {
                                Spacer(modifier = Modifier.height(12.dp))

                                // Concentration dropdown
                                ConcentrationDropdown(
                                    selected = uiState.editorConcentration,
                                    concentrations = viewModel.concentrationList(),
                                    onSelect = { viewModel.updateEditorConcentration(it) }
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Peak editor
                            NumberInputRow(
                                labelRef = CoreUiStrings.peak_label,
                                value = uiState.editorPeakMinutes.toDouble(),
                                onValueChange = { viewModel.updateEditorPeak(it.toInt()) },
                                valueRange = viewModel.peakRange(),
                                step = 1.0,
                                unitLabel = CoreUiStrings.units_min,
                                modifier = Modifier.fillMaxWidth()
                            )

                            // "Load peak from" preset chips
                            PeakPresetChips(
                                presets = viewModel.presetList(),
                                onPresetClick = { viewModel.loadPeakFromPreset(it) },
                                brands = INSULIN_BRANDS,
                                onBrandClick = { viewModel.loadPeakFromBrand(it) }
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // DIA editor
                            NumberInputRow(
                                labelRef = CoreUiStrings.dia_label,
                                value = uiState.editorDiaHours,
                                onValueChange = { viewModel.updateEditorDia(it) },
                                valueRange = viewModel.diaRange(),
                                step = 0.1,
                                decimalPlaces = 1,
                                unitLabel = CoreUiStrings.units_hours,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            // Insulin activity graph
                            val editorICfg = viewModel.buildEditorICfg()
                            InsulinGraphCompose(
                                iCfg = editorICfg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(250.dp)
                            )

                            // Bottom spacing for floating toolbar
                            Spacer(modifier = Modifier.height(AapsSpacing.fabClearance))
                        }
                    }
                }
            }

            // Floating toolbar + FAB at bottom
            if (cardCount > 0) {
                AapsFloatingToolbarRow(modifier = Modifier.align(Alignment.BottomCenter)) {
                    if (!isPlayMode) {
                        // Toolbar pill (only in EDIT mode)
                        AapsFloatingToolbar {
                            // Add
                            IconButton(onClick = { viewModel.addNewInsulin() }) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = stringResource(UiStrings.a11y_add_new_insulin)
                                )
                            }
                            AapsFloatingToolbarDeleteButton(
                                onClick = { showDeleteDialog = true },
                                enabled = canDelete,
                                contentDescription = stringResource(UiStrings.a11y_delete_current_insulin)
                            )
                        }
                    }
                    val currentIcfgConcentration = uiState.insulins.getOrNull(uiState.currentCardIndex)?.concentration ?: 0.0
                    val activeConcentration = uiState.activeConcentration
                    // Activate is a client→master command (prepareActivation relays via BatchExecutor) — hide it
                    // when the master is unreachable, since it couldn't be delivered (editingEnabled == "can
                    // reach the master"). On a master, editingEnabled is always true.
                    // Show only when: a running insulin is known (activeConcentration != null — a null means
                    // "unresolved/no active profile" and must never light the FAB), the selected insulin is not
                    // already the active one (re-activating it is a no-op), and its concentration matches the
                    // running concentration (changing concentration is a physical change, not settable here).
                    if (editingEnabled && !isCurrentActive && activeConcentration != null && currentIcfgConcentration == activeConcentration)
                    // Activate FAB
                        AapsFab(
                            onClick = {
                                if (!hasUnsavedChanges) {
                                    viewModel.prepareActivation()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = stringResource(CoreUiStrings.activate_insulin)
                            )
                        }
                }
            }
        }
    }
}

// --- Unsaved Changes Dialog ---

@Composable
private fun UnsavedChangesDialog(
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(CoreUiStrings.unsaved_changes)) },
        text = { Text(stringResource(CoreUiStrings.unsaved_changes_message)) },
        confirmButton = {
            FilledTonalButton(onClick = onSave) {
                Text(stringResource(CoreUiStrings.save))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onCancel) {
                    Text(stringResource(CoreUiStrings.cancel))
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onDiscard) {
                    Text(stringResource(CoreUiStrings.discard))
                }
            }
        }
    )
}

// --- "Load peak from" preset chips ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeakPresetChips(
    presets: List<InsulinType>,
    onPresetClick: (InsulinType) -> Unit,
    /** autoISF build: trade names, each with the peak of its template, see [InsulinBrand] */
    brands: List<InsulinBrand> = emptyList(),
    onBrandClick: (InsulinBrand) -> Unit = {}
) {
    var showInfo by remember { mutableStateOf(false) }

    if (showInfo) {
        val parts = presets.map { preset ->
            Triple(stringResource(preset.label), stringResource(preset.comment), stringResource(CoreUiStrings.format_mins, preset.peakMinutes))
        }
        val message = buildAnnotatedString {
            parts.forEachIndexed { index, (label, comment, peak) ->
                if (index > 0) append("\n\n")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(label) }
                append("\n$comment — $peak")
            }
        }
        OkDialog(
            title = stringResource(UiStrings.load_peak_from),
            message = message,
            icon = IcPluginInsulin,
            onDismiss = { showInfo = false }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
        ) {
            Text(
                text = stringResource(UiStrings.load_peak_from),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = stringResource(CoreUiStrings.carousel_show_card),
                modifier = Modifier
                    .size(16.dp)
                    .clickable { showInfo = true },
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                AssistChip(
                    onClick = { onPresetClick(preset) },
                    label = { Text(stringResource(preset.label)) }
                )
            }
            brands.forEach { brand ->
                AssistChip(
                    onClick = { onBrandClick(brand) },
                    label = { Text(stringResource(UiStrings.insulin_brand_preset, brand.name, stringResource(CoreUiStrings.format_mins, brand.template.peakMinutes))) }
                )
            }
        }
    }
}

// --- Concentration Dropdown ---

