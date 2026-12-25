package app.aaps.plugins.nativecgm.driver.sibionics

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.plugins.nativecgm.driver.LinkDriver
import app.aaps.plugins.nativecgm.driver.LinkDriverParts
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorHint
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.Talk
import app.aaps.plugins.nativecgm.driver.TalkEnd
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsCode.Companion.hasSensitivity
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsConstants.ProtocolMode
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsConstants.Variant
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsProtocol.ParseResult
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsProtocol.ResponseType
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.SecureRandom
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Sibionics sensors by Bluetooth, with the code from their box: GS1, Hematonix, Sibionics 2, GS3, and the Chinese GS1 Pro
 * and GS3. The protocols and the algorithms are those of Glucy 1.3.4-Alpha.
 *
 * GS1, Sibionics 2 and the international GS3 send the raw current each minute, and the phone works out the glucose with the
 * maker's algorithm. That needs every minute since the start, in order, so its state is kept in [directory] and goes on after
 * a restart; when it is lost, the sensor sends all again. The two Chinese ones send finished values.
 */
class SibionicsDriver(parts: LinkDriverParts, private val directory: File) : LinkDriver(SensorFamily.SIBIONICS, parts) {

    private val stateFile get() = File(directory, "sibionics.bin")

    /** The identity of a Chinese GS3, when it is in what the sensor advertises. */
    private var advertisedIdentity: ByteArray? = null

    override fun filter(sensor: LinkedSensor) = ScanFilter()

    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean {
        val name = SibionicsConstants.normalizeBleName(found.name)
        val variant = variantOf(sensor)
        val wanted = sensor[TRANSMITTER].orEmpty()
        val fits = when {
            name.length < 6              -> false
            wanted.isNotEmpty()          -> sameEnd(name, wanted)
            // Its transmitter is used again and again, and its name is not in the code of the sensor. So the phone has to be close to it
            variant == Variant.SIBIONICS2 -> SibionicsConstants.isSibionics2TransmitterName(name) && found.rssi >= CLOSE_RSSI
            variant == Variant.GS1PRO_CN -> sensor[NAME].orEmpty().let { it.length >= 6 && it in name }
            else                         -> sameEnd(name, sensor[NAME].orEmpty()) || sameEnd(name, sensor.serial) || name.endsWith(sensor.serial.take(4)) && sensor.serial.length >= 8
        }
        if (fits) advertisedIdentity = SibionicsGs3Identity.macFromAdvertisement(found.manufacturerData[SibionicsGs3Identity.MANUFACTURER_ID], found.serviceData[IDENTITY_DATA])
        return fits
    }

    private fun sameEnd(name: String, known: String): Boolean = known.length >= 6 && (name.endsWith(known.takeLast(6)) || known.endsWith(name.takeLast(6)))

    override fun hint(sensor: LinkedSensor): SensorHint? = SensorHint.UNKNOWN_SENSITIVITY.takeIf { sensor[DEFAULT_SENSITIVITY] != null }

    override suspend fun forgotten() {
        advertisedIdentity = null
        unanswered = 0
        stateFile.delete()
    }

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        if (!talk.has(NOTIFY) || !talk.has(WRITE)) {
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("no Sibionics service")
        }
        talk.link.requestMtu(MTU)
        val variant = variantOf(sensor)
        when (variant) {
            Variant.GS3_CN    -> chineseGs3(sensor, talk)
            Variant.GS1PRO_CN -> chineseGs1Pro(sensor, talk)
            else              -> raw(sensor, variant, talk)
        }
    }

    // ---- Raw values, with the algorithm on the phone ----------------------------------------------------------------

    /** Requests for data in a row that brought none. */
    private var unanswered = 0

    /** One raw minute of the sensor. */
    private class Minute(val index: Int, val timeMs: Long, val rawMmol: Float, val temperature: Float, val live: Boolean)

    /** The algorithm, and the minute it waits for. */
    private inner class Worker(val sensor: LinkedSensor, variant: Variant) {

        val algorithm = SibionicsAlgorithm(variant, SibionicsSensitivity.sensitivityFor(sensor[SHORT_CODE], variant, sensor[PROBE]))
        var next = 0
        private var saved = 0

        init {
            load()
        }

        private fun load() {
            next = runCatching {
                DataInputStream(stateFile.inputStream().buffered()).use { input ->
                    if (input.readUTF() != sensor.serial) return@use 0
                    val at = input.readInt()
                    if (algorithm.load(input.readBytes())) at else 0
                }
            }.getOrDefault(0)
            saved = next
        }

        fun save(now: Boolean) {
            if (!now && next - saved < SAVE_EVERY) return
            directory.mkdirs()
            val fresh = File(directory, "sibionics.new")
            DataOutputStream(fresh.outputStream().buffered()).use {
                it.writeUTF(sensor.serial)
                it.writeInt(next)
                it.write(algorithm.save())
            }
            if (!fresh.renameTo(stateFile)) throw java.io.IOException("the state of the algorithm was not kept")
            saved = next
        }

        fun anew() {
            algorithm.reset()
            next = 0
            saved = 0
            stateFile.delete()
        }
    }

    private suspend fun raw(sensor: LinkedSensor, variant: Variant, talk: Talk) {
        talk.subscribe(NOTIFY, Subscription.NOTIFY)
        val worker = Worker(sensor, variant)
        log("${variant.id}, waits for minute ${worker.next}")
        val known = runCatching { ProtocolMode.valueOf(sensor[MODE].orEmpty()) }.getOrDefault(ProtocolMode.UNKNOWN)
        val mode = SibionicsConstants.initialProtocolMode(variant, known)
        if (mode == ProtocolMode.V120 || !older(talk, worker, sure = mode == ProtocolMode.CHINESE)) newer(talk, worker, variant)
    }

    private suspend fun speaks(mode: ProtocolMode) {
        if (sensor?.get(MODE) != mode.name) change { it.with(MODE to mode.name) }
    }

    /** The protocol of the first sensors: plain, and asked for each minute. False when the sensor does not speak it. */
    private suspend fun older(talk: Talk, worker: Worker, sure: Boolean): Boolean {
        val mac = SibionicsConstants.macBytes(talk.link.device.value)
        var answered = false
        var lastData = parts.clock()
        while (true) {
            talk.send(WRITE, SibionicsProtocol.buildChineseDataRequest(worker.next, mac))
            val askAgainAt = parts.clock() + POLL_MS
            while (true) {
                val wait = if (answered || sure) askAgainAt - parts.clock() else PROBE_MS
                if (wait <= 0) break
                val message = talk.nextOrNull(wait.milliseconds)
                if (message == null) {
                    if (!answered && !sure) return false
                    if (parts.clock() - lastData > SILENCE_MS) throw TalkEnd.Silent()
                    break
                }
                if (message.characteristic != NOTIFY) continue
                when (val said = SibionicsProtocol.parseChinese(message.data)) {
                    is ParseResult.ChineseEcho      -> {
                        answered = true
                        speaks(ProtocolMode.CHINESE)
                    }

                    is ParseResult.ChineseData      -> {
                        answered = true
                        speaks(ProtocolMode.CHINESE)
                        lastData = parts.clock()
                        heard()
                        take(worker, said.entries.map { Minute(it.index, it.eventTimeMs(parts.clock()), it.rawMmol, it.temperatureC, it.isLive) })
                    }

                    is ParseResult.V120AuthRequired -> return false
                    is ParseResult.ChecksumError    -> error(SensorErrorKind.DAMAGED, "checksum")
                    else                            -> Unit
                }
            }
        }
    }

    /** The protocol of all later ones: encrypted, with a login, and the sensor sends by itself. */
    private suspend fun newer(talk: Talk, worker: Worker, variant: Variant) {
        logIn(talk, variant)
        talk.send(WRITE, SibionicsProtocol.buildActivationPacket(seconds()))
        var streaming = false
        while (true) {
            val message = talk.next(if (streaming) SILENCE_MS.milliseconds else ANSWER_TIME)
            if (message.characteristic != NOTIFY) continue
            when (val said = SibionicsProtocol.parseV120(message.data)) {
                is ParseResult.Handshake     -> when (said.response) {
                    ResponseType.TIME_SYNC_NEEDED -> talk.send(WRITE, SibionicsProtocol.buildTimeSyncPacket(seconds()))
                    ResponseType.DATA_REQUESTED   -> if (!streaming) {
                        // No answer twice: it may count anew and not know this minute. Its first one shows that
                        val from = if (unanswered >= 2) 1 else worker.next
                        talk.send(WRITE, SibionicsProtocol.buildDataRequestPacket(from))
                        unanswered++
                    }

                    ResponseType.STREAMING_READY  -> streaming = true
                    ResponseType.AUTH_ACCEPTED    -> Unit
                }

                is ParseResult.V120Data      -> {
                    streaming = true
                    unanswered = 0
                    speaks(ProtocolMode.V120)
                    heard()
                    val now = parts.clock()
                    take(worker, said.entries.map { Minute(it.index, it.eventTimeMs, it.rawMmol, it.temperatureC, live = it.eventTimeMs >= now - LIVE_MS) })
                }

                is ParseResult.ChecksumError -> error(SensorErrorKind.DAMAGED, "checksum")
                else                         -> Unit
            }
        }
    }

    /** The key of the type the user chose comes first. The others only help when the sensor does not answer to it. */
    private suspend fun logIn(talk: Talk, variant: Variant) {
        val mac = SibionicsConstants.macBytes(talk.link.device.value)
        val groups = (listOf(variant) + KEYS).distinctBy { it.registrationKeyHex }
        for (group in groups) {
            val key = SibionicsProtocol.deriveSessionKey(group) ?: continue
            talk.send(WRITE, SibionicsProtocol.buildAuthPacket(mac, key))
            val until = parts.clock() + PROBE_MS
            while (parts.clock() < until) {
                val message = talk.nextOrNull((until - parts.clock()).milliseconds) ?: break
                if (message.characteristic != NOTIFY) continue
                if ((SibionicsProtocol.parseV120(message.data) as? ParseResult.Handshake)?.response != ResponseType.AUTH_ACCEPTED) continue
                if (group != variant) log("it answered to the key of ${group.id}")
                return
            }
        }
        throw TalkEnd.Refused("no answer to the login")
    }

    private fun seconds() = parts.clock() / 1000

    private suspend fun take(worker: Worker, minutes: List<Minute>) {
        if (minutes.isEmpty()) return
        val sorted = minutes.sortedBy { it.index }
        newSession(worker, sorted)
        val now = parts.clock()
        if (sorted.last().timeMs > now + CLOCK_OFF_MS) return trouble(SensorProblem.PHONE_CLOCK)
        val gap = sorted.first().index - worker.next
        if (gap > 1) hole(worker, sorted.first().index, gap)
        else if (sensor?.get(MISSING) != null) change { it.with(MISSING to null) }

        val fresh = mutableListOf<SensorReading>()
        for (minute in sorted) {
            if (minute.index < worker.next) continue
            if (minute.index <= 1) worker.algorithm.reset()
            val mmol = worker.algorithm.process(minute.rawMmol, minute.temperature, minute.index)
            worker.next = minute.index + 1
            if (mmol != null) fresh += SensorReading(minute.timeMs, (mmol * SibionicsConstants.MGDL_PER_MMOLL).toDouble(), null, fromHistory = !minute.live)
        }
        val last = sorted.last()
        startedAt(last.timeMs - last.index * MINUTE_MS)
        temperatureIs(last.temperature.toDouble())
        if (last.live) log("minute ${last.index}, ${fresh.lastOrNull()?.mgdl ?: "no value"}")
        if (last.live) {
            if (fresh.lastOrNull()?.fromHistory == false) trouble(null)
            else if (last.index * MINUTE_MS > WARMUP_MS && fresh.isEmpty()) trouble(SensorProblem.UNSTABLE, "no value")
        }
        // Not stored: the state of the algorithm in the file is still the one before, so these minutes are asked for again
        if (!give(fresh)) throw TalkEnd.Done(NOT_STORED_AGAIN)
        worker.save(now = last.live)
    }

    /** A transmitter that was set back, or was put on a new sensor, counts from 0 again: the start in its times is a later one. */
    private suspend fun newSession(worker: Worker, minutes: List<Minute>) {
        val known = sensor?.startedAtMs?.takeIf { it != 0L } ?: return
        val first = minutes.first()
        if (first.index >= worker.next || first.timeMs - first.index * MINUTE_MS - known < NEW_SESSION_MS) return
        log("it counts anew since minute ${first.index}")
        worker.anew()
        change { it.copy(startedAtMs = 0) }
        if (first.index > 1) throw TalkEnd.Done(AT_ONCE)
    }

    /**
     * The sensor sent later minutes than the ones asked for. That can be a message that got lost, so they are asked for again.
     * The algorithm bears a few missing minutes. After more it has to start again from the first one.
     */
    private suspend fun hole(worker: Worker, index: Int, gap: Int) {
        if (sensor?.get(MISSING) != "${worker.next}") {
            change { it.with(MISSING to "${worker.next}") }
            throw TalkEnd.Done(AT_ONCE)
        }
        log("minutes ${worker.next} to ${index - 1} are missing")
        if (gap <= SMALL_HOLE && worker.next > 1) return
        error(SensorErrorKind.DAMAGED, "no minutes ${worker.next} to ${index - 1}")
        worker.anew()
        throw TalkEnd.Done(HOLE_AGAIN)
    }

    // ---- Chinese GS3 and GS1 Pro: finished values -------------------------------------------------------------------

    private suspend fun chineseGs3(sensor: LinkedSensor, talk: Talk) {
        val identity = (if (talk.has(SERIAL_NUMBER)) SibionicsGs3Identity.macFromSerialNumber(talk.read(SERIAL_NUMBER)) else null) ?: advertisedIdentity
        ?: throw TalkEnd.NotUnderstood("no identity")
        talk.subscribe(NOTIFY, Subscription.NOTIFY)
        val session = SibionicsGs3Session(identity, sensor[LAST]?.toIntOrNull() ?: 0, parts.clock)
        val policy = policy(sensor)
        var pagesAt = parts.clock()

        suspend fun act(actions: List<SibionicsGs3Session.Action>) {
            for (action in actions) when (action) {
                is SibionicsGs3Session.Action.Send   -> talk.send(WRITE, action.wire)
                is SibionicsGs3Session.Action.Note   -> Unit
                is SibionicsGs3Session.Action.Failed -> throw TalkEnd.Refused(session.state.name)
                is SibionicsGs3Session.Action.Page   -> {
                    val now = parts.clock()
                    pagesAt = now
                    heard()
                    val page = action.page
                    val ages = page.records.associate { it.index to it.ageRecords }
                    val values = if (session.isV3) finished(policy, page.records.mapNotNull { it.toV3GsRecord() })
                    else page.records.filter { it.isPlausible }.map { Finished(it.index, it.mgdl.toDouble()) }
                    page.records.minByOrNull { it.ageRecords }?.let { startedAt(now - (it.ageRecords.toLong() + it.index) * MINUTE_MS) }
                    val stored = give(values.map { SensorReading(now - (ages[it.index] ?: 0) * MINUTE_MS, it.mgdl, null, fromHistory = ages[it.index] != 0) }) { keepAnchor(it, policy) }
                    if (!stored) throw TalkEnd.Done(NOT_STORED_AGAIN)
                    session.storePage(page) { true }
                    change { it.with(LAST to "${session.cursor}") }
                    if (values.any { ages[it.index] == 0 }) trouble(null)
                }
            }
        }
        act(session.start())
        while (true) {
            val streaming = session.state == SibionicsGs3Session.State.STREAMING
            val message = talk.nextOrNull(if (streaming) POLL_MS.milliseconds else STEP_TIME)
            when {
                message?.characteristic == NOTIFY           -> act(session.onNotification(message.data))
                message != null                             -> Unit
                parts.clock() - pagesAt > SILENCE_MS        -> throw TalkEnd.Silent()
                streaming                                   -> act(listOfNotNull(session.requestNextPage()))
                else                                        -> act(session.onStepTimeout())
            }
        }
    }

    private suspend fun chineseGs1Pro(sensor: LinkedSensor, talk: Talk) {
        val keys = listOf(Variant.GS1PRO_CN, Variant.EU).mapNotNull { v -> SibionicsV3Protocol.deriveSessionKey(v.registrationKeyHex, v.appId)?.let { v.id to it } }
        val user = sensor[USER] ?: SecureRandom().nextLong().absoluteValue.toString().also { new -> change { it.with(USER to new) } }
        val session = SibionicsGs1ProSession(
            macProtocol6 = SibionicsV3Protocol.macStringToProtocolBytes(talk.link.device.value), sessionKeys = keys, userIdBytes = SibionicsV3Protocol.userIdBytes(user),
            // A new sensor is started with the sensitivity from its box. Without that it is only read
            sensCode = sensor[SHORT_CODE]?.takeIf { sensor[DEFAULT_SENSITIVITY] == null }?.let { SibionicsV3Protocol.sensCodeBytes(it.takeLast(4)) },
            nowSec = { seconds() }, initialCursor = sensor[LAST]?.toIntOrNull() ?: 0
        )
        talk.subscribe(NOTIFY, Subscription.NOTIFY)
        val policy = policy(sensor)
        var pagesAt = parts.clock()

        suspend fun act(actions: List<SibionicsGs1ProSession.Action>) {
            for (action in actions) when (action) {
                is SibionicsGs1ProSession.Action.Send   -> talk.send(WRITE, action.wire)
                is SibionicsGs1ProSession.Action.Failed -> throw TalkEnd.Refused(action.reason.substringBefore('(').trim())
                is SibionicsGs1ProSession.Action.Page   -> {
                    pagesAt = parts.clock()
                    heard()
                    val start = session.activationAnchorSec * 1000
                    if (start == 0L) {
                        trouble(SensorProblem.NOT_STARTED)
                        continue
                    }
                    startedAt(start)
                    val live = action.records.filter { it.reindex == 0 }.map { it.index }.toSet()
                    val values = finished(policy, action.records)
                    val stored = give(values.map { SensorReading(start + it.index * MINUTE_MS, it.mgdl, null, fromHistory = it.index !in live) }) { keepAnchor(it, policy) }
                    if (!stored) throw TalkEnd.Done(NOT_STORED_AGAIN)
                    change { it.with(LAST to "${policy.watermark}") }
                    if (values.any { it.index in live }) trouble(null)
                }

                else                                    -> Unit
            }
        }
        act(session.start())
        while (true) {
            val streaming = session.currentState == SibionicsGs1ProSession.State.STREAMING
            val message = talk.nextOrNull(if (streaming) POLL_MS.milliseconds else STEP_TIME)
            when {
                message?.characteristic == NOTIFY    -> act(session.onNotification(message.data))
                message != null                      -> Unit
                parts.clock() - pagesAt > SILENCE_MS -> throw TalkEnd.Silent()
                streaming                            -> act(session.requestNextPage())
                else                                 -> act(session.onStepTimeout())
            }
        }
    }

    private class Finished(val index: Int, val mgdl: Double)

    /** The sensor shows a value every fifth minute. The difference to its inner value is kept for the minutes between. */
    private fun policy(sensor: LinkedSensor): SibionicsGs1ProStoragePolicy {
        val anchor = sensor[ANCHOR]?.split(' ')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }
        return SibionicsGs1ProStoragePolicy(sensor[LAST]?.toIntOrNull() ?: 0, if (anchor == null) emptyMap() else mapOf(anchor[0] to anchor[1]))
    }

    private fun finished(policy: SibionicsGs1ProStoragePolicy, records: List<SibionicsV3Protocol.Message.GsRecord>): List<Finished> {
        val now = policy.evaluate(records)
        val all = now.decisions + now.revisions
        policy.commitStored(all)
        return all.mapNotNull { v -> v.autoMgdl?.let { Finished(v.index, it.toDouble()) } }
    }

    private fun keepAnchor(sensor: LinkedSensor, policy: SibionicsGs1ProStoragePolicy): LinkedSensor =
        policy.persistableAnchor()?.let { (index, delta) -> sensor.with(ANCHOR to "$index $delta") } ?: sensor

    companion object {

        private val SERVICE = BleUuid.of("0000ff30-0000-1000-8000-00805f9b34fb")
        internal val NOTIFY = CharacteristicId(SERVICE, BleUuid.of("0000ff31-0000-1000-8000-00805f9b34fb"))
        internal val WRITE = CharacteristicId(SERVICE, BleUuid.of("0000ff32-0000-1000-8000-00805f9b34fb"))
        internal val SERIAL_NUMBER = CharacteristicId(BleUuid.of("${SibionicsGs3Identity.DEVICE_INFORMATION_SERVICE}"), BleUuid.of("${SibionicsGs3Identity.SERIAL_NUMBER_STRING}"))
        private val IDENTITY_DATA = BleUuid.of("${SibionicsGs3Identity.SERVICE_DATA_UUID}")

        private const val VARIANT = "variant"
        private const val SHORT_CODE = "shortCode"
        private const val PROBE = "probe"
        private const val NAME = "name"
        private const val TRANSMITTER = "transmitter"
        private const val DEFAULT_SENSITIVITY = "defaultSensitivity"
        private const val MODE = "mode"
        private const val MISSING = "missing"
        private const val LAST = "last"
        private const val ANCHOR = "anchor"
        private const val USER = "user"

        private val KEYS = listOf(Variant.EU, Variant.HEMATONIX, Variant.SIBIONICS2, Variant.GS3)

        private const val MTU = 517
        private const val CLOSE_RSSI = -75
        internal const val WARMUP_MS = HOUR_MS
        private const val PROBE_MS = 5_000L
        private const val POLL_MS = MINUTE_MS
        private const val SILENCE_MS = 3 * MINUTE_MS
        private const val LIVE_MS = 90_000L
        private const val CLOCK_OFF_MS = 5 * MINUTE_MS
        private const val NEW_SESSION_MS = HOUR_MS
        private const val SMALL_HOLE = 30
        private const val SAVE_EVERY = 500
        private val ANSWER_TIME = 15.seconds
        private val STEP_TIME = 5.seconds
        private val AT_ONCE = 1.seconds
        private val NOT_STORED_AGAIN = 30.seconds
        private val HOLE_AGAIN = 30.seconds

        private fun variantOf(sensor: LinkedSensor) = Variant.fromId(sensor[VARIANT])

        /** The types a user can choose, by id, with their names. */
        val TYPES: List<Pair<String, String>> = Variant.entries.map { it.id to it.displayLabel }

        /** What the type of a scanned [code] can be, or null when it is no code of these sensors. */
        fun typesOf(code: String): List<String>? = SibionicsCode.isSibionics2(code)?.let { second ->
            Variant.entries.filter { (it == Variant.SIBIONICS2 || !second) && it != Variant.GS3 && it != Variant.GS3_CN }.map { it.id }
        }

        /**
         * @param type one of [TYPES]
         * @param code the square code from the box, or the name that is printed on it
         * @param transmitter the name of the transmitter, when the user wants only this one. Sibionics 2 has it apart from the sensor.
         */
        fun sensor(type: String, code: String, transmitter: String = ""): LinkedSensor? {
            val variant = Variant.entries.firstOrNull { it.id == type } ?: return null
            val read = SibionicsCode.read(code, variant) ?: return null
            val own = mapOf(
                VARIANT to variant.id, SHORT_CODE to read.shortCode, PROBE to read.probeCode, NAME to read.bleName, TRANSMITTER to SibionicsConstants.normalizeBleName(transmitter)
            ).filterValues { it.isNotEmpty() }
            // The Chinese GS3 works out its value itself, with a sensitivity of its own
            val unknown = !read.hasSensitivity() && variant != Variant.GS3_CN
            return LinkedSensor(read.display, variant.displayLabel, WARMUP_MS, variant.lifetimeMs, own = if (unknown) own + (DEFAULT_SENSITIVITY to "yes") else own)
        }
    }
}
