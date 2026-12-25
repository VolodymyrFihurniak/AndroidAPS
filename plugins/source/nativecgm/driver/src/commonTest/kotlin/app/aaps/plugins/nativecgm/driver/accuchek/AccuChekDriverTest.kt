package app.aaps.plugins.nativecgm.driver.accuchek

import app.aaps.core.interfaces.pump.ble.BleFailure
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.TestSensor
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class AccuChekDriverTest {

    private class Sensor(private val clock: () -> Long, val startedAt: Long) : TestSensor(
        "02:00:00:00:AC:01", AccuChekDriver.MEASUREMENT to CharacteristicProperty.NOTIFY, AccuChekDriver.STATUS to CharacteristicProperty.READ,
        AccuChekDriver.CONTROL to CharacteristicProperty.WRITE, AccuChekDriver.CONTROL to CharacteristicProperty.INDICATE,
        AccuChekDriver.RECORDS to CharacteristicProperty.WRITE, AccuChekDriver.RECORDS to CharacteristicProperty.INDICATE
    ) {

        val asked = mutableListOf<Int>()
        val pins = mutableListOf<String?>()
        var value: (Int) -> Int = { 100 + it % 50 }

        init {
            name = "AC-1R000162641"
            advertised = listOf(AccuChekDriver.SERVICE)
        }

        val minute: Int get() = ((clock() - startedAt) / 60_000).toInt()

        override suspend fun onBond(pin: String?): BleResult<Unit> {
            pins += pin
            return if (pin == "123456") BleResult.Ok(Unit) else BleResult.Failed(BleFailure(BleFailure.Kind.REFUSED))
        }

        override fun read(characteristic: CharacteristicId): ByteArray = byteArrayOf(minute.toByte(), (minute shr 8).toByte(), 0, 2, 0).let { it + crc(it) }

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            if (characteristic == AccuChekDriver.CONTROL) {
                assertContentEquals(crc(data.copyOf(data.size - 2)), data.copyOfRange(data.size - 2, data.size))
                val answer = if (data[0].toInt() == 2) byteArrayOf(3, 5) else byteArrayOf(28, 5, 1)
                send(characteristic, answer + crc(answer))
            } else {
                val from = data[3].toInt() and 0xff or ((data[4].toInt() and 0xff) shl 8)
                asked += from
                (from..minute).filter { it % 5 == 0 }.forEach { send(AccuChekDriver.MEASUREMENT, message(it)) }
                send(characteristic, byteArrayOf(6, 0, 1, 1))
            }
        }

        private fun message(minute: Int): ByteArray {
            val v = value(minute)
            val body = if (v > 0) byteArrayOf(13, 0x43, v.toByte(), (v shr 8).toByte(), minute.toByte(), (minute shr 8).toByte(), 2, 0xf0.toByte(), 0xff.toByte(), 100, 0)
            else byteArrayOf(15, 0xe3.toByte(), 2, 8, minute.toByte(), (minute shr 8).toByte(), 8, 2, 0x40, 0xf0.toByte(), 0xff.toByte(), 0x38, 0)
            return body + crc(body)
        }
    }

    /** The sensor is there for half a minute with each value. */
    private fun LinkBench<AccuChekDriver>.live(sensor: Sensor, minutes: Int) = pass(minutes.minutes, 10.seconds) {
        val since = (now - sensor.startedAt) % 300_000
        if (sensor.outOfRange != since > 30_000) sensor.outOfRange = since > 30_000
    }

    /** The value tells its minute, as they come every five. */
    private fun minuteOf(reading: SensorReading, sensor: Sensor): Int {
        val about = ((reading.timeMs - sensor.startedAt) / 60_000.0).roundToInt()
        return (about - 3..about + 3).first { it % 5 == 0 && sensor.value(it) == reading.mgdl.toInt() }
    }

    private fun bench(scope: TestScope): Pair<LinkBench<AccuChekDriver>, Sensor> {
        val bench = LinkBench(scope) { AccuChekDriver(it) }
        val sensor = Sensor({ bench.now }, bench.now - 5 * 3_600_000L - 100_000)
        sensor.outOfRange = true
        bench.central.add(sensor)
        return bench to sensor
    }

    @Test
    fun `gives the values since the start and then one every five minutes`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(AccuChekDriver.sensor(CODE, "123456")))
        bench.live(sensor, 60)
        val log = bench.log.joinToString("\n")
        assertEquals(listOf<String?>("123456"), sensor.pins, log)
        assertEquals(SensorPhase.WORKING, bench.phase, log)
        assertEquals(60, sensor.asked.first())
        val minutes = bench.readings.map { minuteOf(it, sensor) }
        // The emulated Bluetooth does not notice a device that comes near while a link waits for it, so the last one may be missing
        assertTrue((60..sensor.minute - 5 step 5).all { it in minutes }, "$minutes\n$log")
        assertEquals(minutes.size, minutes.toSet().size)
        bench.readings.forEach { assertTrue(abs(it.timeMs - sensor.startedAt - minuteOf(it, sensor) * 60_000L) < 60_000) }
        assertEquals(-1.6, assertNotNull(bench.readings.last().ratePerMinute), 0.001)
        assertTrue(SensorErrorKind.LINK_LOST !in bench.errorKinds, bench.errorKinds.toString())
    }

    @Test
    fun `a value lower than it can measure is a low only after low values`() = runTest {
        val (bench, sensor) = bench(this)
        sensor.value = { if (it > 330) 0 else 60 }
        bench.start()
        bench.driver.pair(assertNotNull(AccuChekDriver.sensor(CODE, "123456")))
        bench.live(sensor, 60)
        assertEquals(40.0, bench.readings.last().mgdl)
        assertEquals(SensorPhase.WORKING, bench.phase)

        val (other, second) = bench(this)
        second.value = { if (it > 330) 0 else 250 }
        other.start()
        other.driver.pair(assertNotNull(AccuChekDriver.sensor(CODE, "123456")))
        other.live(second, 60)
        assertEquals(250.0, other.readings.last().mgdl)
        assertTrue(SensorErrorKind.UNSTABLE in other.errorKinds)
    }

    @Test
    fun `a wrong PIN is told`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(AccuChekDriver.sensor(CODE, "111111")))
        sensor.outOfRange = false
        bench.pass(5.minutes)
        assertEquals(SensorPhase.NEEDS_SCAN, bench.phase)
    }

    /** From a real sensor, in the comments of Juggluco (cpp/accu/java.cpp). */
    @Test
    fun `recorded messages`() {
        val fault = assertNotNull(AccuChekMessage.parse("0EC3FF07AF460802FF07FF07EA5C".hexToByteArray()))
        assertTrue(fault.mgdl.isNaN())
        assertEquals(0x46af, fault.minute)
        val low = assertNotNull(AccuChekMessage.parse("0FE30208E515080240F0FF38006427".hexToByteArray()))
        assertTrue(low.tooLow && low.mgdl == Double.NEGATIVE_INFINITY)
        assertEquals(0x15e5, low.minute)
        assertNull(AccuChekMessage.parse("0FE30208E515080240F0FF38006428".hexToByteArray()))
        assertContentEquals("952c".hexToByteArray(), crc(AccuChekDriver.GET_INTERVAL))
        assertContentEquals("36f0".hexToByteArray(), crc(AccuChekDriver.LAST_STEP))
        assertContentEquals("8e00".hexToByteArray(), crc(AccuChekDriver.NO_LOW_ALARM))
    }

    @Test
    fun `reads the code of the applicator`() {
        assertEquals("1R000162641", AccuChekDriver.sensor(CODE, "")?.serial)
        assertEquals("1R000162641", AccuChekDriver.sensor("\u001d" + CODE.drop(1), "")?.serial)
        assertNull(AccuChekDriver.sensor(CODE, "12345"))
        assertNull(AccuChekDriver.sensor("0104015630088010", ""))
    }

    private companion object {

        const val CODE = "]01040156300880101125031317260203211R000162641"
    }
}
