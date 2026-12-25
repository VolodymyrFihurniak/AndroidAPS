package app.aaps.plugins.nativecgm.driver.anytime

import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.SensorHint
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.TemporaryFolder
import app.aaps.plugins.nativecgm.driver.TestSensor
import app.aaps.plugins.nativecgm.driver.anytime.AnytimeConstants.Family
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class AnytimeDriverTest {

    private val folder = TemporaryFolder()

    private class Sensor(private val clock: () -> Long, name: String, var startedAt: Long?) : TestSensor(
        "02:00:00:00:A0:01",
        *(if (AnytimeConstants.resolveFamily(name).family == Family.CT2) listOf(AnytimeDriver.OLD_NOTIFY, AnytimeDriver.OLD_WRITE) else listOf(AnytimeDriver.NOTIFY, AnytimeDriver.WRITE)).let {
            arrayOf(it[0] to CharacteristicProperty.NOTIFY, it[1] to CharacteristicProperty.WRITE)
        }
    ) {

        val family = AnytimeConstants.resolveFamily(name).family
        private val notify = services.characteristics.keys.first { CharacteristicProperty.NOTIFY in assertNotNull(services.characteristics[it]) }
        var bound = startedAt != null
        var starts = 0
        var voltage: Int? = null
        var parameters: ByteArray? = null
        var identity: List<Byte>? = null
        var key = 0
        var answersHistory = true
        var answersSeries = true
        var dead = false
        var error = 0
        var pulls = 0
        val fingersticks = mutableListOf<Int>()

        init {
            this.name = name
        }

        val record: Int get() = startedAt?.let { ((clock() - it) / 180_000).toInt() } ?: -1
        fun current(id: Int): Float = if (dead) 0f else ((12f + 3f * sin(id / 60f)) * 100).roundToInt() / 100f
        fun glucose(id: Int): Int = 100 + id % 60

        private fun sum(vararg bytes: Int) = ByteArray(bytes.size + 1) { if (it < bytes.size) bytes[it].toByte() else bytes.sum().toByte() }
        private fun answer(vararg bytes: Int) = send(notify, sum(*bytes))

        private fun start() {
            starts++
            bound = true
            startedAt = clock()
        }

        private fun hundredths(id: Int) = (current(id) * 100).roundToInt()

        /** The 6 bytes of one record in a row. */
        private fun wide(id: Int) = hundredths(id).let { listOf(0, 100, it shr 8, it and 255, 74, 0) }

        private fun ct5(id: Int): List<Int> {
            val value = if (id < 14) 0 else glucose(id)
            return wide(id) + listOf(value shr 8, value and 255, error, 0, 0)
        }

        private fun hidden(opcode: Int, id: Int, payload: List<Int>) =
            answer(opcode, id and 255, id shr 8, *AnytimeFrames.ct5Decode(payload.map { it.toByte() }.toByteArray(), key).map { it.toInt() and 255 }.toIntArray())

        private fun one(opcode: Int, id: Int) {
            val now = hundredths(id)
            when (family) {
                Family.CT2 -> answer(if (opcode == 7) 0x44 else 0x47, id shr 8, id and 255, 26, 12, 25, 10, 0, (now / 10) shr 8, (now / 10) and 255, 0, 10, 33, 90)
                Family.CT3 -> send(notify, byteArrayOf(opcode.toByte(), id.toByte(), (id shr 8).toByte(), 1, 0, (now / 100).toByte(), (now % 100).toByte(), 74, 0))
                else       -> send(notify, byteArrayOf(opcode.toByte(), id.toByte(), (id shr 8).toByte(), *wide(id).map { it.toByte() }.toByteArray(), 0, 0))
            }
        }

        fun value() {
            if (startedAt == null) return
            if (family == Family.CT5) hidden(0x35, record, ct5(record)) else one(7, record)
        }

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            val a = data.map { it.toInt() and 255 }
            when (family) {
                Family.CT2 -> when (a[0]) {
                    0x48 -> if (data.copyOfRange(1, data.size - 1).toString(Charsets.US_ASCII) == name) answer(0x48, 0x55, 0xAA)
                    0x54 -> answer(0x54, 0x55, 0xAA)
                    0x53 -> {
                        if (!bound) start()
                        answer(0x53, 0x55, 0xAA)
                    }

                    0x55 -> if (answersHistory) {
                        pulls++
                        one(8, a[1] shl 8 or a[2])
                    }
                }

                Family.CT5 -> ct5Command(a, data)
                else       -> when (a[0]) {
                    0x11 -> if (family == Family.CT3) send(notify, byteArrayOf(0x11, 0, if (bound) 1 else 0)) else answer(0x11, 0, if (bound) 1 else 0)
                    0x20 -> send(notify, byteArrayOf(0x20) + "V1402".toByteArray())
                    0x15 -> {
                        voltage = a[1]
                        answer(0x15, a[1])
                    }

                    0x05 -> answer(5, 0, 0, 0, 0, 0, 0, 0, 0, 4, 10)
                    0x03 -> answer(3)
                    0x06 -> {
                        start()
                        answer(6)
                    }

                    0x08 -> if (answersHistory) {
                        pulls++
                        val id = a[1] or (a[2] shl 8)
                        if (id <= record) one(8, id) else send(notify, byteArrayOf(8))
                    }

                    0x22 -> if (answersHistory && answersSeries) {
                        pulls++
                        val id = a[1] or (a[2] shl 8)
                        answer(0x22, a[1], a[2], *(id until minOf(id + a[3], record + 1)).flatMap { wide(it) }.toIntArray())
                    }
                }
            }
        }

        private fun ct5Command(a: List<Int>, data: ByteArray) {
            when (a[0]) {
                0x04 -> answer(3, 126, 12, 25, 10, 0, 0)
                0x05 -> answer(5, *IntArray(18))
                0x11 -> answer(0x11, 0, if (bound) 1 else 0, *IntArray(10))
                0x30 -> {
                    identity = data.copyOfRange(1, 5).toList()
                    key = 0
                    answer(0x30, 0, 0, 0, 0, 0, 0, 0, 0)
                }

                0x31 -> answer(0x31, 0, 0, 0, 0, if (data.copyOfRange(1, 5).toList() == identity) 1 else 0)
                0x3F -> send(notify, byteArrayOf(0x3F) + AnytimeFrames.ct5Decode("0056131041576115100F1".toByteArray(), key) + 0)
                0x38 -> {
                    parameters = AnytimeFrames.ct5Encode(data.copyOfRange(1, 13), key)
                    answer(0x38, *IntArray(12))
                }

                0x06 -> {
                    start()
                    answer(6)
                }

                0x37 -> if (answersHistory) {
                    pulls++
                    val id = a[1] or (a[2] shl 8)
                    hidden(0x37, id, (id until minOf(id + a[3], record + 1)).flatMap { ct5(it) })
                }

                0x09 -> {
                    fingersticks += a[1] shl 8 or a[2]
                    answer(9, 1)
                }
            }
        }
    }

    private fun bench(scope: TestScope, name: String, hours: Int? = 5): Pair<LinkBench<AnytimeDriver>, Sensor> {
        val bench = LinkBench(scope) { AnytimeDriver(it, folder.root) }
        val sensor = Sensor({ bench.now }, name, hours?.let { bench.now - it * 3_600_000L })
        bench.central.add(sensor)
        return bench to sensor
    }

    /** What the model gives when it sees each record from the start. */
    private fun LinkBench<AnytimeDriver>.checkModel(sensor: Sensor, code: String) {
        val read = AnytimeQr.parse(code)
        val model = AnytimeAlgorithm(sensor.family, read?.k, read?.r)
        val all = (0..sensor.record).map { model.process(AnytimeRawRecord(0, it, 1f, sensor.current(it), 34f, ByteArray(0))).mgdl }
        for (reading in readings) {
            val id = ((reading.timeMs - assertNotNull(sensor.startedAt)) / 180_000.0).roundToInt()
            assertTrue((id - 1..id).any { it in all.indices && abs(all[it] - reading.mgdl) <= 1.0 }, "$id: ${reading.mgdl}, ${all.getOrNull(id)}")
        }
    }

    @Test
    fun `a CT3 gives the same values as if it was there from the start`() = runTest {
        val (bench, sensor) = bench(this, "SN16001234", hours = 40)
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("SN16001234", CODE)))
        bench.pass(60.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
        assertEquals(0, sensor.starts)
        assertTrue(sensor.pulls >= 800)
        assertTrue(bench.readings.count { !it.fromHistory } in 18..21, "${bench.readings.count { !it.fromHistory }}")
        assertTrue(bench.readings.count { it.fromHistory } in 200..320, "${bench.readings.count { it.fromHistory }}")
        bench.checkModel(sensor, CODE)

        sensor.outOfRange = true
        bench.pass(1.hours)
        sensor.outOfRange = false
        bench.pass(30.minutes, 3.minutes) { sensor.value() }
        bench.restart()
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        assertTrue(sensor.pulls < 900, "${sensor.pulls}")
        bench.checkModel(sensor, CODE)
        val times = bench.readings.map { it.timeMs }.sorted()
        assertTrue(times.zipWithNext().drop(1).all { (a, b) -> b - a <= 7 * 60_000 }, times.zipWithNext { a, b -> (b - a) / 60_000 }.toString())
    }

    @Test
    fun `a CT3 without its history gives nothing`() = runTest {
        val (bench, sensor) = bench(this, "SN16001234", hours = 40)
        sensor.answersHistory = false
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("SN16001234", CODE)))
        bench.pass(60.minutes, 3.minutes) { sensor.value() }
        assertEquals(0, bench.readings.size)
        assertEquals(SensorPhase.NO_VALUE, bench.phase)
    }

    @Test
    fun `starts a new CT4 with the voltage from its code`() = runTest {
        val (bench, sensor) = bench(this, "SN72001234", hours = null)
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("SN72001234", CODE)))
        bench.pass(50.minutes, 3.minutes) { sensor.value() }
        assertEquals(1, sensor.starts, bench.log.joinToString("\n"))
        assertEquals(0, sensor.voltage)
        assertEquals(SensorPhase.WARMING_UP, bench.phase)
        assertEquals(0, bench.readings.size)
        bench.pass(60.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase)
        assertNull(bench.driver.snapshot.value?.hint)
        bench.checkModel(sensor, CODE)
    }

    @Test
    fun `a CT4 without a code, and with an older transmitter, says that its sensitivity is not known`() = runTest {
        val (bench, sensor) = bench(this, "SN80001234", hours = 30)
        sensor.answersSeries = false
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("SN80001234", "")))
        bench.pass(30.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
        assertEquals(SensorHint.UNKNOWN_SENSITIVITY, bench.driver.snapshot.value?.hint)
        assertTrue(bench.readings.count { it.fromHistory } > 200)
    }

    @Test
    fun `an old transmitter is greeted with its name`() = runTest {
        val (bench, sensor) = bench(this, "SN08402458")
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("SN08402458", "")))
        bench.pass(30.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
        assertTrue(bench.readings.size > 40)
    }

    @Test
    fun `starts a new Anytime 5 with its own sensitivity`() = runTest {
        val (bench, sensor) = bench(this, "Anytime 5 123456", hours = null)
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("Anytime 5 123456", "")))
        bench.pass(75.minutes, 3.minutes) { sensor.value() }
        assertEquals(1, sensor.starts, bench.log.joinToString("\n"))
        assertEquals(listOf(1, 15, 1, 0), assertNotNull(sensor.parameters).take(4).map { it.toInt() })
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
        assertNull(bench.driver.snapshot.value?.hint)
        bench.driver.calibrate(117.0)
        bench.pass(6.minutes, 3.minutes) { sensor.value() }
        assertEquals(listOf(117), sensor.fingersticks)

        sensor.outOfRange = true
        bench.pass(1.hours)
        sensor.outOfRange = false
        bench.pass(30.minutes, 3.minutes) { sensor.value() }
        bench.restart()
        bench.pass(9.minutes, 3.minutes) { sensor.value() }
        assertEquals(1, sensor.starts)
        for (reading in bench.readings) {
            val id = ((reading.timeMs - assertNotNull(sensor.startedAt)) / 180_000.0).roundToInt()
            assertTrue(abs(sensor.glucose(id) - reading.mgdl) <= 1, "$id: ${reading.mgdl}")
        }
        val times = bench.readings.map { it.timeMs }.sorted()
        assertTrue(times.zipWithNext().all { (a, b) -> b - a <= 7 * 60_000 }, times.zipWithNext { a, b -> (b - a) / 60_000 }.toString())
    }

    @Test
    fun `an Anytime 5 of another app is read and not started again`() = runTest {
        val (bench, sensor) = bench(this, "Anytime 5 123456", hours = 30)
        sensor.key = 0x5A
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("Anytime 5 123456", "")))
        bench.pass(30.minutes, 3.minutes) { sensor.value() }
        assertEquals(0, sensor.starts)
        assertNull(sensor.identity)
        assertEquals(SensorPhase.WORKING, bench.phase, bench.log.joinToString("\n"))
        assertTrue(bench.readings.size > 200)
        for (reading in bench.readings) {
            val id = ((reading.timeMs - assertNotNull(sensor.startedAt)) / 180_000.0).roundToInt()
            assertTrue((id - 1..id + 1).any { abs(sensor.glucose(it) - reading.mgdl) <= 1 }, "$id: ${reading.mgdl}")
        }
    }

    @Test
    fun `a sensor with a fault gives nothing, and one that counts anew is over`() = runTest {
        val (bench, sensor) = bench(this, "SN16001234", hours = 5)
        bench.start()
        bench.driver.pair(assertNotNull(AnytimeDriver.sensor("SN16001234", CODE)))
        bench.pass(15.minutes, 3.minutes) { sensor.value() }
        val before = bench.readings.size
        assertTrue(before > 0)
        sensor.dead = true
        bench.pass(120.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.NO_VALUE, bench.phase, bench.log.joinToString("\n"))
        assertTrue(bench.readings.size < before + 25, "${bench.readings.drop(before).map { it.mgdl }}")
        sensor.dead = false
        sensor.startedAt = bench.now
        bench.pass(6.minutes, 3.minutes) { sensor.value() }
        assertEquals(SensorPhase.ENDED, bench.phase)
    }

    @Test
    fun `knows which sensors need their code`() {
        assertTrue(AnytimeDriver.needsCode("SN16001234"))
        assertFalse(AnytimeDriver.needsCode("Anytime 5 123456"))
        assertNull(AnytimeDriver.sensor("SN16001234", ""))
        assertNull(AnytimeDriver.sensor("SN72001234", "nonsense"))
        assertNull(AnytimeDriver.sensor("Headphones", CODE))
        assertTrue(AnytimeDriver.isCode(CODE))
    }

    private companion object {

        const val CODE = "161012001012345551"
    }
}
