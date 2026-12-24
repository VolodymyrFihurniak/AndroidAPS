package app.aaps.plugins.source.testsensor

import app.aaps.core.data.model.GV
import app.aaps.core.data.model.SourceSensor
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.plugin.EnforcedState
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.pump.VirtualPump
import app.aaps.core.keys.LongNonKey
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
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.math.abs

/** autoISF build: the made up glucose source and the rule that it never works next to a real pump. */
class TestSensorPluginTest : TestBaseWithProfile() {

    @Mock lateinit var persistenceLayer: PersistenceLayer

    private val simulatedPump: PluginBase = mock(extraInterfaces = arrayOf(VirtualPump::class))
    private val realPump: PluginBase = mock()

    private lateinit var sut: TestSensorPlugin

    @BeforeEach fun prepare() {
        sut = TestSensorPlugin(context, rh, aapsLogger, persistenceLayer, activePlugin, dateUtil, preferences, config, mock())
        whenever(activePlugin.getSpecificPluginsList(PluginType.PUMP)).thenReturn(arrayListOf(simulatedPump, realPump))
        whenever(preferences.get(TestSensorStringKey.Scenario)).thenReturn(TestSensorScenario.DAY.stored)
    }

    private fun select(pump: PluginBase?) {
        whenever(simulatedPump.isEnabled(PluginType.PUMP)).thenReturn(pump === simulatedPump)
        whenever(realPump.isEnabled(PluginType.PUMP)).thenReturn(pump === realPump)
    }

    private suspend fun storedReadings(before: List<GV>): List<GV> {
        whenever(persistenceLayer.getBgReadingsDataFromTime(any(), any())).thenReturn(before)
        whenever(persistenceLayer.insertCgmSourceData(any(), any(), any(), anyOrNull())).thenReturn(PersistenceLayer.TransactionResult())
        sut.makeReadings()
        val captor = argumentCaptor<List<GV>>()
        verify(persistenceLayer).insertCgmSourceData(any(), captor.capture(), any(), anyOrNull())
        return captor.firstValue
    }

    private fun turnOn() = sut.setPluginEnabledBlocking(PluginType.BGSOURCE, true)

    private fun turnOff() = sut.setPluginEnabledBlocking(PluginType.BGSOURCE, false)

    @Test fun `the user can pick it next to a simulated pump`() {
        select(simulatedPump)
        assertThat(sut.enforcedState()).isNull()
        assertThat(sut.showInList()).isTrue()
    }

    @Test fun `a real pump forces it off and hides it`() {
        select(realPump)
        assertThat(sut.enforcedState()).isEqualTo(EnforcedState.Disabled)
        assertThat(sut.showInList()).isFalse()
    }

    @Test fun `no pump chosen yet counts as a real one`() {
        select(null)
        assertThat(sut.enforcedState()).isEqualTo(EnforcedState.Disabled)
    }

    @Test fun `picking a real pump while it runs stops the readings`() = runTest {
        select(simulatedPump)
        turnOn()
        try {
            assertThat(sut.isEnabled()).isTrue()
            select(realPump)
            assertThat(sut.isEnabled()).isFalse()
            sut.makeReadings()
            verify(persistenceLayer, never()).insertCgmSourceData(any(), any(), any(), anyOrNull())
            verify(preferences, never()).put(eq(LongNonKey.LastTestBgTime), any<Long>())
        } finally {
            turnOff()
        }
    }

    @Test fun `the first start also makes the day before`() = runTest {
        select(simulatedPump)
        turnOn()
        try {
            val readings = storedReadings(before = emptyList())
            assertThat(readings).hasSize(24 * 12 + 1)
            assertThat(readings.map { it.sourceSensor }.toSet()).containsExactly(SourceSensor.RANDOM)
            assertThat(readings.zipWithNext { a, b -> b.timestamp - a.timestamp }.toSet()).containsExactly(T.mins(5).msecs())
            verify(preferences).put(LongNonKey.LastTestBgTime, readings.last().timestamp)
        } finally {
            turnOff()
        }
    }

    @Test fun `later it makes one reading at a time`() = runTest {
        select(simulatedPump)
        turnOn()
        try {
            assertThat(storedReadings(before = listOf(mock()))).hasSize(1)
        } finally {
            turnOff()
        }
    }

    @Test fun `the day goes through normal, high and low`() {
        val day = (0 until 72).map { TestSensorScenario.DAY.valueAt(it * T.mins(5).msecs())!! }
        assertThat(day.max()).isGreaterThan(230.0)
        assertThat(day.min()).isLessThan(65.0)
        assertThat(day.min()).isGreaterThan(39.0)
        // A jump between two readings that no sensor would show makes the loop refuse the data
        assertThat(day.zipWithNext { a, b -> abs(a - b) }.max()).isLessThan(20.0)
    }

    @Test fun `signal lost gives no reading`() {
        assertThat(TestSensorScenario.LOST.valueAt(0L)).isNull()
        assertThat(TestSensorScenario.LOST.trendAt(0L)).isEqualTo(TrendArrow.NONE)
    }

    @Test fun `every scenario has a text and an unknown one falls back to the day`() {
        assertThat(TestSensorStringKey.Scenario.entries.keys).containsExactlyElementsIn(TestSensorScenario.entries.map { it.stored })
        assertThat(TestSensorScenario.fromStored("gone")).isEqualTo(TestSensorScenario.DAY)
    }
}
