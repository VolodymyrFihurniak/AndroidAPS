package app.aaps.ui.compose.overview

import app.aaps.core.data.aps.BasalData
import app.aaps.core.data.model.GV
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.SourceSensor
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.aps.AutosensDataStore
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.configuration.InitProgress
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.db.ProcessedTbrEbData
import app.aaps.core.interfaces.iob.GlucoseStatusProvider
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.overview.graph.BgInfoData
import app.aaps.core.interfaces.overview.graph.GraphConfig
import app.aaps.core.interfaces.overview.graph.GraphConfigRepository
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.profile.EffectiveProfile
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.Event
import app.aaps.core.interfaces.ui.UiRestartImpl
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.interfaces.utils.Translator
import app.aaps.core.interfaces.utils.TrendCalculator
import app.aaps.core.interfaces.utils.fabric.FabricPrivacy
import app.aaps.core.interfaces.workflow.CalculationSignals
import app.aaps.core.keys.StringKey
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.keys.interfaces.Preferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import kotlin.reflect.KClass

/**
 * autoISF build: a glucose value that gets 9 min old is marked as old (struck out), also when nothing else happens.
 *
 * The timer of the mark runs at the exact moment of 9 min. Before, a refresh in this millisecond found the value
 * "not old yet" and set no new timer, so a value without a mark could stay on the screen after the signal was lost.
 *
 * runBlocking, not runTest: the cache works on the real IO dispatcher, which virtual time cannot reach.
 */
internal class OverviewDataCacheOldBgTest {

    @Volatile private var now = NOW

    private lateinit var sut: OverviewDataCacheImpl

    @BeforeEach
    fun setUp(): Unit = runBlocking {
        val dateUtil: DateUtil = mock()
        whenever(dateUtil.now()).thenAnswer { now }
        val config: Config = mock()
        whenever(config.initProgressFlow).thenReturn(MutableStateFlow(InitProgress(done = true)))
        val graphConfigRepository: GraphConfigRepository = mock()
        whenever(graphConfigRepository.graphConfigFlow).thenReturn(MutableStateFlow(GraphConfig()))
        val signals: CalculationSignals = mock()
        whenever(signals.progress).thenReturn(MutableStateFlow(100))
        val preferences: Preferences = mock()
        whenever(preferences.observe(StringKey.GeneralUnits)).thenReturn(MutableStateFlow(""))
        whenever(preferences.observe(UnitDoubleKey.OverviewHighMark)).thenReturn(MutableStateFlow(180.0))
        whenever(preferences.observe(UnitDoubleKey.OverviewLowMark)).thenReturn(MutableStateFlow(72.0))
        val profileUtil: ProfileUtil = mock()
        whenever(profileUtil.units).thenReturn(GlucoseUnit.MGDL)
        whenever(profileUtil.toTargetRangeString(any(), any(), any(), any())).thenReturn("100")
        whenever(profileUtil.fromMgdlToStringInUnits(any(), any())).thenReturn("58")
        val trendCalculator: TrendCalculator = mock()
        whenever(trendCalculator.getTrendDescription(any())).thenReturn("stable")
        val rxBus: RxBus = mock()
        whenever(rxBus.toFlow(any<KClass<Event>>())).thenReturn(emptyFlow())

        // The calculation has no data, so the value comes from the database. This read can be cancelled.
        val persistenceLayer: PersistenceLayer = mock()
        whenever(persistenceLayer.getLastGlucoseValue()).thenAnswer { reading }
        whenever(persistenceLayer.observeChanges(any<KClass<*>>())).thenReturn(emptyFlow())
        whenever(persistenceLayer.databaseClearedFlow).thenReturn(emptyFlow())
        val profileFunction: ProfileFunction = mock()
        whenever(profileFunction.getProfile()).thenReturn(mock<EffectiveProfile>())
        whenever(profileFunction.getProfileName()).thenReturn("Test")
        whenever(profileFunction.getUnits()).thenReturn(GlucoseUnit.MGDL)
        val iobCobCalculator: IobCobCalculator = mock()
        whenever(iobCobCalculator.ads).thenReturn(mock<AutosensDataStore>())
        whenever(iobCobCalculator.getBasalData(any(), any())).thenReturn(BasalData())

        sut = OverviewDataCacheImpl(
            aapsLogger = mock<AAPSLogger>(),
            persistenceLayer = persistenceLayer,
            processedTbrEbData = mock<ProcessedTbrEbData>(),
            profileUtil = profileUtil,
            profileFunction = profileFunction,
            preferences = preferences,
            graphConfigRepository = graphConfigRepository,
            dateUtil = dateUtil,
            trendCalculator = trendCalculator,
            iobCobCalculatorProvider = { iobCobCalculator },
            glucoseStatusProvider = mock<GlucoseStatusProvider>(),
            loop = mock<Loop>(),
            config = config,
            processedDeviceStatusData = mock<ProcessedDeviceStatusData>(),
            rxBus = rxBus,
            activePlugin = mock<ActivePlugin>(),
            decimalFormatter = mock<DecimalFormatter>(),
            translator = mock<Translator>(),
            rh = mock<TextResolver>(),
            uiRestart = UiRestartImpl(),
            fabricPrivacy = mock<FabricPrivacy>(),
            signals = signals,
            observeDatabase = true
        )
    }

    @Test
    fun `a value is marked as old at the moment it gets 9 minutes old`() = runBlocking<Unit> {
        assertThat(awaitBg { true }.isOutdated).isFalse()

        // The clock shows exactly 9 min when the timer runs, and not one millisecond more
        now = NOW + LEFT

        assertThat(awaitBg { it.isOutdated }.timestamp).isEqualTo(reading.timestamp)
    }

    private suspend fun awaitBg(condition: (BgInfoData) -> Boolean): BgInfoData =
        withTimeout(TIMEOUT) { sut.bgInfoFlow.filterNotNull().first(condition) }

    private companion object {

        const val NOW = 1_000_000_000L
        /** The value is not old yet for this long. Real time, so long enough for the first check of the test. */
        const val LEFT = 3_000L
        /** Only a failing test waits this long. The first mocks of a run alone can take several seconds. */
        const val TIMEOUT = 30_000L

        val reading = GV(
            timestamp = NOW + LEFT - T.mins(9).msecs(), value = 58.0, raw = null, noise = null,
            trendArrow = TrendArrow.FLAT, sourceSensor = SourceSensor.UNKNOWN
        )
    }
}
