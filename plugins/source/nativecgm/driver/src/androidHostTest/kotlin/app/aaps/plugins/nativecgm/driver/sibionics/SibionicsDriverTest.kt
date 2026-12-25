package app.aaps.plugins.nativecgm.driver.sibionics

import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorHint
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.TemporaryFolder
import app.aaps.plugins.nativecgm.driver.TestSensor
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsConstants.Variant
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsGs3Protocol.FrameCipher
import kotlinx.coroutines.test.runTest
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val MAC = "A1:B2:C3:D4:E5:F6"
private const val MINUTE = 60_000L

private fun u16(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte())
private fun u32(value: Long) = ByteArray(4) { (value shr (8 * it)).toByte() }

/** A made up sensor that sends raw values, one a minute since [startedAt]. */
private class RawSensor(private val clock: () -> Long, var startedAt: Long, private val key: Variant, private val older: Boolean = false) :
    TestSensor(MAC, SibionicsDriver.NOTIFY to CharacteristicProperty.NOTIFY, SibionicsDriver.WRITE to CharacteristicProperty.WRITE_WITHOUT_RESPONSE) {

    init {
        name = "LT260346HU"
    }

    var asked = mutableListOf<Int>()
    private var streaming = -1
    private var loggedIn = false
    var missing: IntRange = IntRange.EMPTY
    var quiet = false

    val newest get() = ((clock() - startedAt) / MINUTE).toInt()

    fun raw(index: Int) = 60 + (15 * sin(index / 40.0)).toInt()
    private val temperature = 335

    private fun packed(plain: ByteArray): ByteArray {
        val whole = byteArrayOf((plain.size + 1).toByte()) + plain
        return SibionicsProtocol.encrypt(whole + SibionicsProtocol.checksum(whole))
    }

    private fun say(code: Int) = send(SibionicsDriver.NOTIFY, packed(byteArrayOf(code.toByte(), 0, 0)))

    override fun connected() {
        streaming = -1
        loggedIn = false
    }

    override fun written(characteristic: CharacteristicId, data: ByteArray) {
        if (data[0] == 0xAA.toByte()) {
            if (older) sendOlder((data[3].toInt() and 0xFF) or ((data[4].toInt() and 0xFF) shl 8))
            return
        }
        if (older) return
        val plain = SibionicsProtocol.decrypt(data)
        when (plain[1].toInt()) {
            0x01 -> if (plain.copyOfRange(9, 25).contentEquals(SibionicsProtocol.deriveSessionKey(key))) {
                loggedIn = true
                say(0x01)
            }

            0x07 -> if (loggedIn) say(0x07)
            0x03 -> if (loggedIn) say(0x03)
            0x08 -> {
                streaming = (plain[2].toInt() and 0xFF) or ((plain[3].toInt() and 0xFF) shl 8)
                asked += streaming
                say(0x08)
                // It has no such minute yet: it answers with the newest one, or not at all
                if (streaming > newest && !quiet) streaming = newest
                tick()
            }
        }
    }

    private fun sendOlder(from: Int) {
        asked += from
        val indexes = (from..newest).filter { it !in missing }.take(10)
        if (indexes.isEmpty()) return
        fun be(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())
        var frame = byteArrayOf(0xAA.toByte(), 0x55, 0x09, indexes.size.toByte())
        for (i in indexes) frame += be(i) + be(temperature) + be(500) + be(raw(i)) + be(0) + be(newest - i) + be(0)
        send(SibionicsDriver.NOTIFY, frame + SibionicsProtocol.checksum(frame))
    }

    /** Sends what is new, as the sensor does by itself. */
    fun tick() {
        while (streaming in 0..newest) {
            val indexes = (streaming..newest).filter { it !in missing }.take(20)
            if (indexes.isEmpty()) return
            var frame = byteArrayOf(0x08, indexes.size.toByte()) + u16(indexes.first()) + u32((startedAt + indexes.first() * MINUTE) / 1000)
            for (i in indexes) frame += u16(temperature) + u16(500) + u16(raw(i)) + byteArrayOf(0, 0)
            if (!send(SibionicsDriver.NOTIFY, packed(frame))) return
            streaming = indexes.last() + 1
        }
    }
}

/** A made up Chinese GS3: its values are finished. */
private class FinishedSensor(private val clock: () -> Long, val startedAt: Long) :
    TestSensor(MAC, SibionicsDriver.NOTIFY to CharacteristicProperty.NOTIFY, SibionicsDriver.WRITE to CharacteristicProperty.WRITE, SibionicsDriver.SERIAL_NUMBER to CharacteristicProperty.READ) {

    init {
        name = "AAA263101PZ6"
    }

    private val identity = SibionicsConstants.macBytes("11:22:33:44:55:66")
    val newest get() = ((clock() - startedAt) / MINUTE).toInt()
    fun tenths(index: Int) = 55 + index % 40

    override fun read(characteristic: CharacteristicId) = "11:22:33:44:55:66".toByteArray()

    private fun say(plain: ByteArray) = send(SibionicsDriver.NOTIFY, checkNotNull(SibionicsGs3Protocol.applyCipher(FrameCipher.REGISTERED_V3, identity, plain)))
    private fun hidden(value: Int) = SibionicsGs3Protocol.aesOfb(SibionicsGs3Protocol.GLUCOSE_KEY, ByteArray(16), u16(value))

    override fun written(characteristic: CharacteristicId, data: ByteArray) {
        val plain = checkNotNull(SibionicsGs3Protocol.applyCipher(FrameCipher.REGISTERED_V3, identity, data))
        when (plain[1].toInt() and 0xFF) {
            SibionicsGs3Protocol.CMD_AUTH_V3     -> say(SibionicsGs3Protocol.frame(SibionicsGs3Protocol.CMD_AUTH_V3, byteArrayOf(1, 0)))
            SibionicsGs3Protocol.CMD_SYS_INFO    -> say(
                SibionicsGs3Protocol.frame(
                    SibionicsGs3Protocol.CMD_SYS_INFO,
                    byteArrayOf(plain[2]) + if (plain[2].toInt() == 3) u16(1) + u32(startedAt / 1000) + u32(clock() / 1000) + u32(clock() / 1000) + u16(newest) else ByteArray(4)
                )
            )

            SibionicsGs3Protocol.CMD_GET_DATA_V3 -> {
                val from = (plain[2].toInt() and 0xFF) or ((plain[3].toInt() and 0xFF) shl 8)
                val indexes = (from..newest).take(10)
                if (indexes.isEmpty()) return
                var payload = byteArrayOf(indexes.size.toByte()) + u16(from)
                // The shown value only comes every fifth minute, the inner one is 3 tenths lower
                for (i in indexes) payload += u16(330) + u16(0) + hidden(tenths(i) - 3) + u16(if (i % 5 == 0) tenths(i) else 0xFF01) + hidden(tenths(i)) + byteArrayOf(2, 4) + u16(0) + u16(0)
                say(SibionicsGs3Protocol.frame(SibionicsGs3Protocol.CMD_DATA_HISTORY, payload + u16(newest - indexes.last())))
            }
        }
    }
}

class SibionicsDriverTest {

    private val folder = TemporaryFolder()

    private fun inTime(work: suspend LinkBench<SibionicsDriver>.() -> Unit) = runTest { LinkBench(this) { SibionicsDriver(it, folder.root) }.work() }

    private val first = "\u001D0106972831641803112412191725121810LT4F241247J\u001D21241247YEZ1450HAJ02"
    private val probe = "\u001D0106972831641476112602081727080710LT46260201C\u001D21EU2VCZUQPSHD5Q"
    private val second = "\u001D0106972831641476112507301726072910LT46250683C\u001D21P2250683013AQT98"

    private suspend fun LinkBench<SibionicsDriver>.use(sensor: RawSensor, type: String = "eu", code: String = "YMWD016F0LT260346HU") {
        central.add(sensor)
        driver.pair(checkNotNull(SibionicsDriver.sensor(type, code)))
        start()
    }

    private fun LinkBench<SibionicsDriver>.go(sensor: RawSensor, minutes: Int) = pass(minutes.minutes, 1.minutes) { sensor.tick() }

    /** What the algorithm makes of the whole of [sensor] in one go, in mg/dL by minute. */
    private fun expected(sensor: RawSensor, variant: Variant, sensitivity: Float): Map<Int, Double> {
        val algorithm = SibionicsAlgorithm(variant, sensitivity)
        return (1..sensor.newest).mapNotNull { i -> algorithm.process(sensor.raw(i) / 10f, 33.5f, i)?.let { i to (it * 18f).toDouble() } }.toMap()
    }

    private fun LinkBench<SibionicsDriver>.byMinute(sensor: RawSensor) = readings.associate { ((it.timeMs - sensor.startedAt + 30_000) / MINUTE).toInt() to it.mgdl }

    @Test fun values_are_those_of_the_makers_algorithm_also_after_a_restart_and_a_time_out_of_range() = inTime {
        val sensor = RawSensor({ now }, now - 200 * MINUTE, Variant.EU)
        use(sensor)
        go(sensor, 5)
        assertEquals(SensorPhase.WORKING, driver.snapshot.value?.phase)
        assertEquals(0, sensor.asked.first())
        go(sensor, 20)
        restart()
        go(sensor, 20)
        // It went on where it was: the sensor did not have to send all again
        assertTrue(sensor.asked.last() > 200)
        sensor.outOfRange = true
        go(sensor, 60)
        assertEquals(SensorPhase.SIGNAL_LOST, driver.snapshot.value?.phase)
        sensor.outOfRange = false
        go(sensor, 30)
        val right = expected(sensor, Variant.EU, SibionicsSensitivity.sensitivityFor("YMWD016F", Variant.EU))
        val given = byMinute(sensor)
        assertTrue(given.size > 80)
        for ((minute, mgdl) in given) assertEquals(right.getValue(minute), mgdl, "minute $minute")
        // Nothing from the warm-up
        assertTrue(given.keys.min() >= 58)
        assertEquals(listOf(sensor.startedAt), starts.distinct().map { it - it % 1000 })
    }

    @Test fun the_older_protocol_is_asked_each_minute() = inTime {
        val sensor = RawSensor({ now }, now - 90 * MINUTE, Variant.CHINESE, older = true)
        use(sensor, "chinese", "\u001D0106972831640165112312091724120810LT41231108C\u001D21231108GEPD802JPP76")
        sensor.name = "XX3108"
        go(sensor, 1)
        assertNull(driver.sensor?.address)
        sensor.name = "LT41231108C"
        go(sensor, 25)
        assertEquals(SensorPhase.WORKING, phase)
        val right = expected(sensor, Variant.CHINESE, SibionicsSensitivity.sensitivityFor(checkNotNull(driver.sensor)["shortCode"], Variant.CHINESE))
        for ((minute, mgdl) in byMinute(sensor)) assertEquals(right.getValue(minute), mgdl, "minute $minute")
    }

    @Test fun a_long_hole_makes_it_start_again_from_the_first_minute() = inTime {
        val sensor = RawSensor({ now }, now - 100 * MINUTE, Variant.EU)
        use(sensor)
        go(sensor, 5)
        sensor.missing = 106..160
        go(sensor, 70)
        assertContains(errorKinds, SensorErrorKind.DAMAGED)
        assertTrue(sensor.asked.count { it == 0 } > 1)
        // The minutes came after all: the values fit again
        sensor.missing = IntRange.EMPTY
        go(sensor, 10)
        assertEquals(SensorPhase.WORKING, phase)
        assertEquals(expected(sensor, Variant.EU, SibionicsSensitivity.sensitivityFor("YMWD016F", Variant.EU))[sensor.newest], readings.last().mgdl)
    }

    @Test fun a_transmitter_on_a_new_sensor_counts_anew() = onNewSensor(quiet = false)
    @Test fun a_transmitter_that_does_not_know_the_minute_is_asked_for_the_first_one() = onNewSensor(quiet = true)

    private fun onNewSensor(quiet: Boolean) = inTime {
        val sensor = RawSensor({ now }, now - 3000 * MINUTE, Variant.SIBIONICS2)
        sensor.name = "P225043JMV"
        sensor.quiet = quiet
        use(sensor, "sibionics2", second)
        go(sensor, 5)
        assertEquals(SensorPhase.WORKING, phase)
        val before = readings.size
        sensor.outOfRange = true
        sensor.startedAt = now
        go(sensor, 20)
        sensor.outOfRange = false
        go(sensor, 15)
        assertEquals(SensorPhase.WARMING_UP, phase)
        assertEquals(before, readings.size)
        assertEquals(2, starts.size)
        go(sensor, 60)
        assertEquals(SensorPhase.WORKING, phase)
    }

    @Test fun a_wrong_type_falls_back_to_the_key_of_the_sensor() = inTime {
        val sensor = RawSensor({ now }, now - 200 * MINUTE, Variant.HEMATONIX)
        sensor.name = "AB0683PQTZ"
        use(sensor, "gs3", "AB0683PQTZ")
        assertEquals(SensorHint.UNKNOWN_SENSITIVITY, driver.snapshot.value?.hint)
        go(sensor, 3)
        assertNotNull(log.firstOrNull { "answered to the key of hematonix" in it })
    }

    @Test fun a_wrong_time_gives_no_values() = inTime {
        val sensor = RawSensor({ now + 30 * MINUTE }, now - 200 * MINUTE, Variant.EU)
        use(sensor)
        go(sensor, 5)
        assertEquals(SensorProblem.PHONE_CLOCK, driver.snapshot.value?.problem)
        val before = readings.size
        go(sensor, 20)
        assertEquals(before, readings.size)
    }

    @Test fun values_that_were_not_stored_come_again() = inTime {
        val sensor = RawSensor({ now }, now - 100 * MINUTE, Variant.EU)
        storingFails = true
        use(sensor)
        go(sensor, 3)
        assertTrue(readings.isEmpty())
        storingFails = false
        go(sensor, 5)
        val right = expected(sensor, Variant.EU, SibionicsSensitivity.sensitivityFor("YMWD016F", Variant.EU))
        for ((minute, mgdl) in byMinute(sensor)) assertEquals(right.getValue(minute), mgdl, "minute $minute")
        assertTrue(byMinute(sensor).keys.min() < 65)
    }

    @Test fun the_chinese_gs3_gives_its_own_values() = inTime {
        val sensor = FinishedSensor({ now }, now - 100 * MINUTE)
        central.add(sensor)
        driver.pair(checkNotNull(SibionicsDriver.sensor("gs3cn", "AAA263101PZ6")))
        start()
        pass(30.minutes)
        assertEquals(SensorPhase.WORKING, phase)
        assertTrue(readings.size > 25)
        for (reading in readings) {
            val minute = ((reading.timeMs - sensor.startedAt + 30_000) / MINUTE).toInt()
            assertEquals(sensor.tenths(minute) * 1.8, reading.mgdl, 1.9, "minute $minute")
        }
        restart()
        val before = readings.size
        pass(10.minutes)
        assertTrue(readings.drop(before).all { it.timeMs > now - 12 * MINUTE })
        assertNull(driver.snapshot.value?.hint)
    }

    @Test fun the_code_of_the_box() {
        val eu = checkNotNull(SibionicsDriver.sensor("eu", first))
        assertEquals("YEZ1450HAJ0", eu.serial)
        assertEquals("YEZ1450H", eu["shortCode"])
        val two = checkNotNull(SibionicsDriver.sensor("sibionics2", second))
        assertEquals("0683013AQT9", two.serial)
        assertEquals("0683013A", two["shortCode"])
        // A Sibionics 2 is not taken for another type, whatever its code looks like
        for (code in listOf(second, probe)) {
            assertNull(SibionicsDriver.sensor("eu", code))
            assertNotNull(SibionicsDriver.sensor("sibionics2", code))
            assertEquals(listOf("sibionics2"), SibionicsDriver.typesOf(code))
        }
        assertEquals(listOf("eu", "hematonix", "chinese", "sibionics2", "gs1procn"), SibionicsDriver.typesOf(first))
        // A wrong check digit, another maker, and too short a name
        assertNull(SibionicsDriver.sensor("sibionics2", second.replace("1476", "1475")))
        assertNull(SibionicsDriver.typesOf("0100386270001863"))
        assertNull(SibionicsDriver.sensor("eu", "123"))
    }

    @Test fun a_far_transmitter_is_not_taken() = inTime {
        val sensor = RawSensor({ now }, now - 200 * MINUTE, Variant.SIBIONICS2)
        sensor.name = "P225043JMV"
        central.add(sensor)
        driver.pair(checkNotNull(SibionicsDriver.sensor("sibionics2", second, "P2250499XX")))
        start()
        pass(2.minutes, 30.seconds) { sensor.tick() }
        assertEquals(0, sensor.links)
    }
}
