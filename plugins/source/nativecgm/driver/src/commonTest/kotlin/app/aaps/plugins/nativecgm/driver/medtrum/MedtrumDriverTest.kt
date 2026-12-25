package app.aaps.plugins.nativecgm.driver.medtrum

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
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class MedtrumDriverTest {

    private class Sensor(private val clock: () -> Long, val serial: Long = SERIAL, val startedAt: Long, val legacy: Boolean = false) : TestSensor(
        "02:00:00:00:4D:01", MedtrumDriver.DATA to CharacteristicProperty.NOTIFY, MedtrumDriver.CONTROL to CharacteristicProperty.WRITE, MedtrumDriver.CONTROL to CharacteristicProperty.INDICATE
    ) {

        var factor = 0
        var glucose = 120.0
        var refuseCalibration = false
        var loggedIn = false
        val calibrations = mutableListOf<Pair<Int, Int>>()
        private var number = 0

        init {
            name = "MT"
            manufacturerData = mapOf(MedtrumProtocol.MANUFACTURER_ID to MedtrumProtocol.le32(serial) + byteArrayOf(0x88.toByte(), 0x18))
        }

        override fun connected() {
            loggedIn = false
        }

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            val command = assertNotNull(MedtrumProtocol.unframe(data))
            when (command[0].toInt()) {
                MedtrumProtocol.OP_AUTH           -> {
                    loggedIn = command.contentEquals(
                        if (legacy) MedtrumProtocol.authorize(MedtrumProtocol.ROLE_LEGACY, MedtrumCrypt.legacyKeyGen(serial))
                        else MedtrumProtocol.authorize(MedtrumProtocol.ROLE_MODERN, MedtrumCrypt.keyGen(serial))
                    )
                    answer(byteArrayOf(0x95.toByte(), 5, if (loggedIn) 0 else 7, 0, 0xc9.toByte(), 0x88.toByte(), 1, 70, 24))
                }

                MedtrumProtocol.OP_CALIBRATE_TIME -> answer(byteArrayOf(0x90.toByte(), 0x57, 0, 0))
                MedtrumProtocol.OP_READ_STATE     -> {
                    val value = ByteArray(37)
                    value[0] = 0x83.toByte()
                    value[1] = 0x41
                    value[5] = 3
                    MedtrumProtocol.le32(400_000_000L + (clock() - startedAt) / 1000).copyInto(value, 25)
                    MedtrumProtocol.le32(400_000_000L).copyInto(value, 29)
                    answer(value)
                }

                MedtrumProtocol.OP_CALIBRATE      -> {
                    if (!refuseCalibration) {
                        calibrations += MedtrumProtocol.u16(command, 1) to MedtrumProtocol.u32(command, 3).toInt()
                        factor = 12530
                    }
                    answer(byteArrayOf(0x82.toByte(), 0x40, if (refuseCalibration) 3 else 0, 0))
                }
            }
        }

        /** An answer comes in parts of 20 bytes, the length only in the first. */
        private fun answer(value: ByteArray) = MedtrumProtocol.encode(value).forEach { send(MedtrumDriver.CONTROL, it) }

        fun value() {
            val record = ByteArray(20)
            val warm = clock() - startedAt >= 30 * 60_000L
            record[0] = if (warm) 3 else 2
            MedtrumProtocol.le16(++number).copyInto(record, 4)
            MedtrumProtocol.le16(if (factor == 0) 1629 else (glucose * factor / 1000).roundToInt()).copyInto(record, 8)
            MedtrumProtocol.le16(factor).copyInto(record, 18)
            send(MedtrumDriver.DATA, record)
        }
    }

    private fun bench(scope: TestScope, startedAgo: Long, legacy: Boolean = false): Pair<LinkBench<MedtrumDriver>, Sensor> {
        val bench = LinkBench(scope) { MedtrumDriver(it) { 1_388_534_400_000L } }
        val sensor = Sensor({ bench.now }, startedAt = bench.now - startedAgo, legacy = legacy)
        bench.central.add(sensor)
        return bench to sensor
    }

    @Test
    fun `reads values after the calibration`() = runTest {
        val (bench, sensor) = bench(this, 0)
        bench.start()
        bench.driver.pair(assertNotNull(MedtrumDriver.sensor("8adf6216")))
        bench.pass(20.minutes, 2.minutes) { sensor.value() }
        assertTrue(sensor.loggedIn, bench.log.joinToString("\n"))
        assertEquals(SensorPhase.WARMING_UP, bench.phase)
        assertEquals(1, bench.starts.size)
        assertTrue(abs(bench.starts[0] - sensor.startedAt) < 5000)

        bench.pass(20.minutes, 2.minutes) { sensor.value() }
        assertEquals(SensorPhase.NO_VALUE, bench.phase)
        assertEquals(SensorProblem.NEEDS_CALIBRATION, bench.driver.snapshot.value?.problem)
        assertEquals(0, bench.readings.size)

        bench.driver.calibrate(124.0)
        bench.pass(3.minutes)
        assertEquals(124, sensor.calibrations.single().first)
        assertTrue(abs(sensor.calibrations.single().second - 41 * 60) < 180)
        bench.pass(30.minutes, 2.minutes) { sensor.value() }
        assertEquals(1, sensor.calibrations.size)
        assertEquals(SensorPhase.WORKING, bench.phase)
        assertEquals(15, bench.readings.size)
        assertTrue(bench.readings.all { abs(it.mgdl - 120) < 0.1 })
        assertEquals(1, sensor.links)
    }

    @Test
    fun `a refused calibration is an error and is not tried again`() = runTest {
        val (bench, sensor) = bench(this, 3_600_000)
        sensor.refuseCalibration = true
        bench.start()
        bench.driver.pair(assertNotNull(MedtrumDriver.sensor("8ADF6216")))
        bench.driver.calibrate(100.0)
        bench.pass(10.minutes, 2.minutes) { sensor.value() }
        assertEquals(1, bench.errors.all.value.single { it.kind == SensorErrorKind.CALIBRATION_REFUSED }.count)
    }

    @Test
    fun `an old sensor takes the other key, and that is kept`() = runTest {
        val (bench, sensor) = bench(this, 3_600_000, legacy = true)
        sensor.factor = 12530
        bench.start()
        bench.driver.pair(assertNotNull(MedtrumDriver.sensor("8ADF6216")))
        bench.pass(10.minutes, 2.minutes) { sensor.value() }
        assertEquals(5, bench.readings.size)
        assertEquals("1", bench.driver.sensor?.get("legacy"))
    }

    @Test
    fun `comes back after the sensor was away, and after a restart of the app`() = runTest {
        val (bench, sensor) = bench(this, 3_600_000)
        sensor.factor = 12530
        bench.start()
        bench.driver.pair(assertNotNull(MedtrumDriver.sensor("8ADF6216")))
        bench.pass(10.minutes, 2.minutes) { sensor.value() }
        sensor.outOfRange = true
        bench.pass(1.hours)
        assertEquals(SensorPhase.SIGNAL_LOST, bench.phase)
        assertTrue(SensorErrorKind.LINK_LOST in bench.errorKinds && SensorErrorKind.NOT_FOUND in bench.errorKinds)
        sensor.outOfRange = false
        // Nothing before it is near again
        val before = bench.readings.size
        bench.pass(14.minutes, 2.minutes) { sensor.value() }
        assertTrue(bench.readings.size > before)
        assertEquals(SensorPhase.WORKING, bench.phase)

        bench.restart()
        assertEquals(120.0, bench.driver.snapshot.value?.lastReading?.mgdl ?: 0.0, 0.1)
        bench.pass(4.minutes, 2.minutes) { sensor.value() }
        assertEquals(SensorPhase.WORKING, bench.phase)
    }

    @Test
    fun `values no sensor can measure do not reach AAPS`() = runTest {
        val (bench, sensor) = bench(this, 3_600_000)
        sensor.factor = 12530
        bench.start()
        bench.driver.pair(assertNotNull(MedtrumDriver.sensor("8ADF6216")))
        sensor.glucose = 3.0
        bench.pass(4.minutes, 2.minutes) { sensor.value() }
        assertEquals(0, bench.readings.size)
        assertEquals(SensorPhase.NO_VALUE, bench.phase)
        sensor.glucose = 33.0
        bench.pass(4.minutes, 2.minutes) { sensor.value() }
        // A real low stays a low: 39 and less are error codes in AAPS
        assertEquals(listOf(40.0, 40.0), bench.readings.map { it.mgdl })
    }

    @Test
    fun `a wrong serial number asks the user after three refusals`() = runTest {
        val bench = LinkBench(this) { MedtrumDriver(it) { 0 } }
        val sensor = Sensor({ bench.now }, serial = SERIAL, startedAt = bench.now)
        bench.central.add(sensor)
        bench.start()
        // The address of another sensor
        bench.driver.pair(assertNotNull(MedtrumDriver.sensor("8ADF6217")).copy(address = sensor.device.value))
        bench.pass(2.minutes)
        assertEquals(SensorPhase.NEEDS_SCAN, bench.phase)
        assertTrue(SensorErrorKind.LOGIN_REFUSED in bench.errorKinds && SensorErrorKind.NEEDS_SCAN in bench.errorKinds)
    }

    @Test
    fun `reads the serial number as it is printed`() {
        assertEquals("8ADF6216", MedtrumDriver.sensor(" 8adf6216 ")?.serial)
        assertEquals("0000000F", MedtrumDriver.sensor("f")?.serial)
        listOf("", "GG", "8ADF6216A", "0", "0x8ADF62").forEach { assertNull(MedtrumDriver.sensor(it), it) }
    }

    // ---- The recordings of a real sensor (Glucy, MedtrumProtocolTest) ------------------------------------------------

    @Test
    fun `the login is the recorded one`() {
        val parts = MedtrumProtocol.encode(MedtrumProtocol.authorize(MedtrumProtocol.ROLE_MODERN, MedtrumCrypt.keyGen(SERIAL)))
        assertContentEquals("0a0005c900000000134406f0".hexToByteArray(), parts.single())
    }

    @Test
    fun `a recorded value after the calibration with 130`() {
        val record = assertNotNull(MedtrumProtocol.parseCgmRecord("0f09005f12000d005d064606390641060000f230".hexToByteArray()))
        assertEquals(130.0, assertNotNull(record.glucoseMgdl), 0.05)
        assertNull(MedtrumProtocol.parseCgmRecord("0e01005f0d000d008a069b069b06790607000000".hexToByteArray())?.glucoseMgdl)
    }

    @Test
    fun `a recorded state`() {
        val state = assertNotNull(MedtrumProtocol.parseStateRecord("83410000180f05005f0d000f0041067b068a069b0607000000c1121018790b10180f004b08".hexToByteArray()))
        assertEquals(1864L, state.elapsedSeconds)
        assertEquals(2123, state.batteryMillivolts)
    }

    private companion object {

        const val SERIAL = 2329895446L
    }
}
