package app.aaps.plugins.nativecgm.driver.dexcomg7

import app.aaps.core.interfaces.pump.ble.AdapterState
import app.aaps.core.interfaces.source.emulator.EmulatedCgmAlarm
import app.aaps.plugins.dexcomg7.driver.G7Platform
import app.aaps.plugins.dexcomg7.driver.gatt.G7GattClient
import app.aaps.plugins.dexcomg7.driver.identity.G7Gs1ApplicatorParser
import app.aaps.plugins.dexcomg7.driver.identity.G7SensorIdentity
import app.aaps.plugins.dexcomg7.driver.identity.G7SensorPrefs
import app.aaps.plugins.dexcomg7.driver.identity.G7StoredSession
import app.aaps.plugins.dexcomg7.driver.oem.OemDeviceProfile
import app.aaps.plugins.dexcomg7.driver.scan.G7BleScanner
import app.aaps.plugins.dexcomg7.driver.session.G7CpuLease
import app.aaps.plugins.dexcomg7.emulator.EmulatedG7Platform
import app.aaps.plugins.dexcomg7.emulator.G7EmulatedSensor
import app.aaps.plugins.dexcomg7.emulator.G7EmulatorClock
import app.aaps.plugins.dexcomg7.emulator.G7SensorKind
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorErrors
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import app.aaps.plugins.nativecgm.driver.SensorStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The real G7 driver with emulated sensors, through [DexcomG7Driver]. The driver waits on the real clock, so these tests take real time. */
class DexcomG7DriverTest {

    private val phone = Phone()
    private var platform = EmulatedG7Platform(phone, CLOCK)
    private val readings = CopyOnWriteArrayList<SensorReading>()
    private val starts = CopyOnWriteArrayList<Long>()
    private val adapter = MutableStateFlow(AdapterState.ON)
    private val errorStore = object : SensorStore {
        var text: String? = null
        override fun load(): String? = text
        override fun save(value: String?) {
            text = value
        }
    }
    private val errors = SensorErrors(errorStore, System::currentTimeMillis)

    private fun driver() = DexcomG7Driver(platform, System::currentTimeMillis, adapter, onReadings = { readings += it }, onStarted = { starts += it }, errors = errors)

    /** Runs [test] while the driver keeps the link, as the plugin does. */
    private fun running(driver: DexcomG7Driver = driver(), test: suspend (DexcomG7Driver) -> Unit) = runBlocking {
        val job = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { driver.run() }
        try {
            test(driver)
        } finally {
            job.cancelAndJoin()
        }
    }

    private suspend fun DexcomG7Driver.awaitSnapshot(what: String, wanted: (SensorSnapshot) -> Boolean): SensorSnapshot =
        assertNotNull(withTimeoutOrNull(LONGEST_MS) { snapshot.first { it != null && wanted(it) } }, "$what: ${snapshot.value} errors=${errors.all.value}")

    private suspend fun DexcomG7Driver.pairWith(sensor: G7EmulatedSensor, code: String = sensor.code, scanned: Boolean = true) {
        val identity = if (scanned) assertNotNull(G7Gs1ApplicatorParser.parse(sensor.applicatorCode)) else G7SensorIdentity(pin = code)
        val found = withTimeoutOrNull(LONGEST_MS) { search(identity).first { list -> list.any { it.address == sensor.address } } }
        pair(assertNotNull(found).first { it.address == sensor.address }, identity)
    }

    @Test
    fun `a running sensor gives its readings once and its real start, and goes on after a restart`() {
        val sensor = platform.sensors.unpaired(G7SensorKind.RUNNING)
        running { driver ->
            assertNull(driver.snapshot.value)
            driver.pairWith(sensor)
            val snapshot = driver.awaitSnapshot("a reading") { it.phase == SensorPhase.WORKING && readings.size > 30 }

            assertEquals("Dexcom G7 / ONE+", snapshot.model)
            assertEquals(sensor.serial, snapshot.serial)
            assertTrue(snapshot.linked)
            assertEquals(1, starts.size)
            assertTrue(kotlin.math.abs(starts.single() - sensor.insertedAtMs) < 60_000, "start ${starts.single() - sensor.insertedAtMs}")
            assertEquals(sensor.insertedAtMs / 100_000, snapshot.startedAtMs / 100_000)
            assertEquals(G7SensorKind.RUNNING.sessionSeconds * 1000L, snapshot.endsAtMs - snapshot.startedAtMs)
            assertEquals(readings.size, readings.map { it.timeMs }.toSet().size)
            assertTrue(readings.all { it.mgdl in 40.0..400.0 })
            assertTrue(readings.any { it.fromHistory } && readings.any { !it.fromHistory })
            // The first link ends, and the driver waits for the next one: that is no error
            delay(3_000)
            assertEquals(emptyList(), errors.all.value)
        }

        platform = EmulatedG7Platform(phone, CLOCK)
        val before = readings.size
        val after = driver()
        // Known at once, before the first link
        assertEquals(sensor.serial, after.snapshot.value?.serial)
        assertNotNull(after.snapshot.value?.lastReading)
        running(after) {
            platform.sensors.all.first { it.address == sensor.address }.readNow()
            withTimeoutOrNull(LONGEST_MS) { while (readings.size == before) delay(50) }
            assertTrue(readings.size > before, "nothing after the restart, errors=${errors.all.value}")
            assertEquals(1, starts.size)
        }
    }

    @Test
    fun `a new sensor warms up, and can be told by the scanned code`() {
        val sensor = platform.sensors.unpaired(G7SensorKind.NEW)
        running { driver ->
            driver.pairWith(sensor)
            val snapshot = driver.awaitSnapshot("the warm-up") { it.phase == SensorPhase.WARMING_UP && it.model == "Dexcom G7 15 Day" }
            assertNull(snapshot.lastReading)
            assertTrue(snapshot.warmupEndsAtMs > System.currentTimeMillis())
            assertEquals(emptyList(), readings.toList())
            assertEquals(emptyList(), errors.all.value)
        }
    }

    @Test
    fun `an expired sensor is over, and stays over after a restart`() {
        val sensor = platform.sensors.unpaired(G7SensorKind.EXPIRED)
        running { driver ->
            driver.pairWith(sensor)
            driver.awaitSnapshot("the end") { it.phase == SensorPhase.FAILED || it.phase == SensorPhase.ENDED }
        }
        assertEquals(listOf(SensorErrorKind.FAILED), errors.all.value.map { it.kind })
        assertEquals("SensorFailed7, 0x19", errors.all.value.single().code)
        assertEquals(SensorPhase.FAILED, driver().snapshot.value?.phase)
        assertEquals(emptyList(), readings.toList())
    }

    @Test
    fun `a sensor that reports a problem gives no value`() {
        val sensor = platform.sensors.unpaired(G7SensorKind.RUNNING)
        platform.control.raise(EmulatedCgmAlarm.SENSOR_PROBLEM)
        running { driver ->
            driver.pairWith(sensor)
            driver.awaitSnapshot("the problem") { it.phase == SensorPhase.NO_VALUE && it.problemSinceMs != null }
            assertEquals(listOf(SensorErrorKind.UNSTABLE), errors.all.value.map { it.kind })
        }
    }

    @Test
    fun `a wrong code is in the errors, without the address of the sensor`() {
        val sensor = platform.sensors.unpaired(G7SensorKind.RUNNING)
        running { driver ->
            driver.pairWith(sensor, code = "9999", scanned = false)
            withTimeoutOrNull(LONGEST_MS) { errors.all.first { list -> list.any { it.kind == SensorErrorKind.LOGIN_REFUSED } } }
            val refused = assertNotNull(errors.all.value.firstOrNull { it.kind == SensorErrorKind.LOGIN_REFUSED }, "errors=${errors.all.value}")
            assertTrue(refused.code.startsWith("G7_"), refused.code)
            assertFalse(errors.all.value.any { sensor.address.takeLast(5) in it.code || sensor.name in it.code || "9999" in it.code })
        }
    }

    @Test
    fun `forgotten, nothing of the sensor is left`() {
        val sensor = platform.sensors.unpaired(G7SensorKind.RUNNING)
        running { driver ->
            driver.pairWith(sensor)
            driver.awaitSnapshot("a reading") { it.phase == SensorPhase.WORKING }
            driver.forget()
            assertNull(driver.snapshot.value)
        }
        assertNull(driver().snapshot.value)
        assertTrue(driver().hasCertificates)
    }

    @Test
    fun `the code of an error never has an address`() {
        assertEquals("G7_GATT, status 133", DexcomG7Driver.codeOf("G7_GATT: connect failed status=133 mac=***AB:CD"))
        assertEquals("G7_ADV_STALE_MAC", DexcomG7Driver.codeOf("G7_ADV_STALE_MAC: heard name=DX02AB mac=***01:02"))
        assertEquals("G7_OTHER", DexcomG7Driver.codeOf("java.lang.IllegalStateException"))
    }

    private class Phone : G7Platform {

        private val files = ConcurrentHashMap<String, MemoryPrefs>()
        override fun sensorPrefs(fileName: String): G7SensorPrefs = files.getOrPut(fileName) { MemoryPrefs() }
        override fun scanner(hint: G7StoredSession?, slot: String): G7BleScanner = error("the real Bluetooth was asked for")
        override fun gattClient(profile: OemDeviceProfile): G7GattClient = error("the real Bluetooth was asked for")
        override fun cpuLease(slot: String): G7CpuLease = object : G7CpuLease {
            override fun hold(maxMillis: Long): G7CpuLease.Hold? = null
        }
    }

    private class MemoryPrefs : G7SensorPrefs {

        private val values = ConcurrentHashMap<String, Any>()
        override fun getString(key: String): String? = values[key] as? String
        override fun getLong(key: String, defaultValue: Long): Long = values[key] as? Long ?: defaultValue
        override fun getInt(key: String, defaultValue: Int): Int = values[key] as? Int ?: defaultValue
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean = values[key] as? Boolean ?: defaultValue
        override fun contains(key: String): Boolean = values.containsKey(key)
        override fun edit(block: G7SensorPrefs.Editor.() -> Unit) = object : G7SensorPrefs.Editor {
            override fun putString(key: String, value: String?) = put(key, value)
            override fun putLong(key: String, value: Long) = put(key, value)
            override fun putInt(key: String, value: Int) = put(key, value)
            override fun putBoolean(key: String, value: Boolean) = put(key, value)
            override fun remove(key: String) = put(key, null)
            override fun clear() = values.clear()

            private fun put(key: String, value: Any?) {
                if (value == null) values.remove(key) else values[key] = value
            }
        }.block()
    }

    private companion object {

        const val LONGEST_MS = 60_000L
        val CLOCK = G7EmulatorClock(elapsedMs = { System.nanoTime() / 1_000_000 }, sleep = { Thread.sleep(it) })
    }
}
