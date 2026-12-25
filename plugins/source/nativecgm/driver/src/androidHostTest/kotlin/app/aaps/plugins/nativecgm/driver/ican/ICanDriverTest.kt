package app.aaps.plugins.nativecgm.driver.ican

import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.TestSensor
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class ICanDriverTest {

    /** An i3: a value every three minutes, a warm-up of two hours, and the login of the user it was started with. */
    private class Sensor(private val clock: () -> Long, val startedAt: Long) : TestSensor(
        "02:00:00:00:1C:01",
        ICanDriver.SERIAL to CharacteristicProperty.READ, ICanDriver.SOFTWARE to CharacteristicProperty.READ, ICanDriver.MODEL to CharacteristicProperty.READ,
        ICanDriver.STATUS to CharacteristicProperty.READ, ICanDriver.MEASUREMENT to CharacteristicProperty.NOTIFY,
        ICanDriver.COMMAND to CharacteristicProperty.WRITE, ICanDriver.COMMAND to CharacteristicProperty.INDICATE,
        ICanDriver.RECORDS to CharacteristicProperty.WRITE, ICanDriver.RECORDS to CharacteristicProperty.INDICATE
    ) {

        var user = "726022F50005"
        var marker = 590
        var state = 0x80
        var newCommands = true
        val asked = mutableListOf<Int>()
        private val challenge = byteArrayOf(0x30, 0x13, 0x2a, 0x44)
        private val iv = ByteArray(16).also { it[1] = challenge[0]; it[6] = challenge[1]; it[10] = challenge[2]; it[15] = challenge[3] }
        private val loginKey = ICanHealthConstants.DEFAULT_OLD_AUTH_AES_KEY_ASCII.toByteArray()
        private val glucoseKey = ICanHealthConstants.DEFAULT_OLD_GLUCOSE_AES_KEY_ASCII.toByteArray()

        init {
            name = "Sinocare CGM"
        }

        val minute: Int get() = ((clock() - startedAt) / 60_000).toInt()
        fun glucose(minute: Int): Double = 100.0 + minute % 60

        override fun read(characteristic: CharacteristicId): ByteArray? = when (characteristic) {
            ICanDriver.SERIAL   -> "726022F500010000".toByteArray()
            ICanDriver.SOFTWARE -> "V01.00".toByteArray()
            ICanDriver.MODEL    -> "iCGM-i3".toByteArray()
            ICanDriver.STATUS   -> byteArrayOf(minute.toByte(), (minute shr 8).toByte(), state.toByte(), 0, 0, 0)
            else                -> null
        }

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            if (characteristic == ICanDriver.RECORDS) return records(data)
            when (data[0]) {
                0xF3.toByte() -> send(characteristic, byteArrayOf(0x06, 0xF3.toByte(), 1) + challenge)
                0xF4.toByte() -> {
                    val right = ICanHealthParser.deriveAuthToken(challenge, user, loginKey)
                    if (data.copyOfRange(2, 18).contentEquals(right)) send(characteristic, byteArrayOf(0x1C, 0xF4.toByte(), 1))
                    else send(characteristic, byteArrayOf(0x1C, 0xF4.toByte(), 2) + assertNotNull(ICanHealthCrypto.encryptCbcPkcs7(user.toByteArray(), loginKey, iv)) + 1)
                }

                0xF6.toByte() -> send(characteristic, byteArrayOf(0x1C, 0xF6.toByte(), 1, marker.toByte(), (marker shr 8).toByte()))
            }
        }

        private fun plain(minute: Int): ByteArray {
            val value = (glucose(minute) / 18.0182 * 100).roundToInt()
            return byteArrayOf(13, 0x80.toByte(), value.toByte(), (value shr 8).toByte(), minute.toByte(), (minute shr 8).toByte(), 1, 0, 0, 0, 0, 0, 0)
        }

        private fun records(command: ByteArray) {
            if (command[0] == 0xF1.toByte() && !newCommands) {
                send(ICanDriver.RECORDS, byteArrayOf(6, 0, 0xF1.toByte(), 2))
                return
            }
            val from = command[4].toInt() and 0xff or ((command[5].toInt() and 0xff) shl 8)
            asked += from
            (from..minute).filter { it % 3 == 0 }.forEach { send(ICanDriver.MEASUREMENT, assertNotNull(ICanHealthCrypto.encryptCbcPkcs7(plain(it), glucoseKey, iv))) }
            send(ICanDriver.RECORDS, byteArrayOf(6, 0, 0xF1.toByte(), 1))
        }

        fun value() {
            val minute = minute / 3 * 3
            send(ICanDriver.MEASUREMENT, byteArrayOf(minute.toByte(), (minute shr 8).toByte(), 2) + assertNotNull(ICanHealthCrypto.encryptCbcPkcs7(plain(minute), glucoseKey, iv)))
        }
    }

    private fun bench(scope: TestScope, hours: Int = 5): Pair<LinkBench<ICanDriver>, Sensor> {
        val bench = LinkBench(scope) { ICanDriver(it) }
        val sensor = Sensor({ bench.now }, bench.now - hours * 3_600_000L)
        bench.central.add(sensor)
        return bench to sensor
    }

    private fun LinkBench<ICanDriver>.checkValues(sensor: Sensor) = readings.forEach {
        val minute = ((it.timeMs - sensor.startedAt) / 60_000.0).roundToInt()
        assertTrue((minute - 1..minute + 1).any { m -> abs(sensor.glucose(m) - it.mgdl) < 0.2 }, "$minute: ${it.mgdl}")
    }

    @Test
    fun `gives the history and then a value every three minutes`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(ICanDriver.sensor("726022F50005")))
        bench.pass(60.minutes, 3.minutes) { sensor.value() }
        val log = bench.log.joinToString("\n")
        assertEquals(SensorPhase.WORKING, bench.phase, log)
        assertEquals(listOf(120), sensor.asked)
        assertTrue(bench.readings.count { it.fromHistory } in 28..37, "${bench.readings.count { it.fromHistory }}\n$log")
        assertTrue(bench.readings.count { !it.fromHistory } in 18..20)
        bench.checkValues(sensor)

        sensor.outOfRange = true
        bench.pass(1.hours)
        sensor.outOfRange = false
        bench.pass(15.minutes, 3.minutes) { sensor.value() }
        assertEquals(2, sensor.asked.size)
        bench.checkValues(sensor)
        val times = bench.readings.map { it.timeMs }.sorted()
        assertTrue(times.zipWithNext().drop(1).all { (a, b) -> b - a <= 7 * 60_000 }, times.zipWithNext { a, b -> (b - a) / 60_000 }.toString())
    }

    @Test
    fun `a sensor of another user says his id, and older firmware takes the older command`() = runTest {
        val (bench, sensor) = bench(this)
        sensor.user = "abc123def456"
        sensor.newCommands = false
        bench.start()
        bench.driver.pair(assertNotNull(ICanDriver.sensor("726022F50005")))
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
        assertTrue(bench.readings.size > 30)
        bench.restart()
        bench.pass(6.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase)
    }

    @Test
    fun `a sensor that was not started with the maker's app gives nothing`() = runTest {
        val (bench, sensor) = bench(this)
        sensor.marker = 0xFFFF
        bench.start()
        bench.driver.pair(assertNotNull(ICanDriver.sensor("726022F50005")))
        bench.pass(10.minutes, 3.minutes) { sensor.value() }
        assertEquals(0, bench.readings.size)
        assertEquals(SensorPhase.NO_VALUE, bench.phase)
        assertEquals(SensorProblem.NOT_STARTED, bench.driver.snapshot.value?.problem)
    }

    @Test
    fun `an ended sensor is over`() = runTest {
        val (bench, sensor) = bench(this)
        sensor.state = 0x40
        bench.start()
        bench.driver.pair(assertNotNull(ICanDriver.sensor("726022F50005")))
        bench.pass(1.minutes)
        assertEquals(SensorPhase.ENDED, bench.phase)
    }

    @Test
    fun `another sensor near by is not taken`() = runTest {
        val (bench, _) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(ICanDriver.sensor("826022F50005")))
        bench.pass(5.minutes)
        assertEquals(0, bench.readings.size)
        assertNull(bench.driver.sensor?.address)
        assertNull(ICanDriver.sensor("12"))
    }
}
