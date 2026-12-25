package app.aaps.plugins.nativecgm.driver.libre3

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.LinkState
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.plugins.nativecgm.driver.LinkDriver
import app.aaps.plugins.nativecgm.driver.LinkDriverParts
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorClock
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.Talk
import app.aaps.plugins.nativecgm.driver.TalkEnd
import java.util.UUID
import kotlin.math.abs
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Libre 3 and 3 Plus by Bluetooth. The protocol is that of Glucy 1.3.4-Alpha (Libre3BleManager), which works with the
 * [Libre3Keys] of the user. The sensor sends a finished value every minute, and all it has measured on request.
 */
class Libre3Driver internal constructor(parts: LinkDriverParts, private val keys: Libre3Keys, private val signingKeys: List<ByteArray>) : LinkDriver(SensorFamily.LIBRE_3, parts) {

    constructor(parts: LinkDriverParts, keys: Libre3Keys) : this(parts, keys, Libre3SensorCertificate.PATCH_SIGNING_KEYS)

    /** Each identity gets its turn, as the sensor does not say which one it takes. */
    override val refusedLogins: Int get() = maxOf(super.refusedLogins, keys.identities.size * 2)

    private var turn = 0

    override fun filter(sensor: LinkedSensor) = ScanFilter()

    /** It advertises its address as its name. */
    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean =
        sensor.address?.let { it.equals(found.device.value, ignoreCase = true) || it.replace(":", "").equals(found.name, ignoreCase = true) } == true

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        val session = login(sensor, talk)
        heard()
        Libre3Gatt.DATA_NOTIFY_ORDER.forEach { talk.subscribe(data(it)) }
        Stream(talk, session).listen()
    }

    // ---- The login --------------------------------------------------------------------------------------------------

    private suspend fun login(sensor: LinkedSensor, talk: Talk): Libre3DataPlaneSession {
        val identities = keys.identities
        val pin = Libre3Bytes.parseHex(sensor[PIN]) ?: throw TalkEnd.Refused("no PIN")
        val known = Libre3Bytes.parseHex(sensor[AUTH])
        val identity = if (known != null || identities.isEmpty()) null else identities.firstOrNull { it.label == sensor[IDENTITY] && turn == 0 } ?: identities[turn % identities.size]
        if (known == null && identity == null) throw TalkEnd.Refused("no identity")
        val handshake = Libre3Handshake(if (known != null) Libre3Handshake.Mode.CACHED else Libre3Handshake.Mode.FULL, pin, identity, known, signingKeys = signingKeys)
        Libre3Gatt.SECURITY_NOTIFY_ORDER.forEach { talk.subscribe(security(it)) }
        /** The last message was sent whole, so a link that ends now is an answer to it. */
        var sent = false
        try {
            var actions = handshake.start()
            while (true) {
                sent = false
                for (action in actions) when (action) {
                    is Libre3Handshake.Action.WriteCommand  -> talk.send(security(Libre3Gatt.SEC_COMMAND_RESPONSE), byteArrayOf(action.command.toByte()))
                    is Libre3Handshake.Action.WriteMessage  -> Libre3Framing.fragmentForWrite(action.message).forEach { talk.send(security(action.characteristic), it) }
                    is Libre3Handshake.Action.Authenticated -> {
                        turn = 0
                        change { it.with(AUTH to Libre3Bytes.hex(action.kAuth), IDENTITY to (identity?.label ?: it[IDENTITY])) }
                        return Libre3DataPlaneSession(action.session.kEnc, action.session.ivEnc)
                    }

                    is Libre3Handshake.Action.Failed        -> notTaken(handshake, action)
                }
                sent = true
                val message = talk.next(ANSWER)
                actions = when (message.characteristic) {
                    security(Libre3Gatt.SEC_COMMAND_RESPONSE) -> handshake.onCommandResponse(message.data)
                    security(Libre3Gatt.SEC_CERT_DATA)        -> handshake.onCertData(message.data)
                    security(Libre3Gatt.SEC_CHALLENGE_DATA)   -> handshake.onChallengeData(message.data)
                    else                                      -> emptyList()
                }
            }
        } catch (end: TalkEnd.Lost) {
            log("link lost in ${handshake.stage}")
            when {
                // Another login was made meanwhile: the next one starts from the beginning
                !handshake.isFull                                                                                          -> change { it.with(AUTH to null) }

                handshake.stage == Libre3Handshake.Stage.AWAIT_CERT_ACCEPTED && sent && droppedBySensor(end, talk)  -> {
                    turn++
                    throw TalkEnd.Refused("identity")
                }
                // It says so also when the PIN of the scan is not the right one any more
                handshake.stage == Libre3Handshake.Stage.AWAIT_PHASE6_READY                                                -> throw TalkEnd.Refused("challenge")
            }
            throw end
        }
    }

    private suspend fun notTaken(handshake: Libre3Handshake, failed: Libre3Handshake.Action.Failed): Nothing {
        log("login: ${failed.kind}: ${failed.reason}")
        when (failed.kind) {
            Libre3Handshake.FailureKind.CONFIGURATION      -> throw TalkEnd.Refused("configuration")
            Libre3Handshake.FailureKind.SENSOR_CERTIFICATE -> throw TalkEnd.NotUnderstood("certificate of the sensor")
            Libre3Handshake.FailureKind.PROTOCOL           -> throw TalkEnd.NotUnderstood("login")
            Libre3Handshake.FailureKind.AUTHORIZATION      -> {
                if (!handshake.isFull) {
                    change { it.with(AUTH to null) }
                    throw TalkEnd.Lost(null)
                }
                turn++
                throw TalkEnd.Refused("authorization")
            }
        }
    }

    private fun droppedBySensor(end: TalkEnd.Lost, talk: Talk): Boolean =
        (end.failure ?: (talk.link.state.value as? LinkState.Lost)?.failure)?.platformStatus == ENDED_BY_PEER

    // ---- The values -------------------------------------------------------------------------------------------------

    /** What comes on one link after the login. */
    private inner class Stream(private val talk: Talk, private val session: Libre3DataPlaneSession) {

        private val glucose = Libre3Framing.GlucoseAssembler()
        private var clock: SensorClock? = null

        /** What is asked for now, and what is still to ask for. The answers do not say what they belong to. */
        private var asked = false
        private val toAsk = ArrayDeque<ByteArray>()

        /** The gap was asked for on this link: null not yet, false in vain. */
        private var filled: Boolean? = null
        private val minutes = sortedMapOf<Int, Int>()
        private val fives = sortedMapOf<Int, Int>()

        suspend fun listen() {
            while (true) {
                val message = talk.nextOrNull(if (asked) ANSWER else SILENCE)
                if (message == null) {
                    if (!asked) throw TalkEnd.Silent()
                    // It goes on with the live values, and the gap is asked for again on the next link
                    log("the history stopped")
                    asked = false
                    toAsk.clear()
                    filled = false
                    giveHistory(whole = false)
                    continue
                }
                val channel = Libre3Channel.entries.firstOrNull { data(it.uuid) == message.characteristic } ?: continue
                val frame = (if (channel == Libre3Channel.GLUCOSE_DATA) glucose.feed(message.data) else message.data) ?: continue
                val plain = session.decrypt(channel, frame)?.plaintext
                if (plain == null) {
                    error(SensorErrorKind.DAMAGED, channel.name)
                    glucose.reset()
                    continue
                }
                when (channel) {
                    Libre3Channel.GLUCOSE_DATA  -> Libre3RealtimeReading.parse(plain)?.let { live(it) }
                    Libre3Channel.PATCH_STATUS  -> Libre3PatchStatus.parse(plain)?.let { status(it) }
                    Libre3Channel.CLINICAL_DATA -> Libre3ClinicalRecord.parse(plain)?.let { r -> mgdl(r.currentWord)?.let { minutes[r.lifeCount] = it } }
                    Libre3Channel.HISTORIC_DATA -> Libre3HistoricalPage.parse(plain)?.let { page ->
                        page.words.forEachIndexed { i, word -> mgdl(word)?.let { fives[page.startLifeCount + i * Libre3HistoricalPage.INTERVAL_MINUTES] = it } }
                    }

                    Libre3Channel.PATCH_CONTROL -> answered()
                    Libre3Channel.EVENT_LOG,
                    Libre3Channel.FACTORY_DATA  -> Unit
                }
            }
        }

        private suspend fun live(reading: Libre3RealtimeReading) {
            heard()
            val minute = reading.lifeCount
            val clock = tick(minute)
            this.clock = clock
            // Minute 0 is sent when it ends, a minute after the start
            startedAt(clock.originMs - SensorClock.MINUTE_MS)
            val value = mgdl(reading.currentWord)
            val warm = minute >= (sensor?.warmupMs ?: 0) / SensorClock.MINUTE_MS
            log("minute $minute: ${value ?: "no value, code ${reading.currentWord.toString(16)}"}")
            if (warm) trouble(if (value == null) SensorProblem.UNSTABLE else null, "code ${reading.currentWord.toString(16)}")
            val last = sensor?.get(LAST)?.toIntOrNull() ?: 0
            val gap = minute - last > LARGEST_STEP && warm
            if (!gap) filled = true
            val readings = if (value == null || !warm) emptyList() else listOf(SensorReading(clock.timeOf(minute), value.toDouble(), reading.rateMgdlPerMinute.toDouble().takeIf { it.isFinite() }, fromHistory = false))
            // While there is a gap its beginning is kept, so a new link asks for it again
            if (give(readings) { if (filled == true) it.with(LAST to "$minute") else it } && gap && filled == null) fill(last, minute)
        }

        private suspend fun fill(last: Int, current: Int) {
            filled = false
            toAsk += Libre3ControlCommand.clinicalFrom(maxOf(last, current - LAST_MINUTES, 1))
            toAsk += Libre3ControlCommand.historicalFrom(maxOf(last, current - LAST_FIVES, 5) / 5 * 5)
            askNext()
        }

        private suspend fun askNext() {
            val command = toAsk.removeFirstOrNull()
            asked = command != null
            if (command != null) talk.send(data(Libre3Gatt.PATCH_CONTROL), session.encryptControl(command))
        }

        /** All of one request has come. */
        private suspend fun answered() {
            if (!asked) return
            askNext()
            if (!asked) giveHistory(whole = true)
        }

        /** The minutes are the values that would have come live. The smoothed ones of five minutes only fill what they leave open. */
        private suspend fun giveHistory(whole: Boolean) {
            val clock = clock ?: return
            val all = minutes + fives.filterKeys { five -> minutes.keys.none { abs(it - five) < Libre3HistoricalPage.INTERVAL_MINUTES } }
            log("history: ${minutes.size} minutes, ${fives.size} of five minutes")
            minutes.clear()
            fives.clear()
            val readings = all.map { (minute, mgdl) -> SensorReading(clock.timeOf(minute), mgdl.toDouble(), null, fromHistory = true) }
            if (give(readings) && whole) filled = true
        }

        private suspend fun status(status: Libre3PatchStatus) {
            heard()
            log("state ${status.patchState}, error ${status.errorData}, minute ${status.currentLifeCount}, last end ${status.stackDisconnectReason}/${status.appDisconnectReason}")
            if (status.isTerminated) over(failed = parts.clock() < (sensor?.endsAtMs ?: 0) - ALMOST_OVER_MS, "state ${status.patchState}, error ${status.errorData}")
            else if (status.attention == Libre3PatchStatus.Attention.INSERTION_FAILED || status.attention == Libre3PatchStatus.Attention.CHECK_SENSOR)
                trouble(SensorProblem.UNSTABLE, "state ${status.patchState}, error ${status.errorData}")
            if (sensor?.let { it.ended || it.failed } == true) throw TalkEnd.Done(1.minutes)
        }
    }

    /**
     * The upper bits say that the sensor doubts its value. Without them a value under the 39 of the maker's app is a real
     * low, and AAPS has to know it.
     */
    private fun mgdl(word: Int): Int? = word.takeIf { it and 0xE000 == 0 && it >= LEAST && it <= Libre3Glucose.MAX_DISPLAY_MGDL }

    private suspend fun tick(minute: Int): SensorClock {
        val now = parts.clock()
        val origin = sensor?.get(ORIGIN)?.toLongOrNull()
        val at = sensor?.get(ORIGIN_AT)?.toIntOrNull()
        val clock = if (origin == null || at == null) SensorClock.first(minute, now) else SensorClock(origin, at).heard(minute, now)
        change { it.with(ORIGIN to "${clock.originMs}", ORIGIN_AT to "${clock.atMinute}") }
        return clock
    }

    companion object {

        internal const val PIN = "pin"
        private const val AUTH = "auth"
        private const val IDENTITY = "identity"
        private const val LAST = "last"
        private const val ORIGIN = "origin"
        private const val ORIGIN_AT = "originAt"

        internal fun data(uuid: UUID) = CharacteristicId(BleUuid.of(Libre3Gatt.DATA_SERVICE.toString()), BleUuid.of(uuid.toString()))
        internal fun security(uuid: UUID) = CharacteristicId(BleUuid.of(Libre3Gatt.SECURITY_SERVICE.toString()), BleUuid.of(uuid.toString()))

        /** Android's number for a link that the other side has ended. */
        private const val ENDED_BY_PEER = 19
        private const val LARGEST_STEP = 5
        private const val LAST_MINUTES = 6 * 60
        private const val LAST_FIVES = 24 * 60
        private const val ALMOST_OVER_MS = HOUR_MS
        private val ANSWER = 30.seconds
        private val SILENCE = 5.minutes
    }
}
