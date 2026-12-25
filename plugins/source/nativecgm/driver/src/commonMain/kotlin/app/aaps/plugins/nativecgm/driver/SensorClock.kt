package app.aaps.plugins.nativecgm.driver

/**
 * Turns the minute counter of a sensor into the time of the phone.
 *
 * A message is never early, only late: the sensor may have waited for a link. So the earliest start that the messages
 * give is the best one, and a late message does not move the readings. The sensor's minute is not exactly a minute of
 * the phone, so the start may move later by [DRIFT_PER_MINUTE_MS] for each minute.
 *
 * @param originMs the time of minute 0
 * @param atMinute the minute [originMs] was taken at
 */
data class SensorClock(val originMs: Long, val atMinute: Int) {

    fun timeOf(minute: Int): Long = originMs + minute * MINUTE_MS

    /** A message with [minute] came at [nowMs]. */
    fun heard(minute: Int, nowMs: Long): SensorClock {
        val fresh = nowMs - minute * MINUTE_MS
        val latest = originMs + DRIFT_PER_MINUTE_MS * (minute - atMinute).coerceAtLeast(0)
        // Off by more than a message can be late: the clock of the phone was changed. The sensor's counter was not.
        return if (fresh < originMs - CLOCK_CHANGED_MS || fresh > latest + CLOCK_CHANGED_MS) SensorClock(fresh, minute)
        else SensorClock(minOf(fresh, latest), minute)
    }

    companion object {

        const val MINUTE_MS = 60_000L
        private const val DRIFT_PER_MINUTE_MS = 900L
        private const val CLOCK_CHANGED_MS = 3 * MINUTE_MS

        fun first(minute: Int, nowMs: Long) = SensorClock(nowMs - minute * MINUTE_MS, minute)
    }
}
