package app.aaps.plugins.nativecgm.driver.accuchek

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.BondState
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.core.interfaces.pump.ble.WriteType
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
import kotlinx.coroutines.flow.first
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Accu-Chek SmartGuide by Bluetooth, with the square code and the PIN of its applicator.
 *
 * It works out its value itself, every five minutes, and is there only for a moment then. It speaks the public CGM profile
 * of Bluetooth. The order of the steps is that of Glucy 1.3.4-Alpha and Juggluco (AccuGattCallback, cpp/accu), Copyright
 * (C) 2021 Jaap Korthals Altes.
 *
 * The maker's app wants fingersticks after 12 hours and corrects the values with them on the phone. That is not known here,
 * so these are the values without that correction.
 */
class AccuChekDriver(parts: LinkDriverParts) : LinkDriver(SensorFamily.ACCU_CHEK_SMARTGUIDE, parts) {

    override fun filter(sensor: LinkedSensor) = ScanFilter(services = listOf(SERVICE))

    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean = found.name.let { it != null && it.startsWith(NAME) && it.endsWith(sensor.serial) }

    override val appearsEvery: Duration get() = 5.minutes

    override fun hint(sensor: LinkedSensor) = SensorHint.WITHOUT_CORRECTION

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        if (listOf(MEASUREMENT, STATUS, CONTROL, RECORDS).any { !talk.has(it) }) throw TalkEnd.NotUnderstood("no CGM service")
        var hadValue = false
        try {
            val known = bond(sensor, talk)
            if (!known) status(talk)
            talk.subscribe(MEASUREMENT, Subscription.NOTIFY)
            talk.subscribe(RECORDS, Subscription.INDICATE)
            talk.subscribe(CONTROL, Subscription.INDICATE)
            if (!known) {
                // The first time the maker's app also asks for the interval and switches off the alarm for low values
                talk.control(GET_INTERVAL)
                talk.control(NO_LOW_ALARM)
            }
            status(talk)
            talk.control(LAST_STEP)
            val last = this.sensor?.get(MINUTE)?.toIntOrNull()
            val from = last?.plus(STEP) ?: FIRST_MINUTE
            talk.send(RECORDS, byteArrayOf(1, 3, 1, from.toByte(), (from shr 8).toByte()), WriteType.WITH_RESPONSE)
            val values = mutableListOf<SensorReading>()
            var newest = last ?: -1
            while (true) {
                val next = talk.nextOrNull(if (values.isEmpty()) 7.minutes else 1.seconds)
                if (next == null) {
                    if (values.isEmpty()) throw TalkEnd.Silent()
                    // First the ones that were missed came, now there is no more for a while
                    if (give(values.toList()) { it.with(MINUTE to "$newest") }) values.clear() else throw TalkEnd.Done(pause)
                    hadValue = true
                    continue
                }
                if (next.characteristic != MEASUREMENT) continue
                heard()
                val message = AccuChekMessage.parse(next.data)
                if (message == null) {
                    error(SensorErrorKind.DAMAGED, "${next.data.size} bytes")
                    continue
                }
                reading(message)?.let { values += it }
                newest = maxOf(newest, message.minute)
                hadValue = true
            }
        } catch (e: TalkEnd.Lost) {
            // It hangs up when all is said, and is there again with the next value
            throw if (hadValue) TalkEnd.Done(1.seconds) else e
        }
    }

    /** With the PIN of the user when there is one, else the phone asks for it. True when they were bonded before. */
    private suspend fun bond(sensor: LinkedSensor, talk: Talk): Boolean {
        val bonding = parts.central.bonding ?: return false
        if (bonding.bondState(talk.link.device).first() == BondState.BONDED) return true
        val result = bonding.createBond(talk.link.device, BOND_TIME, sensor[PIN])
        if (result is BleResult.Failed) throw TalkEnd.Refused("bond, ${result.failure.kind.name}")
        return false
    }

    /** It begins with the minutes since the sensor was started. */
    private suspend fun status(talk: Talk) {
        val status = talk.read(STATUS)
        if (status.size < 7) throw TalkEnd.NotUnderstood("status, ${status.size} bytes")
        heard()
        val minutes = u16(status, 0)
        startedAt(parts.clock() - minutes * MINUTE_MS)
    }

    private fun reading(message: AccuChekMessage): SensorReading? {
        val now = parts.clock()
        val started = sensor?.startedAtMs?.takeIf { it != 0L } ?: return null
        val at = minOf(started + message.minute * MINUTE_MS, now)
        val live = now - at < LIVE_MS
        val last = snapshot.value?.lastReading
        val mgdl = when {
            message.mgdl.isFinite()                                                                                                    -> message.mgdl
            // Lower than it can measure. Only as a low when the way there was low too, else the sensor has a fault.
            message.tooLow && last != null && at - last.timeMs < LOW_AFTER_MS && last.mgdl < LOW_FROM                                    -> LOW
            else                                                                                                                       -> null
        }
        if (live) when {
            mgdl != null      -> trouble(null)
            message.isTooWarm -> trouble(SensorProblem.TOO_WARM, message.flags)
            message.isTooCold -> trouble(SensorProblem.TOO_COLD, message.flags)
            else              -> trouble(SensorProblem.UNSTABLE, message.flags)
        }
        return mgdl?.let { SensorReading(at, it, message.ratePerMinute, fromHistory = !live) }
    }

    /** Sends a command and waits for the answer, whatever it is: the sensor goes on in any case. */
    private suspend fun Talk.control(command: ByteArray) {
        send(CONTROL, command + crc(command), WriteType.WITH_RESPONSE)
        while (next(ANSWER_TIME).characteristic != CONTROL) Unit
    }

    companion object {

        val SERVICE = BleUuid.of("181f")
        internal val MEASUREMENT = CharacteristicId(SERVICE, BleUuid.of("2aa7"))
        internal val STATUS = CharacteristicId(SERVICE, BleUuid.of("2aa9"))
        internal val CONTROL = CharacteristicId(SERVICE, BleUuid.of("2aac"))
        internal val RECORDS = CharacteristicId(SERVICE, BleUuid.of("2a52"))
        internal const val NAME = "AC-"
        private const val PIN = "pin"

        /** The minute of the newest value that is stored. */
        private const val MINUTE = "minute"
        private const val STEP = 5
        private const val FIRST_MINUTE = 60

        internal val GET_INTERVAL = byteArrayOf(2)
        internal val NO_LOW_ALARM = byteArrayOf(5, 0, 0)
        internal val LAST_STEP = byteArrayOf(5, -1, -1)
        private val BOND_TIME = 2.minutes
        private val ANSWER_TIME = 15.seconds
        private const val LIVE_MS = 330_000L
        private const val LOW = 39.0
        private const val LOW_FROM = 120.0
        private const val LOW_AFTER_MS = 30 * MINUTE_MS

        /**
         * [code] is the square code on the applicator, as the camera reads it: (01) number, (11) made, (17) use before, (21)
         * serial number. [pin] has six digits, or is empty when the phone shall ask for it.
         */
        fun sensor(code: String, pin: String): LinkedSensor? {
            val serial = CODE.find(code.filter { it.isLetterOrDigit() })?.groupValues?.get(1) ?: return null
            if (pin.isNotEmpty() && (pin.length != 6 || pin.any { it !in '0'..'9' })) return null
            return LinkedSensor(serial = serial, model = "Accu-Chek SmartGuide", warmupMs = HOUR_MS, lifeMs = 14 * DAY_MS).with(PIN to pin.ifEmpty { null })
        }

        private val CODE = Regex("01\\d{14}11\\d{6}17\\d{6}21([0-9A-Za-z]{11})$")
    }
}

/** One value of the sensor, as the CGM profile of Bluetooth has it. */
internal class AccuChekMessage(
    val minute: Int,
    /** NaN or infinite when the sensor gives none. */
    val mgdl: Double,
    val ratePerMinute: Double?,
    private val status: Int,
    private val temperature: Int,
    private val warning: Int
) {

    val isTooWarm: Boolean get() = temperature and 0x10 != 0
    val isTooCold: Boolean get() = temperature and 0x20 != 0
    val tooLow: Boolean get() = warning and 0x40 != 0

    /** What the sensor says beside the value, for the list of errors. */
    val flags: String get() = listOf(status, temperature, warning).joinToString(" ") { it.toString(16).padStart(2, '0') }

    companion object {

        /** Null when it is damaged. */
        fun parse(data: ByteArray): AccuChekMessage? {
            if (data.size < 8 || data[0].toInt() != data.size) return null
            if (!crc(data.copyOf(data.size - 2)).contentEquals(data.copyOfRange(data.size - 2, data.size))) return null
            val has = data[1].toInt()
            var at = 6
            fun part(bit: Int): Int = if (has and bit != 0 && at < data.size - 2) data[at++].toInt() and 0xff else 0
            val status = part(0x80)
            val temperature = part(0x40)
            val warning = part(0x20)
            val rate = if (has and 1 != 0 && at + 2 <= data.size - 2) short(u16(data, at)) else Double.NaN
            return AccuChekMessage(u16(data, 4), short(u16(data, 2)), rate.takeIf { it.isFinite() }, status, temperature, warning)
        }

        /** A number in 16 bits: 4 for the power of ten and 12 for the digits. */
        private fun short(bits: Int): Double = when (bits) {
            0x07fe                 -> Double.POSITIVE_INFINITY
            0x0802                 -> Double.NEGATIVE_INFINITY
            0x07ff, 0x0800, 0x0801 -> Double.NaN
            else                   -> {
                var value = ((bits shl 20) shr 20).toDouble()
                val power = (bits shl 16) shr 28
                repeat(power) { value *= 10 }
                repeat(-power) { value /= 10 }
                value
            }
        }
    }
}

private fun u16(data: ByteArray, at: Int): Int = (data[at].toInt() and 0xff) or ((data[at + 1].toInt() and 0xff) shl 8)

/** The check sum of the CGM profile, the low byte first. */
internal fun crc(data: ByteArray): ByteArray {
    var crc = 0xffff
    for (byte in data) {
        crc = crc xor (byte.toInt() and 0xff)
        repeat(8) { crc = if (crc and 1 != 0) (crc shr 1) xor 0x8408 else crc shr 1 }
    }
    return byteArrayOf(crc.toByte(), (crc shr 8).toByte())
}
