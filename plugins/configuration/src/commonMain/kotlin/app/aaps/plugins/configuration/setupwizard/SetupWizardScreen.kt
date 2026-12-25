package app.aaps.plugins.configuration.setupwizard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.EventPumpStatusChanged
import app.aaps.core.interfaces.rx.events.EventSWRLStatus
import app.aaps.core.interfaces.rx.events.EventSWSyncStatus
import app.aaps.core.interfaces.rx.events.EventSWUpdate
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.GROUP_SHAPE
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.preference.ProvidePreferenceTheme
import app.aaps.core.ui.compose.pump.WizardButton
import app.aaps.core.ui.compose.pump.WizardStepLayout
import app.aaps.core.ui.compose.stringResource
import app.aaps.plugins.configuration.ConfigurationStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext

@Composable
fun SetupWizardScreen(
    swDefinition: SWDefinition,
    onFinish: () -> Unit,
    onBack: () -> Unit,
    onImportSettings: () -> Unit,
    onPluginPreferences: (pluginId: String) -> Unit,
    onPluginOpen: (pluginId: String) -> Unit,
    onSetMasterPassword: () -> Unit,
    onManageInsulin: () -> Unit,
    onManageProfile: () -> Unit,
    onProfileSwitch: () -> Unit,
    onOpenAuthorizedClients: () -> Unit,
    onPairWithMaster: () -> Unit,
    onScanMasterQr: () -> Unit,
    onOpenNsReceiveSettings: () -> Unit,
    onRunObjectives: () -> Unit,
    onRequestDirectoryAccess: () -> Unit,
    onRequestPermission: (app.aaps.core.interfaces.plugin.PermissionGroup) -> Unit,
    permissionItems: () -> List<Pair<app.aaps.core.interfaces.plugin.PermissionGroup, Boolean>>,
    isDirectoryAccessGranted: () -> Boolean,
    rxBus: RxBus,
    startPage: Int = 0
) {
    DisposableEffect(Unit) {
        swDefinition.onImportSettings = onImportSettings
        swDefinition.onPluginPreferences = onPluginPreferences
        swDefinition.onPluginOpen = onPluginOpen
        swDefinition.onSetMasterPassword = onSetMasterPassword
        swDefinition.onManageInsulin = onManageInsulin
        swDefinition.onManageProfile = onManageProfile
        swDefinition.onProfileSwitch = onProfileSwitch
        swDefinition.onOpenAuthorizedClients = onOpenAuthorizedClients
        swDefinition.onPairWithMaster = onPairWithMaster
        swDefinition.onScanMasterQr = onScanMasterQr
        swDefinition.onOpenNsReceiveSettings = onOpenNsReceiveSettings
        swDefinition.onRunObjectives = onRunObjectives
        swDefinition.onRequestDirectoryAccess = onRequestDirectoryAccess
        swDefinition.onRequestPermission = onRequestPermission
        swDefinition.permissionItems = permissionItems
        swDefinition.isDirectoryAccessGranted = isDirectoryAccessGranted
        onDispose {
            swDefinition.onImportSettings = null
            swDefinition.onPluginPreferences = null
            swDefinition.onPluginOpen = null
            swDefinition.onSetMasterPassword = null
            swDefinition.onManageInsulin = null
            swDefinition.onManageProfile = null
            swDefinition.onProfileSwitch = null
            swDefinition.onOpenAuthorizedClients = null
            swDefinition.onPairWithMaster = null
            swDefinition.onScanMasterQr = null
            swDefinition.onOpenNsReceiveSettings = null
            swDefinition.onRunObjectives = null
            swDefinition.onRequestDirectoryAccess = null
            swDefinition.onRequestPermission = null
            swDefinition.permissionItems = null
            swDefinition.isDirectoryAccessGranted = null
        }
    }
    val screens = remember(swDefinition) { swDefinition.getScreens() }
    var currentPage by rememberSaveable { mutableIntStateOf(startPage) }
    var showExitDialog by remember { mutableStateOf(false) }

    // Trigger recomposition on RxBus events
    var updateTick by remember { mutableIntStateOf(0) }
    // LaunchedEffect rather than DisposableEffect + CompositeDisposable: it runs in the composition's
    // scope on Main, which is what observeOn(mainThread()) gave these, and it is cancelled when the
    // screen leaves - the same thing onDispose was doing.
    LaunchedEffect(Unit) {
        merge(
            rxBus.toFlow(EventSWUpdate::class),
            rxBus.toFlow(EventPumpStatusChanged::class),
            rxBus.toFlow(EventSWRLStatus::class),
            rxBus.toFlow(EventSWSyncStatus::class)
        ).collect { updateTick++ }
    }

    // Read updateTick to subscribe to recomposition
    @Suppress("UNUSED_EXPRESSION") updateTick

    // Calculate visible screens off the main thread. Some screen visibility predicates do blocking
    // I/O (e.g. reading/parsing exported preference files, runBlocking profile lookups) which would
    // otherwise stall composition and trigger an ANR. Until the first async pass completes, all
    // screens are treated as visible; the previous result is retained across recomputations.
    val visibleScreens by produceState(initialValue = screens, screens, updateTick) {
        // Default, not IO: IO does not exist in common code, and this is a filter over a list, not
        // blocking work. Same choice as AutomationRuntime and the automation screen.
        value = withContext(Dispatchers.Default) {
            screens.filter { it.visibility == null || it.visibility?.invoke() == true }
        }
    }
    val visibleIndex = remember(currentPage, visibleScreens) {
        val currentScreen = screens.getOrNull(currentPage)
        visibleScreens.indexOf(currentScreen).coerceAtLeast(0)
    }

    // Scan from the current page using the precomputed visible set (instead of re-invoking
    // visibility() and its I/O). Preserves the original forward/backward semantics: skip hidden
    // screens, and stay on the current page when there is no visible screen in that direction.
    fun nextPage(): Int {
        var page = currentPage + 1
        while (page < screens.size) {
            if (screens[page] in visibleScreens) return page
            page++
        }
        return currentPage
    }

    fun previousPage(): Int {
        var page = currentPage - 1
        while (page >= 0) {
            if (screens[page] in visibleScreens) return page
            page--
        }
        return currentPage
    }

    // A copy of the settings is on this phone, so the page that restores it is there
    val restore = stringResource(CoreUiStrings.import_setting)
    val currentScreen = screens.getOrNull(currentPage)
    val isFirstPage = currentPage == 0
    val isLastPage = currentPage == nextPage()
    val canProceed = currentScreen?.let { screen ->
        screen.validator == null || screen.validator?.invoke() == true || screen.skippable
    } ?: false

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = {
            if (isFirstPage) {
                showExitDialog = true
            } else {
                currentPage = previousPage()
            }
        }
    )

    if (showExitDialog) {
        OkCancelDialog(
            title = stringResource(CoreUiStrings.confirmation),
            message = stringResource(ConfigurationStrings.exitwizard),
            onConfirm = {
                showExitDialog = false
                onBack()
            },
            onDismiss = { showExitDialog = false }
        )
    }

    ProvidePreferenceTheme {
        Scaffold(
            topBar = {
                AapsTopAppBar(
                    title = { Text(currentScreen?.getHeaderCompose() ?: stringResource(CoreUiStrings.nav_setupwizard)) },
                    navigationIcon = {
                        IconButton(onClick = { showExitDialog = true }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(CoreUiStrings.close))
                        }
                    }
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                val stages = visibleScreens.map { it.stage }
                setupPlace(stages, visibleIndex)?.let { StageProgress(it) }

                AnimatedContent(
                    targetState = currentPage,
                    transitionSpec = {
                        (fadeIn() + slideInHorizontally { it / 4 })
                            .togetherWith(fadeOut() + slideOutHorizontally { -it / 4 })
                    },
                    label = "setupWizardStepTransition"
                ) { page ->
                    val screen = screens.getOrNull(page)
                    WizardStepLayout(
                        primaryButton = when {
                            isLastPage && canProceed -> WizardButton(
                                text = stringResource(ConfigurationStrings.setupwizard_finish),
                                onClick = onFinish
                            )

                            canProceed               -> WizardButton(
                                text = stringResource(ConfigurationStrings.next_button),
                                onClick = { currentPage = nextPage() }
                            )

                            else                     -> null
                        },
                        secondaryButton = if (!isFirstPage) WizardButton(
                            text = stringResource(ConfigurationStrings.previous_button),
                            onClick = { currentPage = previousPage() }
                        ) else null
                    ) {
                        screen?.Compose()
                        if (page == 0) StageList(stagesOf(stages), canRestore = visibleScreens.any { it.getHeader() == restore })
                    }
                }
            }
        } // Scaffold
    } // ProvidePreferenceTheme
}

/** Which stage it is, and a bar with a part for each stage. */
@Composable
internal fun StageProgress(place: SetupPlace) {
    val step = stringResource(ConfigurationStrings.stage_step, place.number, place.count, stringResource(place.stage.title))
    val page = if (place.pages > 1) stringResource(ConfigurationStrings.stage_page, place.page, place.pages) else null
    Column(
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AapsSpacing.extraLarge, vertical = AapsSpacing.medium)
            // Said again on every new page: the button the user pressed is gone with the old page
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = Modifier.fillMaxWidth()) {
            for (number in 1..place.count) {
                val done = when {
                    number < place.number -> 1f
                    number > place.number -> 0f
                    else                  -> place.page.toFloat() / place.pages
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(done)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
        Text(text = step, style = MaterialTheme.typography.titleMedium)
        if (page != null) Text(text = page, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What will be asked, on the first page, so the numbers of the doctor and the pump are at hand before the start. */
@Composable
internal fun StageList(stages: List<SetupStage>, canRestore: Boolean) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = GROUP_SHAPE, modifier = Modifier.fillMaxWidth()) {
        Column {
            stages.forEachIndexed { index, stage ->
                ListRow(title = stringResource(ConfigurationStrings.stage_in_list, index + 1, stringResource(stage.title)), text = stringResource(stage.detail))
            }
        }
    }
    if (canRestore) Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = GROUP_SHAPE, modifier = Modifier.fillMaxWidth()) {
        ListRow(
            icon = Icons.Filled.Restore,
            title = stringResource(ConfigurationStrings.stage_restore),
            text = stringResource(ConfigurationStrings.stage_restore_detail)
        )
    }
}
