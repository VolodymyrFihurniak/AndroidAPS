/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

/** A raw record has five words: ADC value, temperature ADC, quality code, thermistor reference, status. */
internal const val WORDS = 5
internal const val STATUS = 4

/** The status of a record with no usable value. */
internal const val INVALID = 0x8000

/** 2^32, the mark of "no reference yet" in the saved state. */
internal const val NO_REFERENCE = 4294967296f

internal class FactoryCoefficients(val divisor: Float, val offset: Float)

/** The factory data of the sensor, read from its memory over NFC. */
internal class FactoryMetadata(
    val upper: Int,
    val lower: Int,
    val temperatureReference: Int,
    val index: Int,
    val factoryDay: Int,
    val correctionCode: Int,
    val averageDelta: Int,
    val peakDelta: Int
) {

    companion object {

        fun of(fram: ByteArray): FactoryMetadata {
            var lower = fram.u8(0x150)
            if (fram.u8(0x154) and 2 != 0) lower = -lower
            return FactoryMetadata(
                upper = fram.u8(0x151) or ((fram.u8(0x152) and 0x3f) shl 8),
                lower = lower,
                temperatureReference = (fram.u8(0x156) shr 4) or (fram.u8(0x157) shl 4),
                index = (fram.u16(2) shr 3) and 1023,
                factoryDay = fram.u16(0x144),
                correctionCode = fram.u8(2) and 7,
                averageDelta = fram.u8(0x14e) and 31,
                peakDelta = fram.u8(0x14f) and 63
            )
        }
    }
}

internal class CalibrationParameters(
    val adcUpper: Int,
    val adcLower: Int,
    val temperatureCoefficientMilli: Int,
    val glucose: FactoryCoefficients,
    val signalAverageDelta: Int,
    val signalPeakDelta: Int
)

/** From the raw records of the sensor to glucose with the factory calibration, before any filter over time. */
internal object Libre2Calibration {

    private val PARAMETERS = intArrayOf(-965071, 10500544, -1469174, 13193833)

    fun factoryCoefficients(index: Int, storageDays: Int, correctionCode: Int): FactoryCoefficients {
        if (index == 0 || index > Libre2FactoryTable.size) return FactoryCoefficients(0f, 0f)
        val p3 = PARAMETERS[3].toFloat() / 10000000f
        val p2 = PARAMETERS[2].toFloat() / 1000f
        val p1 = PARAMETERS[1].toFloat() / 10000000f
        val p0 = PARAMETERS[0].toFloat() / 1000000f
        var base = 1000f * Libre2FactoryTable.sensitivity(index)
        base = base * p1 + p0
        var intercept = Libre2FactoryTable.bias(index).toFloat() * 250f
        intercept = intercept * p3 + p2
        var adjustment = 0f
        if (storageDays > 180) {
            adjustment = (correctionCode * 2 * (storageDays - 180)).toFloat() / 30000f
            adjustment = min(adjustment, 0.1f)
        }
        return FactoryCoefficients(divisor = (1f - adjustment) * base, offset = -intercept / base)
    }

    fun ageCorrection(age: Int, enabled: Boolean): Float {
        if (!enabled || age < 60 || age > 5760) return 0f
        val exponent = -age.toDouble()
        val value = (80.0 * (AGE_SLOW.pow(exponent) - AGE_FAST.pow(exponent))).toFloat()
        return min(value, 8f)
    }

    fun earlySignalCorrection(historyIndex: Int, current: Float, history: Float, enabled: Boolean): Float {
        if (!enabled || !(current > 0f) || !(current > history)) return 0f
        var factor = 0f
        if (historyIndex in 4..96) {
            factor = historyIndex.toFloat() / -96f
            factor = (factor + 1f) * 0.3f
        }
        val correction = (current - history) * factor
        return if (correction < 36f) correction else 36f
    }

    fun lateAgeCorrection(age: Int, enabled: Boolean): Float {
        if (!enabled || age < 11520) return 0f
        val scaled = (min(age, 24480) - 11520).toFloat() * 15f
        return 0f + scaled / 12960f
    }

    /** The last curve, from the calculated value to the one that is shown. */
    fun scanCurve(input: Float): Float {
        val x = input / 37.5f
        val sixth = x.toDouble().pow(6.0).toFloat()
        val fraction = (1f - sixth) / (sixth + 1f)
        val shifted = fraction + 1f
        val scaled = shifted * 0.49f
        val slope = scaled + 1.02f
        val product = slope * input
        return product + -4f
    }

    /**
     * Calibrates [count] raw records in place: their status in [raw] is updated, [work] gets the temperatures
     * (word 1), and the result is the glucose of each record, 0 where its status is not 0.
     */
    fun calibrate(count: Int, radius: Int, work: FloatArray, raw: IntArray, parameters: CalibrationParameters, rules: Libre2Rules): FloatArray {
        if (count == 16) smoothTrend(work, raw, parameters, rules)
        else for (i in 0 until count) work[i * WORDS] = raw[i * WORDS].toShort().toFloat()

        for (i in 0 until count) {
            val at = i * WORDS
            normalizeSignal(at, work, raw, parameters)
            val temperature = temperature(at, raw)
            work[at + 1] = temperature
            val kept = classifyTemperature(at, temperature, raw, rules)
            work[at + 3] = kept
            work[at + 4] = kept
        }
        smoothTemperature(count, radius, work, raw, rules)
        return FloatArray(count) { i ->
            val at = i * WORDS
            val signal =
                if (raw[at + STATUS] != 0) 0f
                else (work[at].toDouble() * (parameters.temperatureCoefficientMilli.toDouble() / 1000.0).pow(32.5 - work[at + 3].toDouble())).toFloat()
            work[at] = signal
            if (parameters.glucose.divisor == 0f) raw[at + STATUS] = raw[at + STATUS] or INVALID
            if (raw[at + STATUS] != 0) 0f else signal / parameters.glucose.divisor + parameters.glucose.offset
        }
    }

    /** The mean of five minutes. A minute with no value of its own takes the mean of its neighbours. */
    private fun smoothTrend(work: FloatArray, raw: IntArray, parameters: CalibrationParameters, rules: Libre2Rules) {
        val samples = IntArray(20)
        val flags = IntArray(20) { INVALID }
        for (i in 0 until 16) {
            samples[i + 2] = raw[i * WORDS].toShort().toInt()
            flags[i + 2] = raw[i * WORDS + STATUS]
        }
        for (i in 0 until 16) {
            var count = 0
            var last = 0
            var pairs = 0
            var sum = 0f
            var deltaSum = 0f
            var status = 0
            for (j in i until i + 5) {
                status = status or flags[j]
                if (flags[j] != 0) continue
                sum += samples[j].toFloat()
                if (rules.rejectSignalJumps && count != 0 && last + 1 == j) {
                    val delta = abs((samples[j] - samples[last]).toFloat())
                    if (delta > (parameters.signalPeakDelta * 16).toFloat()) status = status or 8
                    deltaSum += delta
                    pairs++
                }
                last = j
                count++
            }
            val mean = if (count != 0) sum / count.toFloat() else 0f
            if (pairs != 0 && deltaSum / pairs.toFloat() > (parameters.signalAverageDelta * 16).toFloat()) status = status or 16
            if ((!rules.rejectSignalJumps || status and 24 == 0) && mean != 0f) status = 0
            work[i * WORDS] = if (status != 0) 0f else mean
            raw[i * WORDS + STATUS] = status
        }
    }

    private fun normalizeSignal(at: Int, work: FloatArray, raw: IntArray, parameters: CalibrationParameters) {
        val sample = work[at]
        when {
            raw[at + STATUS] != 0                        -> work[at] = 0f

            parameters.adcUpper == parameters.adcLower   -> {
                work[at] = 0f
                raw[at + STATUS] = INVALID
            }

            else                                         -> {
                val baseline = parameters.adcLower.toFloat()
                var value = (sample - baseline) * 65f
                value *= 1000f
                if (!(sample > baseline)) {
                    raw[at + STATUS] = INVALID
                    value = 0f
                }
                work[at] = value / (parameters.adcUpper - parameters.adcLower).toFloat()
            }
        }
    }

    /** The temperature of the thermistor in degrees. */
    private fun temperature(at: Int, raw: IntArray): Float {
        if (raw[at + STATUS] != 0) return 0f
        val numerator = raw[at + 1].toShort().toInt()
        val denominator = raw[at + 3].toShort().toInt()
        if (numerator <= 0) return 0f.also { raw[at + STATUS] = 0x1000 }
        if (denominator == 0) return 0f.also { raw[at + STATUS] = 0x0800 }
        val scaled = 72500f * numerator.toFloat()
        val ratio = scaled / denominator.toFloat()
        val resistance = ratio.toDouble() - 1000.0
        if (!(resistance > 0)) return 0f.also { raw[at + STATUS] = 0x0800 }
        val x = ln(resistance)
        val linear = 0.0001964561 * x + 0.0009180023
        val quadratic = 7.061775e-7 * x * x + linear
        val cubic = 5.283566e-8 * x * x * x + quadratic
        val temperature = (1.0 / cubic - 273.15).toFloat()
        if (temperature < 0f || temperature > 50f) raw[at + STATUS] = 0x0800
        return temperature
    }

    private fun classifyTemperature(at: Int, temperature: Float, raw: IntArray, rules: Libre2Rules): Float {
        if (raw[at + STATUS] != 0) return 0f
        if (rules.rejectTemperature) {
            if (temperature > 40f) raw[at + STATUS] = 0x2000
            else if (temperature < 20f) raw[at + STATUS] = 0x4000
        }
        return temperature
    }

    private fun smoothTemperature(count: Int, radius: Int, work: FloatArray, raw: IntArray, rules: Libre2Rules) {
        val temperatures = FloatArray(34)
        val flags = IntArray(34) { INVALID }
        for (i in 0 until count) {
            temperatures[radius + i] = work[i * WORDS + 3]
            flags[radius + i] = raw[i * WORDS + STATUS]
        }
        for (i in 0 until count) {
            var sum = 0f
            var valid = 0
            for (j in i..i + 2 * radius) if (flags[j] == 0) {
                sum += temperatures[j]
                valid++
            }
            work[i * WORDS + 3] = if (valid != 0) sum / valid.toFloat() else 0f
        }
        for (i in 0 until count) {
            val at = i * WORDS
            val status = raw[at + STATUS]
            if (work[at + 3] > 0f) raw[at + STATUS] = status and 0x87ff
            else if (rules.rejectTemperature) raw[at + STATUS] = (status and 0x6fff) or INVALID
            else {
                // 32.5 degrees, where the temperature changes nothing.
                work[at + 3] = 32.5f
                raw[at + STATUS] = status and 0x87ff
            }
        }
    }

    /** 0x1.005b06p+0 and 0x1.00a80ap+0. */
    private val AGE_SLOW = 1.0 + 0x005b06 / 16777216.0
    private val AGE_FAST = 1.0 + 0x00a80a / 16777216.0
}
