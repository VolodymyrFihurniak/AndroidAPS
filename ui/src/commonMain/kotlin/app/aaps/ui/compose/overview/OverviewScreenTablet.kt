package app.aaps.ui.compose.overview

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.model.ActiveSceneState
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TT
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.manageSheet.ManageViewModel
import app.aaps.ui.compose.overview.board.BoardHeaderActions
import app.aaps.ui.compose.overview.chips.ChipsViewModel
import app.aaps.ui.compose.overview.graphs.GraphViewModel
import app.aaps.ui.compose.overview.statusLights.StatusViewModel
import app.aaps.ui.compose.scenes.ActiveSceneBanner

/**
 * Tablet variant of the overview screen.
 *
 * Differs from [OverviewScreenSplit] (phone landscape) by a large [LargeClock] above the cards.
 */
@Composable
fun OverviewScreenTablet(
    /** autoISF build: the top line of the glucose board: loop, search, notifications */
    header: BoardHeaderActions?,
    profileName: String,
    isProfileModified: Boolean,
    profileProgress: Float,
    profileSceneManaged: Boolean = false,
    tempTargetText: String,
    tempTargetState: TempTargetChipState,
    tempTargetProgress: Float,
    tempTargetReason: TT.Reason?,
    tempTargetSceneManaged: Boolean = false,
    runningMode: RM.Mode?,
    runningModeText: String,
    runningModeSceneManaged: Boolean = false,
    isSimpleMode: Boolean,
    graphViewModel: GraphViewModel,
    chipsViewModel: ChipsViewModel,
    manageViewModel: ManageViewModel,
    statusViewModel: StatusViewModel,
    statusLightsDef: PreferenceSubScreenDef,
    onNavigate: (NavigationRequest) -> Unit,
    onIobChipClick: () -> Unit,
    paddingValues: PaddingValues,
    activeSceneState: ActiveSceneState? = null,
    sceneExpired: Boolean = false,
    activeSceneChainTargetName: String? = null,
    onEndScene: () -> Unit = {},
    onDismissScene: () -> Unit = {},
    endSceneEnabled: Boolean = true,
    commandsAllowed: Boolean = true,
    formatDuration: (Long) -> String = { ms -> "${(ms / 60000L).toInt()}m" },
    /** The "time to eat" bar, under the scene bar. */
    eatReminderBanner: @Composable () -> Unit = {},
    /** Height of the bars drawn over the content in preview mode; both columns need it as extra space at their end. */
    overlaidBarsHeight: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val bgInfoState by graphViewModel.bgInfoState.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AapsSpacing.small)
        ) {
            // autoISF build: the left column has the same cards as the portrait layout, the right one the graph card
            // with the statistics of today
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
            ) {
                OverviewMainCards(
                    header = header,
                    profileName = profileName,
                    isProfileModified = isProfileModified,
                    profileProgress = profileProgress,
                    profileSceneManaged = profileSceneManaged,
                    tempTargetText = tempTargetText,
                    tempTargetState = tempTargetState,
                    tempTargetProgress = tempTargetProgress,
                    tempTargetReason = tempTargetReason,
                    tempTargetSceneManaged = tempTargetSceneManaged,
                    runningMode = runningMode,
                    runningModeText = runningModeText,
                    runningModeSceneManaged = runningModeSceneManaged,
                    graphViewModel = graphViewModel,
                    chipsViewModel = chipsViewModel,
                    manageViewModel = manageViewModel,
                    statusViewModel = statusViewModel,
                    statusLightsDef = statusLightsDef,
                    onNavigate = onNavigate,
                    onIobChipClick = onIobChipClick,
                    commandsAllowed = commandsAllowed,
                    banners = {
                        // The large clock of a tablet on a desk. No BG age: the BG card under it shows it.
                        LargeClock(
                            bgTimestamp = bgInfoState.bgInfo?.timestamp,
                            showBgAge = false,
                            maxFontSize = 73.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AapsSpacing.large)
                        )
                        ActiveSceneBanner(
                            activeState = activeSceneState,
                            expired = sceneExpired,
                            chainTargetName = activeSceneChainTargetName,
                            onEndClick = onEndScene,
                            onDismiss = onDismissScene,
                            endEnabled = endSceneEnabled,
                            formatDuration = formatDuration
                        )
                        eatReminderBanner()
                    }
                )
                // Room at the end, like the graphs column has, so the last card can be scrolled clear of the
                // buttons that float over the content
                Spacer(Modifier.height(AapsSpacing.fabClearance + overlaidBarsHeight))
            }

            OverviewGraphsColumn(
                graphViewModel = graphViewModel,
                chipsViewModel = chipsViewModel,
                isSimpleMode = isSimpleMode,
                onNavigate = onNavigate,
                overlaidBarsHeight = overlaidBarsHeight,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    }
}
