package app.aaps.plugins.nativecgm.driver.aidex

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.core.interfaces.pump.ble.DeviceId
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.TestSensor
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class AiDexDriverTest {

    /** A LinX: gives its key to the first phone only, and a value each minute. */
    private class Sensor(private val clock: () -> Long, var startedAt: Long?) : TestSensor(
        "02:00:00:00:A1:01",
        AiDexDriver.PAIRING to CharacteristicProperty.WRITE, AiDexDriver.PAIRING to CharacteristicProperty.NOTIFY,
        AiDexDriver.COMMANDS to CharacteristicProperty.READ, AiDexDriver.COMMANDS to CharacteristicProperty.WRITE, AiDexDriver.COMMANDS to CharacteristicProperty.NOTIFY,
        AiDexDriver.VALUES to CharacteristicProperty.NOTIFY, AiDexDriver.START to CharacteristicProperty.READ
    ) {

        val pairKey = ByteArray(16) { (it * 7 + 3).toByte() }
        private var sessionKey = ByteArray(16)
        private val iv = SerialCrypto.deriveIv(SERIAL)
        var pairings = 0
        var refusesPairing = false
        var otherKey = false
        var damaged = false
        var broken = false
        val pages = mutableListOf<Int>()
        val fingersticks = mutableListOf<Pair<Int, Int>>()

        init {
            name = "LinX-$SERIAL"
        }

        val minute: Int get() = startedAt?.let { ((clock() - it) / 60_000).toInt() } ?: 0
        fun glucose(minute: Int): Int = 100 + minute % 60

        private fun encrypted(plain: ByteArray, key: ByteArray, iv: ByteArray) = assertNotNull(AesCfb128.encrypt(plain, key, iv))

        override fun connected() {
            sessionKey = ByteArray(16) { (it + links).toByte() }
        }

        override fun read(characteristic: CharacteristicId): ByteArray? = when (characteristic) {
            AiDexDriver.COMMANDS -> encrypted(sessionKey + Crc8Maxim.checksum(sessionKey).toByte(), if (otherKey) ByteArray(16) else pairKey, iv)
            AiDexDriver.START    -> if (startedAt == null) ByteArray(9) else byteArrayOf(0xEA.toByte(), 7, 9, 1, 12, 0, 0, 8, 0)
            else                 -> null
        }

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            if (characteristic == AiDexDriver.PAIRING) {
                if (data.size != 16) return
                assertTrue(data.contentEquals(SerialCrypto.deriveSecret(SERIAL)))
                pairings++
                send(characteristic, if (refusesPairing) byteArrayOf(1) else pairKey)
                return
            }
            val plain = assertNotNull(AesCfb128.decrypt(data, sessionKey, iv))
            // What it can not read it leaves unanswered
            if (!Crc16CcittFalse.validateResponse(plain)) return
            val a = plain.map { it.toInt() and 0xFF }
            when (a[0]) {
                0x10 -> answer(0x10, 0, 0, 1, 7, 1, 3, 15, 0, *"GX-01S".map { it.code }.toIntArray(), 0, 0, 0)
                0x20 -> {
                    startedAt = clock()
                    answer(0x20)
                }

                0x22 -> answer(0x22, 1, 0, 1, 0, minute and 0xFF, minute shr 8)
                0x23 -> {
                    val from = a[1] or (a[2] shl 8)
                    pages += from
                    answer(0x23, a[1], a[2], *(from..minOf(minute, from + 118)).flatMap { listOf(glucose(it), 0x80) }.toIntArray())
                }

                0x25 -> {
                    fingersticks += (a[1] or (a[2] shl 8)) to (a[3] or (a[4] shl 8))
                    answer(0x25)
                }

                else -> answer(a[0])
            }
        }

        private fun answer(opcode: Int, vararg values: Int) {
            send(AiDexDriver.COMMANDS, encrypted(Crc16CcittFalse.makeCommand(opcode, 1, *values), sessionKey, iv))
        }

        fun value() {
            if (startedAt == null) return
            val value = if (broken) 1023 else glucose(minute)
            val plain = Crc16CcittFalse.makeCommand(0xA1, 0, 0, 0, minute and 0xFF, minute shr 8, value and 0xFF, value shr 8, 10, 1, 0x40, 0x0D, 0, 0, 0)
            if (damaged) plain[6] = (plain[6] + 1).toByte()
            send(AiDexDriver.VALUES, encrypted(plain, sessionKey, iv))
        }
    }

    private fun bench(scope: TestScope, hours: Int? = 5): Pair<LinkBench<AiDexDriver>, Sensor> {
        val bench = LinkBench(scope) { AiDexDriver(it) }
        val sensor = Sensor({ bench.now }, hours?.let { bench.now - it * 3_600_000L })
        bench.central.add(sensor)
        return bench to sensor
    }

    private fun LinkBench<AiDexDriver>.checkValues(sensor: Sensor) = readings.forEach {
        val minute = ((it.timeMs - assertNotNull(sensor.startedAt)) / 60_000.0).roundToInt()
        assertTrue((minute - 1..minute + 1).any { m -> abs(sensor.glucose(m) - it.mgdl) < 0.2 }, "$minute: ${it.mgdl}")
    }

    @Test
    fun `pairs once, gives the history and then a value each minute`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(AiDexDriver.sensor("LinX-$SERIAL")))
        bench.pass(60.minutes, 1.minutes) { sensor.value() }
        val log = bench.log.joinToString("\n")
        assertEquals(SensorPhase.WORKING, bench.phase, log)
        assertEquals(1, sensor.pairings)
        assertTrue(bench.readings.count { it.fromHistory } in 45..80, "${bench.readings.count { it.fromHistory }}\n$log")
        assertTrue(bench.readings.count { !it.fromHistory } in 55..61)
        bench.checkValues(sensor)

        sensor.outOfRange = true
        bench.pass(1.hours)
        sensor.outOfRange = false
        bench.pass(20.minutes, 1.minutes) { sensor.value() }
        bench.restart()
        bench.pass(5.minutes, 1.minutes) { sensor.value() }
        assertEquals(1, sensor.pairings)
        bench.checkValues(sensor)
        val times = bench.readings.map { it.timeMs }.sorted()
        assertTrue(times.zipWithNext().drop(1).all { (a, b) -> b - a <= 6 * 60_000 }, times.zipWithNext { a, b -> (b - a) / 60_000 }.toString())
    }

    @Test
    fun `a new sensor is started and gives nothing for an hour`() = runTest {
        val (bench, sensor) = bench(this, hours = null)
        bench.start()
        bench.driver.pair(assertNotNull(AiDexDriver.sensor(SERIAL)))
        bench.pass(50.minutes, 1.minutes) { sensor.value() }
        assertNotNull(sensor.startedAt)
        assertEquals(SensorPhase.WARMING_UP, bench.phase, bench.log.joinToString("\n"))
        assertEquals(0, bench.readings.size)
        bench.pass(20.minutes, 1.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase)
        val first = bench.readings.minOf { it.timeMs - assertNotNull(sensor.startedAt) } / 60_000.0
        assertTrue(first >= 58, "$first")
    }

    @Test
    fun `a sensor that is paired with another phone is refused, and no key is kept`() = runTest {
        val (bench, sensor) = bench(this)
        sensor.refusesPairing = true
        bench.start()
        bench.driver.pair(assertNotNull(AiDexDriver.sensor(SERIAL)))
        bench.pass(20.minutes)
        assertEquals(0, bench.readings.size)
        assertTrue(SensorErrorKind.LOGIN_REFUSED in bench.errorKinds, "${bench.errorKinds}")
        sensor.refusesPairing = false
        bench.pass(60.minutes, 1.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
    }

    @Test
    fun `asks for a new key when the old one does not fit any more`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(AiDexDriver.sensor(SERIAL)))
        bench.pass(5.minutes, 1.minutes) { sensor.value() }
        assertEquals(1, sensor.pairings)
        sensor.otherKey = true
        sensor.link?.drop()
        bench.pass(120.minutes)
        assertTrue(sensor.pairings > 1, bench.log.joinToString("\n"))
        sensor.otherKey = false
        bench.pass(60.minutes, 1.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
    }

    @Test
    fun `damaged values and a sensor without a value give nothing`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(AiDexDriver.sensor(SERIAL)))
        bench.pass(5.minutes, 1.minutes) { sensor.value() }
        val before = bench.readings.size
        sensor.damaged = true
        bench.pass(5.minutes, 1.minutes) { sensor.value() }
        assertEquals(before, bench.readings.size)
        assertTrue(SensorErrorKind.DAMAGED in bench.errorKinds)
        sensor.damaged = false
        sensor.broken = true
        bench.pass(5.minutes, 1.minutes) { sensor.value() }
        assertEquals(before, bench.readings.size)
        assertEquals(SensorPhase.NO_VALUE, bench.phase)
    }

    @Test
    fun `sends a fingerstick with the minute of the sensor`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(AiDexDriver.sensor(SERIAL)))
        bench.pass(5.minutes, 1.minutes) { sensor.value() }
        bench.driver.calibrate(117.0)
        bench.pass(3.minutes, 1.minutes) { sensor.value() }
        assertEquals(1, sensor.fingersticks.size)
        assertEquals(117, sensor.fingersticks[0].second)
        assertTrue(sensor.minute - sensor.fingersticks[0].first in 0..3)
    }

    @Test
    fun `knows its sensors by name, and the F-series needs keys of the maker`() {
        fun nearby(name: String?) = AiDexDriver.nearby(Advertisement(DeviceId("02:00:00:00:A1:02"), name, -60, emptyList(), emptyMap(), emptyMap()))
        assertEquals("22222ABC9P", nearby("RXC-22222ABC9P"))
        assertEquals("2222267V4E", nearby("AiDEX X-2222267V4E"))
        assertNull(nearby("Headphones"))
        assertNull(nearby(null))
        assertTrue(AiDexDriver.needsKeys("AiDEX F-22222FZXKT"))
        assertFalse(AiDexDriver.needsKeys("AiDEX X-2222267V4E"))
        assertNull(AiDexDriver.sensor("AiDEX F-22222FZXKT"))
        assertNull(AiDexDriver.sensor("123"))
    }

    private companion object {

        const val SERIAL = "2222267V4E"
    }
}
