package app.aaps.plugins.nativecgm

import app.aaps.core.data.model.GV
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.SourceSensor
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.ue.Sources
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.pump.ble.EmulatedBleCentral
import app.aaps.core.interfaces.source.BgSourceGroup
import app.aaps.core.interfaces.source.SensorTileState
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.DoubleNonKey
import app.aaps.core.keys.LongNonKey
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import app.aaps.shared.tests.TestBaseWithProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class NativeCgmPluginTest : TestBaseWithProfile() {

    @Mock lateinit var persistenceLayer: PersistenceLayer

    private lateinit var plugin: NativeCgmPlugin
    private val minute = 60_000L

    @BeforeEach
    fun prepare() {
        whenever(preferences.get(DoubleKey.FslCalOffset)).thenReturn(0.0)
        whenever(preferences.get(DoubleKey.FslCalSlope)).thenReturn(1.0)
        whenever(preferences.get(DoubleKey.FslSmoothAlpha)).thenReturn(1.0)
        whenever(preferences.get(DoubleNonKey.FslLastSmooth)).thenReturn(-1.0)
        whenever(preferences.get(LongNonKey.FslSmoothLastTimeRaw)).thenReturn(-1L)
        whenever(preferences.get(LongNonKey.FslCalibrationStart)).thenReturn(0L)
        whenever(preferences.get(BooleanKey.FslCalibrationTrigger)).thenReturn(false)
        whenever(preferences.get(BooleanKey.FslCalibrationEnd)).thenReturn(true)
        whenever(preferences.get(BooleanKey.BgSourceCreateSensorChange)).thenReturn(true)
        plugin = NativeCgmPlugin(context, rh, aapsLogger, preferences, notificationManager, config, EmulatedBleCentral(), persistenceLayer, dateUtil, profileUtil)
    }

    private fun reading(minutesAgo: Int, mgdl: Double, fromHistory: Boolean = false, rate: Double? = null) =
        SensorReading(now - minutesAgo * minute, mgdl, rate, fromHistory)

    private suspend fun stored(): List<GV> = argumentCaptor<List<GV>>().let {
        verify(persistenceLayer).insertCgmSourceData(eq(Sources.BG), it.capture(), eq(emptyList()), anyOrNull())
        it.firstValue
    }

    @Test
    fun `a reading keeps the time of the sensor and gets its arrow`() = runTest {
        plugin.store(SourceSensor.LIBRE_2, listOf(reading(1, 123.0, rate = 1.5)))
        val gv = stored().single()
        assertThat(gv.timestamp).isEqualTo(now - minute)
        assertThat(gv.value).isEqualTo(123.0)
        assertThat(gv.trendArrow).isEqualTo(TrendArrow.FORTY_FIVE_UP)
        assertThat(gv.sourceSensor).isEqualTo(SourceSensor.LIBRE_2)
    }

    @Test
    fun `the Libre settings of the user count for a direct sensor too`() = runTest {
        whenever(preferences.get(DoubleKey.FslCalSlope)).thenReturn(1.1)
        whenever(preferences.get(DoubleKey.FslCalOffset)).thenReturn(5.0)
        plugin.store(SourceSensor.LIBRE_2, listOf(reading(1, 100.0)))
        val gv = stored().single()
        val offset = if (profileUtil.units == GlucoseUnit.MMOL) 5.0 * 18.0 else 5.0
        assertThat(gv.value).isWithin(0.5).of(110.0 + offset)
        assertThat(gv.noise).isEqualTo(100.0)
    }

    @Test
    fun `history fills only what no source has`() = runTest {
        val other = GV(timestamp = now - 58 * minute, value = 100.0, raw = null, noise = null, trendArrow = TrendArrow.FLAT, sourceSensor = SourceSensor.DEXCOM_G6)
        whenever(persistenceLayer.getBgReadingsDataFromTimeToTime(any(), any(), any())).thenReturn(listOf(other))
        plugin.store(SourceSensor.LIBRE_2, listOf(reading(60, 110.0, fromHistory = true), reading(45, 111.0, fromHistory = true), reading(0, 112.0)))
        assertThat(stored().map { it.timestamp }).containsExactly(now - 45 * minute, now)
    }

    @Test
    fun `a Dexcom value is stored as it is, and the same reading once`() = runTest {
        whenever(preferences.get(DoubleKey.FslCalSlope)).thenReturn(1.1)
        val other = GV(timestamp = now - 10 * minute - 20_000, value = 100.0, raw = null, noise = null, trendArrow = TrendArrow.FLAT, sourceSensor = SourceSensor.DEXCOM_G7)
        whenever(persistenceLayer.getBgReadingsDataFromTimeToTime(any(), any(), any())).thenReturn(listOf(other))
        plugin.store(SourceSensor.DEXCOM_G7, listOf(reading(10, 101.0), reading(5, 102.0, fromHistory = true), reading(0, 103.0, rate = -2.1)))
        val values = stored()
        assertThat(values.map { it.timestamp }).containsExactly(now - 5 * minute, now).inOrder()
        assertThat(values.map { it.value }).containsExactly(102.0, 103.0).inOrder()
        assertThat(values.last().trendArrow).isEqualTo(TrendArrow.SINGLE_DOWN)
        assertThat(values.last().sourceSensor).isEqualTo(SourceSensor.DEXCOM_G7)
    }

    @Test
    fun `the settings for a Libre do not change the values of the others`() = runTest {
        whenever(preferences.get(DoubleKey.FslCalSlope)).thenReturn(1.1)
        plugin.store(SourceSensor.CARESENS_AIR, listOf(reading(1, 100.0)))
        assertThat(stored().single().value).isEqualTo(100.0)
    }

    @Test
    fun `a five minute history fits between values that are there`() = runTest {
        val other = GV(timestamp = now - 60 * minute, value = 100.0, raw = null, noise = null, trendArrow = TrendArrow.FLAT, sourceSensor = SourceSensor.SINOCARE)
        whenever(persistenceLayer.getBgReadingsDataFromTimeToTime(any(), any(), any())).thenReturn(listOf(other))
        plugin.store(SourceSensor.SINOCARE, listOf(reading(58, 110.0, fromHistory = true), reading(55, 111.0, fromHistory = true), reading(50, 112.0, fromHistory = true)))
        assertThat(stored().map { it.timestamp }).containsExactly(now - 55 * minute, now - 50 * minute)
    }

    @Test
    fun `every family is stored under its own name, and its values are found again`() {
        val sources = SensorFamily.entries.map { family ->
            NativeCgmPlugin.sourceOf(SensorSnapshot(family, "", "", SensorPhase.WORKING, linked = true, startedAtMs = 1, warmupEndsAtMs = 2, endsAtMs = 3, lastReading = null, lastContactMs = 4))
        }
        assertThat(sources).containsNoDuplicates()
        assertThat(NativeCgmPlugin.OWN_SENSORS).containsAtLeastElementsIn(sources)
    }

    @Test
    fun `a reading from the future is not stored`() = runTest {
        plugin.store(SourceSensor.LIBRE_2, listOf(reading(-3, 110.0)))
        verify(persistenceLayer, never()).insertCgmSourceData(any(), any(), any(), anyOrNull())
    }

    @Test
    fun `a sensor change is recorded once`() = runTest {
        plugin.recordSensorChange(now - 120 * minute)
        verify(persistenceLayer).insertCgmSourceData(Sources.BG, emptyList(), emptyList(), now - 120 * minute)

        whenever(persistenceLayer.getLastTherapyRecordUpToNow(TE.Type.SENSOR_CHANGE))
            .thenReturn(TE(timestamp = now - 100 * minute, type = TE.Type.SENSOR_CHANGE, glucoseUnit = GlucoseUnit.MGDL))
        plugin.recordSensorChange(now - 121 * minute)
        plugin.recordSensorChange(now + minute)
        plugin.recordSensorChange(0)
        verify(persistenceLayer).insertCgmSourceData(any(), any(), any(), anyOrNull())
    }

    @Test
    fun `it is listed as a direct source`() {
        assertThat(plugin.sourceGroup).isEqualTo(BgSourceGroup.DIRECT)
    }

    @Test
    fun `the value on the screen is the one the loop uses`() = runTest {
        val gv = GV(timestamp = now - minute, value = 117.0, raw = 110.0, noise = 110.0, trendArrow = TrendArrow.FLAT, sourceSensor = SourceSensor.LIBRE_2)
        val other = gv.copy(value = 99.0, sourceSensor = SourceSensor.DEXCOM_G6)
        whenever(persistenceLayer.getBgReadingsDataFromTimeToTime(any(), any(), any())).thenReturn(listOf(other, gv))
        assertThat(plugin.usedValue(reading(1, 110.0))).isEqualTo(117.0)
        whenever(persistenceLayer.getBgReadingsDataFromTimeToTime(any(), any(), any())).thenReturn(emptyList())
        assertThat(plugin.usedValue(reading(1, 110.0))).isNull()
    }

    @Test
    fun `the tile names the cause`() {
        fun snapshot(phase: SensorPhase, problem: SensorProblem? = null) = SensorSnapshot(
            SensorFamily.LIBRE_2, "Libre 2", "", phase, linked = true, startedAtMs = 1, warmupEndsAtMs = 2, endsAtMs = 3, lastReading = null, lastContactMs = 4, problem = problem, problemSinceMs = 5
        )
        assertThat(plugin.tileOf(null).state).isEqualTo(SensorTileState.State.NONE)
        assertThat(plugin.tileOf(snapshot(SensorPhase.SIGNAL_LOST))).isEqualTo(SensorTileState(SensorTileState.State.SIGNAL_LOST, 1, 2, 3, sinceMs = 4))
        assertThat(plugin.tileOf(snapshot(SensorPhase.NO_VALUE, SensorProblem.TOO_COLD))).isEqualTo(SensorTileState(SensorTileState.State.NO_VALUE_COLD, 1, 2, 3, sinceMs = 5))
        assertThat(plugin.tileOf(snapshot(SensorPhase.NO_VALUE, SensorProblem.UNSTABLE)).state).isEqualTo(SensorTileState.State.NO_VALUE)
        assertThat(plugin.tileOf(snapshot(SensorPhase.FAILED)).state).isEqualTo(SensorTileState.State.ENDED)
    }
}
