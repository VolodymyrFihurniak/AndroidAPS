package app.aaps.ui.compose.treatments.viewmodels

import app.aaps.core.data.model.BS
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.EB
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.model.PS
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TB
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TT
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.profile.EffectiveProfile
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.pump.PumpWithConcentration
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.EventShowSnackbar
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.ui.compose.treatments.JournalEntry
import app.aaps.ui.compose.treatments.JournalFilter
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
internal class JournalViewModelTest {

    private val persistenceLayer: PersistenceLayer = mock()
    private val profileFunction: ProfileFunction = mock()
    private val activePlugin: ActivePlugin = mock()
    private val dateUtil: DateUtil = mock()
    private val aapsLogger: AAPSLogger = mock()
    private val rxBus: RxBus = mock()
    private val pump: PumpWithConcentration = mock()

    private val scheduler = TestCoroutineScheduler()
    private val now = T.days(100).msecs()
    private val carbsChanged = MutableSharedFlow<List<CA>>(extraBufferCapacity = 1)

    private val insulin = ICfg("insulin", insulinEndTime = T.hours(5).msecs(), insulinPeakTime = T.mins(75).msecs())
    private val bolus = BS(timestamp = now - T.mins(1).msecs(), amount = 1.5, type = BS.Type.NORMAL, iCfg = insulin)
    private val carbs = CA(timestamp = now - T.mins(2).msecs(), duration = 0L, amount = 20.0)
    private val tempBasal = TB(timestamp = now - T.mins(3).msecs(), rate = 0.0, duration = T.mins(30).msecs(), type = TB.Type.NORMAL, isAbsolute = false)
    private val extendedBolus = EB(id = 7, timestamp = now - T.mins(4).msecs(), amount = 1.0, duration = T.mins(60).msecs())
    private val target = TT(timestamp = now - T.mins(5).msecs(), reason = TT.Reason.EATING_SOON, highTarget = 80.0, lowTarget = 80.0, duration = T.mins(45).msecs())
    private val profileSwitch: PS = mock()
    private val event = TE(timestamp = now - T.mins(7).msecs(), type = TE.Type.NOTE, glucoseUnit = GlucoseUnit.MGDL)
    private val mode = RM(timestamp = now - T.mins(8).msecs(), mode = RM.Mode.SUSPENDED_BY_USER, duration = T.mins(30).msecs())

    @BeforeEach
    fun setUp() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        whenever(dateUtil.now()).thenReturn(now)
        whenever(activePlugin.activePump).thenReturn(pump)
        whenever(pump.isFakingTempsByExtendedBoluses).thenReturn(false)
        whenever(profileSwitch.timestamp).thenReturn(now - T.mins(6).msecs())
        whenever(persistenceLayer.observeChanges(BS::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(CA::class)).thenReturn(carbsChanged)
        whenever(persistenceLayer.observeChanges(TB::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(EB::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(TT::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(PS::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(TE::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.observeChanges(RM::class)).thenReturn(emptyFlow())
        whenever(persistenceLayer.getUserEntryDataFromTime(any())).thenReturn(emptyList())
        whenever(persistenceLayer.getBolusesFromTime(any(), any())).thenReturn(listOf(bolus))
        whenever(persistenceLayer.getCarbsFromTime(any(), any())).thenReturn(listOf(carbs))
        whenever(persistenceLayer.getTemporaryBasalsStartingFromTime(any(), any())).thenReturn(listOf(tempBasal))
        whenever(persistenceLayer.getExtendedBolusesStartingFromTime(any(), any())).thenReturn(listOf(extendedBolus))
        whenever(persistenceLayer.getTemporaryTargetDataFromTime(any(), any())).thenReturn(listOf(target))
        whenever(persistenceLayer.getProfileSwitchesFromTime(any(), any())).thenReturn(listOf(profileSwitch))
        whenever(persistenceLayer.getTherapyEventDataFromTime(any(), any<Boolean>())).thenReturn(listOf(event))
        whenever(persistenceLayer.getRunningModesFromTime(any(), any())).thenReturn(listOf(mode))
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun journal() = JournalViewModel(persistenceLayer, profileFunction, activePlugin, dateUtil, aapsLogger, rxBus)

    @Test
    fun `every kind of record is listed, newest first`() {
        val state = journal().uiState.value

        assertThat(state.isLoading).isFalse()
        assertThat(state.entries.map { it.filter }).containsExactly(
            JournalFilter.BOLUS,
            JournalFilter.CARBS,
            JournalFilter.BASAL,
            JournalFilter.EXTENDED,
            JournalFilter.TARGET,
            JournalFilter.PROFILE,
            JournalFilter.EVENTS,
            JournalFilter.MODE
        ).inOrder()
    }

    @Test
    fun `only the last thirty days are read`() = runTest {
        journal()

        verify(persistenceLayer).getBolusesFromTime(now - T.days(30).msecs(), false)
        verify(persistenceLayer).getRunningModesFromTime(now - T.days(30).msecs(), false)
    }

    @Test
    fun `an extended bolus is a temp basal when the pump uses it as one`() {
        whenever(pump.isFakingTempsByExtendedBoluses).thenReturn(true)
        val profile: EffectiveProfile = mock()
        runTest { whenever(profileFunction.getProfile(extendedBolus.timestamp)).thenReturn(profile) }

        val entries = journal().uiState.value.entries

        assertThat(entries.filterIsInstance<JournalEntry.Extended>()).isEmpty()
        assertThat(entries.filterIsInstance<JournalEntry.Basal>().map { it.tempBasal.timestamp })
            .containsExactly(tempBasal.timestamp, extendedBolus.timestamp).inOrder()
        // Without an id of its own, two such rows would have the same key in the list
        assertThat(entries.filterIsInstance<JournalEntry.Basal>().map { it.recordId }).contains(extendedBolus.id)
    }

    @Test
    fun `a failed read ends the loading and tells the user`() = runTest {
        whenever(persistenceLayer.getCarbsFromTime(any(), any())).thenThrow(IllegalStateException("database is gone"))

        val state = journal().uiState.value

        assertThat(state.isLoading).isFalse()
        val event = argumentCaptor<EventShowSnackbar>()
        verify(rxBus).send(event.capture())
        assertThat(event.firstValue.message).isEqualTo("database is gone")
    }

    @Test
    fun `a changed record is read again`() = runTest {
        journal()

        carbsChanged.emit(listOf(carbs))
        scheduler.advanceTimeBy(1_001)
        scheduler.runCurrent()

        verify(persistenceLayer, times(2)).getCarbsFromTime(any(), any())
        verify(rxBus, never()).send(any())
    }
}
