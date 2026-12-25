package app.aaps.plugins.nativecgm.driver.dexcomg7

import app.aaps.core.interfaces.concurrent.aapsIoDispatcher
import app.aaps.core.interfaces.pump.ble.AdapterState
import app.aaps.plugins.dexcomg7.driver.G7CgmDriverReal
import app.aaps.plugins.dexcomg7.driver.G7GlucoseSample
import app.aaps.plugins.dexcomg7.driver.G7GlucoseWatcher
import app.aaps.plugins.dexcomg7.driver.G7Platform
import app.aaps.plugins.dexcomg7.driver.G7WarmupState
import app.aaps.plugins.dexcomg7.driver.identity.G7AdvCandidate
import app.aaps.plugins.dexcomg7.driver.identity.G7AdvSlot
import app.aaps.plugins.dexcomg7.driver.identity.G7SensorIdentity
import app.aaps.plugins.dexcomg7.driver.identity.G7SensorStore
import app.aaps.plugins.dexcomg7.driver.pairing.G7PairingCerts
import app.aaps.plugins.dexcomg7.driver.pairing.G7PairingCertsStore
import app.aaps.plugins.dexcomg7.driver.parse.G7CalibrationState
import app.aaps.plugins.dexcomg7.driver.scan.G7ScanListener
import app.aaps.plugins.dexcomg7.driver.scan.G7ScanResult
import app.aaps.plugins.dexcomg7.driver.session.G7AuthRefusalPolicy
import app.aaps.plugins.dexcomg7.driver.warmup.G7WarmupClock
import app.aaps.plugins.nativecgm.driver.SensorDriver
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorErrors
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.getOrElse
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Dexcom G7 and ONE+. The driver itself is the one of AndroidAPS 4.1 (`:plugins:source:dexcomg7:driver`), unchanged. This
 * class makes it look like the other sensors of this module: one sensor, its state, its readings and its errors.
 *
 * The sensor works out the glucose itself. It sends one reading every 5 minutes, in a link of a few seconds, and gives the
 * readings of the last hours again when the phone missed some.
 *
 * @param adapter the Bluetooth of the phone, or null when it is not known
 * @param onReadings stores readings, the oldest first. It must leave out what AAPS has a value for already: the sensor
 * sends the same reading more than once.
 * @param onStarted the start of a new sensor is known, by its own clock. Called once for a sensor.
 */
class DexcomG7Driver(
    private val platform: G7Platform,
    private val clock: () -> Long,
    private val adapter: StateFlow<AdapterState>?,
    private val onReadings: suspend (List<SensorReading>) -> Unit,
    private val onStarted: suspend (startedAtMs: Long) -> Unit,
    private val errors: SensorErrors? = null,
    private val log: (String) -> Unit = {}
) : SensorDriver {

    override val family: SensorFamily = SensorFamily.DEXCOM_G7

    private val store = G7SensorStore(platform.sensorPrefs(G7SensorStore.prefsFileName(null)))
    private val certs = G7PairingCertsStore(platform.sensorPrefs(G7PairingCertsStore.PREFS_FILE))

    /** What this class keeps next to the store of the driver. */
    private val kept = platform.sensorPrefs(KEPT_FILE)

    private sealed interface Event {
        class State(val state: G7WarmupState) : Event
        class Reading(val sample: G7GlucoseSample) : Event
        class Trouble(val message: String) : Event
    }

    /** The driver calls from its own threads, and one after the other is easier to get right. */
    private val events = Channel<Event>(Channel.UNLIMITED)

    private val watcher = object : G7GlucoseWatcher {
        override fun onWarmup(state: G7WarmupState) = send(Event.State(state))
        override fun onGlucose(sample: G7GlucoseSample) = send(Event.Reading(sample))
        override fun onSession(up: Boolean, reason: String?) = log("g7: link up=$up ${reason.orEmpty()}")
        override fun onError(message: String, fatal: Boolean) = send(Event.Trouble(message))
        private fun send(event: Event) {
            events.trySend(event)
        }
    }

    /** Guards the driver, the sensor and what is known about it. */
    private val changing = Mutex()
    private var driver: G7CgmDriverReal? = null

    /** A sensor the user has just picked, for the driver to start with. */
    private var picked: G7ScanResult? = null

    private var state: G7WarmupState? = null
    private var lastReading: SensorReading? = keptReading()
    private var lastContactMs: Long? = kept.getLong(KEY_CONTACT, 0L).takeIf { it > 0L }
    private var problemSinceMs: Long? = null
    private var waitingSinceMs = clock()

    private val _snapshot = MutableStateFlow(picture())
    override val snapshot: StateFlow<SensorSnapshot?> = _snapshot

    // ---- Connecting a sensor ----------------------------------------------------------------------------------------

    /** Whether the phone has the certificates a new sensor asks for. The user brings them in once. */
    val hasCertificates: Boolean get() = certs.load() != null

    fun keepCertificates(parts: G7PairingCerts) = certs.save(parts)

    /** The code of the sensor in use, to connect it again. */
    val code: String? get() = store.load()?.identity?.pin

    /** The sensors near the phone, the most likely one for [identity] first, while it is collected. */
    fun search(identity: G7SensorIdentity): Flow<List<G7ScanResult>> = callbackFlow {
        val stored = store.load()
        val hint = G7AdvCandidate.scanHintFor(stored, identity)
        val scanner = platform.scanner(hint, SEARCH_SLOT)
        val found = MutableStateFlow(emptyList<G7ScanResult>())
        scanner.startScan(G7ScanListener { hit ->
            if (G7AdvCandidate.isUnsupportedStelo(hit.name)) return@G7ScanListener
            // The scanner answers on one thread of its own
            found.value = (found.value.filterNot { it.address == hit.address } + hit)
                .sortedByDescending { G7AdvCandidate.rankScore(it.name, it.address, it.rssi, hint, it.phoneSlotHeld, it.serialCrc16) }
            trySend(found.value)
        })
        awaitClose { scanner.stopScan() }
    }

    /** The user has picked [target] from the [search]. From now on it is the sensor in use. */
    suspend fun pair(target: G7ScanResult, identity: G7SensorIdentity) {
        changing.withLock {
            val previous = store.load()?.lastMac
            store.saveIdentity(identity)
            store.saveLastMac(target.address)
            store.saveLastDeviceName(target.name)
            if (store.startSessionForSensor(target.address, clock(), previous)) forgetPassing()
            kept.edit { remove(KEY_OVER) }
            state = null
            waitingSinceMs = clock()
            picked = target
            connectPicked()
        }
        publish()
    }

    /** Call it with [changing] held. */
    private suspend fun connectPicked() {
        val running = driver ?: return
        val target = picked ?: return
        val code = store.load()?.identity?.pin ?: return
        picked = null
        withContext(aapsIoDispatcher) { running.connect(target.address, code, target) }
    }

    override suspend fun forget() {
        changing.withLock {
            withContext(aapsIoDispatcher) { driver?.disconnect() }
            store.clearAll()
            kept.edit { clear() }
            forgetPassing()
            state = null
            picked = null
        }
        publish()
    }

    private fun forgetPassing() {
        lastReading = null
        lastContactMs = null
        problemSinceMs = null
        kept.edit {
            remove(KEY_READING_MS)
            remove(KEY_READING_MGDL)
            remove(KEY_CONTACT)
        }
    }

    // ---- The work ---------------------------------------------------------------------------------------------------

    override suspend fun run(): Unit = coroutineScope {
        // A driver that was shut down does not work again, so each run has its own.
        val mine = G7CgmDriverReal()
        try {
            changing.withLock {
                mine.attach(platform)
                mine.addWatcher(watcher)
                driver = mine
                waitingSinceMs = clock()
                if (picked != null) connectPicked() else resume()
            }
            publish()
            launch { handleEvents() }
            launch { watch() }
            adapter?.let { launch { it.collect { state -> bluetooth(state) } } }
            awaitCancellation()
        } finally {
            driver = null
            mine.removeWatcher(watcher)
            mine.shutdown()
        }
    }

    /** Goes on with the stored sensor. Call it with [changing] held. */
    private suspend fun resume() {
        val stored = store.load() ?: return
        val address = stored.lastMac ?: return
        val running = driver ?: return
        if (over() != null) return
        withContext(aapsIoDispatcher) {
            // Without a key it was picked, and AAPS was closed before the first answer: it starts from the beginning.
            if (!running.resumeStoredSession() && stored.sharedKey == null && running.warmupState().phase == G7WarmupState.Phase.IDLE) running.connect(address, stored.identity.pin)
        }
    }

    /** The driver tries again by itself. This is for the case that it has given up, and for what changes with the time alone. */
    private suspend fun watch() {
        var askedAtMs = clock()
        while (true) {
            delay(PICTURE_INTERVAL)
            if (clock() - askedAtMs >= ASK_AGAIN.inWholeMilliseconds) {
                askedAtMs = clock()
                changing.withLock { if (driver?.isSessionUp() == false) resume() }
            }
            noteSilence()
            publish()
        }
    }

    private var silenceNoted = false

    /** One entry for a silence, however long it is. */
    private suspend fun noteSilence() = changing.withLock {
        if (store.load() == null || over() != null) return@withLock
        val silent = clock() - maxOf(lastContactMs ?: 0L, waitingSinceMs) > SILENT.inWholeMilliseconds
        if (silent && !silenceNoted) errors?.add(if (lastContactMs == null) SensorErrorKind.NOT_FOUND else SensorErrorKind.SILENT, state?.let { codeOf(it) }.orEmpty())
        silenceNoted = silent
    }

    private fun bluetooth(state: AdapterState) {
        if (store.load() == null || over() != null) return
        when (state) {
            AdapterState.OFF          -> errors?.add(SensorErrorKind.BLUETOOTH_OFF)
            AdapterState.UNAUTHORIZED -> errors?.add(SensorErrorKind.NOT_ALLOWED)
            else                      -> Unit
        }
    }

    private suspend fun handleEvents() {
        while (true) {
            var event: Event? = events.receive()
            // The readings of a gap come one by one. Together they are stored in one go.
            val samples = mutableListOf<G7GlucoseSample>()
            while (event != null) {
                when (event) {
                    is Event.State   -> changing.withLock { newState((event as Event.State).state) }
                    is Event.Reading -> samples += event.sample
                    is Event.Trouble -> trouble(event.message)
                }
                if (event is Event.Reading) delay(TOGETHER)
                event = events.tryReceive().getOrElse { null }
            }
            if (samples.isNotEmpty()) give(samples)
            publish()
        }
    }

    private suspend fun newState(new: G7WarmupState) {
        val before = state
        state = new
        // While the sensor talks, the line is the name of its state. The other lines are about the link.
        val said = G7CalibrationState.entries.any { it.name == new.message }
        if (said) contact()
        val sensor = G7CalibrationState.of(new)
        when {
            sensor?.failed() == true -> if (over() == null) {
                errors?.add(if (sensor.sensorFailed()) SensorErrorKind.FAILED else SensorErrorKind.ENDED, codeOf(new))
                kept.edit { putString(KEY_OVER, if (sensor.sensorFailed()) SensorPhase.FAILED.name else SensorPhase.ENDED.name) }
                withContext(aapsIoDispatcher) { driver?.disconnect() }
            }

            said && sensor?.reportsProblem() == true -> {
                errors?.add(SensorErrorKind.UNSTABLE, codeOf(new))
                if (problemSinceMs == null) problemSinceMs = clock()
            }

            refused(new) && !refused(before) -> errors?.add(if (new.message == G7AuthRefusalPolicy.MESSAGE_LOCKED) SensorErrorKind.NEEDS_SCAN else SensorErrorKind.LOGIN_REFUSED, codeOf(new))
        }
        new.sensorStartEpochMs?.let { reportedStart(it) }
    }

    private fun contact() {
        lastContactMs = clock()
        silenceNoted = false
        kept.edit { putLong(KEY_CONTACT, clock()) }
    }

    /** The sensor knows when it was put on. The time the user connected it stands in until it has said so. */
    private suspend fun reportedStart(startedAtMs: Long) {
        if (store.isSessionStartSettled() || startedAtMs > clock() || clock() - startedAtMs > lengthMs()) return
        store.overwriteSessionStart(startedAtMs)
        store.markSessionStartSettled()
        onStarted(startedAtMs)
    }

    private suspend fun give(samples: List<G7GlucoseSample>) {
        val now = clock()
        val readings = samples.filter { it.displaySlot.mayFeedLoop }.sortedBy { it.timestampMs }.map {
            SensorReading(it.timestampMs, it.mgdl, it.trendSlopeMgdlPerMin, fromHistory = now - it.timestampMs > LIVE.inWholeMilliseconds)
        }
        if (readings.isEmpty()) return
        changing.withLock {
            contact()
            problemSinceMs = null
            val newest = readings.last()
            if (newest.timeMs > (lastReading?.timeMs ?: 0L)) {
                lastReading = newest
                kept.edit {
                    putLong(KEY_READING_MS, newest.timeMs)
                    putString(KEY_READING_MGDL, newest.mgdl.toString())
                }
            }
            // A message without the age of the sensor never brings it: then the time of the connection stays the start.
            if (!store.isSessionStartSettled()) {
                store.saveSessionStartIfAbsent(newest.timeMs)
                store.markSessionStartSettled()
                onStarted(store.loadSessionStart())
            }
        }
        try {
            onReadings(readings)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("g7: a reading was not stored: $e")
            errors?.add(SensorErrorKind.NOT_STORED)
        }
    }

    private fun trouble(message: String) {
        log("g7: $message")
        val code = codeOf(message)
        val kind = when {
            code.startsWith("G7_AUTH") || code.startsWith("G7_CERTS") || code.startsWith("G7_REFUSED") || code.startsWith("G7_PAIR") -> SensorErrorKind.LOGIN_REFUSED
            code.startsWith("G7_SCAN") || code.startsWith("G7_ADV") || code.startsWith("G7_RECONNECT")                              -> SensorErrorKind.NOT_FOUND
            else                                                                                                                      -> SensorErrorKind.LINK_LOST
        }
        errors?.add(kind, code)
    }

    // ---- What is known now --------------------------------------------------------------------------------------------

    private fun lengthMs(): Long = store.loadSensorInfo()?.sessionLengthMs ?: LENGTH.inWholeMilliseconds
    private fun over(): SensorPhase? = kept.getString(KEY_OVER)?.let { name -> SensorPhase.entries.firstOrNull { it.name == name } }
    private fun refused(state: G7WarmupState?): Boolean = state?.message?.startsWith("G7_REFUSED") == true || state?.message?.startsWith(G7PairingCerts.MESSAGE_MISSING) == true

    private suspend fun publish() = changing.withLock { _snapshot.value = picture() }

    private fun picture(): SensorSnapshot? {
        val stored = store.load() ?: return null
        val address = stored.lastMac ?: return null
        val now = clock()
        val startedAt = store.loadSessionStart().takeIf { it > 0L } ?: now
        val warmup = store.loadSensorInfo()?.warmupMs?.takeIf { it > 0L } ?: G7WarmupClock.DEFAULT_WARMUP_MS
        val warmupEnds = state?.endsAtEpochMs ?: (startedAt + warmup)
        val phase = phase(now, startedAt + lengthMs())
        return SensorSnapshot(
            family = family,
            model = model(),
            serial = stored.identity.serial ?: stored.lastDeviceName ?: address.takeLast(5),
            phase = phase,
            // The link is there for some seconds every 5 minutes. For the user it is there as long as no reading was missed.
            linked = phase != SensorPhase.NEEDS_SCAN && lastContactMs?.let { now - it < LIVE.inWholeMilliseconds } == true,
            startedAtMs = startedAt,
            warmupEndsAtMs = warmupEnds,
            endsAtMs = startedAt + lengthMs(),
            lastReading = lastReading,
            lastContactMs = lastContactMs,
            problem = if (phase == SensorPhase.NO_VALUE) SensorProblem.UNSTABLE else null,
            problemSinceMs = if (phase == SensorPhase.NO_VALUE) problemSinceMs else null
        )
    }

    private fun phase(now: Long, endsAt: Long): SensorPhase {
        val state = state
        val sensor = state?.let { G7CalibrationState.of(it) }
        val heard = lastContactMs?.let { now - it < SILENT.inWholeMilliseconds } == true
        return over() ?: when {
            now >= endsAt                                              -> SensorPhase.ENDED
            state?.message == G7AuthRefusalPolicy.MESSAGE_LOCKED ||
                state?.message?.startsWith(G7PairingCerts.MESSAGE_MISSING) == true -> SensorPhase.NEEDS_SCAN

            heard && sensor?.inWarmup() == true                        -> SensorPhase.WARMING_UP
            heard && problemSinceMs != null                            -> SensorPhase.NO_VALUE
            heard && lastReading != null                               -> SensorPhase.WORKING
            now - waitingSinceMs < SILENT.inWholeMilliseconds          -> SensorPhase.CONNECTING
            else                                                       -> SensorPhase.SIGNAL_LOST
        }
    }

    /** The sensor does not say whether it is a G7 or a ONE+, only how long it works. */
    private fun model(): String = if (lengthMs() > LENGTH.inWholeMilliseconds + 1.days.inWholeMilliseconds) "Dexcom G7 15 Day" else "Dexcom G7 / ONE+"

    private fun keptReading(): SensorReading? {
        val mgdl = kept.getString(KEY_READING_MGDL)?.toDoubleOrNull() ?: return null
        return SensorReading(kept.getLong(KEY_READING_MS, 0L), mgdl, ratePerMinute = null, fromHistory = false)
    }

    companion object {

        /** The one sensor in [found] whose number is on the scanned code, or null. A typed code does not say which one it is. */
        fun theOne(found: List<G7ScanResult>, identity: G7SensorIdentity): G7ScanResult? {
            val number = G7AdvSlot.expectedSerialCrc16(identity.serial) ?: return null
            return found.singleOrNull { it.serialCrc16 == number }
        }

        /** Only the name of the error and the status: the rest can hold the address of a sensor. */
        internal fun codeOf(message: String): String =
            listOfNotNull(CODE.find(message)?.value ?: "G7_OTHER", STATUS.find(message)?.value?.replace('=', ' ')).joinToString(", ")

        private fun codeOf(state: G7WarmupState): String =
            listOfNotNull(G7CalibrationState.of(state)?.name ?: state.message?.let { codeOf(it) }, state.sensorStateCode?.let { "0x" + it.toString(16).padStart(2, '0') }).joinToString(", ")

        private val CODE = Regex("G7_[A-Z0-9_]+")
        private val STATUS = Regex("status=-?[0-9]+")

        private const val KEPT_FILE = "native_cgm_dexcom_g7"
        private const val SEARCH_SLOT = "search"
        private const val KEY_OVER = "over"
        private const val KEY_READING_MS = "reading_ms"
        private const val KEY_READING_MGDL = "reading_mgdl"
        private const val KEY_CONTACT = "contact_ms"

        /** 10 days and the 12 hours after them, for a sensor that has not said its own. */
        private val LENGTH = 10.days + 12.hours

        private val PICTURE_INTERVAL = 20.seconds
        private val ASK_AGAIN = 10.minutes

        /** One reading may be missed. */
        private val LIVE = 7.minutes
        private val SILENT = 12.minutes
        private val TOGETHER = 30.milliseconds
    }
}
