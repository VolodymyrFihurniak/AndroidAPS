package app.aaps.ui.compose.treatments

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import app.aaps.core.data.model.BCR
import app.aaps.core.data.model.BS
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.EB
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.model.PS
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TB
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TT
import app.aaps.core.data.pump.defs.PumpDescription
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.pump.PumpWithConcentration
import app.aaps.shared.tests.generatedTextResolver
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import app.aaps.ui.compose.treatments.viewmodels.TreatmentsViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The journal screen: it opens on every record, and the chips show one kind, where it can be removed */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h900dp")
class TreatmentsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val screen = AapsScreenFixture()
    private val persistenceLayer: PersistenceLayer = mock()
    private val activePlugin: ActivePlugin = mock()
    private val pump: PumpWithConcentration = mock()
    private val pumpDescription: PumpDescription = mock()

    private val now = T.days(100).msecs()
    private val insulin = ICfg("insulin", insulinEndTime = T.hours(5).msecs(), insulinPeakTime = T.mins(75).msecs())
    private val bolus = BS(id = 1, timestamp = now, amount = 1.5, type = BS.Type.NORMAL, iCfg = insulin)
    private val carbs = CA(id = 2, timestamp = now, duration = 0L, amount = 20.0)

    private val viewModel: TreatmentsViewModel

    init {
        whenever(screen.dateUtil.now()).thenReturn(now)
        whenever(screen.dateUtil.timeString(any())).thenReturn("15:20")
        whenever(screen.dateUtil.dateStringRelative(any(), any())).thenReturn("Today")
        whenever(activePlugin.activePump).thenReturn(pump)
        whenever(pump.pumpDescription).thenReturn(pumpDescription)
        whenever(persistenceLayer.observeChanges(BS::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(CA::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(BCR::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(TB::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(EB::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(TT::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(PS::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(TE::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(RM::class)).thenReturn(emptyFlow())
        runBlocking {
            whenever(persistenceLayer.getUserEntryDataFromTime(any())).thenReturn(emptyList())
            whenever(persistenceLayer.getBolusesFromTime(any(), any())).thenReturn(listOf(bolus))
            whenever(persistenceLayer.getCarbsFromTime(any(), any())).thenReturn(listOf(carbs))
            whenever(persistenceLayer.getBolusCalculatorResultsFromTime(any(), any())).thenReturn(emptyList())
            whenever(persistenceLayer.getTemporaryBasalsStartingFromTime(any(), any())).thenReturn(emptyList())
            whenever(persistenceLayer.getExtendedBolusesStartingFromTime(any(), any())).thenReturn(emptyList())
            whenever(persistenceLayer.getTemporaryTargetDataFromTime(any(), any())).thenReturn(emptyList())
            whenever(persistenceLayer.getProfileSwitchesFromTime(any(), any())).thenReturn(emptyList())
            whenever(persistenceLayer.getTherapyEventDataFromTime(any(), any<Boolean>())).thenReturn(emptyList())
            whenever(persistenceLayer.getRunningModesFromTime(any(), any())).thenReturn(emptyList())
        }
        viewModel = TreatmentsViewModel(
            persistenceLayer, screen.profileUtil, mock(), activePlugin, mock(),
            generatedTextResolver(), mock(), screen.dateUtil, screen.decimalFormatter, mock(), mock(),
            mock(), mock(), mock(), mock(), mock(), screen.config
        )
    }

    private fun show() {
        compose.setAapsContent(screen) { TreatmentsScreen(viewModel = viewModel, onNavigateBack = {}) }
        compose.waitForIdle()
    }

    private fun chip(label: String) = compose.onNode(hasText(label) and isSelectable())

    private fun rows(text: String) = compose.onAllNodesWithText(text, substring = false, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun theJournalOpensOnEveryRecord() {
        show()

        compose.onNodeWithText("Log").assertIsDisplayed()
        chip("All").assertIsSelected()
        assertThat(rows("1.50 U")).isEqualTo(1)
        assertThat(rows("20 g")).isEqualTo(1)
    }

    @Test
    fun aChipShowsOnlyItsKind() {
        show()

        chip("Carbs").performScrollTo().performClick()
        compose.waitForIdle()

        chip("Carbs").assertIsSelected()
        // The row of the carbs list says "Carbs: 20 g"
        compose.onNodeWithText("Carbs: 20 g", useUnmergedTree = true).assertIsDisplayed()
        assertThat(rows("1.50 U")).isEqualTo(0)
    }

    @Test
    fun leavingAChipDropsWhatWasSelectedThere() {
        show()
        chip("Bolus").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("1.50 U", useUnmergedTree = true).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("1 selected").assertIsDisplayed()

        chip("Carbs").performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Log").assertIsDisplayed()
        assertThat(viewModel.bolusCarbsViewModel.uiState.value.selectedItems).isEmpty()
        assertThat(viewModel.bolusCarbsViewModel.uiState.value.isRemovingMode).isFalse()
    }
}
