package app.aaps.ui.compose.overview.chips

import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.overview.SensitivityOverview
import app.aaps.core.interfaces.overview.graph.CobGraphData
import app.aaps.core.interfaces.overview.graph.IobGraphData
import app.aaps.core.interfaces.overview.graph.OverviewDataCache
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.interfaces.widget.WidgetUpdater
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.sheets.TileSheetSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyVararg
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
internal class ChipsViewModelTest {

    @Mock private lateinit var cache: OverviewDataCache
    @Mock private lateinit var iobCobCalculator: IobCobCalculator
    @Mock private lateinit var loop: Loop
    @Mock private lateinit var config: Config
    @Mock private lateinit var persistenceLayer: PersistenceLayer
    @Mock private lateinit var sensitivityOverview: SensitivityOverview
    @Mock private lateinit var rh: ResourceHelper
    @Mock private lateinit var decimalFormatter: DecimalFormatter
    @Mock private lateinit var rxBus: RxBus
    @Mock private lateinit var preferences: Preferences
    @Mock private lateinit var activePlugin: ActivePlugin
    @Mock private lateinit var widgetUpdater: WidgetUpdater

    private lateinit var sut: ChipsViewModel

    @BeforeEach
    fun setUp() {
        MockitoAnnotations.openMocks(this)
        // The stateIn/shareIn coroutines are deferred by StandardTestDispatcher, but the cold combine chains
        // are built at construction, so the cache graph flows they reference must be non-null.
        Dispatchers.setMain(StandardTestDispatcher())
        whenever(cache.iobGraphFlow).thenReturn(MutableStateFlow(IobGraphData(emptyList(), emptyList())))
        whenever(cache.cobGraphFlow).thenReturn(MutableStateFlow(CobGraphData(emptyList(), emptyList())))
        whenever(cache.predictionsFlow).thenReturn(MutableStateFlow(emptyList()))
        sut = ChipsViewModel(cache, iobCobCalculator, loop, config, persistenceLayer, sensitivityOverview, rh, decimalFormatter, rxBus, preferences, activePlugin, widgetUpdater, mock(), mock(), mock(), mock(), mock(), mock<BolusRecommendationSource> { onBlocking { current() } doReturn BolusRecommendation() }, mock<TileSheetSource>())
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `default uiState exposes empty initial values`() {
        assertThat(sut.iobUiState.value.iobTotal).isEqualTo(0.0)
        assertThat(sut.iobUiState.value.text).isEmpty()
        assertThat(sut.cobUiState.value.text).isEmpty()
        assertThat(sut.cobUiState.value.carbsReq).isEqualTo(0)
        assertThat(sut.sensitivityUiState.value.ratio).isEqualTo(1.0)
        assertThat(sut.sensitivityUiState.value.isEnabled).isTrue()
        assertThat(sut.sensitivityUiState.value.hasData).isFalse()
        assertThat(sut.exerciseModeUiState.value.visible).isFalse()
    }

    @Test
    fun `exercise mode button switches the mode on`() {
        whenever(preferences.get(BooleanKey.ApsAutoIsfHighTtRaisesSens)).thenReturn(false)

        sut.toggleExerciseMode()

        verify(preferences).put(BooleanKey.ApsAutoIsfHighTtRaisesSens, true)
        verify(widgetUpdater).update("ExerciseMode")
    }

    @Test
    fun `exercise mode button switches the mode off`() {
        whenever(preferences.get(BooleanKey.ApsAutoIsfHighTtRaisesSens)).thenReturn(true)

        sut.toggleExerciseMode()

        verify(preferences).put(BooleanKey.ApsAutoIsfHighTtRaisesSens, false)
    }

    // autoISF build: the basal tile is a third of a phone wide, so its second line is one short fact

    /** Every text is empty unless a test says what it is: the mock would give null. */
    private fun emptyTexts() {
        whenever(rh.gs(any<TextRef>())).thenReturn("")
        whenever(rh.gs(any<TextRef>(), anyVararg<Any>())).thenReturn("")
    }

    private fun basalCard(status: BasalStatus, tbrMinutes: Int?, pendingRate: Double? = null) = BasalCardState(
        status = status, rate = 0.0, percentOfProfile = 0, direction = BasalDirection.LOWER, profileBasal = 0.8,
        profileSwitchPercentage = 110, profileSwitchTimeshiftHours = null, tbrRemainingMinutes = tbrMinutes,
        dataAgeMinutes = 1L, pendingRate = pendingRate
    )

    @Test
    fun `the basal tile line of a running temp basal is only the time left`() {
        emptyTexts()
        whenever(rh.gs(CoreUiStrings.format_mins, 28)).thenReturn("28 min")
        whenever(rh.gs(UiStrings.sheet_left, "28 min")).thenReturn("28 min left")

        assertThat(sut.basalUiState(basalCard(BasalStatus.TBR, 28)).shortText).isEqualTo("28 min left")
    }

    @Test
    fun `the basal tile line without a temp basal says by profile`() {
        emptyTexts()
        whenever(rh.gs(UiStrings.basal_by_profile)).thenReturn("By profile")

        assertThat(sut.basalUiState(basalCard(BasalStatus.PROFILE, null)).shortText).isEqualTo("By profile")
    }

    @Test
    fun `the basal tile line keeps a warning`() {
        emptyTexts()
        whenever(rh.gs(UiStrings.basal_no_recent_data)).thenReturn("No recent pump data")

        assertThat(sut.basalUiState(basalCard(BasalStatus.NO_RECENT_DATA, 28)).shortText).isEqualTo("No recent pump data")
    }
}
