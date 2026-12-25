package app.aaps.plugins.source

import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.DoubleNonKey
import app.aaps.core.keys.LongNonKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.objects.aps.LibreCalibration
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * autoISF: 1 minute values of Libre 2/3 are calibrated with the offset and slope of the Libre special settings and
 * smoothed with a 1st order exponential filter. It is the same for the values from xDrip+ and for those AAPS reads from
 * the sensor itself, so the settings of the user mean the same with both.
 */
object LibreOneMinuteFilter {

    /** @param calibrated with the user's offset and slope. @param smoothed that value after the filter. */
    class Result(val calibrated: Double, val smoothed: Double, val effectiveAlpha: Double)

    /** With offset and slope only, for a value of the history: the filter must see the values in the order of time. */
    fun calibrated(preferences: Preferences, units: GlucoseUnit, mgdl: Double): Double {
        val offsetMgdl = preferences.get(DoubleKey.FslCalOffset) * if (units == GlucoseUnit.MMOL) Constants.MMOLL_TO_MGDL else 1.0
        return max(LOWEST, mgdl * preferences.get(DoubleKey.FslCalSlope) + offsetMgdl)
    }

    /** @param intervalMinutes how often the source gives a value. A longer time since the last one means less smoothing. */
    fun next(preferences: Preferences, units: GlucoseUnit, mgdl: Double, timestamp: Long, now: Long, intervalMinutes: Double = 1.0): Result {
        LibreCalibration.handleTrigger(preferences, now)
        val calibrationMinutes = LibreCalibration.remainingMinutes(preferences, now)
        val factor = preferences.get(DoubleKey.FslSmoothAlpha)
        val lastSmooth = preferences.get(DoubleNonKey.FslLastSmooth)
        val elapsedMinutes = (timestamp - preferences.get(LongNonKey.FslSmoothLastTimeRaw)) / 60000.0
        val calibrated = calibrated(preferences, units, mgdl)
        // No smoothing just after the start of a calibration, and less smoothing after a gap
        val effectiveAlpha =
            if (LibreCalibration.DURATION_MINUTES - calibrationMinutes < 2 && !preferences.get(BooleanKey.FslCalibrationEnd)) 1.0
            else min(1.0, factor + (1.0 - factor) * (max(0.0, elapsedMinutes - intervalMinutes) / (MAX_GAP_MINUTES - intervalMinutes)).pow(2.0))
        // exponential smoothing, see https://en.wikipedia.org/wiki/Exponential_smoothing
        val smooth = if (lastSmooth > 0.0) lastSmooth + effectiveAlpha * (calibrated - lastSmooth) else calibrated
        preferences.put(DoubleNonKey.FslLastRaw, calibrated)
        preferences.put(DoubleNonKey.FslLastSmooth, smooth)
        preferences.put(LongNonKey.FslSmoothLastTimeRaw, timestamp)
        return Result(calibrated, smooth, effectiveAlpha)
    }

    private const val LOWEST = 40.0
    private const val MAX_GAP_MINUTES = 20.0
}
