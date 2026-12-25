/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

import kotlin.math.max
import kotlin.math.min

/** Why a scan or a Bluetooth frame gave no result at all. The state from before is kept. */
enum class Libre2Refusal {

    /** The data is damaged, or it is not from this sensor. */
    DAMAGED,

    /** Older than what is known already. */
    OLD,

    /** The sensor is past its time: its own counter says so too. */
    PAST_WEAR,

    /** The phone's clock says the sensor is past its time, and the sensor's own counter does not. */
    CLOCK
}

/** One reading of the sensor. */
class Libre2Result internal constructor(
    val state: Libre2State,
    /** The minute of the sensor's life the reading is from, by its own counter. */
    val minute: Int,
    /** mg/dL, or null when this minute has no usable value. */
    val glucose: Int?,
    /** mg/dL a minute, or null when it is not known. */
    val rate: Float?,
    /** Why there is no glucose, for the log. 0 when there is. */
    val quality: Int,
    /** The temperature under the sensor, in degrees. */
    val temperature: Float?,
    /** Good history points, the oldest first. */
    val history: List<Point>
) {

    val tooWarm: Boolean get() = quality and 0x2000 != 0
    val tooCold: Boolean get() = quality and 0x4000 != 0

    class Point internal constructor(val minute: Int, val glucose: Int)
}

sealed interface Libre2Outcome {
    class Reading(val result: Libre2Result) : Libre2Outcome
    class Refused(val reason: Libre2Refusal) : Libre2Outcome
}

/**
 * The glucose calculation of Libre 2: from the memory of the sensor (NFC) and its Bluetooth frames, both decrypted, to
 * glucose. It keeps nothing itself: the caller keeps the [Libre2State] and gives it back with the next reading.
 *
 * Times are the seconds since 2010-01-01 UTC, as the sensor's vendor counts them; see [libreSeconds].
 */
class Libre2Algorithm(private val rules: Libre2Rules = Libre2Rules.LOOP) {

    /** The state of a sensor that was started at [startSeconds], from the factory data in its memory. Null when [memory] is damaged. */
    fun started(memory: Libre2Memory, patch: Libre2PatchInfo, startSeconds: Long): Libre2State? {
        if (!memory.valid || startSeconds <= 0) return null
        val f = memory.factory
        val c = ByteArray(Libre2State.SIZE)
        c.put32(8, 10368)
        c.put16(0x12, patch.warmupMinutes)
        c.put16(0x14, patch.wearMinutes)
        c.put16(0x16, 70)
        c.put16(0x18, 240)
        c.put16(0x1a, 1045)
        c.put16(0x1c, 500)
        c.put16(0x1e, 40)
        c.put16(0x26, 500)
        c.put16(0x28, 70)
        c.put16(0x2a, 20)
        c.put16(0x2c, -20)
        c[0x30] = 14
        for (i in 0 until 3) c.putFloat(0x34 + 4 * i, NO_REFERENCE)
        c.fill(0xff.toByte(), 0x40, 0x40 + 320)
        c.put16(0x180, f.upper)
        c.put16(0x182, f.lower)
        c.put16(0x184, memory.fram.u16(0x146))
        c.put16(0x186, f.temperatureReference)
        c[0x190] = f.correctionCode.toByte()
        c[0x191] = f.averageDelta.toByte()
        c[0x192] = f.peakDelta.toByte()
        c[Libre2State.FLAGS] = Libre2State.FLAG_DELAYED_HISTORY.toByte()
        for (i in 0 until 48) c.put16(Libre2State.TREND_RAW + 10 * i + 8, INVALID)
        for (i in 0 until 31) {
            c.put16(Libre2State.HISTORY + 10 * i + 2, HistoryPoint.MISSING)
            c.put16(Libre2State.HISTORY + 10 * i + 4, 15 * (i + 1))
        }
        // The day the sensor was started, against the day it was made: a sensor loses a little in storage.
        val day = if (startSeconds > SECONDS_TO_2013) (startSeconds - SECONDS_TO_2013) / 86400 else 0
        if (day == 0L) return null
        val activationDay = day.toInt().toShort().toInt()
        val storageDays = if (activationDay > f.factoryDay) (activationDay - f.factoryDay) and 0xffff else 0
        val coefficients = Libre2Calibration.factoryCoefficients(f.index, storageDays, f.correctionCode)
        c.put32(0, startSeconds)
        c.put16(12, storageDays)
        c.putFloat(0x188, coefficients.offset)
        c.putFloat(0x18c, coefficients.divisor)
        return Libre2State.sealed(c)
    }

    /** The reading in the memory of the sensor. */
    fun scan(state: Libre2State, memory: Libre2Memory, nowSeconds: Long): Libre2Outcome {
        if (!memory.valid || !memory.readable) return Libre2Outcome.Refused(Libre2Refusal.DAMAGED)
        val c = state.encode()
        val f = memory.factory
        c.put32(4, nowSeconds)
        c.put16(0xe, memory.framAge)
        c.put16(0x10, memory.minute)
        c.put16(0x180, f.upper)
        c.put16(0x182, f.lower)
        val coefficients = Libre2Calibration.factoryCoefficients(f.index, c.u16(12), f.correctionCode)
        c.putFloat(0x188, coefficients.offset)
        c.putFloat(0x18c, coefficients.divisor)
        c[0x190] = f.correctionCode.toByte()
        c[0x191] = f.averageDelta.toByte()
        c[0x192] = f.peakDelta.toByte()
        memory.trendCache().forEachIndexed { i, v -> c.put16(Libre2State.TREND_RAW + 2 * i, v) }
        memory.historyCache().forEachIndexed { i, v -> c.put16(Libre2State.HISTORY_RAW + 2 * i, v) }
        val grace = if (memory.finalReadings) Libre2Numeric.FINAL_SCAN_GRACE_MINUTES else Libre2Numeric.WEAR_GRACE_MINUTES
        return evaluate(state, c, isScan = true, grace)
    }

    /** The reading in a Bluetooth frame. [plain] is the decrypted frame without its sequence number: 44 bytes. */
    fun frame(state: Libre2State, plain: ByteArray, nowSeconds: Long): Libre2Outcome {
        if (plain.size != FRAME_SIZE || libreCrc(plain, 0, FRAME_SIZE - 2) != plain.u16(FRAME_SIZE - 2)) return Libre2Outcome.Refused(Libre2Refusal.DAMAGED)
        val c = state.encode()
        mergeFrame(c, plain)
        c.put32(4, nowSeconds)
        c[Libre2State.FLAGS] = (c.u8(Libre2State.FLAGS) or Libre2State.FLAG_DELAYED_HISTORY).toByte()
        return evaluate(state, c, isScan = false, Libre2Numeric.WEAR_GRACE_MINUTES)
    }

    private fun evaluate(before: Libre2State, c: ByteArray, isScan: Boolean, graceMinutes: Int): Libre2Outcome {
        val numeric = Libre2Numeric(c, isScan, rules, graceMinutes)
        if (numeric.age < numeric.previousMinute) return Libre2Outcome.Refused(Libre2Refusal.OLD)
        if (numeric.elapsedMinutes > numeric.wearMinutes) {
            // The phone's clock can be wrong. Only the sensor's own counter says that it is over.
            val over = numeric.age > before.nominalWearMinutes
            return Libre2Outcome.Refused(if (over) Libre2Refusal.PAST_WEAR else Libre2Refusal.CLOCK)
        }
        val r = numeric.evaluate()
        val state = numeric.store(r)
        return Libre2Outcome.Reading(
            Libre2Result(
                state = state,
                minute = numeric.age,
                glucose = r.glucose.takeIf { r.quality == 0 && it > 0 },
                rate = (r.rateHundredths / 100f).takeIf { r.quality == 0 && r.rateQuality == 0 },
                quality = r.quality,
                temperature = (r.temperatureTenths / 10f).takeIf { r.temperatureTenths != 999 },
                history = r.history.take(r.historyCount).filter { it.quality == 0 && it.glucose > 0 }.map { Libre2Result.Point(it.minute, it.glucose) }
            )
        )
    }

    /** Puts the seven minutes and three quarters of an hour of a frame into the raw records of the state, by the sensor's minute. */
    private fun mergeFrame(c: ByteArray, plain: ByteArray) {
        val minute = plain.u16(40)
        val oldMinute = c.u16(0x10)
        val trendCount = min(minute, 16)
        val trendFirst = if (minute < 16) 1 else minute - 15
        val oldTrendFirst = if (oldMinute < 16) 1 else oldMinute - 15
        val last = Libre2Numeric.completedHistoryIndex(minute)
        val oldLast = Libre2Numeric.completedHistoryIndex(oldMinute)
        val historyCount = min(last, 32)
        val historyFirst = max(1, last - 31)
        val oldHistoryFirst = max(1, oldLast - 31)
        val reuse = c.u8(Libre2State.FLAGS) and Libre2State.FLAG_PACKET_ONLY == 0

        fun shifted(size: Int, first: Int, oldFirst: Int, offset: Int): IntArray {
            val out = IntArray(size * WORDS)
            for (i in 0 until size) {
                val source = first + i - oldFirst
                if (reuse && source in 0 until size) for (j in 0 until WORDS) out[WORDS * i + j] = c.u16(offset + 10 * source + 2 * j)
                else out[WORDS * i + STATUS] = INVALID
            }
            return out
        }

        val trend = shifted(16, trendFirst, oldTrendFirst, Libre2State.TREND_RAW)
        val history = shifted(32, historyFirst, oldHistoryFirst, Libre2State.HISTORY_RAW)
        val thermistor = c.u16(0x186)
        for (i in 0 until 10) {
            val record = unpackFrameRecord(plain.u32(4 * i), thermistor)
            if (i < 7) {
                val index = minute - TREND_LAGS[i] - trendFirst
                if (index in 0 until trendCount) record.copyInto(trend, WORDS * index)
            } else {
                val index = last - (i - 7) - historyFirst
                if (index in 0 until historyCount) record.copyInto(history, WORDS * index)
            }
        }
        c.put16(0xe, minute)
        c.put16(0x10, minute)
        trend.forEachIndexed { i, v -> c.put16(Libre2State.TREND_RAW + 2 * i, v) }
        history.forEachIndexed { i, v -> c.put16(Libre2State.HISTORY_RAW + 2 * i, v) }
    }

    private fun unpackFrameRecord(bits: Long, thermistor: Int): IntArray {
        val adc = (bits and 0x3fff).toInt()
        val temperature = ((bits shr 14) and 0xfff).toInt()
        // A minute with no ADC value carries a code of the sensor. Marked invalid, no later step can make a value of it.
        if (adc == 0) return intArrayOf(0, 0, 0, 0, if (rules.glucyCorrections || temperature == 0) INVALID or temperature else temperature)
        val delta = ((bits shr 26) and 31).toInt()
        return intArrayOf(adc, temperature, 0, (thermistor + (if (bits shr 31 != 0L) -delta else delta)) and 0xffff, 0)
    }

    companion object {

        const val FRAME_SIZE = 44
        private const val SECONDS_TO_2013 = 94694400L
        private val TREND_LAGS = intArrayOf(0, 2, 4, 6, 7, 12, 15)

        private const val EPOCH_2010 = 1262304000L

        fun libreSeconds(epochMillis: Long): Long = epochMillis / 1000 - EPOCH_2010
        fun epochMillis(libreSeconds: Long): Long = (libreSeconds + EPOCH_2010) * 1000
    }
}
