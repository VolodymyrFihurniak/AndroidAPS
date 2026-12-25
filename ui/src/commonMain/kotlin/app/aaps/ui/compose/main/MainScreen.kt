package app.aaps.ui.compose.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.notifications.AapsNotification
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.pump.BolusProgressState
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.LocalSnackbarHostState
import app.aaps.core.ui.compose.StatusBarIcons
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.dialogs.ThreeButtonDialog
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.aboutDialog.AboutAlertDialog
import app.aaps.ui.compose.aboutDialog.AboutDialogData
import app.aaps.ui.compose.components.ProvideGlucoseStrip
import app.aaps.ui.compose.maintenance.ImportSource
import app.aaps.ui.compose.maintenance.MaintenanceDialogs
import app.aaps.ui.compose.maintenance.MaintenanceViewModel
import app.aaps.ui.compose.manageSheet.ManageContent
import app.aaps.ui.compose.manageSheet.ManageFactsViewModel
import app.aaps.ui.compose.manageSheet.ManageViewModel
import app.aaps.ui.compose.overview.EatReminderBanner
import app.aaps.ui.compose.overview.OverviewScreen
import app.aaps.ui.compose.overview.board.BoardHeaderActions
import app.aaps.ui.compose.overview.board.fieldColor
import app.aaps.ui.compose.overview.chips.ChipsViewModel
import app.aaps.ui.compose.overview.graphs.GraphViewModel
import app.aaps.ui.compose.overview.statusLights.StatusViewModel
import app.aaps.ui.compose.quickLaunch.QuickLaunchAction
import app.aaps.ui.compose.quickLaunch.ResolvedQuickLaunchItem
import app.aaps.ui.compose.scenesSheet.ScenesBottomSheet
import app.aaps.ui.compose.scenesSheet.ScenesViewModel
import app.aaps.ui.compose.treatmentsSheet.TreatmentBottomSheet
import app.aaps.ui.compose.treatmentsSheet.TreatmentViewModel
import app.aaps.ui.search.SearchIndexEntry
import app.aaps.ui.search.SearchResults
import app.aaps.ui.search.SearchUiState
import kotlinx.coroutines.delay

@Composable
fun MainScreen(
    /** autoISF build: the name of the app, the title of the header */
    appName: String,
    mainViewModel: MainViewModel,
    uiState: MainUiState,
    aboutDialogData: AboutDialogData?,
    manageViewModel: ManageViewModel,
    maintenanceViewModel: MaintenanceViewModel,
    statusViewModel: StatusViewModel,
    treatmentViewModel: TreatmentViewModel,
    scenesViewModel: ScenesViewModel,
    loopActionViewModel: app.aaps.ui.compose.loopSheet.LoopActionViewModel,
    // Search
    searchUiState: SearchUiState,
    onSearchQueryChange: (String) -> Unit,
    onSearchClear: () -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onSearchResultClick: (SearchIndexEntry) -> Unit,
    onSearchHistoryClick: (String) -> Unit,
    onSearchHistoryRemove: (String) -> Unit,
    onSearchPluginToggle: (PluginBase) -> Unit,
    onConfirmSearchPluginSwitch: () -> Unit,
    onDismissSearchPluginSwitch: () -> Unit,
    onConfirmSearchHardwarePump: () -> Unit,
    onDismissSearchHardwarePump: () -> Unit,
    // Navigation
    onNavigate: (NavigationRequest) -> Unit,
    onAboutDialogDismiss: () -> Unit,
    /** Null hides the button - only Android has the problem it links to. */
    onOpenBatteryHelp: (() -> Unit)?,
    onMaintenanceSheetDismiss: () -> Unit,
    onDirectoryClick: () -> Unit,
    onLaunchBrowser: (String) -> Unit,
    onBringToForeground: () -> Unit,
    onImportSettingsNavigate: (ImportSource) -> Unit,
    onRecreateActivity: () -> Unit,
    // Notifications
    notifications: List<AapsNotification>,
    onDismissNotification: (AapsNotification) -> Unit,
    onNotificationActionClick: (AapsNotification) -> Unit,
    autoShowNotificationSheet: Boolean,
    onAutoShowConsumed: () -> Unit,
    // Pump setup
    pumpSetupPlugin: PluginBase? = null,
    // BG source shortcut
    bgSetupPlugin: PluginBase? = null,
    bgQualityBadgeIcon: ImageVector? = null,
    bgQualityBadgeTint: Color = Color.Unspecified,
    bgQualityBadgeDescription: String? = null,
    // autoISF build: the objectives, a row of "Manage"
    objectivesPlugin: PluginBase? = null,
    objectivesText: String? = null,
    // Permissions
    permissionsMissing: Boolean = false,
    onPermissionsClick: () -> Unit = {},
    // autoISF build: the glucose source, when it has a screen of its own; "Manage" opens it
    bgSourcePlugin: PluginBase? = null,
    // Shortcuts of the user, in the "Add" sheet
    quickLaunchItems: List<ResolvedQuickLaunchItem> = emptyList(),
    onQuickLaunchActionClick: (QuickLaunchAction) -> Unit = {},
    calcProgress: Int,
    graphViewModel: GraphViewModel,
    chipsViewModel: ChipsViewModel,
    statusLightsDef: PreferenceSubScreenDef,
    treatmentButtonsDef: PreferenceSubScreenDef,
    // Pump activity
    bolusState: BolusProgressState? = null,
    pumpStatusText: String = "",
    queueStatusText: AnnotatedString? = null,
    isPumpCommunicating: Boolean = false,
    onStopBolus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    LocalDateUtil.current
    var showTreatmentSheet by remember { mutableStateOf(false) }
    // autoISF build: the Manage page is open over the home screen. Saved, so Back from a screen it opened returns to it.
    var manageOpen by rememberSaveable { mutableStateOf(false) }
    var showAutomationSheet by remember { mutableStateOf(false) }
    var showLoopActionSheet by remember { mutableStateOf(false) }
    // autoISF build: set by the bell of the header
    var openNotifications by remember { mutableStateOf(false) }
    val automationState by scenesViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = LocalSnackbarHostState.current

    fun openAddSheet() {
        treatmentViewModel.refreshState()
        manageViewModel.refreshState()
        scenesViewModel.refreshState()
        showTreatmentSheet = true
    }

    // autoISF build: a button of the bar was pressed under the log or the statistics, see [MainPlaces]
    LaunchedEffect(MainPlaces.asked) {
        val asked = MainPlaces.asked ?: return@LaunchedEffect
        MainPlaces.asked = null
        onSearchActiveChange(false)
        manageOpen = asked == MainPlace.MANAGE.name
        if (manageOpen) manageViewModel.refreshState()
        if (asked == MainPlaces.ADD) openAddSheet()
    }

    // autoISF build: Back leaves the Manage page, after it has closed an open search
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = manageOpen,
        onBackCompleted = { if (searchUiState.isSearchActive) onSearchActiveChange(false) else manageOpen = false }
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val previewMode = maxHeight < PREVIEW_MODE_MIN_HEIGHT
        var chromeVisible by remember { mutableStateOf(false) }
        val showChrome = !previewMode || chromeVisible || manageOpen
        val interactionSource = remember { MutableInteractionSource() }
        val accessibilityManager = LocalAccessibilityManager.current

        // Measure actual bar heights for content padding in non-preview mode
        var topBarHeightPx by remember { mutableIntStateOf(0) }
        var bottomBarHeightPx by remember { mutableIntStateOf(0) }

        // Auto-hide chrome after timeout, reset when leaving preview mode
        LaunchedEffect(chromeVisible, previewMode) {
            if (!previewMode) {
                chromeVisible = false
                return@LaunchedEffect
            }
            if (chromeVisible) {
                // Honours the system "Time to take action" setting: a screen reader user moving
                // through the bars needs longer than 3 s before they hide again.
                delay(accessibilityManager?.calculateRecommendedTimeoutMillis(AUTO_HIDE_DELAY_MS, containsIcons = true, containsControls = true) ?: AUTO_HIDE_DELAY_MS)
                chromeVisible = false
            }
        }

        // topBar/bottomBar are intentionally absent — chrome is rendered as
        // overlays inside the content (see AnimatedVisibility blocks below) so
        // it can hide in preview mode without reflowing layout. The status-bar
        // and navigation-bar protection scrims rely on this: they read raw
        // WindowInsets.statusBars / navigationBars, which would be consumed
        // (returning zero height) if those Scaffold slots were populated.
        Scaffold { scaffoldPadding ->
            // Content padding: in preview mode use only system bars;
            // in normal mode add measured bar heights
            val barsPadding = with(density) {
                PaddingValues(
                    top = scaffoldPadding.calculateTopPadding() + topBarHeightPx.toDp(),
                    bottom = scaffoldPadding.calculateBottomPadding() + bottomBarHeightPx.toDp()
                )
            }
            val contentPadding = if (previewMode) scaffoldPadding else barsPadding

            val activeSceneState by mainViewModel.activeSceneState.collectAsStateWithLifecycle()
            val sceneExpired by mainViewModel.sceneExpired.collectAsStateWithLifecycle()
            val activeSceneChainTargetName by mainViewModel.activeSceneChainTargetName.collectAsStateWithLifecycle()
            val eatReminderState by mainViewModel.eatReminderState.collectAsStateWithLifecycle()
            val masterReachable by mainViewModel.masterReachable.collectAsStateWithLifecycle()
            // Stable pairing signal — hides the mutating nav buttons on an unpaired client.
            val masterOrPairedClient by mainViewModel.masterOrPairedClient.collectAsStateWithLifecycle()
            SideEffect {
                MainPlaces.paired = masterOrPairedClient
                MainPlaces.hasShortcuts = quickLaunchItems.isNotEmpty()
                MainPlaces.hasLog = uiState.isProfileLoaded
            }
            // (Probe-while-offline is now global — see ComposeMainActivity. This screen still reads
            // masterReachable for its own gating.)
            Box(modifier = Modifier.fillMaxSize()) {
                // Main content. Under the Manage page it stays composed, so it keeps its place, but a screen reader
                // does not read it.
                Box(modifier = if (manageOpen) Modifier.clearAndSetSemantics {} else Modifier) {
                    OverviewScreen(
                        header = BoardHeaderActions(
                            notificationCount = notifications.size,
                            highestLevel = notifications.minByOrNull { it.level.ordinal }?.level,
                            isSimpleMode = uiState.isSimpleMode,
                            onSearch = { onSearchActiveChange(true) },
                            onNotifications = { openNotifications = true }
                        ),
                        profileName = uiState.profileName,
                        profilePsId = uiState.profilePsId,
                        isProfileModified = uiState.isProfileModified,
                        profileProgress = uiState.profileProgress,
                        tempTargetText = uiState.tempTargetText,
                        tempTargetState = uiState.tempTargetState,
                        tempTargetProgress = uiState.tempTargetProgress,
                        tempTargetReason = uiState.tempTargetReason,
                        tempTargetRecordId = uiState.tempTargetRecordId,
                        runningMode = uiState.runningMode,
                        runningModeText = uiState.runningModeText,
                        runningModeRecordId = uiState.runningModeRecordId,
                        isSimpleMode = uiState.isSimpleMode,
                        calcProgress = calcProgress,
                        graphViewModel = graphViewModel,
                        chipsViewModel = chipsViewModel,
                        manageViewModel = manageViewModel,
                        statusViewModel = statusViewModel,
                        statusLightsDef = statusLightsDef,
                        onNavigate = onNavigate,
                        onIobChipClick = chipsViewModel::showIobInfo,
                        notifications = notifications,
                        onDismissNotification = onDismissNotification,
                        onNotificationActionClick = onNotificationActionClick,
                        autoShowNotificationSheet = autoShowNotificationSheet || openNotifications,
                        onAutoShowConsumed = {
                            openNotifications = false
                            onAutoShowConsumed()
                        },
                        activeSceneState = activeSceneState,
                        sceneExpired = sceneExpired,
                        activeSceneChainTargetName = activeSceneChainTargetName,
                        onEndScene = { mainViewModel.requestSceneDeactivation() },
                        onDismissScene = { mainViewModel.dismissExpiredScene() },
                        endSceneEnabled = masterReachable,
                        commandsAllowed = masterOrPairedClient,
                        formatDuration = mainViewModel::formatDuration,
                        eatReminderBanner = {
                            AttentionList(
                                attentionItems(
                                    loopRequest = if (loopActionViewModel.uiState.collectAsStateWithLifecycle().value.actionAvailable) ({ showLoopActionSheet = true }) else null,
                                    bgSetupPlugin = bgSetupPlugin,
                                    bgProblem = bgQualityBadgeDescription,
                                    onPermissions = if (permissionsMissing) onPermissionsClick else null,
                                    pumpSetupPlugin = pumpSetupPlugin,
                                    onNavigate = onNavigate
                                )
                            )
                            EatReminderBanner(
                                state = eatReminderState,
                                onStop = mainViewModel::stopEatReminder,
                                onExtend = mainViewModel::extendEatReminder,
                                // Like End scene: a client's buttons ask the master, which needs the connection.
                                controlsEnabled = masterReachable
                            )
                        },
                        paddingValues = contentPadding,
                        // In preview mode the bottom bar lies over the content instead of above it, so the end of each
                        // column needs its height too. The height is kept once measured, so the columns do not move each
                        // time the bars show and hide.
                        overlaidBarsHeight = if (previewMode) with(density) { bottomBarHeightPx.toDp() } else 0.dp,
                        bolusState = bolusState,
                        pumpStatusText = pumpStatusText,
                        queueStatusText = queueStatusText,
                        isPumpCommunicating = isPumpCommunicating,
                        onStopBolus = onStopBolus
                    )
                }

                // autoISF build: the Manage page, over the home screen
                if (manageOpen) {
                    val manageState by manageViewModel.uiState.collectAsStateWithLifecycle()
                    val factsViewModel = metroViewModel<ManageFactsViewModel>()
                    val facts by factsViewModel.facts.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { factsViewModel.refresh() }
                    val status by statusViewModel.uiState.collectAsStateWithLifecycle()
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        ManageContent(
                            state = manageState,
                            profileName = uiState.profileName,
                            versionName = mainViewModel.versionName,
                            showExit = mainViewModel.showExit,
                            bgSourcePlugin = bgSourcePlugin,
                            facts = facts,
                            pumpText = status.insulinStatus?.level,
                            sensorText = status.sensorStatus?.tile?.line?.takeIf { it.isNotEmpty() },
                            objectivesPlugin = objectivesPlugin,
                            objectivesText = objectivesText,
                            onNavigate = onNavigate,
                            contentPadding = barsPadding
                        )
                    }
                }

                // Search results overlay
                if (searchUiState.isSearchActive) {
                    SearchResults(
                        results = searchUiState.results,
                        wikiResults = searchUiState.wikiResults,
                        isSearching = searchUiState.isSearching,
                        isSearchingWiki = searchUiState.isSearchingWiki,
                        wikiOffline = searchUiState.wikiOffline,
                        revision = searchUiState.revision,
                        onResultClick = onSearchResultClick,
                        onPluginToggle = onSearchPluginToggle,
                        query = searchUiState.query,
                        history = searchUiState.history,
                        onHistoryClick = onSearchHistoryClick,
                        onHistoryRemove = onSearchHistoryRemove,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    )
                }

                // Plugin enable/disable confirmations raised from search results (same dialogs as Config Builder)
                searchUiState.pluginSwitchConfirmation?.let { confirmation ->
                    OkCancelDialog(
                        title = stringResource(CoreUiStrings.configbuilder_switch_confirmation_title),
                        message = stringResource(
                            CoreUiStrings.configbuilder_switch_confirmation,
                            confirmation.fromName,
                            confirmation.toName
                        ),
                        onConfirm = onConfirmSearchPluginSwitch,
                        onDismiss = onDismissSearchPluginSwitch
                    )
                }
                searchUiState.hardwarePumpConfirmation?.let { confirmation ->
                    OkCancelDialog(
                        title = stringResource(CoreUiStrings.confirmation),
                        message = confirmation.message,
                        onConfirm = onConfirmSearchHardwarePump,
                        onDismiss = onDismissSearchHardwarePump
                    )
                }

                // Status bar protection scrim — keeps system icons legible against the content under it.
                // autoISF build: over the home page it has the colour of the glucose board, so the board reaches the
                // top edge, and the state stays in sight when the page is scrolled.
                val boardState by chipsViewModel.glucoseBoard.collectAsStateWithLifecycle()
                val onHomePage = !manageOpen && !searchUiState.isSearchActive
                val topColor = if (onHomePage) boardState.board.kind.fieldColor().container else MaterialTheme.colorScheme.surface
                StatusBarIcons(lightBackground = topColor.luminance() > 0.5f, lightTheme = MaterialTheme.colorScheme.surface.luminance() > 0.5f)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(topColor)
                )

                // Navigation bar protection scrim
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsBottomHeight(WindowInsets.navigationBars)
                        .background(MaterialTheme.colorScheme.surface)
                )

                // Top bar overlay. autoISF build: the home page has none: the glucose board is its top, with the search
                // and the bell on it. The bar is there for the search field and for the Manage page.
                if (onHomePage) LaunchedEffect(Unit) { topBarHeightPx = 0 }
                else AnimatedVisibility(
                    visible = showChrome,
                    enter = slideInVertically { -it },
                    exit = slideOutVertically { -it },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = scaffoldPadding.calculateTopPadding())
                ) {
                    MainTopBar(
                        title = if (manageOpen) stringResource(CoreUiStrings.manage) else appName,
                        onBack = if (manageOpen) ({ manageOpen = false }) else null,
                        searchUiState = searchUiState,
                        // autoISF build: the bell; the sheet with the notifications is drawn by the overview
                        notificationCount = notifications.size,
                        highestLevel = notifications.minByOrNull { it.level.ordinal }?.level,
                        onNotificationsClick = { openNotifications = true },
                        onSearchQueryChange = onSearchQueryChange,
                        onSearchClear = onSearchClear,
                        onSearchActiveChange = onSearchActiveChange,
                        isSimpleMode = uiState.isSimpleMode,
                        // Guard against transient 0 heights during AnimatedVisibility exit:
                        // the resulting contentPadding invalidation can schedule a remeasure
                        // on a node that's losing its owner — crashes in dispatchDraw.
                        modifier = Modifier.onSizeChanged {
                            if (it.height > 0 && it.height != topBarHeightPx) topBarHeightPx = it.height
                        }
                    )
                }

                // Bottom bar overlay
                AnimatedVisibility(
                    visible = showChrome,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = scaffoldPadding.calculateBottomPadding())
                ) {
                    MainNavigationBar(
                        onHomeClick = {
                            manageOpen = false
                            onSearchActiveChange(false)
                        },
                        onManageClick = {
                            // The place of the page that is open does nothing, Home leads back
                            if (!manageOpen) manageViewModel.refreshState()
                            manageOpen = true
                        },
                        place = if (manageOpen) MainPlace.MANAGE else MainPlace.HOME,
                        hasShortcuts = quickLaunchItems.isNotEmpty(),
                        masterOrPairedClient = masterOrPairedClient,
                        treatmentsHistoryEnabled = uiState.isProfileLoaded,
                        // autoISF build: the "+" in the middle of the bar opens the treatments sheet
                        onTreatmentClick = ::openAddSheet,
                        onNavigate = onNavigate,
                        modifier = Modifier.onSizeChanged {
                            if (it.height > 0 && it.height != bottomBarHeightPx) bottomBarHeightPx = it.height
                        }
                    )
                }

                // Tap overlay to restore chrome in preview mode (only when hidden)
                if (previewMode && !showChrome) {
                    // Named: the top bar and the bottom bar come back only through this, and a
                    // screen reader announced it as a nameless control.
                    val showControls = stringResource(UiStrings.a11y_show_controls)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null
                            ) { chromeVisible = true }
                            .semantics { contentDescription = showControls }
                    )
                }
            }
        }
    }

    // Treatment bottom sheet
    if (showTreatmentSheet) {
        val masterOrPaired by mainViewModel.masterOrPairedClient.collectAsStateWithLifecycle()
        val treatmentState by treatmentViewModel.uiState.collectAsStateWithLifecycle()
        val manageState by manageViewModel.uiState.collectAsStateWithLifecycle()
        ProvideGlucoseStrip(graphViewModel.bgInfoState, chipsViewModel.iobUiState, chipsViewModel.cobUiState) {
            TreatmentBottomSheet(
                onDismiss = { showTreatmentSheet = false },
                showCgm = treatmentState.showCgm,
                showCalibration = treatmentState.showCalibration,
                showTreatment = treatmentState.showTreatment,
                showInsulin = treatmentState.showInsulin,
                showCarbs = treatmentState.showCarbs,
                showCalculator = treatmentState.showCalculator,
                isDexcomSource = treatmentState.isDexcomSource,
                showSettingsIcon = treatmentState.showSettingsIcon,
                quickWizardItems = treatmentState.quickWizardItems,
                onNavigate = onNavigate,
                treatmentButtonsDef = treatmentButtonsDef,
                manage = manageState,
                isSimpleMode = uiState.isSimpleMode,
                shortcuts = quickLaunchItems,
                onShortcutClick = onQuickLaunchActionClick,
                onCancelTempBasalClick = { manageViewModel.cancelTempBasal() },
                onCancelExtendedBolusClick = { manageViewModel.cancelExtendedBolus() },
                onCustomActionClick = { manageViewModel.executeCustomAction(it.customActionType) },
                // autoISF build: the scenes had the changing place of the bottom bar
                onScenesClick = if (masterOrPaired && automationState.items.size + automationState.sceneItems.size > 0) ({ showAutomationSheet = true }) else null
            )
        }
    }

    // Automation bottom sheet
    if (showAutomationSheet) {
        ScenesBottomSheet(
            onDismiss = { showAutomationSheet = false },
            automationItems = automationState.items,
            onItemClick = { item -> mainViewModel.requestAutomationConfirmation(item.eventId) },
            sceneItems = automationState.sceneItems,
            onSceneClick = { sceneId -> mainViewModel.requestSceneConfirmation(sceneId) },
            onEditScenesClick = { onNavigate(NavigationRequest.Element(ElementType.SCENE_MANAGEMENT)) }
        )
    }

    // Loop accept action bottom sheet
    if (showLoopActionSheet) {
        val loopState by loopActionViewModel.uiState.collectAsStateWithLifecycle()
        app.aaps.ui.compose.loopSheet.LoopActionBottomSheet(
            state = loopState,
            onPerform = { mainViewModel.performLoopAccept() },
            onDismiss = { showLoopActionSheet = false }
        )
    }

    // Shared confirmation dialog (automation actions, TT presets, scene end — from shortcuts or
    // bottom sheets). When the confirmation carries a secondary action (e.g., scene chain skip),
    // render a 3-button dialog; otherwise the standard 2-button OK/Cancel.
    val actionConfirmation by mainViewModel.actionConfirmation.collectAsStateWithLifecycle()
    actionConfirmation?.let { confirmation ->
        val secondaryAction = confirmation.secondaryAction
        val secondaryLabel = confirmation.secondaryLabel
        if (secondaryAction != null && secondaryLabel != null) {
            ThreeButtonDialog(
                title = confirmation.title,
                message = confirmation.message,
                icon = confirmation.icon,
                primaryLabel = confirmation.confirmLabel ?: stringResource(CoreUiStrings.ok),
                onPrimary = { mainViewModel.executeConfirmableAction(confirmation.onConfirmAction) },
                secondaryLabel = secondaryLabel,
                onSecondary = { mainViewModel.executeConfirmableAction(secondaryAction) },
                onDismiss = { mainViewModel.dismissActionConfirmation() }
            )
        } else {
            OkCancelDialog(
                title = confirmation.title,
                message = confirmation.message,
                icon = confirmation.icon,
                onConfirm = { mainViewModel.executeConfirmableAction(confirmation.onConfirmAction) },
                onDismiss = { mainViewModel.dismissActionConfirmation() }
            )
        }
    }

    // Maintenance dialogs (sheets, confirmations, export chain)
    MaintenanceDialogs(
        maintenanceViewModel = maintenanceViewModel,
        showMaintenanceSheet = uiState.showMaintenanceSheet,
        onMaintenanceSheetDismiss = onMaintenanceSheetDismiss,
        onDirectoryClick = onDirectoryClick,
        onImportSettingsNavigate = onImportSettingsNavigate,
        onRecreateActivity = onRecreateActivity,
        onLaunchBrowser = onLaunchBrowser,
        onBringToForeground = onBringToForeground,
        onSnackbar = { snackbarHostState.showSnackbar(it) }
    )

    // About dialog
    if (uiState.showAboutDialog && aboutDialogData != null) {
        AboutAlertDialog(
            data = aboutDialogData,
            onDismiss = onAboutDialogDismiss,
            onOpenBatteryHelp = onOpenBatteryHelp
        )
    }
}

private val PREVIEW_MODE_MIN_HEIGHT: Dp = 500.dp
private const val AUTO_HIDE_DELAY_MS = 3000L

/** autoISF build: what needs the user now, the most urgent first. The words of the bottom bar's old "changing place". */
@Composable
internal fun attentionItems(
    loopRequest: (() -> Unit)?,
    bgSetupPlugin: PluginBase?,
    bgProblem: String?,
    onPermissions: (() -> Unit)?,
    pumpSetupPlugin: PluginBase?,
    onNavigate: (NavigationRequest) -> Unit
): List<AttentionItem> = listOfNotNull(
    loopRequest?.let { AttentionItem(Icons.Default.PlayCircle, stringResource(UiStrings.attention_loop), stringResource(UiStrings.attention_loop_text), it) },
    bgSetupPlugin?.let { plugin ->
        AttentionItem(
            icon = plugin.pluginDescription.icon ?: Icons.Default.Extension,
            title = stringResource(UiStrings.attention_glucose_source),
            text = listOfNotNull(plugin.pluginDescription.pluginName?.let { stringResource(it) } ?: plugin.name, bgProblem).joinToString(", "),
            onClick = { onNavigate(NavigationRequest.Plugin(plugin::class.simpleName.orEmpty())) }
        )
    },
    onPermissions?.let { AttentionItem(Icons.Default.GppMaybe, stringResource(UiStrings.attention_permissions), stringResource(UiStrings.attention_permissions_text), it) },
    pumpSetupPlugin?.let { plugin ->
        AttentionItem(
            icon = plugin.pluginDescription.icon ?: Icons.Default.Extension,
            title = stringResource(UiStrings.attention_pump),
            text = plugin.pluginDescription.pluginName?.let { stringResource(it) } ?: plugin.name,
            onClick = { onNavigate(NavigationRequest.Plugin(plugin::class.simpleName.orEmpty())) }
        )
    }
)
