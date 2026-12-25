package app.aaps.plugins.nativecgm.driver.caresens

import app.aaps.core.interfaces.pump.ble.BleFailure
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.TemporaryFolder
import app.aaps.plugins.nativecgm.driver.TestSensor
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class CareSensAirDriverTest {

    /** Firmware 1.5: it takes one app, wants a bond with the PIN, and keeps all its records. */
    private class Sensor(private val clock: () -> Long, val startedAt: Long) : TestSensor(
        "02:00:00:00:CA:01",
        CareSensAirDriver.SERIAL to CharacteristicProperty.READ, CareSensAirDriver.SOFTWARE to CharacteristicProperty.READ,
        CareSensAirDriver.DATA to CharacteristicProperty.NOTIFY, CareSensAirDriver.DATA to CharacteristicProperty.WRITE_WITHOUT_RESPONSE,
        CareSensAirDriver.CONTROL to CharacteristicProperty.NOTIFY, CareSensAirDriver.CONTROL to CharacteristicProperty.WRITE_WITHOUT_RESPONSE,
        CareSensAirDriver.REGISTRATION to CharacteristicProperty.NOTIFY, CareSensAirDriver.REGISTRATION to CharacteristicProperty.WRITE_WITHOUT_RESPONSE
    ) {

        var registered = false
        var lost: IntRange = IntRange.EMPTY
        /** The glucose under the sensor, mg/dL, or null when the sensor measures nothing. */
        var glucose: (Int) -> Double? = { 130.0 + 40 * sin(it / 20.0) }
        var asked = mutableListOf<Int>()
        val pins = mutableListOf<String?>()

        init {
            name = CareSensAirDriver.NAME + "C123"
            advertised = listOf(CareSensAirDriver.SERVICE)
        }

        override suspend fun onBond(pin: String?): BleResult<Unit> {
            pins += pin
            return if (pin == "007ABC") BleResult.Ok(Unit) else BleResult.Failed(BleFailure(BleFailure.Kind.REFUSED))
        }

        override fun read(characteristic: CharacteristicId): ByteArray? = when (characteristic) {
            CareSensAirDriver.SERIAL   -> "SYNTHETIC123\u0000\u0000".toByteArray()
            CareSensAirDriver.SOFTWARE -> "1.5.2".toByteArray()
            else                       -> null
        }

        val newest: Int get() = ((clock() - startedAt) / 300_000).toInt()

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            val u32 = { at: Int -> data.littleEndian().u32(at) }
            when {
                characteristic == CareSensAirDriver.REGISTRATION -> {
                    val reply = ByteArray(35)
                    data.copyInto(reply, 0, 0, 34)
                    reply[34] = if (data[34] == 1.toByte() && registered) 5 else 0
                    registered = true
                    send(characteristic, reply)
                }

                data.hasHeader(0xC0, 1)                          -> {
                    val expected = CareSensAirProtocol.authentication(CareSensAirVersion.parse("1.5.2"), "SYNTHETIC123")
                    val reply = ByteArray(32)
                    reply.littleEndian().put(0, 0xC0.toByte()).put(1, 1).putInt(2, (clock() / 1000).toInt()).putShort(11, 10_000).put(31, if (data.contentEquals(expected)) 1 else 0)
                    send(characteristic, reply)
                }

                data.hasHeader(0xC0, 2)                          -> {
                    val reply = ByteArray(14)
                    reply.littleEndian().put(0, 0xC0.toByte()).put(1, 2).putFloat(2, 0.10067f).putFloat(6, 1.49594f).putInt(10, ((clock() - startedAt) / 1000).toInt())
                    send(characteristic, reply)
                }

                data.hasHeader(0xC2, 1)                          -> factory(characteristic)
                data.hasHeader(0xC4, 1)                          -> {
                    asked += u32(2).toInt()
                    val records = (u32(2).toInt() + 1..newest).filter { it !in lost }
                    send(characteristic, byteArrayOf(0xC4.toByte(), 1, records.size.toByte(), (records.size shr 8).toByte()))
                    records.forEach { send(characteristic, record(it)) }
                }
            }
        }

        private fun factory(to: CharacteristicId) {
            val payload = ByteArray(724)
            payload.littleEndian().putFloat(5, 3.5226f).put(71, 3)
            val crc = crc16(payload)
            send(to, byteArrayOf(0xC2.toByte(), 1) + payload.copyOf(157))
            send(to, byteArrayOf(0xC2.toByte(), 2) + payload.copyOfRange(157, 362))
            send(to, byteArrayOf(0xC2.toByte(), 2) + payload.copyOfRange(362, 724))
            send(to, byteArrayOf(0xC2.toByte(), 3, (crc shr 8).toByte(), crc.toByte()))
        }

        private fun crc16(data: ByteArray): Int {
            var crc = 0xFFFF
            for (b in data) {
                crc = crc xor ((b.toInt() and 0xFF) shl 8)
                repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
                crc = crc and 0xFFFF
            }
            return crc
        }

        private fun record(number: Int): ByteArray {
            val raw = ByteArray(84)
            val b = raw.littleEndian()
            b.put(0, 0xC5.toByte()).put(1, 1).putInt(12, number).putInt(16, ((startedAt + number * 300_000L) / 1000).toInt()).putShort(22, 3500)
            // As CareSensAirScenarios makes it, for 35 degrees
            val current = glucose(number)?.let { it * 3.5226 / 100 * (1 + 0.0328 * (35 - 34.0854)) + 0.7 } ?: 0.15
            for (i in 0 until 30) b.putShort(24 + i * 2, ((current / 100 + 0.10067) * 40950 / 1.49594 + i % 3).toInt().toShort())
            return raw
        }
    }

    private fun bench(scope: TestScope, startedAgo: Long): Pair<LinkBench<CareSensAirDriver>, Sensor> {
        val folder = TemporaryFolder().newFolder("air")
        val bench = LinkBench(scope) { CareSensAirDriver(it, folder) }
        val sensor = Sensor({ bench.now }, bench.now - startedAgo)
        bench.central.add(sensor)
        return bench to sensor
    }

    @Test
    fun `a running sensor gives its history and then a value every five minutes`() = runTest {
        val (bench, sensor) = bench(this, 5 * 3_600_000L)
        bench.start()
        bench.driver.pair(assertNotNull(CareSensAirDriver.sensor(CODE)))
        bench.pass(2.minutes)
        val log = bench.log.joinToString("\n")
        assertEquals(listOf<String?>("007ABC"), sensor.pins, log)
        assertEquals(SensorPhase.WORKING, bench.phase, log)
        assertTrue(abs(bench.starts.single() - sensor.startedAt) < 5000)
        assertTrue(bench.readings.size > 40, "${bench.readings.size}\n$log")
        assertEquals(1, bench.readings.count { !it.fromHistory })
        bench.readings.drop(6).forEach { assertEquals(130.0 + 40 * sin((it.timeMs - sensor.startedAt) / 300_000.0 / 20), it.mgdl, 25.0) }
        val before = bench.readings.size

        bench.pass(1.hours)
        assertEquals(before + 12, bench.readings.size)
        assertEquals(1, sensor.asked.count { it == 0 })
        assertEquals(1, sensor.pins.size)

        // The app starts again: the kept records bring the calculation back, the sensor is asked only for what is new
        bench.restart()
        bench.pass(30.minutes)
        assertEquals(before + 18, bench.readings.size)
        assertEquals(1, sensor.asked.count { it == 0 })
        assertEquals(bench.readings.size, bench.readings.map { it.timeMs }.toSet().size)
    }

    @Test
    fun `fills the gap after the sensor was away, and goes on when records are lost`() = runTest {
        val (bench, sensor) = bench(this, 5 * 3_600_000L)
        bench.start()
        bench.driver.pair(assertNotNull(CareSensAirDriver.sensor(CODE)))
        bench.pass(2.minutes)
        sensor.outOfRange = true
        bench.pass(2.hours)
        assertEquals(SensorPhase.SIGNAL_LOST, bench.phase)
        sensor.lost = 70..72
        sensor.outOfRange = false
        bench.pass(20.minutes)
        val numbers = bench.readings.map { ((it.timeMs - sensor.startedAt) / 300_000.0).toInt() }.toSet()
        assertTrue((60..69).all { it in numbers } && (73..sensor.newest).all { it in numbers }, "$numbers")
        assertEquals(SensorPhase.WORKING, bench.phase)
    }

    @Test
    fun `a wrong PIN is told`() = runTest {
        val (bench, _) = bench(this, 5 * 3_600_000L)
        bench.start()
        bench.driver.pair(assertNotNull(CareSensAirDriver.sensor(CODE.replace("007ABC", "007ABD"))))
        bench.pass(5.minutes)
        assertEquals(SensorPhase.NEEDS_SCAN, bench.phase)
        assertTrue(SensorErrorKind.LOGIN_REFUSED in bench.errorKinds)
        assertEquals(0, bench.readings.size)
    }

    @Test
    fun `values that cannot be used are not given, and the user is told`() = runTest {
        val (bench, sensor) = bench(this, 5 * 3_600_000L)
        sensor.glucose = { if (it > 62) null else 130.0 }
        bench.start()
        bench.driver.pair(assertNotNull(CareSensAirDriver.sensor(CODE)))
        bench.pass(3.hours)
        assertEquals(SensorPhase.NO_VALUE, bench.phase, bench.readings.takeLast(5).toString())
        assertTrue(SensorErrorKind.UNSTABLE in bench.errorKinds)
    }

    @Test
    fun `reads the code from the box`() {
        assertEquals("SYNTHETIC123", CareSensAirDriver.sensor(CODE)?.serial)
        assertEquals("SYNTHETIC123", CareSensAirDriver.sensor(CODE.drop(1))?.serial)
        assertNull(CareSensAirDriver.sensor("(01)088067120000001729123121SYNTHETIC123"))
    }

    private companion object {

        const val CODE = "\u001d01088067120000001729123121SYNTHETIC123\u001d240007ABC\u001d250ABCD0123456789EF"
    }
}
