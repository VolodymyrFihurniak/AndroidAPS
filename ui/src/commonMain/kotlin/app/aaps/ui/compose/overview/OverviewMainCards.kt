package app.aaps.ui.compose.overview

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.compose.components.GlucoseStripData
import app.aaps.ui.compose.components.LocalGlucoseStrip
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.manageSheet.ManageViewModel
import app.aaps.ui.compose.overview.aapsClient.AapsClientStatusCard
import app.aaps.ui.compose.overview.board.BoardHeaderActions
import app.aaps.ui.compose.overview.board.GlucoseBoard
import app.aaps.ui.compose.overview.chips.ChipsViewModel
import app.aaps.ui.compose.overview.chips.TodayStatsRow
import app.aaps.ui.compose.overview.chips.toIcon
import app.aaps.ui.compose.overview.chips.toTbrState
import app.aaps.ui.compose.overview.graphs.GraphViewModel
import app.aaps.ui.compose.overview.graphs.GraphsSection
import app.aaps.ui.compose.overview.sheets.TileSheetHost
import app.aaps.ui.compose.overview.sheets.TileSheetKind
import app.aaps.ui.compose.overview.statusLights.StatusViewModel

/**
 * autoISF build: what the main screen has over and beside the graph, the same in every layout (phone portrait, phone
 * landscape, tablet): the glucose board, the [banners] (a scene, "time to eat"), the six tiles with the row of the
 * devices, and in AAPSClient the state of the master.
 *
 * In portrait [graphs] stands under the tiles. With a very big font the tiles are a long list, so the graph comes right
 * after the board, where it is still seen without scrolling.
 */
@Composable
fun OverviewMainCards(
    header: BoardHeaderActions?,
    profileName: String,
    isProfileModified: Boolean,
    profileProgress: Float,
    profileSceneManaged: Boolean,
    tempTargetText: String,
    tempTargetState: TempTargetChipState,
    tempTargetProgress: Float,
    tempTargetReason: TT.Reason?,
    tempTargetSceneManaged: Boolean,
    runningMode: RM.Mode?,
    runningModeText: String,
    runningModeSceneManaged: Boolean,
    graphViewModel: GraphViewModel,
    chipsViewModel: ChipsViewModel,
    manageViewModel: ManageViewModel,
    statusViewModel: StatusViewModel,
    statusLightsDef: PreferenceSubScreenDef,
    onNavigate: (NavigationRequest) -> Unit,
    onIobChipClick: () -> Unit,
    commandsAllowed: Boolean,
    modifier: Modifier = Modifier,
    banners: @Composable () -> Unit = {},
    graphs: (@Composable () -> Unit)? = null
) {
    val config = LocalConfig.current
    val bgInfoState by graphViewModel.bgInfoState.collectAsStateWithLifecycle()
    val boardState by chipsViewModel.glucoseBoard.collectAsStateWithLifecycle()
    val sensitivityUiState by chipsViewModel.sensitivityUiState.collectAsStateWithLifecycle()
    val iobUiState by chipsViewModel.iobUiState.collectAsStateWithLifecycle()
    val cobUiState by chipsViewModel.cobUiState.collectAsStateWithLifecycle()
    val exerciseModeUiState by chipsViewModel.exerciseModeUiState.collectAsStateWithLifecycle()
    val basalUiState by chipsViewModel.basalUiState.collectAsStateWithLifecycle()
    val bolusRecommendation by chipsViewModel.bolusRecommendation.collectAsStateWithLifecycle()
    val statusState by statusViewModel.uiState.collectAsStateWithLifecycle()
    val manageState by manageViewModel.uiState.collectAsStateWithLifecycle()

    var sheet by remember { mutableStateOf<TileSheetKind?>(null) }
    var showStatusLights by remember { mutableStateOf(false) }
    var showSensitivityDialog by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier) {
        val graphsFirst = graphs != null && tileColumns(maxWidth - AapsSpacing.large * 2, LocalDensity.current.fontScale) == 1
        Column {
            GlucoseBoard(
                state = boardState,
                header = header,
                loopMode = runningMode,
                loopModeText = runningModeText,
                onLoopClick = { sheet = TileSheetKind.LOOP },
                onGlucoseClick = { sheet = TileSheetKind.BG },
                loopSceneManaged = runningModeSceneManaged
            )
            banners()
            if (graphsFirst) graphs?.invoke()
            OverviewTiles(
                profileName = profileName,
                isProfileModified = isProfileModified,
                profileProgress = profileProgress,
                profileSceneManaged = profileSceneManaged,
                tempTargetText = tempTargetText,
                tempTargetState = tempTargetState,
                tempTargetProgress = tempTargetProgress,
                tempTargetReason = tempTargetReason,
                tempTargetSceneManaged = tempTargetSceneManaged,
                iobUiState = iobUiState,
                cobUiState = cobUiState,
                basalUiState = basalUiState,
                bolusRecommendation = bolusRecommendation,
                statusState = statusState,
                showPump = manageState.showPump,
                commandsAllowed = commandsAllowed,
                onNavigate = onNavigate,
                onIobClick = onIobChipClick,
                onOpenSheet = { sheet = it },
                modifier = Modifier.padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
            )

            if (config.AAPSCLIENT) {
                val nsClientStatus by graphViewModel.nsClientStatusFlow.collectAsStateWithLifecycle()
                val flavorTint = when {
                    config.AAPSCLIENT3 -> AapsTheme.generalColors.flavorClient3Tint
                    config.AAPSCLIENT2 -> AapsTheme.generalColors.flavorClient2Tint
                    else               -> AapsTheme.generalColors.flavorClient1Tint
                }
                AapsClientStatusCard(
                    statusData = nsClientStatus,
                    flavorTint = flavorTint
                )
            }
            if (!graphsFirst) graphs?.invoke()
        }
    }

    val role = LocalClientRole.current
    // The sheet of the glucose shows it itself
    val strip = if (sheet == TileSheetKind.BG) null else GlucoseStripData(bgInfoState, iobUiState, cobUiState)
    CompositionLocalProvider(LocalGlucoseStrip provides strip) {
        TileSheetHost(
            kind = sheet,
            tileSheets = chipsViewModel.tileSheets,
            bgInfo = bgInfoState.bgInfo,
            timeAgoText = bgInfoState.timeAgoText,
            bolusRecommendation = bolusRecommendation,
            basalIcon = basalUiState.direction.toTbrState().toIcon(),
            sensitivityText = sensitivityUiState.asText,
            statusState = statusState,
            pumpName = manageState.pumpPlugin.pluginDescription.pluginName?.let { stringResource(it) }.orEmpty(),
            pumpIcon = manageState.pumpPlugin.pluginDescription.icon,
            showPump = manageState.showPump,
            commandsAllowed = { element -> commandsAllowed && role.allows(element.role) },
            onNavigate = onNavigate,
            onIobDetails = onIobChipClick,
            onStatusLights = { showStatusLights = true },
            onDismiss = { sheet = null },
            onOpenSheet = { sheet = it },
            onSensitivity = if (sensitivityUiState.dialogText.isNotEmpty()) ({ showSensitivityDialog = true }) else null,
            activity = exerciseModeUiState,
            onToggleActivity = chipsViewModel::toggleExerciseMode
        )
    }
    if (showStatusLights) StatusLightsSheet(statusLightsDef, onDismiss = { showStatusLights = false })
    if (showSensitivityDialog) {
        OkCancelDialog(
            title = stringResource(CoreUiStrings.sensitivity),
            message = sensitivityUiState.dialogText,
            onConfirm = { showSensitivityDialog = false },
            onDismiss = { showSensitivityDialog = false }
        )
    }
}

/**
 * autoISF build: the graphs column of the two column layouts (phone landscape, tablet), with its own scroll. The graphs
 * are cards as in portrait, the statistics of today are under them, and the BG graph takes the height the column leaves
 * free, so there is no empty space under the graphs.
 */
@Composable
fun OverviewGraphsColumn(
    graphViewModel: GraphViewModel,
    chipsViewModel: ChipsViewModel,
    isSimpleMode: Boolean,
    onNavigate: (NavigationRequest) -> Unit,
    overlaidBarsHeight: Dp,
    modifier: Modifier = Modifier
) {
    val iobUiState by chipsViewModel.iobUiState.collectAsStateWithLifecycle()
    val cobUiState by chipsViewModel.cobUiState.collectAsStateWithLifecycle()
    val todayStatsUiState by chipsViewModel.todayStatsUiState.collectAsStateWithLifecycle()
    // Same as in OverviewScreenStacked: the content is measured without the extra height, so adding it changes nothing
    // in the next pass.
    var bgExtraHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            GraphsSection(
                graphViewModel = graphViewModel, isSimpleMode = isSimpleMode, iobText = iobUiState.text, cobText = cobUiState.text,
                overlaidBarsHeight = overlaidBarsHeight,
                bgExtraHeight = bgExtraHeight,
                cardStyle = true,
                footer = {
                    TodayStatsRow(
                        state = todayStatsUiState,
                        onOpenStatistics = { onNavigate(NavigationRequest.Element(ElementType.STATISTICS)) },
                        modifier = Modifier.padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
                    )
                },
                modifier = Modifier.onSizeChanged { size ->
                    val contentHeight = with(density) { size.height.toDp() } - bgExtraHeight
                    bgExtraHeight = (viewportHeight - contentHeight).coerceAtLeast(0.dp)
                }
            )
        }
    }
}
