package app.aaps.pump.virtual.test

import app.aaps.core.data.pump.defs.PumpType
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.pump.BolusProgressData
import app.aaps.core.interfaces.pump.DetailedBolusInfo
import app.aaps.core.interfaces.pump.PumpSync
import app.aaps.core.interfaces.pump.VirtualPump
import app.aaps.core.interfaces.queue.CommandQueue
import app.aaps.core.keys.StringKey
import app.aaps.pump.virtual.VirtualStrings
import app.aaps.pump.virtual.keys.VirtualStringNonPreferenceKey
import app.aaps.shared.tests.TestBaseWithProfile
import app.aaps.shared.tests.generatedTextResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/** autoISF build: the pump for testing the app without a pump. */
class TestPumpPluginTest : TestBaseWithProfile() {

    @Mock lateinit var commandQueue: CommandQueue
    @Mock lateinit var pumpSync: PumpSync
    @Mock lateinit var persistenceLayer: PersistenceLayer
    @Mock lateinit var bolusProgressData: BolusProgressData

    private lateinit var sut: TestPumpPlugin

    @BeforeEach fun prepare() {
        sut = TestPumpPlugin(
            aapsLogger, rxBus, generatedTextResolver(), preferences, commandQueue, pumpSync, config, dateUtil, persistenceLayer,
            { pumpEnactResultProvider() }, ch, profileFunction, bolusProgressData, CoroutineScope(Dispatchers.Unconfined), mock()
        )
    }

    /** The test sensor and the guard ask `is VirtualPump`: without it they would take this pump for a real one. */
    @Test fun `it counts as a simulated pump`() {
        assertThat(sut).isInstanceOf(VirtualPump::class.java)
    }

    @Test fun `it has its own name and is not the default pump`() {
        assertThat(sut.pluginDescription.pluginName).isEqualTo(VirtualStrings.test_pump)
        assertThat(sut.isDefault()).isFalse()
    }

    @Test fun `a bolus lowers the reservoir`() = runTest {
        whenever(preferences.observe(StringKey.VirtualPumpType)).thenReturn(MutableStateFlow(""))
        whenever(preferences.get(StringKey.VirtualPumpType)).thenReturn(PumpType.GENERIC_AAPS.description)
        whenever(preferences.get(VirtualStringNonPreferenceKey.SerialNumber)).thenReturn("TEST")
        sut.onStart()
        try {
            val before = sut.reservoirInUnitsFlow.value
            sut.deliverTreatment(DetailedBolusInfo().apply { insulin = 2.0 })
            assertThat(sut.reservoirInUnitsFlow.value).isEqualTo(before - 2)
        } finally {
            sut.onStop()
        }
    }

    @Test fun `the levels go down with time and fill up again`() {
        val levels = TestPumpLevels(0L)
        levels.passTime(T.hours(10).msecs(), basalRate = 1.0)
        assertThat(levels.reservoir).isWithin(0.01).of(50.0)
        assertThat(levels.battery).isWithin(0.01).of(30.0)
        levels.passTime(T.hours(16).msecs(), basalRate = 8.0)
        assertThat(levels.reservoir).isEqualTo(TestPumpLevels.FULL_RESERVOIR)
        assertThat(levels.battery).isEqualTo(100.0)
    }

    @Test fun `a clock set back changes nothing`() {
        val levels = TestPumpLevels(T.hours(5).msecs())
        levels.passTime(0L, basalRate = 1.0)
        assertThat(levels.reservoir).isEqualTo(60.0)
    }
}
