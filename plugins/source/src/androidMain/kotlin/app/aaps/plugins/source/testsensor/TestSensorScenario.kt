package app.aaps.plugins.source.testsensor

import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.time.T
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * autoISF build: what the test sensor shows.
 *
 * A reading depends only on its time, so the curve goes on after a restart of the app and a test can check it.
 *
 * @param stored the value in the settings, do not change it
 */
enum class TestSensorScenario(val stored: String) {

    /** Normal, a meal up to about 14 mmol/l, back, a low of about 3.2 mmol/l, normal again. Repeats every 6 hours. */
    DAY("day"),
    STABLE("stable"),
    HIGH("high"),
    LOW("low"),

    /** No new readings at all, to see the "old data" state of the screens. */
    LOST("lost");

    /** Glucose in mg/dl at [timestamp], or null when this scenario gives no reading. */
    fun valueAt(timestamp: Long): Double? {
        val minute = timestamp / 60_000.0
        return when (this) {
            DAY    -> dayCurve(minute % DAY_CYCLE) + 2 * sin(minute / 7.0)
            STABLE -> 110 + 7 * sin(minute / 90.0 * 2 * PI) + 2 * sin(minute / 7.0)
            HIGH   -> 255 + 25 * sin(minute / 120.0 * 2 * PI) + 3 * sin(minute / 7.0)
            LOW    -> 61 + 5 * sin(minute / 90.0 * 2 * PI) + sin(minute / 7.0)
            LOST   -> null
        }
    }

    fun trendAt(timestamp: Long): TrendArrow {
        val current = valueAt(timestamp) ?: return TrendArrow.NONE
        val before = valueAt(timestamp - T.mins(5).msecs()) ?: return TrendArrow.NONE
        val perMinute = (current - before) / 5
        return when {
            perMinute > 3.0  -> TrendArrow.DOUBLE_UP
            perMinute > 2.0  -> TrendArrow.SINGLE_UP
            perMinute > 1.0  -> TrendArrow.FORTY_FIVE_UP
            perMinute < -3.0 -> TrendArrow.DOUBLE_DOWN
            perMinute < -2.0 -> TrendArrow.SINGLE_DOWN
            perMinute < -1.0 -> TrendArrow.FORTY_FIVE_DOWN
            else             -> TrendArrow.FLAT
        }
    }

    companion object {

        const val DAY_CYCLE = 360.0 // minutes

        /** Minute of the cycle to mg/dl. The last point is the first one again. */
        private val dayPoints = listOf(
            0.0 to 110.0, 45.0 to 115.0, 95.0 to 215.0, 125.0 to 250.0, 180.0 to 175.0, 225.0 to 120.0,
            255.0 to 78.0, 275.0 to 58.0, 290.0 to 62.0, 325.0 to 100.0, DAY_CYCLE to 110.0
        )

        fun fromStored(stored: String): TestSensorScenario = entries.firstOrNull { it.stored == stored } ?: DAY

        private fun dayCurve(minute: Double): Double {
            val next = dayPoints.indexOfFirst { it.first > minute }.coerceAtLeast(1)
            val (startMinute, startValue) = dayPoints[next - 1]
            val (endMinute, endValue) = dayPoints[next]
            val part = (1 - cos((minute - startMinute) / (endMinute - startMinute) * PI)) / 2
            return startValue + (endValue - startValue) * part
        }
    }
}
