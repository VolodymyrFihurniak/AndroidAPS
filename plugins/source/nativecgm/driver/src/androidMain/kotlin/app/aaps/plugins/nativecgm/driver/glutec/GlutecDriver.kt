package app.aaps.plugins.nativecgm.driver.glutec

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.plugins.nativecgm.driver.LinkDriver
import app.aaps.plugins.nativecgm.driver.LinkDriverParts
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorClock
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorHint
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.Talk
import app.aaps.plugins.nativecgm.driver.TalkEnd
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Glutec MQ by Bluetooth. The protocol and the calculation are those of Glucy 1.3.4-Alpha (MQBleManager, MQAlgorithm).
 *
 * The transmitter sends a raw current every three minutes. The sensitivity of a sensor is only on the server of the
 * maker, behind a login. Without it the first fingerstick gives the sensitivity, and there is no value before that.
 */
class GlutecDriver(parts: LinkDriverParts) : LinkDriver(SensorFamily.GLUTEC, parts) {

    override val takesCalibration: Boolean get() = true

    override fun filter(sensor: LinkedSensor) = ScanFilter()

    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean =
        sensor.address == null && found.name?.trim().equals(sensor.serial, ignoreCase = true)

    override fun hint(sensor: LinkedSensor): SensorHint = SensorHint.WITHOUT_CORRECTION

    private class Record(val number: Int, val current: Int)

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        if (!talk.has(NOTIFY) || !talk.has(WRITE)) {
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("no Glutec service")
        }
        talk.subscribe(NOTIFY, Subscription.NOTIFY)
        val waiting = sortedMapOf<Int, Record>()
        var beginnings = 0
        while (true) {
            val message = talk.nextOrNull(if (waiting.isEmpty()) SILENCE else BURST_ENDS)
            if (message == null) {
                if (waiting.isEmpty()) throw TalkEnd.Silent()
                take(waiting.values.toList())
                waiting.clear()
                continue
            }
            val frame = message.data
            if (message.characteristic != NOTIFY || frame.size < OVERHEAD || frame[0] != HEADER_0 || frame[1] != HEADER_1) continue
            val length = frame[3].toInt() and 0xFF
            if (frame.size < OVERHEAD + length) continue
            when (frame[2]) {
                BEGIN    -> {
                    // The maker's app also connects anew when the transmitter does not get past this
                    if (++beginnings > BEGINNINGS) throw TalkEnd.Refused("begin")
                    log("the transmitter begins")
                    if (this.sensor?.get(ORIGIN) != null) change { it.with(ORIGIN to null, ORIGIN_AT to null, LAST to null, K to null, B to null, PROCESSED to null) }
                    talk.send(WRITE, CONFIRM_BEGIN)
                }

                WORKING  -> {
                    beginnings = 0
                    talk.send(WRITE, CONFIRM_WORKING)
                }

                DATA     -> {
                    beginnings = 0
                    val body = frame.copyOf(OVERHEAD + length)
                    if (isRight(body)) records(body, length).forEach { waiting[it.number] = it } else error(SensorErrorKind.DAMAGED, "checksum")
                    talk.send(WRITE, CONFIRM_DATA)
                }

                COMPLETE -> if (waiting.isNotEmpty()) {
                    take(waiting.values.toList())
                    waiting.clear()
                }
            }
        }
    }

    /** One kind of transmitter turns one bit of the checksum over. */
    private fun isRight(frame: ByteArray): Boolean {
        val said = ((frame[frame.size - 2].toInt() and 0xFF) shl 8) or (frame[frame.size - 1].toInt() and 0xFF)
        return said xor MQCrc16.compute(frame, 0, frame.size - 2) in setOf(0, 0x100)
    }

    private fun records(frame: ByteArray, length: Int): List<Record> = (0 until length / RECORD_SIZE).map { 4 + it * RECORD_SIZE }
        .filter { frame[it] == RECORD_MARK }
        .map { Record(frame.u16(it + 1), frame.u16(it + 3)) }
        .filter { it.number in 1..LONGEST_RECORDS }

    private fun ByteArray.u16(at: Int): Int = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

    /** Works out the values of [records], the last of which was measured just now. */
    private suspend fun take(records: List<Record>) {
        heard()
        val newest = records.last()
        val clock = tick(newest.number * RECORD_MINUTES)
        startedAt(clock.originMs)
        val before = sensor ?: return
        var last = before[LAST]?.toIntOrNull() ?: 0
        var k = before[K]?.toDoubleOrNull()
        var b = before[B]?.toDoubleOrNull() ?: 0.0
        var processed = before[PROCESSED]?.toDoubleOrNull() ?: 0.0
        val fingerstick = calibration()
        val readings = mutableListOf<SensorReading>()
        for (record in records) {
            if (record.number <= last) continue
            val reference = fingerstick.takeIf { record === newest && record.number > WARMUP_RECORDS }
            val sensitivity = k
            if (sensitivity == null && reference == null) {
                last = record.number
                continue
            }
            val result = MQAlgorithm.calculateResult(
                algorithmVersion = VERSION,
                // The maker's calculation lets a value move by a twentieth at most. After a gap it starts fresh, or it would lag behind
                initTimeMinutes = if (processed == 0.0 || record.number - last > 1) 1.0 else (record.number * RECORD_MINUTES).toDouble(),
                packetIndex = record.number.toDouble(), sampleCurrent = record.current.toDouble(), previousReviseCurrent2 = processed,
                kValue = sensitivity ?: 0.0, referenceBgTimes10Mmol = reference?.let { (it / MMOL * 10).roundToInt().toDouble() } ?: 0.0, bValue = b,
                packages = PACKAGES, multiplier = MULTIPLIER
            )
            last = record.number
            processed = result.reviseCurrent2
            if (reference != null) {
                val right = record.current > LOWEST_CURRENT && result.kValue >= LOWEST_K
                calibrated(right, "current ${record.current}")
                if (right) {
                    k = result.kValue
                    b = result.bValue
                }
                if (k == null) continue
            }
            // Below this the calculation holds the value at its floor
            if (record.current > LOWEST_CURRENT) readings += SensorReading(clock.timeOf(record.number * RECORD_MINUTES), result.mgdl.toDouble(), null, fromHistory = record !== newest)
        }
        log("record ${newest.number}: current ${newest.current}, ${readings.lastOrNull()?.mgdl ?: "no value"}")
        if (newest.number > WARMUP_RECORDS) trouble(
            when {
                newest.current <= LOWEST_CURRENT -> SensorProblem.UNSTABLE
                k == null                        -> SensorProblem.NEEDS_CALIBRATION
                else                             -> null
            }
        )
        give(readings) { it.with(LAST to "$last", K to k?.toString(), B to "$b", PROCESSED to "$processed") }
    }

    private suspend fun tick(minute: Int): SensorClock {
        val now = parts.clock()
        val origin = sensor?.get(ORIGIN)?.toLongOrNull()
        val at = sensor?.get(ORIGIN_AT)?.toIntOrNull()
        val clock = if (origin == null || at == null) SensorClock.first(minute, now) else SensorClock(origin, at).heard(minute, now)
        change { it.with(ORIGIN to "${clock.originMs}", ORIGIN_AT to "${clock.atMinute}") }
        return clock
    }

    companion object {

        private const val SERVICE = "6e400001-b5a3-f393-e0a9-e50e24dcca9e"
        internal val NOTIFY = CharacteristicId(BleUuid.of(SERVICE), BleUuid.of("6e400003-b5a3-f393-e0a9-e50e24dcca9e"))
        internal val WRITE = CharacteristicId(BleUuid.of(SERVICE), BleUuid.of("6e400002-b5a3-f393-e0a9-e50e24dcca9e"))

        private const val K = "k"
        private const val B = "b"
        private const val PROCESSED = "processed"
        private const val LAST = "last"
        private const val ORIGIN = "origin"
        private const val ORIGIN_AT = "originAt"

        private const val HEADER_0: Byte = 0x5A
        private const val HEADER_1: Byte = 0xA5.toByte()
        private const val WORKING: Byte = 0x01
        private const val DATA: Byte = 0x04
        private const val COMPLETE: Byte = 0x05
        private const val BEGIN: Byte = 0x06
        private const val OVERHEAD = 6
        private const val RECORD_SIZE = 6
        private const val RECORD_MARK: Byte = 0x40

        // These are whole messages of the maker's app. Their last two bytes are not the usual checksum
        internal val CONFIRM_BEGIN = byteArrayOf(HEADER_0, HEADER_1, 0x08, 0x01, 0x00, 0x4A, 0x6F)
        internal val CONFIRM_DATA = byteArrayOf(HEADER_0, HEADER_1, 0x02, 0x01, 0x00, 0x49, 0x7F)
        internal val CONFIRM_WORKING = byteArrayOf(HEADER_0, HEADER_1, 0x03, 0x01, 0x00, 0x50, 0xAF.toByte())

        private const val BEGINNINGS = 5
        private const val RECORD_MINUTES = 3
        private const val WARMUP_RECORDS = 20
        private const val LONGEST_RECORDS = 30 * 480
        private const val LOWEST_CURRENT = 5
        private const val LOWEST_K = 1.0
        private const val MMOL = 18.0182

        // What the maker's app uses when its server says nothing else
        private const val VERSION = 0
        private const val PACKAGES = 720.0
        private const val MULTIPLIER = 1.1
        private val BURST_ENDS = 750.milliseconds
        private val SILENCE = 10.minutes

        /** The name of a transmitter nearby, or null when it is none of these. */
        fun nearby(found: Advertisement): String? = found.name?.trim()?.takeIf { name -> NAMES.any { name.startsWith(it, ignoreCase = true) } }
        private val NAMES = listOf("Glutec", "MQ", "RU-")

        /** [name] and [address] are what the transmitter advertises. */
        fun sensor(name: String, address: String?): LinkedSensor? = name.trim().takeIf { it.length >= 2 }?.let {
            LinkedSensor(serial = it, model = "Glutec MQ", warmupMs = HOUR_MS, lifeMs = 16 * DAY_MS, address = address)
        }
    }
}
