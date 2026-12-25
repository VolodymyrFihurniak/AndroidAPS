package app.aaps.plugins.nativecgm.driver.libre2

import app.aaps.core.interfaces.pump.ble.AdapterState
import app.aaps.core.interfaces.pump.ble.EmulatedBleCentral
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorErrors
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorStore
import app.aaps.plugins.nativecgm.driver.libre2.emulator.EmulatedLibre2
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** The driver against the emulated sensor, in virtual time. Each test runs for the ways a Libre 2 can encrypt. */
@OptIn(ExperimentalCoroutinesApi::class)
class Libre2DriverTest {

    private class Bench(val scope: TestScope, type: Int, startedMinutesAgo: Int?) {

        var clockShift = 0L
        val now: Long get() = NOW + scope.currentTime + clockShift
        val realNow: Long get() = NOW + scope.currentTime
        val sensor = EmulatedLibre2(scope.backgroundScope, { realNow }, type, startedMinutesAgo?.let { NOW - it * 60_000L })
        val central = EmulatedBleCentral(scope = scope.backgroundScope).also {
            it.add(sensor)
            it.advertisingInterval = 1.minutes / 60
        }
        var saved: String? = null
        val log = mutableListOf<String>()
        val readings = mutableListOf<SensorReading>()
        private val store = object : SensorStore {
            override fun load(): String? = saved
            override fun save(value: String?) {
                saved = value
            }
        }
        private var savedErrors: String? = null
        val errors = SensorErrors(object : SensorStore {
            override fun load(): String? = savedErrors
            override fun save(value: String?) {
                savedErrors = value
            }
        }, { now })
        private var seed = 1
        private val random: (ByteArray) -> Unit = { a -> for (i in a.indices) a[i] = (seed++ * 37).toByte() }
        private fun newDriver() = Libre2Driver(central, store, { now }, random, { readings += it }, errors = errors, log = { log += it })
        var driver = newDriver()
        private var running: Job? = null
        val scan = Libre2Scan(clock = { now }, random = random, log = { log += it })

        fun start() {
            running = scope.backgroundScope.launch { driver.run() }
            scope.runCurrent()
        }

        suspend fun restart() {
            running?.cancelAndJoin()
            driver = newDriver()
            start()
        }

        fun hold(start: Boolean = false) = scan.scan(sensor, sensor.uid, driver.paired, if (start) sensor.serial else null)

        suspend fun pair(start: Boolean = false): Libre2ScanResult.Paired {
            val result = hold(start)
            assertIs<Libre2ScanResult.Paired>(result, log.joinToString("\n"))
            driver.paired(result)
            return result
        }

        fun pass(minutes: Int) {
            scope.testScheduler.advanceTimeBy(minutes.minutes)
            scope.runCurrent()
        }

        val snapshot get() = assertNotNull(driver.snapshot.value)
        val kinds get() = errors.all.value.map { it.kind }

        /** Each reading has the value of its minute, is not stored twice, and is not from the future. */
        fun checkReadings(tolerance: Double = 6.0) {
            val start = assertNotNull(sensor.startedAtMs)
            for (r in readings) {
                val minute = (r.timeMs - start + 30_000) / 60_000
                assertTrue(abs(r.timeMs - start - minute * 60_000) <= 2_000, "time of minute $minute is off by ${r.timeMs - start - minute * 60_000} ms")
                assertTrue(minute >= 60, "a value in the warm-up: minute $minute")
                assertTrue(abs(r.mgdl - sensor.glucose(minute.toInt())) <= tolerance, "minute $minute: ${r.mgdl}, the sensor had ${sensor.glucose(minute.toInt())}")
            }
            val sorted = readings.map { it.timeMs }.sorted()
            for ((a, b) in sorted.zipWithNext()) assertTrue(b - a > 30_000, "two readings ${b - a} ms apart")
        }
    }

    private fun forEach(startedMinutesAgo: Int?, body: suspend TestScope.(Bench) -> Unit) {
        // Generation 1, generation 2, and generation 2 with a first-generation message inside.
        for (type in listOf(0x31, 0x3a, 0x74)) runTest { body(Bench(this, type, startedMinutesAgo)) }
    }

    @Test
    fun aNewSensorIsStartedOnlyWhenTheUserSaysSo() = forEach(startedMinutesAgo = null) { b ->
        b.start()
        assertNull(b.driver.snapshot.value)
        val found = assertIs<Libre2ScanResult.NotStarted>(b.hold())
        assertEquals(b.sensor.serial, found.serial)
        assertEquals(60, found.warmupMinutes)
        // The user has confirmed another one, and holds the phone to this one by mistake.
        assertIs<Libre2ScanResult.NotStarted>(b.scan.scan(b.sensor, b.sensor.uid, null, "3MH0000000"))
        assertNull(b.sensor.startedAtMs)

        assertTrue(b.pair(start = true).justStarted)
        assertEquals(b.realNow, b.sensor.startedAtMs)
        assertEquals(SensorPhase.WARMING_UP, b.snapshot.phase)
        b.pass(59)
        assertTrue(b.snapshot.linked)
        assertEquals(SensorPhase.WARMING_UP, b.snapshot.phase)
        assertTrue(b.readings.isEmpty(), "${b.readings}")
        b.pass(120)
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        assertTrue(b.readings.count { !it.fromHistory } >= 110, "${b.readings.size}")
        // On the first day the calculation corrects for the age of the sensor, which the emulated one does not have.
        b.checkReadings(tolerance = 15.0)
    }

    @Test
    fun aSensorThatRunsAlreadyGivesAValueAtOnceAndOneEachMinute() = forEach(startedMinutesAgo = 3000) { b ->
        b.sensor.glucose = { 140 + 50 * sin(2 * PI * it / 300) }
        b.start()
        b.pair()
        assertTrue(b.readings.any { !it.fromHistory }, b.log.joinToString("\n"))
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        val before = b.readings.size
        b.pass(180)
        assertTrue(b.readings.size - before in 180..181, "${b.readings.size - before}")
        // The sensor finishes a point of its history later, so one from before the pairing may still come.
        assertTrue(b.readings.drop(before).none { it.fromHistory && it.timeMs > NOW })
        // The calculation makes up for the time glucose needs to reach the skin, so a moving value runs ahead of the signal.
        b.checkReadings(tolerance = 20.0)
        assertEquals(1, b.sensor.logins)
        assertTrue(b.errors.all.value.isEmpty(), "${b.errors.all.value}")
    }

    @Test
    fun aGapIsFilledFromTheHistoryAndNothingComesTwice() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(30)
        b.sensor.outOfRange = true
        val lastBefore = b.readings.maxOf { it.timeMs }
        b.pass(10)
        assertEquals(SensorPhase.SIGNAL_LOST, b.snapshot.phase)
        assertTrue(!b.snapshot.linked)
        b.pass(110)
        val before = b.readings.size
        b.sensor.outOfRange = false
        b.pass(60)
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        val filled = b.readings.drop(before).filter { it.fromHistory }
        // A message has three points of the history: only the last three quarters of an hour of a gap come by Bluetooth.
        assertTrue(filled.size in 2..4, "$filled")
        assertTrue(filled.all { it.timeMs > lastBefore })
        b.checkReadings()
    }

    @Test
    fun aScanFillsAGapOfHours() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.sensor.outOfRange = true
        b.pass(300)
        val before = b.readings.size
        b.sensor.outOfRange = false
        b.pair()
        assertTrue(b.readings.drop(before).count { it.fromHistory } in 17..20, "${b.readings.drop(before)}")
        b.pass(10)
        b.checkReadings()
    }

    @Test
    fun aRestartKeepsTheSensorAndStoresNothingTwice() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(20)
        repeat(3) {
            b.restart()
            assertEquals(b.sensor.serial, b.snapshot.serial)
            assertNotNull(b.snapshot.lastReading)
            b.pass(20)
        }
        assertEquals(4, b.sensor.logins)
        assertEquals(0, b.sensor.refusals)
        b.checkReadings()
    }

    @Test
    fun aSensorTakenByAnotherAppAsksForAScan() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(10)
        b.sensor.takenByAnotherApp()
        b.pass(3)
        assertEquals(SensorPhase.NEEDS_SCAN, b.snapshot.phase, b.log.takeLast(12).joinToString("\n"))
        assertTrue(b.kinds.containsAll(listOf(SensorErrorKind.LOGIN_REFUSED, SensorErrorKind.NEEDS_SCAN)), "${b.errors.all.value}")
        val before = b.readings.size
        b.pair()
        b.pass(20)
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        assertTrue(b.readings.size - before >= 19)
        b.checkReadings()
    }

    @Test
    fun oneRefusedLoginIsNotACauseForAScan() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(5)
        repeat(10) {
            b.sensor.outOfRange = true
            b.sensor.outOfRange = false
            b.pass(3)
            assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        }
        b.checkReadings()
    }

    @Test
    fun aDamagedMessageIsNotStored() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(5)
        b.sensor.damageMessages = true
        val before = b.readings.size
        b.pass(20)
        assertEquals(before, b.readings.size)
        assertEquals(SensorPhase.SIGNAL_LOST, b.snapshot.phase)
        for (e in b.errors.all.value) assertTrue(b.sensor.serial !in e.code && ":" !in e.code, e.code)
        assertTrue(SensorErrorKind.DAMAGED in b.kinds, "${b.errors.all.value}")
        b.sensor.damageMessages = false
        b.pass(5)
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        b.checkReadings()
    }

    @Test
    fun aLinkThatBringsNothingIsReplaced() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(5)
        b.sensor.silent = true
        b.pass(10)
        assertTrue(b.sensor.logins >= 3, "${b.sensor.logins}")
        assertTrue(SensorErrorKind.SILENT in b.kinds, "${b.errors.all.value}")
        b.sensor.silent = false
        b.pass(5)
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        b.checkReadings()
    }

    @Test
    fun coldSkinGivesNoValueAndSaysWhy() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(5)
        val from = b.sensor.minute
        b.sensor.temperature = { if (it > from) 12.0 else 32.0 }
        b.pass(20)
        val before = b.readings.size
        b.pass(20)
        assertEquals(before, b.readings.size)
        assertEquals(SensorPhase.NO_VALUE, b.snapshot.phase)
        assertEquals(SensorProblem.TOO_COLD, b.snapshot.problem)
        assertTrue(assertNotNull(b.snapshot.problemSinceMs) < b.now - 20 * 60_000)
        assertEquals(12.0, assertNotNull(b.snapshot.temperature), 1.5)
        val error = b.errors.all.value.single { it.kind == SensorErrorKind.TOO_COLD }
        assertTrue(error.count >= 20 && error.lastMs - error.firstMs >= 19 * 60_000 && error.code.startsWith("0x") && "°C" in error.code, "$error")
        b.sensor.temperature = { 32.0 }
        b.pass(60)
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        assertNull(b.snapshot.problem)
    }

    @Test
    fun aJumpingSignalGivesNoWildValue() = forEach(startedMinutesAgo = 3000) { b ->
        b.sensor.spike = { it % 9 == 0 }
        b.start()
        b.pair()
        b.pass(120)
        b.checkReadings(tolerance = 25.0)
    }

    @Test
    fun aRealLowIsNotTakenForAnErrorCode() = forEach(startedMinutesAgo = 3000) { b ->
        // Close to the lowest a sensor can say: the last curve of the calculation raises small values.
        b.sensor.glucose = { 14.0 }
        b.start()
        b.pair()
        b.pass(5)
        val now = b.readings.filter { !it.fromHistory }
        assertTrue(now.isNotEmpty() && now.all { it.mgdl == 40.0 }, "$now")
    }

    @Test
    fun theSensorEndsWithItsTime() = forEach(startedMinutesAgo = null) { b ->
        b.start()
        b.pair(start = true)
        val wear = b.driver.paired!!.patch.wearMinutes
        b.pass(wear + 13 * 60)
        assertEquals(SensorPhase.ENDED, b.snapshot.phase)
        assertTrue(!b.snapshot.linked)
        val last = b.readings.maxOf { it.timeMs }
        assertTrue(last <= b.sensor.startedAtMs!! + (wear + 12 * 60) * 60_000L)
        assertIs<Libre2ScanResult.Over>(b.hold())
        b.checkReadings(tolerance = 15.0)
    }

    @Test
    fun aSensorWithNoAddressIsFoundByItsName() = forEach(startedMinutesAgo = 3000) { b ->
        b.sensor.hideAddress = true
        b.start()
        b.pair()
        assertNull(b.driver.paired!!.address)
        b.pass(20)
        assertEquals(1, b.sensor.logins)
        b.checkReadings()
    }

    @Test
    fun bluetoothOffAndOn() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(5)
        b.central.setAdapterState(AdapterState.OFF)
        b.pass(20)
        assertEquals(SensorPhase.SIGNAL_LOST, b.snapshot.phase)
        assertTrue(SensorErrorKind.BLUETOOTH_OFF in b.kinds, "${b.errors.all.value}")
        b.central.setAdapterState(AdapterState.ON)
        b.pass(4)
        assertEquals(SensorPhase.WORKING, b.snapshot.phase)
        b.checkReadings()
    }

    @Test
    fun aPhoneMovedDuringTheScanDoesNoHarm() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(5)
        b.sensor.loseNfcAnswers = Int.MAX_VALUE
        assertIs<Libre2ScanResult.Failed>(b.hold())
        val before = b.readings.size
        b.pass(5)
        assertEquals(before + 5, b.readings.size)
        b.sensor.loseNfcAnswers = 2
        b.pair()
        b.checkReadings()
    }

    @Test
    fun aFailedSensorIsReported() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.sensor.failed = true
        val over = assertIs<Libre2ScanResult.Over>(b.hold())
        assertTrue(over.failed)
        b.driver.over(over.serial, over.failed)
        assertEquals(SensorPhase.FAILED, b.snapshot.phase)
        assertEquals(listOf(SensorErrorKind.FAILED), b.kinds)
    }

    @Test
    fun aPhoneClockThatIsSetDoesNotStopTheReadings() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(20)
        val before = b.readings.size
        b.clockShift = 3_600_000
        b.pass(20)
        assertTrue(b.readings.size - before >= 19, b.log.takeLast(5).joinToString("\n"))
        assertTrue(b.readings.last().timeMs in b.now - 61_000..b.now)
    }

    @Test
    fun forgettingLeavesNothing() = forEach(startedMinutesAgo = 3000) { b ->
        b.start()
        b.pair()
        b.pass(5)
        b.driver.forget()
        assertNull(b.driver.snapshot.value)
        assertNull(b.saved)
        val before = b.readings.size
        b.pass(20)
        assertEquals(before, b.readings.size)
    }

    @Test
    fun otherSensorsAreNamed() = runTest {
        val scan = Libre2Scan(clock = { NOW }, random = {})
        fun kind(uid6: Int, info: ByteArray?) = scan.scan({ info?.let { byteArrayOf(0) + it } }, ByteArray(8).also { it[6] = uid6.toByte(); it[7] = 0xe0.toByte() }, null, null)
        assertEquals<Libre2ScanResult>(Libre2ScanResult.NotSupported(Libre2ScanResult.NotSupported.Kind.LIBRE_3), kind(0x7a, null))
        assertEquals<Libre2ScanResult>(Libre2ScanResult.NotSupported(Libre2ScanResult.NotSupported.Kind.LIBRE_1, "patch type df 0"), kind(7, byteArrayOf(0xdf.toByte(), 0, 0, 1, 1, 0)))
        assertEquals<Libre2ScanResult>(Libre2ScanResult.NotSupported(Libre2ScanResult.NotSupported.Kind.UNKNOWN), kind(4, null))
    }

    @Test
    fun aDamagedStoreIsAsNoSensor() {
        assertNull(Libre2Sensor.load("{"))
        assertNull(Libre2Sensor.load("""{"uid":"AAAA","patchInfo":"AAAA","startedAtMs":1,"state":"AAAA"}"""))
    }

    private companion object {

        const val NOW = 1_800_000_000_000L
    }
}
