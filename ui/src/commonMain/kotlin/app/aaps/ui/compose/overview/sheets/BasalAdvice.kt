package app.aaps.ui.compose.overview.sheets

import androidx.compose.runtime.Immutable
import app.aaps.core.interfaces.aps.RT
import app.aaps.ui.compose.overview.chips.BolusRecommendationInput
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * autoISF build: the advice and the input check of the card "Own temp basal" in the basal sheet. All of it is plain
 * code, so it is easy to test. Nothing here sets a temp basal: the advice is only shown, and the user still confirms.
 *
 * The advice is made from the last run of the algorithm, like the advice of the Bolus card (see
 * `bolusRecommendationOf`). The algorithm already weighs IOB, COB and the trend, so its own numbers are used.
 */
enum class BasalAdviceKind {

    /** No glucose value, no run of the loop, or the run is too old */
    NONE,

    /** The prediction is in range: no change is needed */
    KEEP,

    /** Glucose or the prediction is below the low mark: do not raise the basal, and no reduction is worth a number */
    HOLD,

    /** More insulin is needed: a higher temp basal */
    RAISE,

    /** Less insulin is needed: a lower temp basal */
    LOWER,

    /** As [LOWER], with glucose or the prediction below the low mark */
    LOW
}

/** What the pump and the settings allow for a temp basal. */
@Immutable
data class TbrLimits(
    /** True when the pump takes percent, false when it takes only an absolute rate */
    val isPercentPump: Boolean = true,
    /** The step of the percent, e.g. 10 */
    val percentStep: Int = 10,
    /** The step of the absolute rate in U/h, e.g. 0.05. Used when the pump takes only an absolute rate. */
    val absoluteStep: Double = 0.05,
    /** The highest percent that may be set */
    val maxPercent: Int = 200,
    /** True when the limit of the pump is the one that counts, false when it is the max basal of the settings */
    val maxIsPump: Boolean = true
)

/** Everything the facts are made from. BG values in mg/dl. */
data class BasalAdviceInput(
    /** The newest BG, null when it is too old */
    val bgMgdl: Double?,
    /** The low mark of the overview */
    val lowMgdl: Double,
    /** The last algorithm run, null when there is none */
    val result: RT?,
    /** How old that run is */
    val resultAgeMs: Long,
    /** The insulin that may still be added before max IOB is reached, null when not known */
    val iobRoom: Double?
)

/**
 * What the last run says, the same for every duration. The numbers are mg/dl and units. The texts are filled by the
 * source, in the units of the user (empty in the pure code).
 */
@Immutable
data class BasalAdviceFacts(
    /** False when there is no usable run */
    val usable: Boolean = false,
    /** The insulin to add (plus) or to take away (minus), after the SMB of the run and within the room of max IOB */
    val neededUnits: Double = 0.0,
    /** True when BG is below the low mark now or a prediction goes below it in the next 2 hours */
    val lowGuard: Boolean = false,
    /** True when BG itself is below the low mark now */
    val bgBelowLow: Boolean = false,
    /** The prediction the need is worked out from, the lower of the minimum and the eventual BG */
    val basisMgdl: Double? = null,
    val targetMgdl: Double? = null,
    val minPredictedMgdl: Double? = null,
    /** In how many minutes the lowest predicted value comes */
    val minPredictedInMinutes: Int = 0,
    val smbUnits: Double = 0.0,
    val resultAgeMs: Long = 0L,
    val basisText: String = "",
    val targetText: String = "",
    val lowText: String = "",
    val minPredictedText: String = "",
    val minPredictedInText: String = "",
    val ageText: String = ""
)

/** The advice for one duration. */
@Immutable
data class BasalAdvice(
    val kind: BasalAdviceKind = BasalAdviceKind.NONE,
    /** The percent to set, for [BasalAdviceKind.RAISE], [BasalAdviceKind.LOWER] and [BasalAdviceKind.LOW] */
    val percent: Int = 100,
    /** U/h against the profile, minus for less */
    val deltaRate: Double = 0.0,
    /** Units over the duration against the profile, minus for less */
    val deltaUnits: Double = 0.0
) {

    val hasPercent: Boolean get() = kind == BasalAdviceKind.RAISE || kind == BasalAdviceKind.LOWER || kind == BasalAdviceKind.LOW
}

/** The part of a unit below which a change is not worth a temp basal (the smallest step of the pumps) */
internal const val ADVICE_MIN_UNITS = 0.05

/** The facts of the last run. The order of the checks is the order of the guards: no data first. */
fun basalAdviceFactsOf(input: BasalAdviceInput): BasalAdviceFacts {
    val rt = input.result
    val bg = input.bgMgdl
    if (bg == null || rt == null || input.resultAgeMs > BolusRecommendationInput.MAX_RUN_AGE_MS) return BasalAdviceFacts(resultAgeMs = input.resultAgeMs)
    val eventual = rt.eventualBG
    val target = rt.targetBG
    val sens = rt.variable_sens
    if (eventual == null || target == null || sens == null || sens <= 0.0) return BasalAdviceFacts(resultAgeMs = input.resultAgeMs)

    val curves = listOfNotNull(rt.predBGs?.IOB, rt.predBGs?.COB, rt.predBGs?.UAM, rt.predBGs?.ZT)
        .filter { it.isNotEmpty() }
        .map { curve -> curve.take(BolusRecommendationInput.LOW_GUARD_POINTS).map { it.toDouble() } }
    var minPredicted: Double? = null
    var minIndex = 0
    for (curve in curves) for ((index, value) in curve.withIndex()) {
        val lowest = minPredicted
        if (lowest == null || value < lowest) {
            minPredicted = value
            minIndex = index
        }
    }
    val basis = min(minPredicted ?: eventual, eventual)
    val smb = rt.units ?: 0.0
    val lowGuard = bg < input.lowMgdl || (minPredicted?.let { it < input.lowMgdl } ?: false)
    var needed = (basis - target) / sens
    if (needed > 0.0) {
        needed = (needed - smb).coerceAtLeast(0.0)
        input.iobRoom?.let { needed = min(needed, max(it, 0.0)) }
        // Never more insulin when glucose is low or going low
        if (lowGuard) needed = 0.0
    }
    return BasalAdviceFacts(
        usable = true,
        neededUnits = needed,
        lowGuard = lowGuard,
        bgBelowLow = bg < input.lowMgdl,
        basisMgdl = basis,
        targetMgdl = target,
        minPredictedMgdl = minPredicted,
        minPredictedInMinutes = minIndex * 5,
        smbUnits = smb,
        resultAgeMs = input.resultAgeMs
    )
}

/**
 * The advice for a temp basal of [durationMinutes]. The need is spread over the duration, so a longer time gives a
 * smaller step. The percent is always rounded down to the step of the pump, never up: an advice may give less insulin
 * than the numbers say, not more.
 */
fun basalAdviceFor(facts: BasalAdviceFacts, profileRate: Double, limits: TbrLimits, durationMinutes: Int): BasalAdvice {
    if (!facts.usable || profileRate <= 0.0 || durationMinutes <= 0) return BasalAdvice(BasalAdviceKind.NONE)
    val hours = durationMinutes / 60.0
    val exactPercent = 100.0 + facts.neededUnits / hours / profileRate * 100.0
    val percent = roundDownTbr(exactPercent, profileRate, limits).coerceIn(0, max(limits.maxPercent, 0))
    val rate = profileRate * percent / 100.0
    val deltaRate = rate - profileRate
    val deltaUnits = deltaRate * hours
    val worthIt = abs(deltaUnits) >= ADVICE_MIN_UNITS && percent != 100
    // The need is small, or the step of the pump swallows it
    if (!worthIt || (facts.neededUnits > 0.0 && percent < 100)) {
        return if (facts.lowGuard) BasalAdvice(BasalAdviceKind.HOLD) else BasalAdvice(BasalAdviceKind.KEEP)
    }
    val kind = when {
        deltaRate > 0.0 -> BasalAdviceKind.RAISE
        facts.lowGuard  -> BasalAdviceKind.LOW
        else            -> BasalAdviceKind.LOWER
    }
    return BasalAdvice(kind, percent, deltaRate, deltaUnits)
}

/** Down to the step of the pump. A pump that takes only an absolute rate is rounded as a rate. */
private fun roundDownTbr(exactPercent: Double, profileRate: Double, limits: TbrLimits): Int =
    if (limits.isPercentPump) {
        val step = max(limits.percentStep, 1)
        (floor(exactPercent / step + EPSILON) * step).toInt()
    } else {
        val step = if (limits.absoluteStep > 0.0) limits.absoluteStep else 0.01
        val rate = floor(profileRate * exactPercent / 100.0 / step + EPSILON) * step
        (rate / profileRate * 100.0).roundToInt()
    }

private const val EPSILON = 1e-9

/** What a typed value comes to. */
sealed interface TbrInput {

    /** Nothing typed yet */
    data object Empty : TbrInput

    /** Not a number, or a rate that cannot be turned into a percent */
    data object Invalid : TbrInput

    /** Above what the pump or the settings allow */
    data class TooHigh(val maxPercent: Int, val maxIsPump: Boolean) : TbrInput

    /** A good value. [snapped] is true when the pump will not take the typed value as it is, and works with [percent] and [rate]. */
    data class Ok(val percent: Int, val rate: Double, val snapped: Boolean) : TbrInput
}

/** The number in a text typed by the user. A comma or a dot may be the decimal separator. Null when it is no number. */
fun typedNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0.0 && it.isFinite() }

/**
 * Turns the typed [text] into the value the pump will get. [asRate] is true when the text is in U/h, false when it is in
 * percent. The result follows the step of the pump, so the user sees what really happens.
 */
fun tbrInputOf(text: String, asRate: Boolean, profileRate: Double, limits: TbrLimits): TbrInput {
    if (text.isBlank()) return TbrInput.Empty
    val typed = typedNumber(text) ?: return TbrInput.Invalid
    if (asRate && profileRate <= 0.0) return TbrInput.Invalid
    val typedPercent = if (asRate) typed / profileRate * 100.0 else typed
    val percent: Int
    val rate: Double
    if (limits.isPercentPump) {
        val step = max(limits.percentStep, 1)
        percent = (typedPercent / step).roundToInt() * step
        rate = profileRate * percent / 100.0
    } else {
        val step = if (limits.absoluteStep > 0.0) limits.absoluteStep else 0.01
        // No profile rate: a percent cannot be turned into a rate, so it is kept as it is
        val typedRate = if (asRate) typed else profileRate * typedPercent / 100.0
        rate = if (profileRate > 0.0) (typedRate / step).roundToInt() * step else 0.0
        percent = if (profileRate > 0.0) (rate / profileRate * 100.0).roundToInt() else typedPercent.roundToInt()
    }
    if (percent > limits.maxPercent) return TbrInput.TooHigh(limits.maxPercent, limits.maxIsPump)
    val snapped = abs(percent - typedPercent) > SNAP_TOLERANCE_PERCENT
    return TbrInput.Ok(percent, rate, snapped)
}

/** A typed 133 % is shown as snapped to 130 %, a typed 130.2 % is not. */
private const val SNAP_TOLERANCE_PERCENT = 0.5

/** The percent after one step of the pump up (+1) or down (-1) from [percent], 100 % when nothing is set yet. */
fun tbrStep(percent: Int?, direction: Int, profileRate: Double, limits: TbrLimits): Int {
    val base = percent ?: 100
    val next = if (limits.isPercentPump) {
        val step = max(limits.percentStep, 1)
        // From a value off the grid the first step goes to the grid
        val onGrid = if (direction > 0) floor(base.toDouble() / step + EPSILON).toInt() * step else ceil(base.toDouble() / step - EPSILON).toInt() * step
        onGrid + direction * step
    } else if (profileRate > 0.0) {
        val step = if (limits.absoluteStep > 0.0) limits.absoluteStep else 0.01
        val rate = profileRate * base / 100.0 + direction * step
        (rate / profileRate * 100.0).roundToInt()
    } else base + direction
    return next.coerceIn(0, max(limits.maxPercent, 0))
}

/**
 * The warning for a typed [percent] ("" when there is none): glucose is low and the value raises the basal, or the
 * value is far from the advice. Only a warning, the user may still go on.
 */
fun tbrWarningOf(percent: Int, hours: Double, profileRate: Double, facts: BasalAdviceFacts?, advice: BasalAdvice): TbrWarning {
    if (facts != null && facts.usable && facts.lowGuard && percent > 100) return TbrWarning.LOW
    if (!advice.hasPercent || profileRate <= 0.0) return TbrWarning.NONE
    val typedUnits = (profileRate * percent / 100.0 - profileRate) * hours
    val diff = typedUnits - advice.deltaUnits
    if (abs(diff) <= ADVICE_FAR_UNITS) return TbrWarning.NONE
    return if (diff > 0.0) TbrWarning.MORE else TbrWarning.LESS
}

/** A value this far (in units over the duration) from the advice gets a warning */
internal const val ADVICE_FAR_UNITS = 0.5

enum class TbrWarning { NONE, LOW, MORE, LESS }
