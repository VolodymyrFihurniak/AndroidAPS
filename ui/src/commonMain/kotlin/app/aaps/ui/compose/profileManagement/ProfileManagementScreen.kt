package app.aaps.ui.compose.profileManagement

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.aaps.core.graph.profile.ProfileCompareContent
import app.aaps.core.graph.profile.ProfileSingleContent
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.ScreenMode
import app.aaps.core.ui.compose.bottomBarSafeArea
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.ContentContainer
import app.aaps.ui.compose.components.ListItemState
import app.aaps.ui.compose.components.ListReorderConfig
import app.aaps.ui.compose.components.ManagementList
import app.aaps.ui.compose.components.rememberListSelection
import app.aaps.ui.compose.profileManagement.viewmodels.ProfileManagementViewModel
import kotlinx.coroutines.launch

/**
 * Screen for managing local profiles.
 * autoISF build: a list of all profiles, and a page for each with its curves and what can be done with it.
 *
 * @param viewModel ViewModel managing profile state and operations
 * @param onNavigateBack Callback to navigate back
 * @param onEditProfile Callback when user wants to edit a profile (receives profile index)
 * @param onActivateProfile Callback when user wants to activate a profile (receives profile index)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProfileManagementScreen(
    viewModel: ProfileManagementViewModel,
    initialMode: ScreenMode = ScreenMode.EDIT,
    onNavigateBack: () -> Unit = {},
    onRequestEditMode: () -> Unit = {},
    onEditProfile: (Int) -> Unit = {},
    onActivateProfile: (Int) -> Unit = {},
    onAddProfile: () -> Unit = {},
    onInsulinManager: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isPlayMode = uiState.screenMode == ScreenMode.PLAY

    // Non-null working order == reorder ("sort") mode is on. Modelled as a flag rather than a third
    // ScreenMode, which is documented as a one-way PLAY -> EDIT switch.
    val reorderOrder by viewModel.reorderOrder.collectAsStateWithLifecycle()
    val isReorderMode = reorderOrder != null
    val canReorder = !isPlayMode && uiState.profileNames.size > 1
    val scope = rememberCoroutineScope()

    // Back leaves sort mode rather than the screen, so a reshuffle isn't silently discarded.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = isReorderMode,
        onBackCompleted = { viewModel.cancelReorder() }
    )

    // The view model is activity-scoped, so an uncommitted order would otherwise survive until the
    // screen is reopened — dropping the user straight back into sort mode with a stale order.
    DisposableEffect(Unit) {
        onDispose { viewModel.cancelReorder() }
    }

    // Set initial screen mode
    LaunchedEffect(initialMode) {
        viewModel.setScreenMode(initialMode)
    }

    // The page of one profile is open. Only while there is one to show.
    var opened by rememberSaveable { mutableStateOf(false) }
    val showsProfile = opened && !isReorderMode && uiState.selectedProfile != null
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = showsProfile,
        onBackCompleted = { opened = false }
    )

    // Dialog states
    var showDeleteDialog by remember { mutableStateOf(false) }
    var profileToDelete by remember { mutableStateOf<Int?>(null) }
    var showCloneDialog by remember { mutableStateOf(false) }
    var profileToClone by remember { mutableStateOf<Int?>(null) }

    // Delete confirmation dialog
    if (showDeleteDialog && profileToDelete != null) {
        val profileName = uiState.profileNames.getOrNull(profileToDelete!!) ?: ""
        OkCancelDialog(
            title = stringResource(CoreUiStrings.removerecord),
            message = stringResource(UiStrings.confirm_remove_profile, profileName),
            onConfirm = {
                profileToDelete?.let { viewModel.removeProfile(it) }
                opened = false
                showDeleteDialog = false
                profileToDelete = null
            },
            onDismiss = {
                showDeleteDialog = false
                profileToDelete = null
            }
        )
    }

    // Clone confirmation dialog
    if (showCloneDialog && profileToClone != null) {
        val profileName = uiState.profileNames.getOrNull(profileToClone!!) ?: ""
        OkCancelDialog(
            title = stringResource(UiStrings.clone_label),
            message = stringResource(UiStrings.confirm_clone_profile, profileName),
            onConfirm = {
                profileToClone?.let { viewModel.cloneProfile(it) }
                showCloneDialog = false
                profileToClone = null
            },
            onDismiss = {
                showCloneDialog = false
                profileToClone = null
            }
        )
    }

    val currentIndex = uiState.currentProfileIndex
    val currentName = uiState.profileNames.getOrNull(currentIndex) ?: ""
    val isCurrentActive = currentName == uiState.activeProfileName

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.snackbarEvent.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    AapsTheme {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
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
                        title = { Text(if (showsProfile) currentName else stringResourceOrNull(ElementType.PROFILE_MANAGEMENT.label()) ?: "") },
                        navigationIcon = {
                            IconButton(onClick = { if (showsProfile) opened = false else onNavigateBack() }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(CoreUiStrings.back)
                                )
                            }
                        },
                        actions = {
                            if (isPlayMode) {
                                // The switch-to-edit action belongs to the auth-gated PLAY mode. An
                                // unpaired client is read-only for a different reason (no master to send
                                // edits to) and the view model refuses the switch, so it gets no action
                                // here at all.
                                if (uiState.editAllowed) {
                                    IconButton(onClick = onRequestEditMode) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = stringResource(CoreUiStrings.switch_to_edit)
                                        )
                                    }
                                }
                            } else if (showsProfile) {
                                IconButton(onClick = {
                                    profileToClone = currentIndex
                                    showCloneDialog = true
                                }) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = stringResource(UiStrings.clone_label)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        profileToDelete = currentIndex
                                        showDeleteDialog = true
                                    },
                                    enabled = uiState.profileNames.size > 1 && !isCurrentActive
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = stringResource(UiStrings.remove_label)
                                    )
                                }
                            } else {
                                // A button as well as the long-press: the long-press is undiscoverable
                                // on its own, and this is the only route a screen reader can take.
                                IconButton(onClick = { viewModel.enterReorderMode() }, enabled = canReorder) {
                                    Icon(
                                        imageVector = Icons.Filled.SwapVert,
                                        contentDescription = stringResource(CoreUiStrings.reorder)
                                    )
                                }
                                IconButton(onClick = onAddProfile) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = stringResource(UiStrings.add_new_profile)
                                    )
                                }
                            }
                        }
                    )
                }
            },
            bottomBar = {
                // Under the page and not over its curves. An unpaired client gets no "turn on": that is a command the
                // master has to run, and there is no master to send it to.
                if (showsProfile && (!isPlayMode || uiState.commandsAllowed)) FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bottomBarSafeArea()
                        .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
                ) {
                    if (!isPlayMode) OutlinedButton(
                        onClick = { onEditProfile(currentIndex) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(stringResource(UiStrings.edit_label), textAlign = TextAlign.Center) }
                    if (uiState.commandsAllowed) Button(
                        onClick = { onActivateProfile(currentIndex) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(stringResource(if (isCurrentActive) UiStrings.profile_change_percent else UiStrings.profile_turn_on), textAlign = TextAlign.Center) }
                }
            }
        ) { paddingValues ->
            ContentContainer(
                isLoading = uiState.isLoading,
                isEmpty = uiState.profileNames.isEmpty(),
                modifier = Modifier.padding(paddingValues)
            ) {
                val row: @Composable (Int, ListItemState?) -> Unit = { index, itemState ->
                    val name = uiState.profileNames.getOrNull(index) ?: ""
                    val isActive = name == uiState.activeProfileName
                    ProfileRow(
                        profileName = name,
                        basalSum = uiState.basalSums.getOrNull(index) ?: 0.0,
                        isActive = isActive,
                        hasErrors = uiState.profileErrors.getOrNull(index)?.isNotEmpty() == true,
                        pumpIncompatible = uiState.pumpWarnings.getOrNull(index) == true,
                        activeProfileSwitch = if (isActive) uiState.activeProfileSwitch else null,
                        nextProfileName = if (isActive) uiState.nextProfileName else null,
                        temporarySwitch = if (isActive) uiState.temporarySwitch else null,
                        formatBasalSum = viewModel::formatBasalSum,
                        orderButtons = itemState?.orderButtons,
                        onLongClick = if (canReorder) {
                            {
                                viewModel.selectProfile(index)
                                viewModel.enterReorderMode()
                            }
                        } else null,
                        onClick = if (itemState == null || itemState.isReordering) null else {
                            {
                                viewModel.selectProfile(index)
                                opened = true
                            }
                        }
                    )
                }
                if (!showsProfile) {
                    val selection = rememberListSelection(currentIndex) { uiState.profileNames.size }
                    val moveEarlierLabel = stringResource(CoreUiStrings.carousel_move_earlier)
                    val moveLaterLabel = stringResource(CoreUiStrings.carousel_move_later)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = AapsSpacing.medium)
                    ) {
                        ManagementList(
                            selection = selection,
                            itemCount = uiState.profileNames.size,
                            reorder = reorderOrder?.let { order ->
                                ListReorderConfig(
                                    // The working order, not the live list: a profile arriving mid-sort must not
                                    // enable a move past its end.
                                    itemCount = order.size,
                                    itemKey = { page -> order[page] },
                                    onMove = viewModel::moveReorderItem,
                                    moveEarlierLabel = moveEarlierLabel,
                                    moveLaterLabel = moveLaterLabel,
                                    positionDescription = { page -> viewModel.rh.gs(CoreUiStrings.carousel_position_description, page + 1, order.size) }
                                )
                            }
                        ) { itemState -> row(reorderOrder?.getOrNull(itemState.page) ?: itemState.page, itemState) }
                    }
                } else uiState.selectedProfile?.let { profile ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = AapsSpacing.medium)
                    ) {
                        ListGroup { row(currentIndex, null) }
                        val compareData = uiState.compareData
                        if (compareData != null) {
                            ProfileCompareContent(
                                profile1 = compareData.baseProfile,
                                profile2 = compareData.effectiveProfile,
                                icsRows = compareData.icRows,
                                icUnits = compareData.icUnits,
                                isfsRows = compareData.isfRows,
                                isfUnits = compareData.isfUnits,
                                basalsRows = compareData.basalRows,
                                basalUnits = compareData.basalUnits,
                                targetsRows = compareData.targetRows,
                                targetUnits = compareData.targetUnits,
                                profileName1 = compareData.baseName,
                                profileName2 = compareData.effectiveName
                            )
                        } else {
                            ProfileSingleContent(
                                profile = profile,
                                getIcList = viewModel::getIcList,
                                getIsfList = viewModel::getIsfList,
                                getBasalList = viewModel::getBasalList,
                                getTargetList = viewModel::getTargetList,
                                formatBasalSum = viewModel::formatBasalSum,
                                onInsulinManager = onInsulinManager
                            )
                        }
                    }
                }
            }
        }
    }
}
