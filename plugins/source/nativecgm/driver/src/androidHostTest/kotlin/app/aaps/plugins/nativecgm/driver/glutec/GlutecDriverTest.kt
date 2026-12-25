package app.aaps.plugins.nativecgm.driver.glutec

import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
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

class GlutecDriverTest {

    /** Keeps the records that were not confirmed, and sends them again. */
    private class Sensor(private val clock: () -> Long, var startedAt: Long) : TestSensor(
        "02:00:00:00:C0:01", GlutecDriver.NOTIFY to CharacteristicProperty.NOTIFY, GlutecDriver.WRITE to CharacteristicProperty.WRITE
    ) {

        var confirmed = 0
        var begins = false
        var damaged = false
        var dead = false

        init {
            name = "Glutec-W2510"
            confirmed = record - 5
        }

        val record: Int get() = ((clock() - startedAt) / 180_000).toInt()
        fun current(record: Int): Int = if (dead) 0 else (160 + 30 * sin(record / 40.0)).toInt()

        private fun frame(command: Int, vararg data: Int): ByteArray {
            val body = byteArrayOf(0x5A, 0xA5.toByte(), command.toByte(), data.size.toByte(), *data.map { it.toByte() }.toByteArray(), 0, 0)
            return MQCrc16.stamp(body, if (damaged) 0x2222 else 0x100)
        }

        fun value() {
            if (begins) send(GlutecDriver.NOTIFY, frame(6, 0)) else {
                val now = record
                (confirmed + 1..now).toList().takeLast(200).chunked(3).forEach { part ->
                    send(GlutecDriver.NOTIFY, frame(4, *part.flatMap { listOf(0x40, it and 255, it shr 8, current(it) and 255, current(it) shr 8, 50) }.toIntArray()))
                }
                send(GlutecDriver.NOTIFY, frame(5, 0))
            }
        }

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            if (data.contentEquals(GlutecDriver.CONFIRM_DATA)) confirmed = record
            if (data.contentEquals(GlutecDriver.CONFIRM_BEGIN)) {
                begins = false
                startedAt = clock()
                confirmed = 0
            }
        }
    }

    private fun bench(scope: TestScope, hours: Int = 30): Pair<LinkBench<GlutecDriver>, Sensor> {
        val bench = LinkBench(scope) { GlutecDriver(it) }
        val sensor = Sensor({ bench.now }, bench.now - hours * 3_600_000L)
        bench.central.add(sensor)
        return bench to sensor
    }

    @Test
    fun `gives values only after a fingerstick, and the missed ones after an outage`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(GlutecDriver.sensor("Glutec-W2510", null)))
        bench.pass(15.minutes, 3.minutes) { sensor.value() }
        assertEquals(0, bench.readings.size)
        assertEquals(SensorProblem.NEEDS_CALIBRATION, bench.driver.snapshot.value?.problem, bench.log.joinToString("\n"))

        bench.driver.calibrate(120.0)
        val at = sensor.current(sensor.record)
        bench.pass(60.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
        assertTrue(abs(bench.readings.first().mgdl - 120) <= 4, "${bench.readings.first()}")
        sensor.outOfRange = true
        bench.pass(1.hours)
        sensor.outOfRange = false
        bench.pass(30.minutes, 3.minutes) { sensor.value() }
        bench.restart()
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        for (reading in bench.readings) {
            val record = ((reading.timeMs - sensor.startedAt) / 180_000.0).toInt()
            assertTrue((record - 1..record + 1).any { abs((sensor.current(it) - 2.0) / (at - 2) * 120 - reading.mgdl) <= 5 }, "$record: ${reading.mgdl}, ${sensor.current(record) * 120 / at}")
        }
        val times = bench.readings.map { it.timeMs }.sorted()
        assertTrue(times.zipWithNext().all { (a, b) -> b - a <= 10 * 60_000 }, times.zipWithNext { a, b -> (b - a) / 60_000 }.toString())
    }

    @Test
    fun `a transmitter that begins anew needs a new fingerstick`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(GlutecDriver.sensor("Glutec-W2510", "02:00:00:00:C0:01")))
        bench.pass(6.minutes, 3.minutes) { sensor.value() }
        bench.driver.calibrate(120.0)
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        val before = bench.readings.size
        assertTrue(before > 0)
        sensor.begins = true
        bench.pass(30.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WARMING_UP, bench.phase, bench.log.joinToString("\n"))
        bench.pass(60.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorProblem.NEEDS_CALIBRATION, bench.driver.snapshot.value?.problem)
        assertEquals(before, bench.readings.size)
    }

    @Test
    fun `damaged data and a sensor without a current give nothing`() = runTest {
        val (bench, sensor) = bench(this)
        bench.start()
        bench.driver.pair(assertNotNull(GlutecDriver.sensor("Glutec-W2510", null)))
        bench.driver.calibrate(120.0)
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        val before = bench.readings.size
        assertTrue(before > 0)
        sensor.damaged = true
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        assertTrue(SensorErrorKind.DAMAGED in bench.errorKinds)
        sensor.damaged = false
        sensor.dead = true
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        assertEquals(before, bench.readings.size)
        assertEquals(SensorProblem.UNSTABLE, bench.driver.snapshot.value?.problem)
        assertNull(GlutecDriver.sensor("", null))
    }
}
