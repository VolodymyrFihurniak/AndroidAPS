/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

import kotlin.math.max
import kotlin.math.min

/**
 * What the calculation keeps between two readings: the factory calibration of the sensor, its last raw records, the
 * filter and the history. The bytes have the layout of Abbott's own state (its configuration block), as in Juggluco and
 * Glucy, so the tests can compare them byte by byte.
 *
 * Not changed in place: each reading gives a new state, and a reading that is refused leaves the old one.
 */
class Libre2State internal constructor(internal val c: ByteArray) {

    /** Seconds since 2010-01-01 when the sensor was started. 0 until [Libre2Algorithm.started]. */
    internal val startSeconds: Long get() = c.u32(0)
    internal val lastMinute: Int get() = c.u16(RESULT)
    internal val nominalWearMinutes: Int get() = c.u16(0x14)

    fun encode(): ByteArray = c.copyOf()

    companion object {

        internal const val SIZE = 0x4e0
        internal const val RESULT = 0x374
        internal const val HISTORY = RESULT + 48
        internal const val TREND_RAW = 0x194
        internal const val HISTORY_RAW = 0x234
        internal const val FLAGS = 0x193

        internal const val FLAG_SKIP_BLEND = 1
        internal const val FLAG_PACKET_ONLY = 2
        internal const val FLAG_DELAYED_HISTORY = 4

        /** The state in [bytes], or null when they are damaged. */
        fun decode(bytes: ByteArray): Libre2State? =
            if (bytes.size == SIZE && libreCrc(bytes, 0, SIZE - 2) == bytes.u16(SIZE - 2)) Libre2State(bytes.copyOf()) else null

        internal fun sealed(c: ByteArray): Libre2State {
            c.put16(SIZE - 2, libreCrc(c, 0, SIZE - 2))
            return Libre2State(c)
        }
    }
}

internal class NumericResult(
    val reference: FloatArray,
    val historyGlucose: FloatArray,
    val historySourceStatus: IntArray,
    val rejected: Boolean,
    val glucose: Int,
    val secondaryGlucose: Int,
    val quality: Int,
    val rateQuality: Int,
    val rateHundredths: Int,
    val arrow: Int,
    val rangeCategory: Int,
    val temperatureTenths: Int,
    /** The temperature also when there is no value. AAPS shows it; the original gives it only with a value. */
    val measuredTemperature: Float?,
    val filteredGlucose: Float,
    val filteredRate: Float,
    val historyCount: Int,
    val history: Array<HistoryPoint>
)

/** One pass of the calculation over a state that already has the raw records of the new reading. */
internal class Libre2Numeric(private val c: ByteArray, private val isScan: Boolean, private val rules: Libre2Rules, graceMinutes: Int) {

    val age = c.u16(0x10)
    val elapsedMinutes: Long = ((c.u32(4) - c.u32(0)) and 0xffffffffL) / 60
    val wearMinutes = min(c.u16(0x14) + graceMinutes, 0xffff)
    val previousMinute = c.u16(Libre2State.RESULT)
    private val warmupMinutes = c.u16(0x12)
    private val low = c.u16(0x16)
    private val high = c.u16(0x18)
    private val maximum = c.u16(0x1c)
    private val minimum = c.u16(0x1e)
    private val features = c.u8(0x30)
    private val flags = c.u8(Libre2State.FLAGS)
    private val historyDelay = if (flags and Libre2State.FLAG_DELAYED_HISTORY != 0) 2 else 0
    private val calibration = CalibrationParameters(
        adcUpper = c.s16(0x180), adcLower = c.s16(0x182), temperatureCoefficientMilli = c.u16(0x1a),
        glucose = FactoryCoefficients(divisor = c.f32(0x18c), offset = c.f32(0x188)),
        signalAverageDelta = c.u8(0x191), signalPeakDelta = c.u8(0x192)
    )

    private val previousGlucose = c.f32(Libre2State.RESULT + 16)
    private val previousRate = c.f32(Libre2State.RESULT + 20)
    private val previousRateQuality = c.u16(Libre2State.RESULT + 14)
    private val previousHistory = Array(31) {
        val at = Libre2State.HISTORY + 10 * it
        HistoryPoint(c.u16(at), c.u16(at + 2), c.u16(at + 4), c.f32(at + 6))
    }

    private val lastIndex = completedHistoryIndex(age)
    private val firstIndex = max(1, age / 15 - 31)
    private val newFirstIndex = max(firstIndex, (completedHistoryIndex(previousMinute) + 1) and 0xffff)
    private val sourceOffset = newFirstIndex - firstIndex
    private val trendIndex = min(15, if (age != 0) age - 1 else 0)
    private val historyIndex = (age / 15 - firstIndex).coerceIn(0, 31)

    private val trend = IntArray(16 * WORDS) { c.u16(Libre2State.TREND_RAW + 2 * it) }
    private val history = IntArray(32 * WORDS)

    init {
        val shift = firstIndex - max(1, lastIndex - 31)
        for (i in 0 until 32) {
            if (i + shift < 32) for (j in 0 until WORDS) history[WORDS * i + j] = c.u16(Libre2State.HISTORY_RAW + 10 * (i + shift) + 2 * j)
            else history[WORDS * i + STATUS] = INVALID
        }
        val latest = max(0, lastIndex - firstIndex)
        if (historyIndex > latest) {
            history.fill(0, WORDS * historyIndex, WORDS * (historyIndex + 1))
            history[WORDS * historyIndex + STATUS] = INVALID
        }
        qualify(false, trendIndex, trend)
        qualify(true, latest, history)
    }

    /** The records that may be used: not from before the sensor has settled, not from after its end. */
    private fun eligible(isHistory: Boolean, latest: Int): IntRange {
        val index = latest.toLong()
        val first: Long
        val last: Long
        if (isHistory) {
            val aligned = elapsedMinutes - (age + 13) % 15
            first = max(0L, index - (aligned - rules.settleMinutes).floorDiv(15))
            val excess = aligned - wearMinutes
            last = index - (if (excess > 0) (excess + 14) / 15 else 0)
        } else {
            first = max(0L, index + rules.settleMinutes - elapsedMinutes)
            last = min(index, index + wearMinutes - elapsedMinutes)
        }
        if (first > index || last < 0 || first > last) return IntRange.EMPTY
        return first.toInt()..last.toInt()
    }

    private fun qualify(isHistory: Boolean, latest: Int, records: IntArray) {
        val window = eligible(isHistory, latest)
        val stopped = !isHistory && rules.sensorErrorStopsTrend && (0..latest).any { records[it * WORDS + STATUS] and SENSOR_ERROR_BITS != 0 }
        for (i in 0 until records.size / WORDS) {
            val at = i * WORDS + STATUS
            if (i > latest || i !in window) records[at] = INVALID
            else if (stopped) records[at] = records[at] or INVALID
        }
    }

    fun evaluate(): NumericResult {
        val savedReference = FloatArray(3) { c.f32(0x34 + 4 * it) }
        // The filter gives a flagged minute the mean of its neighbours. The newest minute keeps its own flags and must
        // lie above the baseline itself: a minute with no measurement is no reading.
        var newestStatus = trend[WORDS * trendIndex + STATUS]
        if (!(trend[WORDS * trendIndex].toShort().toFloat() > calibration.adcLower.toFloat())) newestStatus = newestStatus or INVALID

        val trendWork = FloatArray(16 * WORDS)
        val trendGlucose = Libre2Calibration.calibrate(16, 3, trendWork, trend, calibration, rules)
        val historyGlucose = Libre2Calibration.calibrate(32, 1, FloatArray(32 * WORDS), history, calibration, rules)
        val tq = IntArray(16) { trend[WORDS * it + STATUS] }
        val hq = IntArray(32) { history[WORDS * it + STATUS] }
        val latest = if (lastIndex >= firstIndex) lastIndex - firstIndex else 0

        if (rules.rejectHistoryChanges && Libre2Temporal.historyChangesTooFast(historyGlucose, hq, latest)) {
            return NumericResult(
                reference = savedReference, historyGlucose = historyGlucose, historySourceStatus = hq, rejected = true, glucose = 0, secondaryGlucose = 0,
                quality = 0x400, rateQuality = INVALID, rateHundredths = 0, arrow = 0, rangeCategory = 0, temperatureTenths = 999, measuredTemperature = null,
                filteredGlucose = 0f, filteredRate = 0f, historyCount = 0, history = Array(31) { HistoryPoint(0, 0, 0, 0f) }
            )
        }

        val reference = referenceAnchors(historyGlucose, hq, savedReference)
        val referenceGlucose = referenceGlucose(reference)
        val early = features and 4 != 0
        val late = features and 8 != 0
        val historyCorrection = FloatArray(32)
        for (i in 0 until 32) {
            val index = firstIndex + i
            if (index > lastIndex) break
            var correction = if (hq[i] != 0) 0f else Libre2Calibration.earlySignalCorrection(index, referenceGlucose, historyGlucose[i], early)
            correction = Libre2Calibration.ageCorrection(15 * index, early) + correction
            historyCorrection[i] = Libre2Calibration.lateAgeCorrection(15 * index, late) + correction
        }
        var correction = 0f
        if (latest < 32 && hq[latest] == 0) correction = Libre2Calibration.earlySignalCorrection(lastIndex, referenceGlucose, historyGlucose[latest], early)
        correction = Libre2Calibration.ageCorrection(age, early) + correction
        correction = Libre2Calibration.lateAgeCorrection(age, late) + correction

        val filtered = Libre2Temporal.filterHistory(historyGlucose, hq)
        for (i in historyIndex + 1 until 32) filtered[i] = TemporalSample(0f, INVALID)

        val gap = if (previousMinute != 0) (age - previousMinute) and 0xffff else 0xffff
        val now = Libre2Temporal.estimateNow(
            trendGlucose, tq, filtered, age, trendIndex, historyIndex,
            previousGlucose = if (flags and Libre2State.FLAG_SKIP_BLEND == 0) previousGlucose else 0f,
            previousRate = previousRate, gap = gap, correction = correction, previousRateQuality = previousRateQuality
        )
        val window = eligible(true, historyIndex)
        val historyCounts = !window.isEmpty() && window.last > window.first
        val slopes = Libre2Temporal.currentQuality(trendGlucose, tq, filtered, age, trendIndex, historyIndex, historyCounts)

        var filteredGlucose = now.filteredGlucose
        var filteredRate = now.filteredRate
        var reportedRate = now.reportedRate
        var quality = if (rules.rejectSlopeDisagreement) slopes.glucoseStatus else 0
        if (!(filteredGlucose > 0f)) quality = quality or INVALID
        quality = quality or tq[trendIndex]
        if (rules.glucyCorrections) {
            quality = quality or newestStatus
            // The last curve can make a small value negative. That is no reading, and must not become a very low one.
            if (quality == 0 && !(Libre2Calibration.scanCurve(filteredGlucose) > 0f)) quality = INVALID
        }
        var rateQuality = slopes.rateDisagreement
        for (i in 0 until 3) if (slopes.rateStatus[i] != INVALID) rateQuality = rateQuality or slopes.rateStatus[i]
        if (historyCounts) rateQuality = rateQuality or slopes.rateStatus[3]
        if (quality != 0 || (!rules.rejectSlopeDisagreement && slopes.contextStatus != 0)) rateQuality = INVALID
        if (rateQuality != 0) {
            filteredRate = 0f
            reportedRate = 0f
        }
        if (quality != 0) filteredGlucose = 0f
        val reported = if (quality != 0) 0f else Libre2Calibration.scanCurve(filteredGlucose)
        var glucose = if (quality != 0) 0 else Libre2Temporal.round(reported, maximum, minimum)
        var secondary = if (quality != 0) 0 else Libre2Temporal.roundUnclipped(reported)
        val inRange = glucose in minimum..maximum
        if (!inRange) {
            reportedRate = 0f
            filteredRate = 0f
            rateQuality = rateQuality or INVALID
        }
        var arrow = if (inRange) Libre2Temporal.arrow(reportedRate) else 0
        var category = if (quality != 0) 0 else Libre2Temporal.rangeCategory(reported, reportedRate, glucose, slopes.rateDisagreement, low, high)
        var temperatureTenths = 999
        val temperature = trendWork[trendIndex * WORDS + 1]
        if (quality == 0 && temperature > 0f && temperature < 50f) temperatureTenths = lround((temperature * 10f).toDouble()).toInt() and 0xffff
        var rateHundredths = lround((reportedRate * 100f).toDouble()).toInt()

        val hidden =
            if (rules.hideWarmup) elapsedMinutes < warmupMinutes
            else elapsedMinutes < rules.settleMinutes ||
                (elapsedMinutes < warmupMinutes && (reported < minimum.toFloat() || reported > maximum.toFloat()))
        if (hidden) {
            quality = quality or INVALID
            rateQuality = INVALID
            glucose = 0
            secondary = 0
            rateHundredths = 0
            arrow = 0
            category = 0
            temperatureTenths = 999
            filteredGlucose = 0f
            filteredRate = 0f
        }

        val historyCount = min(31, if (lastIndex > 1) lastIndex - 1 else 0)
        val reportedIndex = if (historyDelay == 2) lastIndex else age / 15
        val firstReported = if (reportedIndex > 31) reportedIndex - 31 else 1
        return NumericResult(
            reference = reference, historyGlucose = historyGlucose, historySourceStatus = hq, rejected = false, glucose = glucose, secondaryGlucose = secondary,
            quality = quality, rateQuality = rateQuality, rateHundredths = rateHundredths, arrow = arrow, rangeCategory = category,
            temperatureTenths = temperatureTenths, measuredTemperature = temperature.takeIf { it > 0f && it < 50f }, filteredGlucose = filteredGlucose, filteredRate = filteredRate, historyCount = historyCount,
            history =
                if (historyCount == 0) Array(31) { HistoryPoint(0, 0, 0, 0f) }
                else Libre2Temporal.reportHistory(
                    previousHistory, filtered, historyCorrection, firstIndex, firstReported, historyCount, maximum, minimum, isScan,
                    firstElapsed = elapsedMinutes - age + 15L * firstReported, warmupMinutes = warmupMinutes, wearMinutes = wearMinutes, rules = rules
                )
        )
    }

    /** The factory values of the first hour or so, which later readings are compared with. */
    private fun referenceAnchors(glucose: FloatArray, status: IntArray, saved: FloatArray): FloatArray {
        val out = saved.copyOf()
        for (i in newFirstIndex until 6) {
            if (i < 3) continue
            val slot = sourceOffset + i - newFirstIndex
            if (slot < 32) out[i - 3] = if (status[slot] != 0) NO_REFERENCE else glucose[slot]
        }
        return out
    }

    private fun referenceGlucose(saved: FloatArray): Float {
        var sum = 0f
        var denominator = 0
        for (i in 0 until 3) if (saved[i] != NO_REFERENCE) {
            sum += REFERENCE_WEIGHTS[i].toFloat() * saved[i]
            denominator += REFERENCE_WEIGHTS[i]
        }
        if (denominator == 0) return 0f
        return (sum / denominator.toFloat()).let { if (it < 97f) 97f else if (it > 125f) 125f else it }
    }

    /** Writes [r] into the state. */
    fun store(r: NumericResult): Libre2State {
        for (i in 0 until 3) c.putFloat(0x34 + 4 * i, r.reference[i])
        if (!r.rejected) cacheFactoryHistory(r)
        val at = Libre2State.RESULT
        c.fill(0, at, at + RESULT_SIZE)
        c.put16(at, age)
        c.put16(at + 2, r.glucose)
        c.put16(at + 4, r.quality)
        c.put16(at + 6, r.secondaryGlucose)
        c.put16(at + 8, r.rateHundredths)
        c.put16(at + 10, r.historyCount)
        if (isScan) {
            val footerAge = c.u16(0x184)
            val framAge = c.u16(0xe)
            if (footerAge != 0 && framAge > footerAge) c.put16(at + 12, framAge - footerAge)
        }
        c.put16(at + 14, r.rateQuality)
        c.putFloat(at + 16, r.filteredGlucose)
        c.putFloat(at + 20, r.filteredRate)
        c.put32(at + 24, if (r.rejected) 1 else 0)
        c.put32(at + 32, r.arrow.toLong())
        c.put32(at + 36, r.rangeCategory.toLong())
        c.put32(at + 40, 1)
        c.put16(at + 46, r.temperatureTenths)
        for (i in 0 until 31) {
            val p = r.history[i]
            val h = Libre2State.HISTORY + 10 * i
            c.put16(h, p.glucose)
            c.put16(h + 2, p.quality)
            c.put16(h + 4, p.minute)
            c.putFloat(h + 6, p.filteredGlucose)
        }
        return Libre2State.sealed(c)
    }

    /** 320 quarters of an hour of factory glucose, one byte each. Kept for the layout; this code does not read it. */
    private fun cacheFactoryHistory(r: NumericResult) {
        val known = c.u16(0x32)
        for (i in 0 until 32) {
            val index = firstIndex + i
            if (index > lastIndex) break
            if (index <= known) continue
            val previous = c.u16(0x32)
            for (g in previous + 1 until index) c[0x40 + (g - 1) % 320] = 0xff.toByte()
            if (index > previous) c.put16(0x32, index)
            val rounded = lround(r.historyGlucose[i].toDouble()).toInt().toShort().toInt()
            val shifted = (rounded + 128).toShort().toInt()
            c[0x40 + (index - 1) % 320] = if (r.historySourceStatus[i] != 0) 0xff.toByte() else shifted.coerceIn(0, 254).toByte()
        }
    }

    companion object {

        const val WEAR_GRACE_MINUTES = 12 * 60
        const val FINAL_SCAN_GRACE_MINUTES = 24 * 60
        private const val SENSOR_ERROR_BITS = 0x45
        private const val RESULT_SIZE = 0x168
        private val REFERENCE_WEIGHTS = intArrayOf(11, 6, 1)

        /** The last quarter of an hour the sensor has finished at [minute]; it needs two minutes more for it. */
        fun completedHistoryIndex(minute: Int): Int = if (minute < 2) 0 else (minute - 2) / 15
    }
}
