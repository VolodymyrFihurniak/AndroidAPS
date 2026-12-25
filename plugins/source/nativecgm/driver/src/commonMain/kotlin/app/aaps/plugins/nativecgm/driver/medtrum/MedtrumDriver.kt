package app.aaps.plugins.nativecgm.driver.medtrum

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.core.interfaces.pump.ble.WriteType
import app.aaps.plugins.nativecgm.driver.LinkDriver
import app.aaps.plugins.nativecgm.driver.LinkDriverParts
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.Talk
import app.aaps.plugins.nativecgm.driver.TalkEnd
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Medtrum TouchCare Nano (EasySense) by Bluetooth, with the serial number that is printed on it.
 *
 * It sends a value every two minutes, worked out by the sensor itself, after the first calibration with a fingerstick.
 * The protocol is that of Glucy 1.3.4-Alpha (MedtrumBleManager), which took it from a recording of a real sensor.
 *
 * @param epochMs 2014-01-01 00:00 in the time zone of the phone, which the sensor counts its seconds from
 */
class MedtrumDriver(parts: LinkDriverParts, private val epochMs: () -> Long) : LinkDriver(SensorFamily.MEDTRUM_NANO, parts) {

    override val takesCalibration: Boolean get() = true

    override fun filter(sensor: LinkedSensor) = ScanFilter(manufacturerId = MedtrumProtocol.MANUFACTURER_ID)

    // The pump of the same make advertises the same name, only the serial number tells them apart.
    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean =
        MedtrumProtocol.parseAdvertisedSerial(found.manufacturerData[MedtrumProtocol.MANUFACTURER_ID]) == number(sensor.serial)

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        val serial = number(sensor.serial) ?: throw TalkEnd.Refused("serial")
        if (!talk.has(DATA) || !talk.has(CONTROL)) {
            // Another device has this address now
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("no CGM service")
        }
        talk.subscribe(DATA, Subscription.NOTIFY)
        talk.subscribe(CONTROL, Subscription.INDICATE)
        val answers = Answers()
        logIn(sensor, serial, talk, answers)
        heard()
        talk.command(MedtrumProtocol.calibrateTime((parts.clock() - epochMs()) / 1000))
        talk.command(MedtrumProtocol.readState())
        var valueAt = parts.clock()
        while (true) {
            val next = talk.nextOrNull(STATE_EVERY)
            when {
                next == null                   -> {
                    if (parts.clock() - valueAt > SILENCE_MS) throw TalkEnd.Silent()
                    // Without it the sensor drops the link after some minutes
                    talk.command(MedtrumProtocol.readState())
                }

                next.characteristic == DATA    -> {
                    valueAt = parts.clock()
                    value(next.data)
                }

                next.characteristic == CONTROL -> answers.add(next.data)?.let { answer(it, talk) }
            }
        }
    }

    /** The key differs with the firmware, which the sensor does not say before. The one it took last goes first. */
    private suspend fun logIn(sensor: LinkedSensor, serial: Long, talk: Talk, answers: Answers) {
        val legacyFirst = sensor[LEGACY] != null
        var code = 0
        for (legacy in listOf(legacyFirst, !legacyFirst)) {
            val key = if (legacy) MedtrumCrypt.legacyKeyGen(serial) else MedtrumCrypt.keyGen(serial)
            talk.command(MedtrumProtocol.authorize(if (legacy) MedtrumProtocol.ROLE_LEGACY else MedtrumProtocol.ROLE_MODERN, key))
            val answer = loginAnswer(talk, answers)
            if (answer.responseCode == MedtrumProtocol.RESPONSE_AUTH && answer.ok) {
                log("logged in, firmware ${MedtrumProtocol.parseAuthVersion(answer)}")
                if (legacy != legacyFirst) change { it.with(LEGACY to if (legacy) "1" else null) }
                return
            }
            code = answer.errorCode
        }
        throw TalkEnd.Refused("error $code")
    }

    private suspend fun loginAnswer(talk: Talk, answers: Answers): MedtrumProtocol.Response {
        while (true) {
            // A value that comes before the login is not trusted
            val part = talk.next(LOGIN_TIME).takeIf { it.characteristic == CONTROL } ?: continue
            val answer = answers.add(part.data)?.let { MedtrumProtocol.parseResponse(it) } ?: continue
            if (answer.opCode == MedtrumProtocol.OP_AUTH) return answer
        }
    }

    private suspend fun Talk.command(command: ByteArray) = MedtrumProtocol.encode(command).forEach { send(CONTROL, it, WriteType.WITH_RESPONSE) }

    private suspend fun answer(message: ByteArray, talk: Talk) {
        val answer = MedtrumProtocol.parseResponse(message) ?: return
        when (answer.opCode) {
            MedtrumProtocol.OP_READ_STATE -> {
                if (!answer.ok) return log("no state: error ${answer.errorCode}")
                val state = MedtrumProtocol.parseStateRecord(message) ?: return
                heard()
                if (state.elapsedSeconds > 0) startedAt(parts.clock() - state.elapsedSeconds * 1000)
                calibration()?.let {
                    talk.command(MedtrumProtocol.calibrate(it.roundToInt(), state.elapsedSeconds.coerceAtLeast(0).toInt(), FINGERSTICK))
                }
            }

            MedtrumProtocol.OP_CALIBRATE  -> calibrated(answer.ok, "error ${answer.errorCode}")
        }
    }

    private suspend fun value(data: ByteArray) {
        val record = MedtrumProtocol.parseCgmRecord(data) ?: return error(SensorErrorKind.DAMAGED, "${data.size} bytes")
        heard()
        val now = parts.clock()
        val glucose = record.glucoseMgdl
        log("${record.phase}, number ${record.sequence}, ${glucose ?: "no value"}")
        when {
            glucose != null                                      -> {
                trouble(null)
                give(listOf(SensorReading(now, glucose, null, fromHistory = false)))
            }

            record.phase == MedtrumProtocol.Phase.MEASURING      -> trouble(SensorProblem.NEEDS_CALIBRATION)
            else                                                 -> trouble(null)
        }
    }

    /** A message has its length in front and may come in several parts. */
    private class Answers {

        private var parts = ByteArray(0)
        private var length = -1

        /** The whole message, or null when more must come. */
        fun add(part: ByteArray): ByteArray? {
            if (length < 0) {
                length = MedtrumProtocol.declaredLength(part)
                if (length < 0) return null
                parts = part.copyOfRange(2, part.size)
            } else parts += part
            if (parts.size < length) return null
            return parts.copyOf(length).also {
                length = -1
                parts = ByteArray(0)
            }
        }
    }

    companion object {

        private const val SERVICE = "669a9002-0008-968f-e311-6050405558b3"
        internal val DATA = CharacteristicId(BleUuid.of(SERVICE), BleUuid.of("669a9140-0008-968f-e311-6050405558b3"))
        internal val CONTROL = CharacteristicId(BleUuid.of(SERVICE), BleUuid.of("669a9101-0008-968f-e311-6050405558b3"))

        /** Set when the sensor took the key of the older firmware. */
        private const val LEGACY = "legacy"
        private const val FINGERSTICK = 0
        private val LOGIN_TIME = 15.seconds
        private val STATE_EVERY = 1.minutes
        private const val SILENCE_MS = 10 * MINUTE_MS

        /** [printed] is what stands on the sensor: up to 8 digits and letters A to F. Null when it cannot be one. */
        fun sensor(printed: String): LinkedSensor? {
            val number = number(printed.trim())?.takeIf { it != 0L } ?: return null
            return LinkedSensor(
                serial = number.toString(16).uppercase().padStart(8, '0'), model = "Medtrum TouchCare Nano", warmupMs = 30 * MINUTE_MS, lifeMs = 14 * DAY_MS
            )
        }

        private fun number(serial: String): Long? =
            serial.takeIf { it.length in 1..8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }?.toLongOrNull(16)
    }
}
