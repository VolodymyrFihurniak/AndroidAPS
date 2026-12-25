package app.aaps.plugins.nativecgm.driver.aidex

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.BondState
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.Incoming
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.core.interfaces.pump.ble.WriteType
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * AiDEX X, LinX and the same sensor under other names (Vista, Lumi, Smart, RXC) by Bluetooth, with the serial number
 * from the box.
 *
 * The sensor works out its value itself, each minute. The protocol is that of Glucy 1.3.4-Alpha (AiDexBleManager).
 * The keys of these sensors follow from the serial number. Those of the F-series come from a server of the maker, so a
 * sensor of the F-series refuses the pairing here. A new sensor is started when it is connected.
 */
class AiDexDriver(parts: LinkDriverParts) : LinkDriver(SensorFamily.AIDEX, parts) {

    override val takesCalibration: Boolean get() = true

    override fun filter(sensor: LinkedSensor) = ScanFilter()

    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean = found.name.orEmpty().contains(sensor.serial, ignoreCase = true)

    /** The keys of one link, and what waits for an answer. */
    private class Session(val talk: Talk, val keys: AiDexKeyExchange) {

        val commands = AiDexCommandBuilder(keys)

        /** The newest minute the sensor has said. */
        var minute = 0
    }

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        if (!talk.has(COMMANDS) || !talk.has(VALUES)) {
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("no AiDEX service")
        }
        talk.link.requestMtu(MTU)
        // The sensor asks for an MTU of its own a moment later, and loses what is written meanwhile
        delay(MTU_SETTLES)
        talk.subscribe(VALUES, Subscription.NOTIFY)
        talk.subscribe(COMMANDS, Subscription.NOTIFY)
        val session = Session(talk, AiDexKeyExchange(sensor.serial))
        val known = sensor[KEY]?.let { key -> ByteArray(key.length / 2) { key.substring(2 * it, 2 * it + 2).toInt(16).toByte() } }
        if (known != null) session.keys.onPairKeyReceived(known) else session.keys.onPairKeyReceived(pair(session))
        if (!openSession(session)) {
            // A key that worked before may be gone: the sensor was set back, or another phone was paired with it
            val times = (sensor[KEY_FAILED]?.toIntOrNull() ?: 0) + 1
            change { if (known != null && times >= KEY_TRIES) it.with(KEY to null, KEY_FAILED to null) else it.with(KEY_FAILED to "$times") }
            throw TalkEnd.Refused(if (known != null) "saved key" else "new key")
        }
        if (bonded(talk)) session.keys.getPostBondConfig()?.let { talk.send(PAIRING, it, WriteType.WITH_RESPONSE) }
        if (known == null) {
            // What was subscribed before the phone and the sensor were bonded does not count any more
            delay(SETTLE)
            talk.subscribe(VALUES, Subscription.NOTIFY)
            talk.subscribe(COMMANDS, Subscription.NOTIFY)
        }
        about(session)
        started(session)
        ask(session, AiDexOpcodes.SET_DYNAMIC_ADV_MODE, session.commands.setDynamicAdvMode(1))
        ask(session, AiDexOpcodes.SET_AUTO_UPDATE_STATUS, session.commands.setAutoUpdateStatus(true))
        history(session)
        while (true) {
            val message = talk.nextOrNull(SILENCE) ?: throw TalkEnd.Silent()
            if (message.characteristic == VALUES) live(session, message)
            calibrate(session)
        }
    }

    private suspend fun bonded(talk: Talk): Boolean = parts.central.bonding?.bondState(talk.link.device)?.first()?.let { it == BondState.BONDED } ?: true

    /** The sensor gives its key once it is bonded, and takes no other phone after that. */
    private suspend fun pair(session: Session): ByteArray {
        val talk = session.talk
        // Turning this one on makes Android bond with the sensor. It needs no PIN
        if (!talk.has(PAIRING)) throw TalkEnd.NotUnderstood("no pairing")
        talk.link.subscribe(PAIRING, Subscription.NOTIFY, BOND_TIME).let { if (it !is BleResult.Ok) throw TalkEnd.Refused("bond") }
        talk.send(PAIRING, session.keys.getChallenge(), WriteType.WITH_RESPONSE)
        while (true) {
            val next = talk.nextOrNull(BOND_TIME) ?: throw TalkEnd.Refused("no key")
            if (next.characteristic != PAIRING) continue
            if (next.data.size >= KEY_SIZE) return next.data.copyOf(KEY_SIZE)
            throw TalkEnd.Refused("pairing refused")
        }
    }

    private suspend fun openSession(session: Session): Boolean {
        var bond = session.talk.read(COMMANDS)
        if (bond.size < BOND_SIZE) {
            delay(SETTLE)
            bond = session.talk.read(COMMANDS)
        }
        return bond.size >= BOND_SIZE && session.keys.decryptBond(bond)
    }

    /** Sends [command] and waits for its answer, without the first byte. Values that come meanwhile are taken. */
    private suspend fun ask(session: Session, opcode: Int, command: ByteArray?): ByteArray? {
        session.talk.send(COMMANDS, command ?: return null)
        val until = parts.clock() + ANSWER_TIME.inWholeMilliseconds
        while (parts.clock() < until) {
            val message = session.talk.nextOrNull((until - parts.clock()).milliseconds) ?: break
            if (message.characteristic == VALUES) live(session, message)
            if (message.characteristic != COMMANDS) continue
            val plain = session.keys.decrypt(message.data) ?: continue
            if (plain.size < 2 || plain[0].toInt() and 0xFF != opcode) continue
            return if (Crc16CcittFalse.validateResponse(plain)) plain.copyOfRange(1, plain.size - 2) else plain.copyOfRange(1, plain.size)
        }
        log("no answer to $opcode")
        return null
    }

    private suspend fun about(session: Session) {
        val answer = ask(session, AiDexOpcodes.GET_STARTUP_DEVICE_INFO, session.commands.getStartupDeviceInfo()) ?: return
        val about = AiDexParser.parseStartupDeviceInfoFrame(byteArrayOf(AiDexOpcodes.GET_STARTUP_DEVICE_INFO.toByte()) + answer) ?: return
        log("${about.modelName}, firmware ${about.firmwareVersion}, ${about.wearDays} days")
        if (about.wearDays in 5..30) change { it.copy(lifeMs = about.wearDays * DAY_MS) }
    }

    /** A new sensor has no start time. It is given one, which starts it. */
    private suspend fun started(session: Session) {
        if (!session.talk.has(START)) return
        val start = AiDexParser.parseLocalStartTimePayload(session.talk.read(START)) ?: return
        if (!start.isAllZeros) return
        val now = Calendar.getInstance().also { it.timeInMillis = parts.clock() }
        val zone = TimeZone.getDefault()
        val summer = if (zone.inDaylightTime(now.time)) zone.dstSavings / QUARTER_HOUR_MS else 0
        val answer = ask(
            session, AiDexOpcodes.SET_NEW_SENSOR,
            session.commands.setNewSensor(
                now[Calendar.YEAR], now[Calendar.MONTH] + 1, now[Calendar.DAY_OF_MONTH], now[Calendar.HOUR_OF_DAY], now[Calendar.MINUTE], now[Calendar.SECOND],
                zone.rawOffset / QUARTER_HOUR_MS, summer
            )
        )
        log("started a new sensor, answer ${answer?.firstOrNull()}")
        change { it.with(LAST to null, ORIGIN to null, ORIGIN_AT to null) }
        startedAt(parts.clock())
    }

    private suspend fun live(session: Session, message: Incoming) {
        if (message.data.size != AiDexOpcodes.DATA_FRAME_LENGTH) return
        val plain = session.keys.decrypt(message.data) ?: return
        val value = AiDexParser.parseDataFrame(plain) ?: return
        if (Crc16CcittFalse.checksum(plain.copyOfRange(0, plain.size - 2)) != value.crc16) return error(SensorErrorKind.DAMAGED, "checksum")
        heard()
        if (sensor?.get(KEY) == null) {
            val key = session.keys.pairKey?.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
            change { it.with(KEY to key, KEY_FAILED to null) }
        }
        val minute = value.timeOffsetMinutes
        if (minute !in 1..LONGEST_MINUTES) return
        session.minute = minute
        val clock = tick(minute)
        startedAt(clock.originMs)
        temperatureIs(value.i2.toDouble())
        log("minute $minute, ${if (value.isValid) "${value.glucoseMgDl}" else "no value"}")
        if (!value.isValid) {
            if (minute * MINUTE_MS > WARMUP_MS) trouble(SensorProblem.UNSTABLE, "no value")
            return
        }
        trouble(null)
        val last = sensor?.get(LAST)?.toIntOrNull()
        give(listOf(SensorReading(clock.timeOf(minute), value.glucoseMgDl.toDouble(), null, fromHistory = false))) {
            // The history comes later in this link: until then what is missing before this minute is still missing
            if (last == null || minute - last <= 1) it.with(LAST to "$minute") else it
        }
    }

    private suspend fun history(session: Session) {
        val range = ask(session, AiDexOpcodes.GET_HISTORY_RANGE, session.commands.getHistoryRange()) ?: return
        if (range.size < 7) return
        val oldest = range.u16(3)
        val newest = range.u16(5)
        if (newest == 0 || newest > LONGEST_MINUTES) return
        session.minute = maxOf(session.minute, newest)
        val clock = tick(newest)
        startedAt(clock.originMs)
        var next = maxOf(oldest, newest - HISTORY_MINUTES, (sensor?.get(LAST)?.toIntOrNull() ?: 0) + 1, 1)
        while (next <= newest) {
            val answer = ask(session, AiDexOpcodes.GET_HISTORIES_RAW, session.commands.getHistoriesRaw(next)) ?: return
            val page = AiDexParser.parseHistoryResponse(answer.copyOfRange(1, answer.size)).filter { it.timeOffsetMinutes in next..newest }
            if (page.isEmpty()) break
            val values = page.filterIndexed { i, it ->
                // The last one of a full page can be a mark of the sensor instead of a value
                val mark = i == page.lastIndex && page.size >= FULL_PAGE && abs(it.glucoseMgDl - page[i - 1].glucoseMgDl) > MARK_DIFFERS
                !it.isSentinel && !mark && it.glucoseMgDl in AiDexOpcodes.MIN_VALID_GLUCOSE..AiDexOpcodes.MAX_VALID_GLUCOSE
            }
            next = page.last().timeOffsetMinutes + 1
            val kept = give(values.map { SensorReading(clock.timeOf(it.timeOffsetMinutes), it.glucoseMgDl.toDouble(), null, fromHistory = true) }) { it.with(LAST to "${next - 1}") }
            if (!kept) return
        }
    }

    private suspend fun calibrate(session: Session) {
        val mgdl = calibration() ?: return
        if (session.minute * MINUTE_MS <= WARMUP_MS) return
        val answer = ask(session, AiDexOpcodes.SET_CALIBRATION, session.commands.setCalibration(session.minute, mgdl.toInt()))?.firstOrNull()?.toInt()
        calibrated(answer == ACCEPTED, "answer ${answer ?: "none"}")
    }

    private fun ByteArray.u16(at: Int): Int = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

    private suspend fun tick(minute: Int): SensorClock {
        val now = parts.clock()
        val origin = sensor?.get(ORIGIN)?.toLongOrNull()
        val at = sensor?.get(ORIGIN_AT)?.toIntOrNull()
        val clock = if (origin == null || at == null) SensorClock.first(minute, now) else SensorClock(origin, at).heard(minute, now)
        change { it.with(ORIGIN to "${clock.originMs}", ORIGIN_AT to "${clock.atMinute}") }
        return clock
    }

    companion object {

        private val SERVICE = BleUuid.of("0000181f-0000-1000-8000-00805f9b34fb")
        private fun id(short: String) = CharacteristicId(SERVICE, BleUuid.of("${UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")}"))
        internal val PAIRING = id("f001")
        internal val COMMANDS = id("f002")
        internal val VALUES = id("f003")
        internal val START = id("2aaa")

        private const val KEY = "key"
        private const val KEY_FAILED = "keyFailed"
        private const val LAST = "last"
        private const val ORIGIN = "origin"
        private const val ORIGIN_AT = "originAt"

        private const val MTU = 517
        private const val KEY_SIZE = 16
        private const val BOND_SIZE = 17
        private const val KEY_TRIES = 3
        private const val ACCEPTED = 1
        private const val WARMUP_MS = HOUR_MS
        private const val QUARTER_HOUR_MS = 15 * 60_000
        private const val LONGEST_MINUTES = 30 * 24 * 60
        private const val HISTORY_MINUTES = 24 * 60
        private const val FULL_PAGE = 120
        private const val MARK_DIFFERS = 20
        private val MTU_SETTLES: Duration = 750.milliseconds
        private val SETTLE: Duration = 400.milliseconds
        private val BOND_TIME = 30.seconds
        private val ANSWER_TIME = 8.seconds
        private val SILENCE = 6.minutes

        /** The serial number in what a sensor nearby advertises, or null when it is none of these. */
        fun nearby(found: Advertisement): String? = found.name?.takeIf { it.any(Char::isLetter) && NAMES.containsMatchIn(it) }?.let { AiDexSerialIdentity.canonicalFromAdvertisement(it) }?.removePrefix("X-")
        private val NAMES = Regex("^\\s*(AIDEX|LINX|LUMI|VISTA|SMART|INDIA|VITATOK|RXC|CGM|[A-Z]\\s*-)", RegexOption.IGNORE_CASE)

        /** Whether [name] is one of the F-series, whose keys only the server of the maker gives. */
        fun needsKeys(name: String): Boolean = Regex("(?:^|\\s)(?:AIDEX\\s+)?F\\s*-\\s*[A-Z0-9]{8,14}(?:$|\\s)", RegexOption.IGNORE_CASE).containsMatchIn(name)

        /** [code] is the serial number from the box, or the name the sensor advertises. */
        fun sensor(code: String): LinkedSensor? {
            if (needsKeys(code)) return null
            val serial = AiDexSerialIdentity.bareSerial(code).uppercase()
            if (serial.length !in 8..14 || !serial.all { it in '0'..'9' || it in 'A'..'Z' } || serial.none { it in '0'..'9' }) return null
            return LinkedSensor(serial = serial, model = "AiDEX X / LinX", warmupMs = WARMUP_MS, lifeMs = 15 * DAY_MS)
        }
    }
}
