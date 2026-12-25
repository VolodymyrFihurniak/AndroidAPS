package app.aaps.plugins.nativecgm.driver.ican

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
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
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Sinocare iCan (i3, i6, i7 and the sensors sold as H3, H6, t3 and t6) by Bluetooth, with the code from its box.
 *
 * The sensor works out its value itself, every one or three minutes. The protocol is that of Glucy 1.3.4-Alpha
 * (ICanHealthBleManager). A new sensor gets its factory calibration from the server of the maker, through the maker's app.
 * So it must be started there; one that has no calibration gives no values here.
 */
class ICanDriver(parts: LinkDriverParts) : LinkDriver(SensorFamily.SINOCARE_ICAN, parts) {

    /** Devices with a name that fits, and another serial number. */
    private val others = mutableSetOf<String>()

    override fun filter(sensor: LinkedSensor) = ScanFilter()

    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean =
        found.device.value !in others && ICanHealthConstants.isICanHealthDevice(found.name) &&
            !ICanHealthConstants.advertisedNameConflictsWithOnboarding(sensor.serial, found.name)

    override suspend fun forgotten() = others.clear()

    /** What is known on one link. */
    private class Session(val code: String, val serial: String, val software: String, val profile: ICanHealthProfile, val challenge: ByteArray) {

        val newKeys = ICanHealthConstants.usesNewBundledCrypto(serial, software)
        val glucoseKey = ICanHealthConstants.resolveBundledGlucoseKey(serial, software).toByteArray(Charsets.US_ASCII)
    }

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        if (!talk.has(MEASUREMENT) || !talk.has(SERIAL)) {
            others += talk.link.device.value
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("no CGM service")
        }
        val mtu = talk.link.requestMtu(MTU)
        val serial = ICanHealthParser.parseRawDeviceSerial(talk.read(SERIAL))
        if (!ICanHealthConstants.matchesOnboardingIdentity(sensor.serial, serial)) {
            others += talk.link.device.value
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("another serial number")
        }
        val software = if (talk.has(SOFTWARE)) talk.read(SOFTWARE).text() else ""
        val model = if (talk.has(MODEL)) talk.read(MODEL).text() else ""
        val profile = ICanHealthProfileResolver.resolve(model, serial, software)
        change { it.copy(warmupMs = profile.warmupMinutes * MINUTE_MS, lifeMs = profile.ratedLifetimeDays * DAY_MS) }
        if (!talk.has(COMMAND)) throw TalkEnd.NotUnderstood("no login, $model")
        talk.subscribe(COMMAND, Subscription.INDICATE)
        val session = Session(sensor.serial, serial, software, profile, logIn(sensor, serial, software, talk))
        heard()
        talk.command(ICanHealthConstants.CMD_REQUEST_SENSOR_INFO)
        val calibrated = ICanHealthParser.parseSensorInfoMarker(talk.answer { ICanHealthParser.isSensorInfoResponse(it) }) != NOT_CALIBRATED
        talk.subscribe(MEASUREMENT, Subscription.NOTIFY)
        talk.subscribe(RECORDS, Subscription.INDICATE)
        val status = ICanHealthParser.parseCgmStatus(talk.read(STATUS)) ?: throw TalkEnd.NotUnderstood("status")
        log("state ${status.launcherState}, minute ${status.sequenceNumber}, calibrated $calibrated")
        when {
            status.launcherState == ICanHealthConstants.LAUNCHER_STATE_IDLE  -> notStarted("state 0")
            status.launcherState == ICanHealthConstants.LAUNCHER_STATE_ENDED -> {
                over(failed = false, "state 40")
                return
            }

            !calibrated                                                      -> notStarted("no factory calibration")
        }
        val clock = tick(status.sequenceNumber)
        startedAt(clock.originMs)
        readings(talk, session, status.sequenceNumber, modern = mtu >= NEW_COMMANDS_MTU)
    }

    /** Without the maker's app this sensor has no calibration, and the values it might give are wrong. */
    private fun notStarted(code: String): Nothing {
        trouble(SensorProblem.NOT_STARTED, code)
        throw TalkEnd.Done(NOT_STARTED_AGAIN)
    }

    /** The user id the sensor was started with is needed. When it is another one, the sensor says it, encrypted. */
    private suspend fun logIn(sensor: LinkedSensor, serial: String, software: String, talk: Talk): ByteArray {
        val key = ICanHealthConstants.resolveBundledAuthKey(serial, software).toByteArray(Charsets.US_ASCII)
        var user = sensor[USER] ?: sensor.serial
        repeat(2) {
            talk.command(ICanHealthConstants.CMD_REQUEST_CHALLENGE)
            val challenge = checkNotNull(ICanHealthParser.extractChallenge(talk.answer { ICanHealthParser.isChallengeResponse(it) }))
            val token = ICanHealthParser.deriveAuthToken(challenge, user, key)?.let { ICanHealthParser.buildAuthTokenPacket(it) } ?: throw TalkEnd.Refused("no key")
            talk.command(token)
            val answer = talk.answer { ICanHealthParser.parseAuthResult(it) != null }
            if (ICanHealthParser.isAuthSuccess(answer)) {
                if (user != sensor.serial) change { it.with(USER to user) }
                return challenge
            }
            user = ICanHealthParser.recoverUserIdFromAuthReject(answer, challenge, key) ?: throw TalkEnd.Refused("login ${ICanHealthParser.parseAuthResult(answer)}")
        }
        throw TalkEnd.Refused("login, user")
    }

    /** Values as they come, and once what was missed before this link. */
    private suspend fun readings(talk: Talk, session: Session, current: Int, modern: Boolean) {
        val step = session.profile.readingIntervalMinutes
        val last = sensor?.get(LAST)?.toIntOrNull()
        val from = maxOf(last?.plus(step) ?: 0, session.profile.warmupMinutes, current - HISTORY_MINUTES)
        val missed = sortedMapOf<Int, Double>()
        var newCommands = modern
        var asking = talk.has(RECORDS) && from + step <= current
        if (asking) talk.send(RECORDS, ICanHealthConstants.buildRacpReportFromGlucose(from, newCommands), WriteType.WITH_RESPONSE)
        var liveAt = parts.clock()
        while (true) {
            val next = talk.nextOrNull(if (asking) HISTORY_IDLE else SILENCE)
            if (next == null) {
                if (!asking || parts.clock() - liveAt > SILENCE.inWholeMilliseconds) throw TalkEnd.Silent()
                asking = false
                history(missed)
                continue
            }
            when (next.characteristic) {
                RECORDS     -> {
                    val result = ICanHealthParser.parseRacpResultCode(next.data) ?: continue
                    val refused = result == ICanHealthConstants.RACP_RESULT_NOT_SUPPORTED || result == ICanHealthConstants.RACP_RESULT_FAILED
                    if (asking && refused && newCommands && missed.isEmpty()) {
                        // Older firmware knows only the older command
                        newCommands = false
                        talk.send(RECORDS, ICanHealthConstants.buildRacpReportFromGlucose(from, false), WriteType.WITH_RESPONSE)
                        continue
                    }
                    asking = false
                    history(missed)
                }

                MEASUREMENT -> {
                    val live = message(next.data, session, asking, missed) ?: continue
                    liveAt = parts.clock()
                    live(live, step)
                }
            }
        }
    }

    /** A live value, or null when it was something of the history, which goes to [missed]. */
    private fun message(data: ByteArray, session: Session, asking: Boolean, missed: MutableMap<Int, Double>): Pair<Int, Double>? {
        val warmup = session.profile.warmupMinutes
        if (ICanHealthParser.isSNNotification(data)) {
            ICanHealthParser.parseSnHistoryBatch(data, session.challenge, session.code, session.serial, session.software, session.profile.readingIntervalMinutes)
                ?.records?.forEach { r -> r.glucoseMgdl?.let { missed[r.sequenceNumber] = it.toDouble() } }
            return null
        }
        if (data.size == ICanHealthConstants.AES_BLOCK_SIZE) {
            if (asking) ICanHealthParser.parseEncryptedHistoryRecord(data, session.challenge, false, session.code, session.serial, session.software, warmup)
                ?.let { r -> r.glucoseMgdl?.let { missed[r.sequenceNumber] = it.toDouble() } }
            return null
        }
        val reading = ICanHealthParser.parseGlucoseNotification(data, session.glucoseKey, session.challenge, session.code, session.newKeys, warmup)
        if (reading == null) {
            error(SensorErrorKind.DAMAGED, "${data.size} bytes")
            return null
        }
        // During the transfer old values come in the same form as the live one
        if (asking && reading.sequenceNumber < expected() - session.profile.readingIntervalMinutes) {
            missed[reading.sequenceNumber] = reading.glucoseMgdl.toDouble()
            return null
        }
        return reading.sequenceNumber to reading.glucoseMgdl.toDouble()
    }

    private suspend fun live(value: Pair<Int, Double>, step: Int) {
        val (minute, mgdl) = value
        heard()
        val last = sensor?.get(LAST)?.toIntOrNull()
        if (last != null && minute <= last) return
        val clock = tick(minute)
        startedAt(clock.originMs)
        log("minute $minute, $mgdl")
        trouble(null)
        give(listOf(SensorReading(clock.timeOf(minute), mgdl, null, fromHistory = false))) { it.with(LAST to "$minute") }
        if (last != null && minute - last > step) log("${(minute - last) / step - 1} values were missed")
    }

    private suspend fun history(missed: MutableMap<Int, Double>) {
        if (missed.isEmpty()) return
        val clock = clock() ?: return
        val last = missed.keys.max()
        give(missed.map { (minute, mgdl) -> SensorReading(clock.timeOf(minute), mgdl, null, fromHistory = true) }) { s ->
            s.with(LAST to "${maxOf(last, s[LAST]?.toIntOrNull() ?: 0)}")
        }
        missed.clear()
    }

    // ---- The minute counter of the sensor ---------------------------------------------------------------------------

    private fun clock(): SensorClock? {
        val origin = sensor?.get(ORIGIN)?.toLongOrNull() ?: return null
        return SensorClock(origin, sensor?.get(ORIGIN_AT)?.toIntOrNull() ?: return null)
    }

    private fun expected(): Int = clock()?.let { ((parts.clock() - it.originMs) / MINUTE_MS).toInt() } ?: 0

    private suspend fun tick(minute: Int): SensorClock {
        val now = parts.clock()
        val clock = clock()?.heard(minute, now) ?: SensorClock.first(minute, now)
        change { it.with(ORIGIN to "${clock.originMs}", ORIGIN_AT to "${clock.atMinute}") }
        return clock
    }

    private suspend fun Talk.command(data: ByteArray) = send(COMMAND, data)

    private suspend fun Talk.answer(fits: (ByteArray) -> Boolean): ByteArray {
        while (true) {
            val next = next(ANSWER_TIME)
            if (next.characteristic == COMMAND && fits(next.data)) return next.data
        }
    }

    private fun ByteArray.text(): String = String(this, Charsets.US_ASCII).trim { it <= ' ' }

    companion object {

        private fun id(service: UUID, characteristic: UUID) = CharacteristicId(BleUuid.of("$service"), BleUuid.of("$characteristic"))
        internal val MEASUREMENT = id(ICanHealthConstants.CGM_SERVICE, ICanHealthConstants.CGM_MEASUREMENT)
        internal val STATUS = id(ICanHealthConstants.CGM_SERVICE, ICanHealthConstants.CGM_STATUS)
        internal val RECORDS = id(ICanHealthConstants.CGM_SERVICE, ICanHealthConstants.RACP)
        internal val COMMAND = id(ICanHealthConstants.CGM_SERVICE, ICanHealthConstants.CGM_SPECIFIC_OPS)
        internal val SERIAL = id(ICanHealthConstants.DEVICE_INFO_SERVICE, ICanHealthConstants.SERIAL_NUMBER)
        internal val SOFTWARE = id(ICanHealthConstants.DEVICE_INFO_SERVICE, ICanHealthConstants.SOFTWARE_REVISION)
        internal val MODEL = id(ICanHealthConstants.DEVICE_INFO_SERVICE, ICanHealthConstants.MODEL_NUMBER)

        private const val USER = "user"
        private const val LAST = "last"
        private const val ORIGIN = "origin"
        private const val ORIGIN_AT = "originAt"

        private const val MTU = 517
        private const val NEW_COMMANDS_MTU = 247
        private const val NOT_CALIBRATED = 0xFFFF
        private const val HISTORY_MINUTES = 24 * 60
        private val ANSWER_TIME = 10.seconds
        private val HISTORY_IDLE = 10.seconds
        private val SILENCE = 210_000.milliseconds
        private val NOT_STARTED_AGAIN = 60.seconds

        /** [code] is the serial number on the box or its square code, 8 to 13 letters and digits of it count. */
        fun sensor(code: String): LinkedSensor? {
            val serial = ICanHealthConstants.normalizeOnboardingDeviceSn(code)
            if (serial.length !in 8..13 || serial.none { it in '0'..'9' }) return null
            return LinkedSensor(serial = serial, model = "Sinocare iCan", warmupMs = 2 * HOUR_MS, lifeMs = 15 * DAY_MS)
        }
    }
}
