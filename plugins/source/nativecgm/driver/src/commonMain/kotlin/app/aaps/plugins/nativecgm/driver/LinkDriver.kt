package app.aaps.plugins.nativecgm.driver

import app.aaps.core.interfaces.pump.ble.AdapterState
import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleCentral
import app.aaps.core.interfaces.pump.ble.BleException
import app.aaps.core.interfaces.pump.ble.BleFailure
import app.aaps.core.interfaces.pump.ble.BleLink
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.ConnectOptions
import app.aaps.core.interfaces.pump.ble.DeviceId
import app.aaps.core.interfaces.pump.ble.LinkState
import app.aaps.core.interfaces.pump.ble.ScanFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * What a [LinkDriver] works with.
 *
 * @param onReadings stores readings, the oldest first. When it returns they are stored, and the driver does not give them
 * again. It must leave out a reading from the history where AAPS has a value of that time already, from any source.
 * @param onStarted the start of the sensor is known, or has changed
 * @param errors gets what goes wrong, for the user to see
 */
class LinkDriverParts(
    val central: BleCentral,
    val store: SensorStore,
    val clock: () -> Long,
    val onReadings: suspend (List<SensorReading>) -> Unit,
    val onStarted: suspend (Long) -> Unit = {},
    val keepAwake: KeepAwake = KeepAwake.None,
    val errors: SensorErrors? = null,
    val log: (String) -> Unit = {}
)

/**
 * A sensor with one Bluetooth link, which is made again whenever it is lost. Everything the families have in common is
 * here: to find the sensor, to try again, to keep the sensor over a restart, the checks of the values, and what the
 * screen shows. A family adds how to know its sensor ([isIt]) and how to talk with it ([talk]).
 */
abstract class LinkDriver(final override val family: SensorFamily, protected val parts: LinkDriverParts) : SensorDriver {

    private val clock get() = parts.clock

    /** Guards every change of the kept sensor. */
    private val changing = Mutex()
    private val kept = MutableStateFlow(parts.store.load()?.let { LinkedSensor.load(it) })

    /** Grows with each pairing, so a sensor that is connected again starts anew. */
    private val pairing = MutableStateFlow(0)

    /** The sensor in use, or null. */
    val sensor: LinkedSensor? get() = kept.value

    // What is not worth keeping over a restart.
    private var linked = false
    private var heardSinceStart = false
    private var lastReading: SensorReading? = sensor?.storedReading()
    private var temperature: Double? = null
    private var problem: SensorProblem? = null
    private var problemSinceMs: Long? = null

    private val _snapshot by lazy { MutableStateFlow(picture()) }
    override val snapshot: StateFlow<SensorSnapshot?> get() = _snapshot

    // ---- What a family adds -----------------------------------------------------------------------------------------

    /** What to scan for. A scan without a service finds nothing while the screen is off, so it is never the only way. */
    protected abstract fun filter(sensor: LinkedSensor): ScanFilter

    /** Whether [found] is [sensor], when its address is not known or has changed. */
    protected abstract fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean

    /** Talks with the sensor until the link ends. Returns or throws a [TalkEnd]. */
    protected abstract suspend fun talk(sensor: LinkedSensor, talk: Talk)

    /** The sensor changes its address, or keeps one only for a while: it is looked for by what it advertises first. */
    protected open val addressMoves: Boolean get() = false

    /** Null: it can be reached all the time. Else it is there for a moment only, once in this time, so the phone waits longer for it. */
    protected open val appearsEvery: Duration? get() = null

    /** The phone and the sensor have to be bonded before the services are read. */
    protected open val bondFirst: Boolean get() = false

    /** So long nothing may be heard before the signal counts as lost. */
    protected open val signalLostMs: Long get() = SIGNAL_LOST_MS

    /** So many refused logins before the user is asked to connect the sensor again. */
    protected open val refusedLogins: Int get() = REFUSED_LOGINS

    /** The pause after a link that ended, before the next one. */
    protected open val pause: Duration get() = PAUSE

    /** What to tell the user about the values of [sensor]. */
    protected open fun hint(sensor: LinkedSensor): SensorHint? = null

    /** The sensor is not used any more: what the family keeps outside of [LinkedSensor] goes too. */
    protected open suspend fun forgotten() = Unit

    // ---- For the user -----------------------------------------------------------------------------------------------

    /** The user connects [sensor]. The same one again keeps what is known about it. */
    suspend fun pair(sensor: LinkedSensor) {
        changing.withLock {
            val before = this.sensor
            pairing.value++
            if (before?.serial == sensor.serial) keep(
                sensor.copy(
                    address = sensor.address ?: before.address, startedAtMs = if (sensor.startedAtMs != 0L) sensor.startedAtMs else before.startedAtMs, lastReadingMs = before.lastReadingMs,
                    lastReadingMgdl = before.lastReadingMgdl, lastContactMs = before.lastContactMs, own = before.own + sensor.own
                )
            )
            else {
                if (before != null) forgotten()
                forgetPassing()
                keep(sensor)
            }
        }
        publish()
    }

    override suspend fun forget() {
        changing.withLock {
            if (sensor != null) forgotten()
            forgetPassing()
            keep(null)
        }
        publish()
    }

    override suspend fun calibrate(mgdl: Double) {
        if (takesCalibration) change { it.with(CALIBRATE to "$mgdl", CALIBRATE_AT to "${clock()}") }
    }

    override suspend fun run() = coroutineScope {
        launch {
            // The phase also changes when nothing comes: the warm-up ends, the signal is lost, the sensor is over.
            while (true) {
                delay(PICTURE_INTERVAL)
                publish()
            }
        }
        combine(pairing, kept) { times, s -> if (s == null || s.ended || s.failed) null else times to s.serial }.distinctUntilChanged().collectLatest {
            if (it != null) keepLink()
        }
    }

    // ---- The link ---------------------------------------------------------------------------------------------------

    private suspend fun keepLink() {
        var failures = 0
        var refused = 0
        while (true) {
            when (parts.central.adapterState.value) {
                AdapterState.OFF          -> error(SensorErrorKind.BLUETOOTH_OFF)
                AdapterState.UNAUTHORIZED -> error(SensorErrorKind.NOT_ALLOWED)
                else                      -> Unit
            }
            parts.central.adapterState.first { it == AdapterState.ON || it == AdapterState.UNKNOWN }
            heardOnLink = false
            var wait = pause
            when (val connected = connect(failures)) {
                is BleResult.Failed -> {
                    failures++
                    log("no link: ${connected.failure}")
                    error(SensorErrorKind.NOT_FOUND, codeOf(connected.failure))
                    wait = minOf(pause * failures, LONGEST_PAUSE)
                }

                is BleResult.Ok     -> {
                    failures = 0
                    when (val end = use(connected.value)) {
                        is TalkEnd.Refused -> {
                            error(SensorErrorKind.LOGIN_REFUSED, end.code)
                            if (++refused == refusedLogins) {
                                log("the sensor refused $refused logins")
                                error(SensorErrorKind.NEEDS_SCAN)
                                change { it.copy(needsScan = true) }
                            }
                        }

                        is TalkEnd.Done    -> wait = end.nextIn
                        else               -> Unit
                    }
                    if (heardOnLink) refused = 0
                    if (refused >= refusedLogins) wait = PAUSE_WHEN_REFUSED
                }
            }
            publish()
            if (wait <= SHORT_PAUSE) parts.keepAwake.during { delay(wait) } else delay(wait)
        }
    }

    private var heardOnLink = false

    /**
     * By the address when it is known, else by what the sensor advertises. Twice at once; then the phone waits for the
     * sensor with little power, and wakes up when it is there.
     */
    private suspend fun connect(failures: Int): BleResult<BleLink> {
        val current = sensor ?: return BleResult.Failed(BleFailure(BleFailure.Kind.NO_LINK))
        val known = current.address?.let { DeviceId(it) }
        val seldom = appearsEvery?.let { it + it / 5 }
        val look = known == null || addressMoves || failures % SEARCH_EVERY == (if (seldom == null) SEARCH_EVERY - 1 else 1)
        val found = when {
            !look          -> null
            seldom != null -> search(current, seldom)
            else           -> parts.keepAwake.during { search(current, SEARCH) }
        }
        val device = found ?: known ?: return BleResult.Failed(BleFailure(BleFailure.Kind.TIMEOUT, message = "the sensor is not near"))
        val waiting = found == null && (seldom != null || failures >= DIRECT_ATTEMPTS)
        val time = if (!waiting) DIRECT_CONNECT else seldom ?: WAITING_CONNECT
        suspend fun open() = parts.central.connect(device, ConnectOptions(timeout = time, androidAutoConnect = waiting, androidBondBeforeDiscovery = bondFirst))

        val result = if (waiting) open() else parts.keepAwake.during { open() }
        if (result is BleResult.Ok && device.value != current.address) change { it.copy(address = device.value) }
        return result
    }

    private suspend fun search(sensor: LinkedSensor, time: Duration): DeviceId? = try {
        withTimeoutOrNull(time) { parts.central.scan(filter(sensor)).firstOrNull { isIt(it, sensor) }?.device }
    } catch (e: BleException) {
        log("no search: ${e.failure}")
        null
    }

    private suspend fun use(link: BleLink): TalkEnd {
        var end: TalkEnd = TalkEnd.Lost(null)
        try {
            linked = true
            publish()
            val current = sensor ?: return end
            coroutineScope {
                val inbox = link.incoming.produceIn(this)
                try {
                    talk(current, Talk(link, inbox))
                } catch (e: TalkEnd) {
                    end = e
                } finally {
                    inbox.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A message no driver should stumble over. The link starts anew instead of ending the driver.
            log("a fault: $e")
            end = TalkEnd.NotUnderstood(e::class.simpleName.orEmpty())
        } finally {
            linked = false
            withContext(NonCancellable) { link.close() }
        }
        val lost = (end as? TalkEnd.Lost)?.failure ?: (link.state.value as? LinkState.Lost)?.failure
        log("link ended: ${end.message}${lost?.let { ", $it" } ?: ""}")
        if (sensor?.let { it.ended || it.failed } == false) when (val e = end) {
            is TalkEnd.Lost          -> error(SensorErrorKind.LINK_LOST, lost?.let { codeOf(it) }.orEmpty())
            is TalkEnd.Silent        -> error(SensorErrorKind.SILENT)
            is TalkEnd.NotUnderstood -> error(SensorErrorKind.DAMAGED, e.code)
            is TalkEnd.Refused,
            is TalkEnd.Done          -> Unit
        }
        return end
    }

    /** The kind and the number of the platform. Not the message: it may hold the address of the sensor. */
    private fun codeOf(failure: BleFailure): String = listOfNotNull(failure.kind.name, failure.platformStatus?.let { "status $it" }).joinToString(", ")

    // ---- For the family, while it talks -------------------------------------------------------------------------------

    protected fun log(message: String) = parts.log("${family.name.lowercase()}: $message")

    protected fun error(kind: SensorErrorKind, code: String = "") {
        parts.errors?.add(kind, code)
    }

    /** Changes the kept sensor, unless the user has given it up meanwhile. */
    protected suspend fun change(how: (LinkedSensor) -> LinkedSensor) {
        changing.withLock { sensor?.let { keep(how(it)) } }
        publish()
    }

    /** The sensor has said something that proves the login: it is alive, and it takes this phone. */
    protected suspend fun heard() {
        heardOnLink = true
        heardSinceStart = true
        val now = clock()
        change { it.copy(lastContactMs = now, needsScan = false) }
    }

    /** The sensor says when it started. A few minutes more or less are the same start: its counter is not exact. */
    protected suspend fun startedAt(startedAtMs: Long, within: Long = SAME_START_MS) {
        val before = sensor?.startedAtMs ?: return
        if (startedAtMs <= 0 || startedAtMs > clock() + LATEST_FUTURE_MS || before != 0L && abs(before - startedAtMs) <= within) return
        change { it.copy(startedAtMs = startedAtMs) }
        parts.onStarted(startedAtMs)
    }

    protected suspend fun over(failed: Boolean, code: String = "") {
        if (sensor?.let { it.ended || it.failed } != false) return
        error(if (failed) SensorErrorKind.FAILED else SensorErrorKind.ENDED, code)
        change { it.copy(ended = !failed, failed = failed) }
    }

    /** The fingerstick that waits to be given to the sensor, in mg/dL. Null when there is none, or it is too old by now. */
    protected fun calibration(): Double? = sensor?.let { s ->
        val at = s[CALIBRATE_AT]?.toLongOrNull() ?: return null
        s[CALIBRATE]?.toDoubleOrNull()?.takeIf { clock() - at in 0..CALIBRATE_WITHIN_MS }
    }

    /** The sensor has answered [calibration]. */
    protected suspend fun calibrated(taken: Boolean, code: String = "") {
        log(if (taken) "calibrated" else "calibration refused: $code")
        if (!taken) error(SensorErrorKind.CALIBRATION_REFUSED, code)
        change { it.with(CALIBRATE to null, CALIBRATE_AT to null) }
    }

    protected fun temperatureIs(celsius: Double?) {
        temperature = celsius?.takeIf { it.isFinite() && it in 0.0..60.0 }
    }

    /** There is no usable value now because of [now], or there is one again (null). */
    protected fun trouble(now: SensorProblem?, code: String = "") {
        when (now) {
            SensorProblem.TOO_COLD    -> error(SensorErrorKind.TOO_COLD, code)
            SensorProblem.TOO_WARM    -> error(SensorErrorKind.TOO_WARM, code)
            SensorProblem.UNSTABLE    -> error(SensorErrorKind.UNSTABLE, code)
            SensorProblem.PHONE_CLOCK -> error(SensorErrorKind.PHONE_CLOCK)
            SensorProblem.NEEDS_CALIBRATION -> error(SensorErrorKind.NEEDS_CALIBRATION)
            SensorProblem.NOT_STARTED -> error(SensorErrorKind.NOT_STARTED, code)
            null                      -> Unit
        }
        if (now == null) problemSinceMs = null
        else if (problem == null) problemSinceMs = clock()
        problem = now
        publish()
    }

    /**
     * Checks [readings], stores what is new and then keeps what [change] makes of the sensor. False when they could not be
     * stored: nothing has changed then, so the family can ask for the same ones again.
     *
     * Not given on: a value from the warm-up or after the end, a value outside of what a sensor can measure, a time in the
     * future, a live value that is not newer than the last one, and history points closer than [HISTORY_STEP_MS].
     */
    protected suspend fun give(readings: List<SensorReading>, change: (LinkedSensor) -> LinkedSensor = { it }): Boolean {
        var stored = true
        changing.withLock {
            val current = sensor ?: return false
            val now = clock()
            val usable = readings.sortedBy { it.timeMs }.filter { usable(it, current, now) }
            val fresh = mutableListOf<SensorReading>()
            for (reading in usable) {
                val close = if (reading.fromHistory) HISTORY_STEP_MS else SAME_VALUE_MS
                val before = fresh.lastOrNull()?.timeMs
                if (reading.fromHistory && usable.any { !it.fromHistory && abs(it.timeMs - reading.timeMs) < close }) continue
                if (!reading.fromHistory && reading.timeMs < current.lastReadingMs + SAME_VALUE_MS) continue
                if (before == null || reading.timeMs - before >= close) fresh += reading.copy(mgdl = floor(reading.mgdl))
            }
            try {
                if (fresh.isNotEmpty()) parts.keepAwake.during { parts.onReadings(fresh) }
                val last = fresh.lastOrNull { !it.fromHistory } ?: fresh.lastOrNull()?.takeIf { it.timeMs > current.lastReadingMs }
                if (last != null) lastReading = last
                keep(change(current).let { if (last == null) it else it.copy(lastReadingMs = last.timeMs, lastReadingMgdl = last.mgdl) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("a value was not stored: $e")
                error(SensorErrorKind.NOT_STORED, e::class.simpleName.orEmpty())
                stored = false
            }
        }
        publish()
        return stored
    }

    private fun usable(reading: SensorReading, sensor: LinkedSensor, now: Long): Boolean {
        val inTime = reading.timeMs <= now + LATEST_FUTURE_MS &&
            (sensor.startedAtMs == 0L || reading.timeMs >= sensor.warmupEndsAtMs - LATEST_FUTURE_MS && reading.timeMs <= sensor.endsAtMs + LONGER_THAN_PROMISED_MS)
        if (inTime && (!reading.mgdl.isFinite() || reading.mgdl !in LEAST..MOST)) {
            log("a value no sensor can measure: ${reading.mgdl}")
            if (!reading.fromHistory) trouble(SensorProblem.UNSTABLE, "${reading.mgdl.takeIf { it.isFinite() }?.toInt() ?: "?"} mg/dL")
            return false
        }
        return inTime
    }

    /** AAPS takes a value of 39 or less for an error code of a sensor in many places, and would do nothing about a real low. */
    private fun floor(mgdl: Double): Double = mgdl.coerceAtLeast(LOWEST)

    // ---- The picture ------------------------------------------------------------------------------------------------

    private fun forgetPassing() {
        heardSinceStart = false
        lastReading = null
        temperature = null
        problem = null
        problemSinceMs = null
    }

    private fun LinkedSensor.storedReading(): SensorReading? =
        if (lastReadingMs == 0L) null else SensorReading(lastReadingMs, lastReadingMgdl, null, fromHistory = false)

    private fun keep(new: LinkedSensor?) {
        parts.store.save(new?.save())
        kept.value = new
    }

    private fun publish() {
        _snapshot.value = picture()
    }

    private fun picture(): SensorSnapshot? {
        val s = sensor ?: return null
        val now = clock()
        val contact = s.lastContactMs.takeIf { it != 0L }
        val quiet = contact == null || now - contact > signalLostMs
        val phase = when {
            s.failed                                                        -> SensorPhase.FAILED
            s.ended                                                         -> SensorPhase.ENDED
            s.needsScan                                                     -> SensorPhase.NEEDS_SCAN
            quiet && s.startedAtMs != 0L && now > s.endsAtMs + END_GRACE_MS -> SensorPhase.ENDED
            s.startedAtMs != 0L && now < s.warmupEndsAtMs                   -> SensorPhase.WARMING_UP
            quiet && !heardSinceStart && contact == null                    -> SensorPhase.CONNECTING
            quiet                                                           -> SensorPhase.SIGNAL_LOST
            problem != null                                                 -> SensorPhase.NO_VALUE
            lastReading == null                                             -> SensorPhase.CONNECTING
            now - (lastReading?.timeMs ?: 0) > signalLostMs * 2             -> SensorPhase.NO_VALUE
            else                                                            -> SensorPhase.WORKING
        }
        return SensorSnapshot(
            family = family, model = s.model, serial = s.serial, phase = phase, linked = linked, startedAtMs = s.startedAtMs, warmupEndsAtMs = s.warmupEndsAtMs,
            endsAtMs = s.endsAtMs, lastReading = lastReading, lastContactMs = contact, problem = problem.takeIf { phase == SensorPhase.NO_VALUE },
            problemSinceMs = problemSinceMs.takeIf { phase == SensorPhase.NO_VALUE }, temperature = temperature,
            hint = hint(s)
        )
    }

    companion object {

        /** Glucose the sensors here can measure, with some room (mg/dL). */
        const val LEAST = 20.0
        const val MOST = 600.0
        private const val LOWEST = 40.0

        const val MINUTE_MS = 60_000L
        const val HOUR_MS = 60 * MINUTE_MS
        const val DAY_MS = 24 * HOUR_MS

        private const val SIGNAL_LOST_MS = 12 * MINUTE_MS
        private const val SAME_START_MS = 10 * MINUTE_MS
        private const val LATEST_FUTURE_MS = 2 * MINUTE_MS

        /** Two live values closer than this are one value that came twice. */
        private const val SAME_VALUE_MS = 30_000L
        internal const val HISTORY_STEP_MS = 5 * MINUTE_MS - 30_000L
        private const val END_GRACE_MS = 12 * HOUR_MS

        /** Some sensors go on a little after their promised time. */
        private const val LONGER_THAN_PROMISED_MS = DAY_MS

        private const val CALIBRATE = "calibrate"
        private const val CALIBRATE_AT = "calibrateAt"
        private const val CALIBRATE_WITHIN_MS = 10 * MINUTE_MS

        private val PICTURE_INTERVAL = 15.seconds
        private val DIRECT_CONNECT = 30.seconds
        private val WAITING_CONNECT = 10.minutes
        private const val DIRECT_ATTEMPTS = 2
        private val SEARCH = 30.seconds
        private const val SEARCH_EVERY = 4
        private val PAUSE = 3.seconds
        private val SHORT_PAUSE = 5.seconds
        private val LONGEST_PAUSE = 30.seconds
        private val PAUSE_WHEN_REFUSED = 60.seconds
        private const val REFUSED_LOGINS = 3
    }
}
