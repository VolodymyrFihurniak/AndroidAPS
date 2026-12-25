package app.aaps.plugins.nativecgm.driver.libre2.algorithm

/**
 * Which readings count as glucose.
 *
 * The calculation exists in two versions. Juggluco repeats Abbott's own checks: no value in the warm-up, none when the
 * signal jumps, when the skin is too cold or too warm, or when the estimates of the slope disagree. Glucy shows a value
 * in all of these cases and corrects some mistakes. For a person who looks at a graph that can be better. AAPS doses
 * insulin by these values, so it uses [LOOP]: every check of Abbott, and the corrections of Glucy.
 *
 * [JUGGLUCO] and [GLUCY] are here for the tests. With them this code must give exactly what the two apps calculate, so
 * a mistake of the translation cannot hide in a rule of our own.
 */
class Libre2Rules internal constructor(
    /** No sample before this minute of the sensor is used. */
    internal val settleMinutes: Int,
    /** No value before the end of the warm-up. False: a value is given when it looks like glucose. */
    internal val hideWarmup: Boolean,
    /** No value when the raw signal jumps between two minutes, or moves too much on average. */
    internal val rejectSignalJumps: Boolean,
    /** No value when the sensor is colder than 20 or warmer than 40 degrees, or gives no temperature. */
    internal val rejectTemperature: Boolean,
    /** No value when the history moves more than 10 mg/dL a minute on average. */
    internal val rejectHistoryChanges: Boolean,
    /** No value when the estimates of the slope disagree or are missing, or when the history around now is flagged. */
    internal val rejectSlopeDisagreement: Boolean,
    /** An error bit of the sensor on one record makes the whole 16 minutes of the trend invalid. */
    internal val sensorErrorStopsTrend: Boolean,
    /** Glucy's corrections: a minute with no measurement stays without a value, and a history point takes its own sample. */
    internal val glucyCorrections: Boolean
) {

    companion object {

        val LOOP = Libre2Rules(
            settleMinutes = 45, hideWarmup = true, rejectSignalJumps = true, rejectTemperature = true, rejectHistoryChanges = true,
            rejectSlopeDisagreement = true, sensorErrorStopsTrend = true, glucyCorrections = true
        )

        internal val JUGGLUCO = Libre2Rules(
            settleMinutes = 45, hideWarmup = true, rejectSignalJumps = true, rejectTemperature = true, rejectHistoryChanges = true,
            rejectSlopeDisagreement = true, sensorErrorStopsTrend = true, glucyCorrections = false
        )

        internal val GLUCY = Libre2Rules(
            settleMinutes = 10, hideWarmup = false, rejectSignalJumps = false, rejectTemperature = false, rejectHistoryChanges = false,
            rejectSlopeDisagreement = false, sensorErrorStopsTrend = false, glucyCorrections = true
        )
    }
}
