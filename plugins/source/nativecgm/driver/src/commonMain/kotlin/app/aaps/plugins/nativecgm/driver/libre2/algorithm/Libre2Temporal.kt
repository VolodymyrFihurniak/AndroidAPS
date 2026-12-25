/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Glucose at one quarter of an hour of the history. */
internal class TemporalSample(val glucose: Float, val status: Int)

/** A history point as it is kept and shown. Quality 0 is a good one, [MISSING] one that was never there. */
internal class HistoryPoint(val glucose: Int, val quality: Int, val minute: Int, val filteredGlucose: Float) {

    companion object {

        const val MISSING = 0xffff
        fun missing(minute: Int) = HistoryPoint(0, MISSING, minute, 0f)
    }
}

internal class CurrentQuality(
    /** What the slope estimates say about the reading: not 0 when they disagree, when there is none, or when the history around now is flagged. */
    val glucoseStatus: Int,
    val rateDisagreement: Int,
    val contextStatus: Int,
    val rateStatus: IntArray
)

internal class CurrentEstimates(val filteredGlucose: Float, val filteredRate: Float, val reportedRate: Float)

/** The filters over time: from calibrated samples to the glucose now, its rate of change and the history. */
internal object Libre2Temporal {

    private val PROJECTION_FAR = floatArrayOf(-3.24f, -3.37f, -4.01f, -5.83f, -6.44f, -6.08f, -7.38f, -7.47f, -7.64f, -6.9f, -6.52f, -5.67f, -3.82f, -4.63f, -5.73f)
    private val PROJECTION_NEAR = floatArrayOf(16.77f, 17.46f, 18.67f, 20.93f, 22.33f, 22.74f, 24.39f, 25.08f, 25.57f, 25.34f, 25.99f, 25.34f, 24.11f, 25.51f, 27.06f)
    private val RATE_FAR = floatArrayOf(-.324f, -.337f, -.401f, -.583f, -.644f, -.608f, -.738f, -.747f, -.764f, -.69f, -.652f, -.567f, -.382f, -.463f, -.573f)
    private val RATE_NEAR = floatArrayOf(1.477f, 1.546f, 1.667f, 1.893f, 2.033f, 2.074f, 2.239f, 2.308f, 2.357f, 2.334f, 2.399f, 2.334f, 2.211f, 2.351f, 2.506f)
    private val GLUCOSE_WEIGHT = intArrayOf(92, 91, 91, 90, 89, 88, 88, 87, 86, 85, 85, 84, 83, 82, 82)
    private val RATE_WEIGHT = intArrayOf(92, 91, 91, 90, 89, 88, 88, 87, 86, 86, 85, 83, 83, 82, 82)

    private val LAG1 = intArrayOf(15, 7, 12)
    private val LAG2 = intArrayOf(6, 2, 4)
    private val RATE_C1 = floatArrayOf(.217f, 1.054f, .634f)
    private val RATE_C2 = floatArrayOf(1.02f, .169f, .585f)
    private val RATE_W = floatArrayOf(91f, 90f, 91f)
    private val TREND_C1 = floatArrayOf(14f, 12f, 13f)
    private val TREND_C2 = floatArrayOf(6f, 4f, 7f)

    private fun rateInRange(rate: Float) = rate >= -5f && rate <= 5.5f

    // ---- the history ----

    private class Fit(val slope: Float, val intercept: Float, val status: Int, val weight: Float)

    private fun fit(v: FloatArray, q: IntArray, index: Int, mode: Int): Fit {
        val first = max(0, index + mode - 2)
        var last = index + mode
        if (last > 36) last--
        var coordinate = if (mode == 0) -30 else if (mode == 1) -15 else 0
        var sumX = 0f
        var sumXX = 0f
        var sumY = 0f
        var sumXY = 0f
        var count = 0
        for (j in first..last) {
            if (q[j] == 0) {
                val x = coordinate.toFloat()
                sumX += x
                sumXX = (coordinate * coordinate).toFloat() + sumXX
                sumY = v[j] + sumY
                sumXY = x * v[j] + sumXY
                count++
            }
            coordinate += 15
        }
        var inverse = count.toFloat() * sumXX - sumX * sumX
        if (inverse != 0f) inverse = 1f / inverse
        val slope = (count.toFloat() * sumXY - sumX * sumY) * inverse
        val intercept = (sumY * sumXX - sumXY * sumX) * inverse
        var weight = 0f
        if (count >= 2) weight = if (mode == 1) (if (count == 2) 3f else 4f) else if (count == 2) .5f else 1f
        if (slope > 5.5f || slope < -5f) weight = 0f
        return Fit(slope, intercept, if (count < 2) INVALID else 0, weight)
    }

    fun filterHistory(v: FloatArray, q: IntArray): Array<TemporalSample> {
        val padded = FloatArray(40)
        val quality = IntArray(40) { INVALID }
        for (i in 0 until 32) {
            padded[i + 2] = v[i]
            quality[i + 2] = q[i] or (if (v[i] > 0f) 0 else INVALID)
        }
        return Array(32) { i ->
            val a = fit(padded, quality, i + 2, 0)
            val b = fit(padded, quality, i + 2, 1)
            val c = fit(padded, quality, i + 2, 2)
            val bridgeWeight = if (a.status == 0 && c.status == 0 && (a.weight > 0f || c.weight > 0f)) 4f else 0f
            val bridge = (a.intercept + c.intercept) * .5f
            val denominator = ((a.weight + b.weight) + c.weight) + bridgeWeight
            val numerator = ((a.intercept * a.weight + b.intercept * b.weight) + c.intercept * c.weight) + bridge * bridgeWeight
            val slopes = floatArrayOf(a.slope, b.slope, c.slope, (a.slope + c.slope) * .5f)
            val weights = floatArrayOf(a.weight, b.weight, c.weight, bridgeWeight)
            var any = false
            var low = 0f
            var high = 0f
            for (j in 0 until 4) if (weights[j] > 0f) {
                if (!any) {
                    low = slopes[j]
                    high = slopes[j]
                    any = true
                } else {
                    if (slopes[j] < low) low = slopes[j]
                    if (slopes[j] > high) high = slopes[j]
                }
            }
            val glucose = if (denominator > 0f) numerator / denominator else 0f
            if (glucose > 0f && !(any && high - low > 5f)) TemporalSample(glucose, 0)
            else TemporalSample(0f, q[i] or INVALID)
        }
    }

    /** True when the history moves more than 10 mg/dL a minute on average: no sensor under the skin does that. */
    fun historyChangesTooFast(v: FloatArray, q: IntArray, last: Int): Boolean {
        val ring = FloatArray(4) { NO_REFERENCE }
        var first = -1
        var previous = -1
        var n = 0
        for (i in 0..min(31, last)) {
            if (q[i] != 0) continue
            if (first < 0) first = i
            if (previous >= 0 && i - previous <= 4) {
                ring[n % 4] = abs(v[i] - v[previous]) / (15 * (i - previous)).toFloat()
                n++
            }
            previous = i
            if (i < first + 7) continue
            var sum = 0f
            var count = 0
            for (r in ring) if (r != NO_REFERENCE) {
                sum += r
                count++
            }
            if (count != 0 && sum / count.toFloat() > 10f) return true
        }
        return false
    }

    // ---- projections ----

    /** Glucose projected from three samples, at [i] and at the two lags. Null when one of them is flagged. */
    private fun project(v: FloatArray, q: IntArray, i: Int, lag1: Int, lag2: Int, spacing: Int, c1: Float, c2: Float): Float? {
        val a = i - lag1 / spacing
        val b = i - lag2 / spacing
        if (q[i] or q[a] or q[b] != 0) return null
        val current = v[i]
        var correction = 0f
        if (current >= 18f && current < 500f) {
            val delta = (current - v[b]) * (c2 / lag2.toFloat()) + (current - v[a]) * (c1 / lag1.toFloat())
            val limit = if (current < 55f) ((current - 18f) * 40f) / 37f else if (current < 160f) 40f else ((500f - current) * 40f) / 340f
            val magnitude = abs(delta)
            correction = if (magnitude < limit) magnitude else limit
            if (delta < 0f) correction = -correction
        }
        return correction + current
    }

    private fun projectHistory(v: FloatArray, q: IntArray, i: Int, mode: Int): Float? = when (mode) {
        0    -> project(v, q, i, -15, 15, 15, .53f, 14.33f)
        1    -> project(v, q, i, -15, -30, 15, 15.89f, -1.21f)
        else -> project(v, q, i, 15, 30, 15, 14.77f, -3.24f)
    }

    // ---- now ----

    fun currentQuality(trend: FloatArray, flags: IntArray, history: Array<TemporalSample>, age: Int, ti: Int, hi: Int, requireHistory: Boolean): CurrentQuality {
        val rate = FloatArray(4)
        val status = IntArray(4)
        for (m in 0 until 3) {
            if (ti < LAG1[m] || ti < LAG2[m]) status[m] = INVALID
            else {
                status[m] = flags[ti] or flags[ti - LAG1[m]] or flags[ti - LAG2[m]]
                if (status[m] == 0) rate[m] = trendRate(trend, ti, m)
            }
            if (status[m] == 0 && !rateInRange(rate[m])) status[m] = INVALID
        }
        if (hi < 2) status[3] = INVALID
        else {
            if (history[hi].status or history[hi - 1].status or history[hi - 2].status != 0) status[3] = INVALID
            else rate[3] = historyRate(history[hi].glucose, history[hi - 1].glucose, history[hi - 2].glucose, age % 15)
            if (status[3] == 0 && !rateInRange(rate[3])) status[3] = INVALID
        }
        var any = false
        var low = 0f
        var high = 0f
        for (i in 0 until 4) if (status[i] == 0) {
            if (!any) {
                low = rate[i]
                high = rate[i]
                any = true
            } else {
                if (rate[i] < low) low = rate[i]
                if (rate[i] > high) high = rate[i]
            }
        }
        val spread = high - low
        val historyStatus = if (requireHistory) status[3] else 0
        return CurrentQuality(
            glucoseStatus = (if (!any || spread > 6f) INVALID else 0) or historyStatus,
            rateDisagreement = if (any && spread > 3f) INVALID else 0,
            contextStatus = (if (!any) INVALID else 0) or historyStatus,
            rateStatus = status
        )
    }

    private fun trendRate(v: FloatArray, i: Int, m: Int): Float =
        (v[i] - v[i - LAG2[m]]) * (RATE_C2[m] / LAG2[m].toFloat()) + (v[i] - v[i - LAG1[m]]) * (RATE_C1[m] / LAG1[m].toFloat())

    private fun historyRate(now: Float, before: Float, before2: Float, phase: Int): Float =
        (now - before) * (RATE_NEAR[phase] / 15f) + (now - before2) * (RATE_FAR[phase] / 30f)

    /** How much the reading before counts, by the minutes since it. */
    private fun filterWeights(gap: Int): Pair<Float, Float> {
        if (gap == 0) return 0f to 1f
        if (gap >= 16) return 1f to 0f
        val n = PREVIOUS_WEIGHT[gap].toFloat()
        val d = n + 120f
        return 120f / d to n / d
    }

    fun estimateNow(
        trend: FloatArray, flags: IntArray, history: Array<TemporalSample>, age: Int, trendIndex: Int, historyIndex: Int,
        previousGlucose: Float, previousRate: Float, gap: Int, correction: Float, previousRateQuality: Int
    ): CurrentEstimates {
        val tv = FloatArray(48)
        val hv = FloatArray(48)
        val tq = IntArray(48) { INVALID }
        val hq = IntArray(48) { INVALID }
        for (i in 0 until 16) {
            tv[i + 15] = trend[i]
            tq[i + 15] = flags[i]
        }
        for (i in 0 until 32) {
            hv[i + 2] = history[i].glucose
            hq[i + 2] = history[i].status
        }
        val ti = trendIndex + 15
        val hi = historyIndex + 2
        val phase = age % 15
        val quality = currentQuality(trend, flags, history, age, trendIndex, historyIndex, requireHistory = true)
        var sum = 0f
        var weight = 0f
        var rateSum = 0f
        var rateWeight = 0f
        project(hv, hq, hi, 30, 15, 15, PROJECTION_FAR[phase], PROJECTION_NEAR[phase])?.let {
            weight = GLUCOSE_WEIGHT[phase].toFloat()
            sum = it * weight
        }
        if (hq[hi] or hq[hi - 1] or hq[hi - 2] == 0) {
            val r = historyRate(hv[hi], hv[hi - 1], hv[hi - 2], phase)
            if (rateInRange(r)) {
                rateWeight = RATE_WEIGHT[phase].toFloat()
                rateSum = r * rateWeight
            }
        }
        for (m in 0 until 3) {
            val projected = project(tv, tq, ti, LAG1[m], LAG2[m], 1, TREND_C1[m], TREND_C2[m])
            if (projected != null && quality.rateStatus[m] == 0) {
                sum += projected * 91f
                weight += 91f
            }
            if (tq[ti] or tq[ti - LAG1[m]] or tq[ti - LAG2[m]] == 0) {
                val r = trendRate(tv, ti, m)
                if (rateInRange(r)) {
                    rateSum += r * RATE_W[m]
                    rateWeight += RATE_W[m]
                }
            }
        }
        if (tq[ti] == 0) {
            sum += tv[ti] * 10f
            weight += 10f
        }
        val projectedGlucose = if (weight > 0f) sum / weight + correction else 0f
        val projectedRate = if (rateWeight > 0f) rateSum / rateWeight else 0f
        val (current, previous) = filterWeights(gap)
        val filteredRate = if (previousGlucose > 0f && previousRateQuality == 0) previous * previousRate + current * projectedRate else projectedRate
        return CurrentEstimates(
            filteredGlucose = if (previousGlucose > 0f) previous * previousGlucose + current * projectedGlucose else projectedGlucose,
            filteredRate = filteredRate,
            reportedRate = compressRate(filteredRate)
        )
    }

    private fun compressRate(rate: Float): Float {
        val magnitude = abs(rate)
        if (magnitude <= 1.25f) return .8f * rate
        if (magnitude >= 2f) return rate
        val result = ((magnitude.toDouble() - 1.25) * 1.3333333730697632 + 1.0).toFloat()
        return if (rate < 0f) -result else result
    }

    /** 1 falls fast, 2 falls, 3 steady, 4 rises, 5 rises fast. */
    fun arrow(rate: Float): Int = if (rate < -2f) 1 else if (rate < -1f) 2 else if (rate <= 1f) 3 else if (rate <= 2f) 4 else 5

    /** Which side of the target range the glucose is on, now (1, 5) or in 15 minutes (2, 4). Kept in the saved state only. */
    fun rangeCategory(glucose: Float, rate: Float, shown: Int, quality: Int, low: Int, high: Int): Int {
        val future = lround((rate * 15f + glucose).toDouble()).toShort().toInt()
        val initial = if (quality != 0) 0 else if (future < low) 2 else if (future > high) 4 else 3
        return if (shown < low) 1 else if (shown > high) 5 else initial
    }

    // ---- rounding ----

    fun roundUnclipped(v: Float): Int {
        val rounded = lround(v.toDouble())
        return if (rounded < 0) 0 else rounded.toFloat().toLong().toInt() and 0xffff
    }

    fun round(v: Float, maximum: Int, minimum: Int): Int {
        val n = roundUnclipped(v)
        return if (n < minimum) minimum - 1 else if (n > maximum) maximum + 1 else n
    }

    // ---- the history that is shown ----

    private fun projectReportedHistory(history: Array<TemporalSample>, correction: FloatArray): Array<TemporalSample> {
        val values = FloatArray(40)
        val flags = IntArray(40) { INVALID }
        for (i in 0 until 32) {
            values[i + 2] = history[i].glucose
            flags[i + 2] = history[i].status
        }
        return Array(31) { i ->
            var sum = 0f
            var weight = 0f
            for (m in 0 until 3) projectHistory(values, flags, i + 2, m)?.let {
                val w = if (m == 2) 92f else 94f
                sum += it * w
                weight += w
            }
            if (history[i].status == 0) {
                sum += history[i].glucose * 75f
                weight += 75f
            }
            if (weight > 0f) TemporalSample(Libre2Calibration.scanCurve(sum / weight + correction[i]).let { if (it < 0f) 0f else it }, 0)
            else TemporalSample(0f, history[i].status or INVALID)
        }
    }

    /**
     * The 31 history points, the oldest first. A point that is known already is kept as it was. A scan fills all that
     * are missing, a Bluetooth frame only the newest.
     */
    fun reportHistory(
        known: Array<HistoryPoint>, history: Array<TemporalSample>, correction: FloatArray, rawFirstIndex: Int, firstIndex: Int, count: Int,
        maximum: Int, minimum: Int, isScan: Boolean, firstElapsed: Long, warmupMinutes: Int, wearMinutes: Int, rules: Libre2Rules
    ): Array<HistoryPoint> {
        val projected = projectReportedHistory(history, correction)
        val visibleFrom = if (rules.hideWarmup) warmupMinutes else rules.settleMinutes
        return Array(31) { i ->
            val index = firstIndex + i
            val minute = (15 * index) and 0xffff
            val missing = HistoryPoint.missing(minute)
            if (i >= count) return@Array missing
            val newest = i + 1 >= count
            known.firstOrNull { it.minute == minute && (it.quality != HistoryPoint.MISSING || (!isScan && !newest)) }?.let { return@Array it }
            if (!isScan && !newest) return@Array missing
            val sample =
                if (!rules.glucyCorrections) projected[i]
                // The raw window can have moved on while the reported one has not: take the sample of this point's own minute.
                else projected.getOrNull(index - rawFirstIndex) ?: return@Array missing
            val elapsed = firstElapsed + 15 * i
            val value = sample.glucose
            when {
                elapsed < visibleFrom || elapsed > wearMinutes -> HistoryPoint(0, sample.status or INVALID, minute, 0f)
                // A value below zero is no reading. It must not be stored as a very low one.
                rules.glucyCorrections && sample.status == 0 && !(value > 0f) -> HistoryPoint(0, INVALID, minute, 0f)
                elapsed < warmupMinutes && sample.status == 0 && (value < minimum.toFloat() || value > maximum.toFloat()) -> HistoryPoint(0, INVALID, minute, 0f)
                else -> HistoryPoint(if (sample.status == 0) round(value, maximum, minimum) else 0, sample.status, minute, value)
            }
        }
    }

    private val PREVIOUS_WEIGHT = intArrayOf(120, 105, 91, 78, 66, 55, 45, 36, 28, 21, 15, 10, 6, 3, 1, 0)
}
