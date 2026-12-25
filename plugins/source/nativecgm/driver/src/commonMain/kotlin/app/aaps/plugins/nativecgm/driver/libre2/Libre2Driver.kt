package app.aaps.plugins.nativecgm.driver.libre2

import app.aaps.core.interfaces.pump.ble.AdapterState
import app.aaps.core.interfaces.pump.ble.BleCentral
import app.aaps.core.interfaces.pump.ble.BleException
import app.aaps.core.interfaces.pump.ble.BleFailure
import app.aaps.core.interfaces.pump.ble.BleLink
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.core.interfaces.pump.ble.ConnectOptions
import app.aaps.core.interfaces.pump.ble.DeviceId
import app.aaps.core.interfaces.pump.ble.Incoming
import app.aaps.core.interfaces.pump.ble.LinkState
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.core.interfaces.pump.ble.WriteType
import app.aaps.plugins.nativecgm.driver.KeepAwake
import app.aaps.plugins.nativecgm.driver.SensorClock
import app.aaps.plugins.nativecgm.driver.SensorDriver
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorErrors
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import app.aaps.plugins.nativecgm.driver.SensorStore
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Algorithm
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Outcome
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Refusal
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Result
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2State
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.libreCrc
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.u16
import app.aaps.plugins.nativecgm.driver.libre2.crypto.Libre2Gen1Crypto
import app.aaps.plugins.nativecgm.driver.libre2.crypto.Libre2Gen2BleLogin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Libre 2 and Libre 2 Plus by Bluetooth, after a scan has paired the sensor ([Libre2Scan], then [paired]).
 *
 * The sensor sends one message a minute. Each one has the values of the last quarter of an hour and three points of its
 * history. The protocol and its time limits are those of Juggluco and Glucy (Libre2GattCallback).
 *
 * @param onReadings stores readings, the oldest first. When it returns they are stored, and the driver does not give them
 * again. It must leave out a reading from the history where AAPS has a value of that time already, from any source.
 * @param errors gets what goes wrong, for the user to see
 * @param random fills the array with numbers nobody can guess
 */
class Libre2Driver(
    private val central: BleCentral,
    private val store: SensorStore,
    private val clock: () -> Long,
    private val random: (ByteArray) -> Unit,
    private val onReadings: suspend (List<SensorReading>) -> Unit,
    private val keepAwake: KeepAwake = KeepAwake.None,
    private val algorithm: Libre2Algorithm = Libre2Algorithm(),
    private val errors: SensorErrors? = null,
    private val log: (String) -> Unit = {}
) : SensorDriver {

    override val family: SensorFamily = SensorFamily.LIBRE_2

    /** Guards every change of [sensor]: a scan can come while a message is handled. */
    private val changing = Mutex()
    private val sensor = MutableStateFlow(store.load()?.let { Libre2Sensor.load(it) })

    // What is not worth keeping over a restart.
    private var linked = false
    private var heardSinceStart = false
    private var lastReading: SensorReading? = sensor.value?.storedReading()
    private var temperature: Double? = null
    private var problem: SensorProblem? = null
    private var problemSinceMs: Long? = null

    private val _snapshot = MutableStateFlow(picture())
    override val snapshot: StateFlow<SensorSnapshot?> = _snapshot

    /** The paired sensor, for [Libre2Scan.scan]. */
    val paired: Libre2Sensor? get() = sensor.value

    override suspend fun run() = coroutineScope {
        launch {
            // The phase also changes when nothing comes: the warm-up ends, the signal is lost, the sensor is over.
            while (true) {
                delay(PICTURE_INTERVAL)
                publish()
            }
        }
        sensor.distinctUntilChangedBy { it?.let { s -> listOf(s.uid, s.enableTime, s.login, s.ended, s.failed) } }.collectLatest {
            if (it == null || it.ended || it.failed) return@collectLatest
            keepLink()
        }
    }

    /** A scan has paired a sensor, or paired the same one again. */
    suspend fun paired(scan: Libre2ScanResult.Paired) {
        changing.withLock {
            val before = sensor.value
            if (before?.uid != scan.sensor.uid) {
                forgetPassing()
                heardSinceStart = false
            }
            // A message may have come since the scan began: its calculation is newer than the one the scan started with.
            val current = before?.takeIf { it.uid == scan.sensor.uid && it.lastMinute > scan.sensor.lastMinute }
            keep(
                if (current == null) scan.sensor
                else scan.sensor.copy(state = current.state, lastMinute = current.lastMinute, clockOriginMs = current.clockOriginMs, given = current.given,
                                      lastReadingMs = current.lastReadingMs, lastReadingMgdl = current.lastReadingMgdl, lastContactMs = current.lastContactMs)
            )
            if (!scan.justStarted && scan.memory.readable) handle(scan.readAtMs) { state, seconds -> algorithm.scan(state, scan.memory, seconds) }
        }
        publish()
    }

    /** The scan showed that the paired sensor is over. */
    suspend fun over(serial: String, failed: Boolean) {
        changing.withLock {
            val current = sensor.value?.takeIf { it.serial == serial } ?: return
            errors?.add(if (failed) SensorErrorKind.FAILED else SensorErrorKind.ENDED)
            keep(current.copy(ended = !failed, failed = failed))
        }
        publish()
    }

    override suspend fun forget() {
        changing.withLock {
            forgetPassing()
            keep(null)
        }
        publish()
    }

    // ---- The link -------------------------------------------------------------------------------------------------

    private suspend fun keepLink() {
        var failures = 0
        var refusedLogins = 0
        while (true) {
            when (central.adapterState.value) {
                AdapterState.OFF          -> errors?.add(SensorErrorKind.BLUETOOTH_OFF)
                AdapterState.UNAUTHORIZED -> errors?.add(SensorErrorKind.NOT_ALLOWED)
                else                      -> Unit
            }
            central.adapterState.first { it == AdapterState.ON || it == AdapterState.UNKNOWN }
            val end = when (val connected = connect(failures)) {
                is BleResult.Failed -> {
                    log("libre2: no link: ${connected.failure}")
                    errors?.add(SensorErrorKind.NOT_FOUND, codeOf(connected.failure))
                    End.NO_LINK
                }

                is BleResult.Ok     -> talk(connected.value)
            }
            publish()
            failures = if (end == End.NO_LINK) failures + 1 else 0
            when (end) {
                End.LOGIN_REFUSED -> if (++refusedLogins == REFUSED_LOGINS) {
                    log("libre2: the sensor refused $REFUSED_LOGINS logins, it must be scanned again")
                    errors?.add(SensorErrorKind.NEEDS_SCAN)
                    changing.withLock { sensor.value?.let { keep(it.copy(needsScan = true)) } }
                    publish()
                }

                End.HAD_DATA      -> refusedLogins = 0
                else              -> Unit
            }
            val pause = when {
                refusedLogins >= REFUSED_LOGINS -> PAUSE_WHEN_REFUSED
                end == End.NO_LINK              -> minOf(PAUSE * failures, LONGEST_PAUSE)
                else                            -> PAUSE
            }
            if (pause <= PAUSE) keepAwake.during { delay(pause) } else delay(pause)
        }
    }

    private enum class End { NO_LINK, LOGIN_REFUSED, HAD_DATA, NO_DATA }

    /**
     * By the address when it is known, else by the name. Twice at once; then the phone waits for the sensor with little
     * power, and wakes up when it is there.
     */
    private suspend fun connect(failures: Int): BleResult<BleLink> {
        val current = sensor.value ?: return BleResult.Failed(BleFailure(BleFailure.Kind.NO_LINK))
        val byName = current.address == null || failures % NAME_SEARCH_EVERY == NAME_SEARCH_EVERY - 1
        val device = if (byName) keepAwake.during { search(current.serial) } ?: current.address?.let { DeviceId(it) } else DeviceId(current.address)
        if (device == null) return BleResult.Failed(BleFailure(BleFailure.Kind.TIMEOUT, message = "the sensor is not near"))
        val waiting = failures >= DIRECT_ATTEMPTS
        suspend fun open() = central.connect(device, ConnectOptions(timeout = if (waiting) WAITING_CONNECT else DIRECT_CONNECT, services = listOf(SERVICE), androidAutoConnect = waiting))
        return if (waiting) open() else keepAwake.during { open() }
    }

    private suspend fun search(serial: String): DeviceId? = try {
        withTimeoutOrNull(SEARCH) {
            central.scan(ScanFilter(services = listOf(SERVICE))).firstOrNull { it.name == NAME_PREFIX + serial }?.device
        }
    } catch (e: BleException) {
        log("libre2: no search: ${e.failure}")
        null
    }

    private suspend fun talk(link: BleLink): End {
        var hadData = false
        var loggedIn = false
        var silent = false
        loginFailure = null
        try {
            linked = true
            publish()
            coroutineScope {
                val inbox = link.incoming.produceIn(this)
                try {
                    val session = keepAwake.during { withTimeout(LOGIN_TIME) { login(link, inbox) } }
                    if (session != null) {
                        loggedIn = true
                        log("libre2: logged in")
                        val frames = FrameParts()
                        while (true) {
                            val frame = withTimeout(SILENCE) { frames.next(inbox) } ?: break
                            hadData = true
                            message(session, frame)
                            if (sensor.value?.ended != false) break
                        }
                    }
                } catch (_: TimeoutCancellationException) {
                    log("libre2: nothing came in time")
                    silent = true
                } finally {
                    inbox.cancel()
                }
            }
        } finally {
            linked = false
            withContext(NonCancellable) { link.close() }
        }
        val lost = (link.state.value as? LinkState.Lost)?.failure
        log("libre2: link ended${lost?.let { ": $it" } ?: ""}")
        val end = when {
            hadData                                                             -> End.HAD_DATA
            // The first generation answers a wrong login by hanging up as soon as its data is asked for.
            !loggedIn && lost?.platformStatus !in LINK_TROUBLE                  -> End.LOGIN_REFUSED
            lost?.platformStatus == PEER_HUNG_UP                                -> End.LOGIN_REFUSED
            else                                                                -> End.NO_DATA
        }
        val code = lost?.let { codeOf(it) }.orEmpty()
        when {
            sensor.value?.let { it.ended || it.failed } != false -> Unit
            end == End.LOGIN_REFUSED                             -> errors?.add(SensorErrorKind.LOGIN_REFUSED, loginFailure ?: code)
            silent                                               -> errors?.add(SensorErrorKind.SILENT)
            else                                                 -> errors?.add(SensorErrorKind.LINK_LOST, code)
        }
        return end
    }

    /** Why the sensor refused the last login, as far as it said so. */
    private var loginFailure: String? = null

    /** The kind and the number of the platform. Not the message: it may hold the address of the sensor. */
    private fun codeOf(failure: BleFailure): String = listOfNotNull(failure.kind.name, failure.platformStatus?.let { "status $it" }).joinToString(", ")

    /** Turns a frame of 46 bytes into 44 readable ones, or null when it is damaged. */
    private fun interface Session {

        fun open(frame: ByteArray): ByteArray?
    }

    private suspend fun login(link: BleLink, inbox: ReceiveChannel<Incoming>): Session? {
        val current = sensor.value ?: return null
        return if (current.patch.generation == 2) loginSecond(current, link, inbox) else loginFirst(link)
    }

    private suspend fun loginFirst(link: BleLink): Session? {
        // Counted and kept before it is used: the sensor takes no number twice, also not after the app was killed.
        val current = changing.withLock {
            val counted = sensor.value?.let { it.copy(unlockCount = it.unlockCount + 1) } ?: return null
            keep(counted)
            counted
        }
        val uid = current.uidBytes
        val payload = Libre2Gen1Crypto.streamingUnlockPayload(uid, current.patch.bytes, current.enableTime, current.unlockCount) ?: return null
        if (!link.send(payload)) return null
        if (link.subscribe(DATA, Subscription.NOTIFY) !is BleResult.Ok) return null
        return Session { Libre2Gen1Crypto.decryptBle(uid, it) }
    }

    private suspend fun loginSecond(current: Libre2Sensor, link: BleLink, inbox: ReceiveChannel<Incoming>): Session? {
        val uid = current.uidBytes
        val login = Libre2Gen2BleLogin(random)
        if (link.subscribe(LOGIN, Subscription.NOTIFY) !is BleResult.Ok) return null
        if (!link.send(byteArrayOf(ASK_CHALLENGE))) return null
        val challenge = inbox.answer() ?: return null
        val answer = login.answerChallenge(uid, current.loginBytes, challenge)
        if (answer == null) {
            log("libre2: ${login.failure}")
            loginFailure = login.failure
            return null
        }
        if (!link.send(answer)) return null
        var reply = Libre2Gen2BleLogin.Reply.NEED_MORE
        while (reply == Libre2Gen2BleLogin.Reply.NEED_MORE) reply = login.onReplyPart(inbox.answer() ?: return null)
        if (reply != Libre2Gen2BleLogin.Reply.ACCEPTED) {
            log("libre2: ${login.failure}")
            loginFailure = login.failure
            return null
        }
        if (link.subscribe(DATA, Subscription.NOTIFY) !is BleResult.Ok) return null
        val classic = current.patch.hasClassicPayload
        return Session { frame ->
            val outer = login.decryptFrame(frame)
            when {
                outer == null                                       -> null
                libreCrc(outer, 2, FRAME - 2) == outer.u16(FRAME - 2) -> outer.copyOfRange(2, FRAME)
                // Some of these sensors keep the encryption of the first generation inside that of the second.
                classic                                             -> Libre2Gen1Crypto.decryptBle(uid, outer)
                else                                                -> null
            }
        }
    }

    private suspend fun ReceiveChannel<Incoming>.answer(): ByteArray? {
        while (true) {
            val next = receiveCatching().getOrNull() ?: return null
            if (next.characteristic == LOGIN) return next.data
        }
    }

    private suspend fun BleLink.send(data: ByteArray): Boolean {
        val confirmed = CharacteristicProperty.WRITE in services.characteristics[LOGIN].orEmpty()
        return write(LOGIN, data, if (confirmed) WriteType.WITH_RESPONSE else WriteType.WITHOUT_RESPONSE) is BleResult.Ok
    }

    /** A message comes in three parts of 20, 18 and 8 bytes. A part that is lost makes the whole message unusable. */
    private class FrameParts {

        private val frame = ByteArray(FRAME)
        private var filled = 0

        suspend fun next(inbox: ReceiveChannel<Incoming>): ByteArray? {
            while (true) {
                val part = inbox.receiveCatching().getOrNull() ?: return null
                if (part.characteristic != DATA) continue
                val at = PARTS[part.data.size] ?: continue
                if (at == 0 || at == filled) {
                    part.data.copyInto(frame, at)
                    filled = at + part.data.size
                } else filled = 0
                if (filled == FRAME) {
                    filled = 0
                    return frame.copyOf()
                }
            }
        }
    }

    // ---- The readings -----------------------------------------------------------------------------------------------

    private suspend fun message(session: Session, frame: ByteArray) {
        val now = clock()
        val plain = session.open(frame)
        if (plain == null) {
            log("libre2: a damaged message")
            errors?.add(SensorErrorKind.DAMAGED)
            return
        }
        try {
            keepAwake.during { changing.withLock { handle(now) { state, seconds -> algorithm.frame(state, plain, seconds) } } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The readings could not be stored. The state is still the old one, so the next message fills the gap.
            log("libre2: a message was not stored: $e")
            errors?.add(SensorErrorKind.NOT_STORED, e::class.simpleName.orEmpty())
        }
        publish()
    }

    /** Runs the calculation on what the sensor gave, stores the readings, then keeps the new state. Called with [changing] held. */
    private suspend fun handle(now: Long, calculate: (Libre2State, Long) -> Libre2Outcome) {
        val current = sensor.value ?: return
        val state = current.decodedState() ?: return
        heardSinceStart = true
        when (val outcome = calculate(state, Libre2Algorithm.libreSeconds(now))) {
            is Libre2Outcome.Refused -> {
                log("libre2: message refused: ${outcome.reason}")
                when (outcome.reason) {
                    Libre2Refusal.PAST_WEAR -> {
                        errors?.add(SensorErrorKind.ENDED)
                        keep(current.copy(ended = true, lastContactMs = now))
                    }

                    Libre2Refusal.CLOCK     -> trouble(SensorProblem.PHONE_CLOCK, now)
                    Libre2Refusal.DAMAGED   -> errors?.add(SensorErrorKind.DAMAGED)
                    Libre2Refusal.OLD       -> Unit
                }
            }

            is Libre2Outcome.Reading -> {
                val result = outcome.result
                val clock = current.clock?.heard(result.minute, now) ?: SensorClock.first(result.minute, now)
                temperature = result.temperature?.toDouble()
                val fresh = newReadings(current, result, clock, now)
                fresh.lastOrNull { !it.second.fromHistory }?.let { lastReading = it.second }
                when {
                    result.glucose != null                          -> trouble(null, now)
                    result.minute < current.patch.warmupMinutes     -> trouble(null, now)
                    result.tooCold                                  -> trouble(SensorProblem.TOO_COLD, now, codeOf(result))
                    result.tooWarm                                  -> trouble(SensorProblem.TOO_WARM, now, codeOf(result))
                    else                                            -> trouble(SensorProblem.UNSTABLE, now, codeOf(result))
                }
                log("libre2: minute ${result.minute}, ${result.glucose ?: "no value, quality ${result.quality.toString(16)}"}, ${fresh.size} new")
                // First stored, then forgotten: a reading that comes twice has the same time, one that is lost is lost.
                if (fresh.isNotEmpty()) onReadings(fresh.map { it.second })
                val given = (current.given + fresh.map { it.first }).filter { it > result.minute - HISTORY_MINUTES }.sorted()
                keep(
                    current.copy(
                        state = Libre2Sensor.text(result.state.encode()), lastMinute = result.minute, clockOriginMs = clock.originMs, given = given,
                        lastReadingMs = lastReading?.timeMs ?: 0, lastReadingMgdl = lastReading?.mgdl ?: 0.0, lastContactMs = now, needsScan = false
                    )
                )
            }
        }
    }

    /** The reading of this minute, and the points of the history that fall in a gap, by minute. */
    private fun newReadings(current: Libre2Sensor, result: Libre2Result, clock: SensorClock, now: Long): List<Pair<Int, SensorReading>> {
        val given = current.given
        val out = mutableListOf<Pair<Int, SensorReading>>()
        for (point in result.history) {
            if (point.minute <= current.patch.warmupMinutes || point.minute > result.minute - HISTORY_STEP / 2) continue
            if ((given + out.map { it.first }).any { it > point.minute - HISTORY_STEP / 2 - 1 && it < point.minute + HISTORY_STEP / 2 + 1 }) continue
            out += point.minute to SensorReading(clock.timeOf(point.minute), floor(point.glucose), null, fromHistory = true)
        }
        val glucose = result.glucose
        if (glucose != null && result.minute !in given) {
            out += result.minute to SensorReading(clock.timeOf(result.minute), floor(glucose), result.rate?.toDouble(), fromHistory = false)
        }
        return out.filter { it.second.timeMs <= now }
    }

    /** AAPS takes a value of 39 or less for an error code of a sensor in many places, and would do nothing about a real low. */
    private fun floor(mgdl: Int): Double = mgdl.coerceAtLeast(LOWEST).toDouble()

    // ---- The picture --------------------------------------------------------------------------------------------------

    /** The sensor's own quality bits, and the temperature it measured. */
    private fun codeOf(result: Libre2Result): String =
        listOfNotNull("0x${result.quality.toString(16)}", result.temperature?.let { "${(it * 10).roundToInt() / 10.0} °C" }).joinToString(", ")

    private fun trouble(now: SensorProblem?, atMs: Long, code: String = "") {
        when (now) {
            SensorProblem.TOO_COLD    -> errors?.add(SensorErrorKind.TOO_COLD, code)
            SensorProblem.TOO_WARM    -> errors?.add(SensorErrorKind.TOO_WARM, code)
            SensorProblem.UNSTABLE    -> errors?.add(SensorErrorKind.UNSTABLE, code)
            SensorProblem.PHONE_CLOCK -> errors?.add(SensorErrorKind.PHONE_CLOCK)
            // Calibrated in the factory
            SensorProblem.NEEDS_CALIBRATION,
            SensorProblem.NOT_STARTED,
            null                      -> Unit
        }
        if (now == null) problemSinceMs = null
        else if (problem == null) problemSinceMs = atMs
        problem = now
    }

    private fun forgetPassing() {
        lastReading = null
        temperature = null
        problem = null
        problemSinceMs = null
    }

    private fun Libre2Sensor.storedReading(): SensorReading? =
        if (lastReadingMs == 0L) null else SensorReading(lastReadingMs, lastReadingMgdl, null, fromHistory = false)

    private fun keep(new: Libre2Sensor?) {
        store.save(new?.save())
        sensor.value = new
    }

    private fun publish() {
        _snapshot.value = picture()
    }

    private fun picture(): SensorSnapshot? {
        val s = sensor.value ?: return null
        val now = clock()
        val contact = s.lastContactMs.takeIf { it != 0L }
        val quiet = contact == null || now - contact > SIGNAL_LOST_MS
        val phase = when {
            s.failed                                                  -> SensorPhase.FAILED
            s.ended                                                   -> SensorPhase.ENDED
            s.needsScan                                               -> SensorPhase.NEEDS_SCAN
            quiet && now > s.endsAtMs + END_GRACE_MS                  -> SensorPhase.ENDED
            now < s.warmupEndsAtMs                                    -> SensorPhase.WARMING_UP
            quiet && !heardSinceStart && contact == null              -> SensorPhase.CONNECTING
            quiet                                                     -> SensorPhase.SIGNAL_LOST
            problem != null                                           -> SensorPhase.NO_VALUE
            lastReading == null                                       -> SensorPhase.CONNECTING
            else                                                      -> SensorPhase.WORKING
        }
        return SensorSnapshot(
            family = family, model = s.model, serial = s.serial, phase = phase, linked = linked, startedAtMs = s.startedAtMs, warmupEndsAtMs = s.warmupEndsAtMs,
            endsAtMs = s.endsAtMs, lastReading = lastReading, lastContactMs = contact, problem = problem.takeIf { phase == SensorPhase.NO_VALUE },
            problemSinceMs = problemSinceMs.takeIf { phase == SensorPhase.NO_VALUE }, temperature = temperature
        )
    }

    companion object {

        val SERVICE = BleUuid.of("fde3")
        internal val LOGIN = CharacteristicId(SERVICE, BleUuid.of("f001"))
        internal val DATA = CharacteristicId(SERVICE, BleUuid.of("f002"))

        /** The sensor advertises this and its serial number. */
        internal const val NAME_PREFIX = "ABBOTT"
        internal const val ASK_CHALLENGE: Byte = 0x20
        private const val FRAME = 46
        private val PARTS = mapOf(20 to 0, 18 to 20, 8 to 38)

        private val LOGIN_TIME = 30.seconds
        private val SILENCE: Duration = 150.seconds
        private val DIRECT_CONNECT = 30.seconds
        private val WAITING_CONNECT = 10.minutes
        private const val DIRECT_ATTEMPTS = 2
        private val SEARCH = 30.seconds
        private const val NAME_SEARCH_EVERY = 4

        /** The sensor needs a moment after a link before it takes the next login (Glucy: 5 s). */
        private val PAUSE = 5.seconds
        private val LONGEST_PAUSE = 30.seconds
        private val PAUSE_WHEN_REFUSED = 60.seconds
        private const val REFUSED_LOGINS = 3

        /** GATT status 19: the other side ended the link. */
        private const val PEER_HUNG_UP = 19

        /** GATT status 8 and 133: the radio, not the login. */
        private val LINK_TROUBLE = setOf(8, 133)

        private val PICTURE_INTERVAL = 15.seconds
        private const val SIGNAL_LOST_MS = 5 * SensorClock.MINUTE_MS
        private const val END_GRACE_MS = 12 * 60 * SensorClock.MINUTE_MS
        private const val HISTORY_STEP = 15
        private const val HISTORY_MINUTES = 9 * 60
        private const val LOWEST = 40
    }
}
