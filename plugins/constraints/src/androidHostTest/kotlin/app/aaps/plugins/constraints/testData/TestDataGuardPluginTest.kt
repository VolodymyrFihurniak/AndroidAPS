package app.aaps.plugins.constraints.testData

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.pump.Pump
import app.aaps.core.interfaces.pump.PumpWithConcentration
import app.aaps.core.interfaces.pump.VirtualPump
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.LongNonKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.objects.constraints.ConstraintObject
import app.aaps.plugins.constraints.ConstraintsStringsValues
import app.aaps.shared.tests.TestBase
import app.aaps.shared.tests.generatedTextResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/** autoISF build: made up glucose must not drive a real pump. */
class TestDataGuardPluginTest : TestBase() {

    private interface SimulatedPump : Pump, VirtualPump

    @Mock lateinit var activePlugin: ActivePlugin
    @Mock lateinit var preferences: Preferences
    @Mock lateinit var dateUtil: DateUtil
    @Mock lateinit var notificationManager: NotificationManager
    @Mock lateinit var pumpWithConcentration: PumpWithConcentration

    private val now = 1_700_000_000_000L
    private val realPump: Pump = mock()
    private val simulatedPump: SimulatedPump = mock()

    private lateinit var sut: TestDataGuardPlugin

    @BeforeEach fun prepare() {
        whenever(dateUtil.now()).thenReturn(now)
        whenever(activePlugin.activePump).thenReturn(pumpWithConcentration)
        sut = TestDataGuardPlugin(aapsLogger, generatedTextResolver("constraints" to ConstraintsStringsValues::textOf), activePlugin, preferences, dateUtil, notificationManager)
    }

    private fun given(pump: Pump, lastTestReadingAgo: Long?) {
        whenever(pumpWithConcentration.selectedActivePump()).thenReturn(pump)
        whenever(preferences.get(LongNonKey.LastTestBgTime)).thenReturn(lastTestReadingAgo?.let { now - it } ?: 0L)
    }

    private suspend fun closedLoop() = sut.isClosedLoopAllowed(ConstraintObject(true, aapsLogger)).value()
    private fun loop() = sut.isLoopInvocationAllowed(ConstraintObject(true, aapsLogger)).value()
    private fun bolus() = sut.applyBolusConstraints(ConstraintObject(3.0, aapsLogger)).value()

    @Test fun `a real pump right after the test sensor gets no loop and no bolus`() = runTest {
        given(realPump, T.mins(2).msecs())
        assertThat(loop()).isFalse()
        assertThat(closedLoop()).isFalse()
        assertThat(bolus()).isEqualTo(0.0)
    }

    @Test fun `a bolus is possible again after 15 minutes, the loop is not`() = runTest {
        given(realPump, T.mins(16).msecs())
        assertThat(loop()).isFalse()
        assertThat(closedLoop()).isFalse()
        assertThat(bolus()).isEqualTo(3.0)
    }

    @Test fun `the loop is possible again after 24 hours`() = runTest {
        given(realPump, T.hours(24).msecs() + 1)
        assertThat(loop()).isTrue()
        assertThat(closedLoop()).isTrue()
    }

    @Test fun `a simulated pump is not limited`() = runTest {
        given(simulatedPump, T.mins(2).msecs())
        assertThat(loop()).isTrue()
        assertThat(closedLoop()).isTrue()
        assertThat(bolus()).isEqualTo(3.0)
    }

    @Test fun `a phone that never used a test source is not limited`() = runTest {
        given(realPump, null)
        assertThat(loop()).isTrue()
        assertThat(closedLoop()).isTrue()
        assertThat(bolus()).isEqualTo(3.0)
    }

    @Test fun `a clock set back does not open the guard`() = runTest {
        given(realPump, -T.hours(1).msecs())
        assertThat(loop()).isFalse()
        assertThat(bolus()).isEqualTo(0.0)
    }
}
