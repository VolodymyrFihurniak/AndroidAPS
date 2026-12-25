package app.aaps.plugins.aps.learned.model

import app.aaps.plugins.aps.learned.grid.HistoryGrid
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.serialization.Serializable

/**
 * autoISF build, personal prediction: the 19 features of the linear part, for step `i` and horizon `h` (in steps).
 * The model predicts `BG(i + h) - BG(i)` as `sum of theta[k] * feature[k]`.
 *
 * - `ins*`: minus profile ISF times the insulin that acts in the window, times 1, sin, cos, sin 2x, cos 2x of the time
 *   of day. Their weights give the personal ISF multiplier by time of day.
 * - `carb_*h`: profile ISF / IC times the grams absorbed in the window with an absorption of 1, 2, 3, 4 or 6 hours.
 *   Their sum is the personal carb factor, where the weight sits says how fast carbs act.
 * - `drift*`: the hours of the window, times the same time-of-day terms: what BG does with no insulin and no carbs.
 * - `trend_*`: the BG delta now, times a curve over `h` that grows and then flattens.
 */
object LinearFeatures {

    val NAMES = listOf(
        "ins", "ins_s1", "ins_c1", "ins_s2", "ins_c2",
        "carb_1h", "carb_2h", "carb_3h", "carb_4h", "carb_6h",
        "drift", "drift_s1", "drift_c1", "drift_s2", "drift_c2",
        "trend_short_15", "trend_mid_15", "trend_mid_45", "trend_long_45"
    )

    const val INSULIN = 0
    const val CARBS = 5
    const val DRIFT = 10
    const val TREND = 15
    val SIZE = NAMES.size

    /** With no data: the profile ISF, the profile carb factor spread evenly, no drift, no trend */
    val PRIOR: DoubleArray = DoubleArray(SIZE).also { prior ->
        prior[INSULIN] = 1.0
        for (k in CARBS until DRIFT) prior[k] = 1.0 / CARB_HOURS.size
    }

    /** The carb weights must not be below 0 */
    val NON_NEGATIVE: Set<Int> = (CARBS until DRIFT).toSet()

    /**
     * How much harder the time-of-day terms of the insulin effect are pulled towards 0 than the other weights. A
     * personal ISF that swings over the day needs good evidence: in closed loop data the insulin of a meal nobody
     * entered lands in one part of the day, and a free fit then makes insulin look weak exactly there (measured: 0.40
     * of the true ISF at 20:00 on made-up days with meals nobody entered). The constant term is pulled as before, so
     * the overall personal ISF still moves with the data.
     */
    const val INSULIN_DAY_PULL = 10.0

    /** The pull of each weight towards its prior, relative to the others, for [RidgeFit.solve] */
    val PULL_FACTOR: DoubleArray = DoubleArray(SIZE) { 1.0 }.also { for (k in INSULIN + 1 until CARBS) it[k] = INSULIN_DAY_PULL }

    /** The 1, sin, cos, sin 2x, cos 2x terms of a time of day */
    fun dayTerms(angle: Double) = doubleArrayOf(1.0, sin(angle), cos(angle), sin(2 * angle), cos(2 * angle))

    /** Fills [out] with the features of step [i] and horizon [h]. BG at `i`, `i-1`, `i-3`, `i-6` should be there; a missing one gives no trend. */
    fun fill(grid: HistoryGrid, effects: Effects, i: Int, h: Int, out: DoubleArray) {
        val terms = dayTerms(grid.dayAngle[i])
        val insulin = -grid.isf[i] * effects.insulinActing(i, h)
        val csf = grid.isf[i] / grid.ic[i]
        val hours = h * 5.0 / 60.0
        for (t in 0 until 5) {
            out[INSULIN + t] = insulin * terms[t]
            out[DRIFT + t] = hours * terms[t]
        }
        CARB_HOURS.forEachIndexed { k, carbHours -> out[CARBS + k] = csf * effects.carbsAbsorbed(i, h, carbHours) }
        val short = slope(grid, i, 1)
        val mid = slope(grid, i, 3)
        val long = slope(grid, i, 6)
        out[TREND] = short * phi(h, 3.0)
        out[TREND + 1] = mid * phi(h, 3.0)
        out[TREND + 2] = mid * phi(h, 9.0)
        out[TREND + 3] = long * phi(h, 9.0)
    }

    /** BG change per step over the last [steps] steps, 0 when a value is missing */
    fun slope(grid: HistoryGrid, i: Int, steps: Int): Double {
        if (i - steps < 0) return 0.0
        val now = grid.bg[i]
        val before = grid.bg[i - steps]
        return if (now.isNaN() || before.isNaN()) 0.0 else (now - before) / steps
    }

    /** How many steps of the current movement go on after [h] steps, when it fades over [tau] steps */
    private fun phi(h: Int, tau: Double) = tau * (1.0 - exp(-h / tau))
}

/** autoISF build, personal prediction: the parts of a predicted BG change of the linear model, mg/dl */
data class LinearParts(val insulin: Double, val carbs: Double, val drift: Double, val trend: Double) {

    val sum: Double get() = insulin + carbs + drift + trend
}

/** The fitted weights of [LinearFeatures], in that order */
@Serializable
data class LinearModel(val theta: List<Double>) {

    /**
     * Predicted `BG(i + h) - BG(i)` in mg/dl, the sum of [parts]. The insulin part uses the clamped [isfMultiplier] and
     * the drift the clamped [driftPerHour], as shown to the user.
     */
    fun delta(grid: HistoryGrid, effects: Effects, i: Int, h: Int): Double = parts(grid, effects, i, h).sum

    /** What [delta] is made of, mg/dl: insulin, entered carbs, BG on its own and the trend now */
    fun parts(grid: HistoryGrid, effects: Effects, i: Int, h: Int): LinearParts {
        val x = DoubleArray(LinearFeatures.SIZE)
        LinearFeatures.fill(grid, effects, i, h, x)
        val angle = grid.dayAngle[i]
        var carbs = 0.0
        for (k in LinearFeatures.CARBS until LinearFeatures.DRIFT) carbs += theta[k] * x[k]
        var trend = 0.0
        for (k in LinearFeatures.TREND until LinearFeatures.SIZE) trend += theta[k] * x[k]
        return LinearParts(
            // x[INSULIN] is minus profile ISF times the insulin that acts
            insulin = x[LinearFeatures.INSULIN] * isfMultiplier(angle),
            carbs = carbs,
            drift = driftPerHour(angle) * h * 5.0 / 60.0,
            trend = trend
        )
    }

    /**
     * [delta] with the insulin never weaker than the profile says: the personal multiplier is floored at 1.0, the rest
     * of the curve stays as it is. The dose advice needs it, because a learned ISF below the profile makes the curve
     * end too high and would ask for more insulin than the profile would.
     */
    fun deltaAtLeastProfileIsf(grid: HistoryGrid, effects: Effects, i: Int, h: Int): Double {
        val parts = parts(grid, effects, i, h)
        // parts.insulin is x[INSULIN] (minus profile ISF times the insulin that acts) times the multiplier, which is
        // at least MIN_ISF_MULTIPLIER, so dividing by it gives the same part at the profile ISF
        val multiplier = isfMultiplier(grid.dayAngle[i])
        val atProfile = if (multiplier < 1.0) parts.insulin / multiplier else parts.insulin
        return parts.sum - parts.insulin + atProfile
    }

    /** The personal ISF is the profile ISF times this, at the time of day [angle]. Kept in 0.5..2.0. */
    fun isfMultiplier(angle: Double): Double = rawIsfMultiplier(angle).coerceIn(MIN_ISF_MULTIPLIER, MAX_ISF_MULTIPLIER)

    /** The multiplier before the limits, for the warning in the log */
    fun rawIsfMultiplier(angle: Double): Double = weighted(LinearFeatures.INSULIN, angle)

    /** The personal carb factor: 1.0 is the profile IC */
    fun carbFactor(): Double = (LinearFeatures.CARBS until LinearFeatures.DRIFT).sumOf { theta[it] }

    /** The carb weights, one per [CARB_HOURS] */
    fun carbWeights(): List<Double> = (LinearFeatures.CARBS until LinearFeatures.DRIFT).map { theta[it] }

    /** BG change per hour with no insulin and no carbs, at the time of day [angle]. Kept within [MAX_DRIFT_MGDL_PER_HOUR]. */
    fun driftPerHour(angle: Double): Double = rawDriftPerHour(angle).coerceIn(-MAX_DRIFT_MGDL_PER_HOUR, MAX_DRIFT_MGDL_PER_HOUR)

    /** The drift before the limit, for the warning in the log */
    fun rawDriftPerHour(angle: Double): Double = weighted(LinearFeatures.DRIFT, angle)

    private fun weighted(first: Int, angle: Double): Double {
        val terms = LinearFeatures.dayTerms(angle)
        return (0 until 5).sumOf { theta[first + it] * terms[it] }
    }

    companion object {

        // v2: narrower than v1 (0.3-3.0); a phone learned 0.3 from closed loop data
        const val MIN_ISF_MULTIPLIER = 0.5
        const val MAX_ISF_MULTIPLIER = 2.0

        /**
         * 1 mmol/l per hour: more than BG does on its own (the dawn effect is less). A fit with meals that were not
         * entered learned -3 mmol/l per hour on a real phone, and both curves went down while BG rose.
         */
        const val MAX_DRIFT_MGDL_PER_HOUR = 18.0
    }
}
