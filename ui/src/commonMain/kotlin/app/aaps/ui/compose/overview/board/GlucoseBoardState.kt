package app.aaps.ui.compose.overview.board

import androidx.compose.runtime.Immutable
import app.aaps.core.data.model.RM
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.overview.graph.BgInfoData
import app.aaps.core.interfaces.overview.graph.BgRange
import app.aaps.ui.compose.overview.chips.BasalCardState
import app.aaps.ui.compose.overview.chips.BasalDirection
import app.aaps.ui.compose.overview.chips.BasalStatus
import kotlin.math.roundToInt

/*
 * autoISF build: the glucose board, the coloured top of the home screen and of the screens where a dose is entered.
 * Worked out here without any text, colour or Android, so every state can be tested on its own. It only reads what
 * AAPS already stored, and decides nothing about insulin.
 */

/** What the board says at the first look. */
enum class BoardKind {

    /** AAPS never had a reading, or the newest one is not known yet */
    NO_DATA,

    /** The newest reading is older than [BoardRules.LOST_MS]: the glucose now is not known, so no value is shown large */
    LOST,

    /** The newest reading is old, but not lost yet. The value is shown as old: without a colour of a range */
    STALE,
    LOW,
    HIGH,
    IN_RANGE
}

/** True while the value of the board is the glucose now. Only then it has the colour of a range and a forecast. */
val BoardKind.isLive: Boolean get() = this == BoardKind.LOW || this == BoardKind.HIGH || this == BoardKind.IN_RANGE

object BoardRules {

    /** Sensors send every 5 minutes. One missed reading is normal, three are a lost signal. */
    const val LOST_MS = 15 * 60_000L

    /** A run of the algorithm older than this says nothing about now. The loop runs every 5 minutes. */
    const val RUN_MAX_AGE_MS = 15 * 60_000L

    /** The forecast of the board looks this far ahead */
    const val FORECAST_MINUTES = 30

    /** The prediction curves have a point every 5 minutes */
    const val CURVE_STEP_MS = 5 * 60_000L

    /** The scale of the board, mg/dl: 2 to 16 mmol/l. A higher high mark makes it longer. */
    const val SCALE_MIN = 36.0
    const val SCALE_MAX = 288.0
}

/** What the board is built from. Glucose in mg/dl. */
data class BoardInput(
    val now: Long,
    val bg: BgInfoData?,
    /** The value of [bg] in mg/dl ([BgInfoData.bgValue] is in the units of the user) */
    val bgMgdl: Double?,
    val lowMgdl: Double,
    val highMgdl: Double,
    /** The last run of the algorithm, null without one */
    val run: RT? = null,
    /** When that run was, 0 without one */
    val runAt: Long = 0L,
    /** When carbs were last entered: a run before that does not know them, so its advice to eat is old */
    val lastCarbsAt: Long = 0L,
    val basal: BasalCardState? = null
)

@Immutable
data class GlucoseBoardState(
    val kind: BoardKind = BoardKind.NO_DATA,
    /** The newest reading, null when there is none */
    val bg: BgInfoData? = null,
    /** Its age, whole minutes */
    val ageMinutes: Int = 0,
    /** Places on the scale, 0 (left end) to 1 (right end) */
    val lowPlace: Float = 0f,
    val highPlace: Float = 1f,
    /** Null when the glucose now is not known */
    val valuePlace: Float? = null,
    val forecastPlace: Float? = null,
    val forecastMgdl: Double? = null,
    val forecastRange: BgRange? = null,
    /** Carbs the last run asks for, grams; 0 when none */
    val carbsNeeded: Int = 0,
    val basal: BasalCardState? = null
)

fun glucoseBoardOf(input: BoardInput): GlucoseBoardState {
    val bg = input.bg
    val span = maxOf(BoardRules.SCALE_MAX, input.highMgdl * SCALE_ROOM) - BoardRules.SCALE_MIN
    fun place(mgdl: Double) = ((mgdl - BoardRules.SCALE_MIN) / span).toFloat().coerceIn(0f, 1f)
    val empty = GlucoseBoardState(lowPlace = place(input.lowMgdl), highPlace = place(input.highMgdl), basal = input.basal)
    if (bg == null || bg.timestamp <= 0L) return empty

    // A phone clock that was set back gives a reading "from the future": it counts as new
    val age = (input.now - bg.timestamp).coerceAtLeast(0L)
    val kind = when {
        age >= BoardRules.LOST_MS  -> BoardKind.LOST
        bg.isOutdated              -> BoardKind.STALE
        bg.bgRange == BgRange.LOW  -> BoardKind.LOW
        bg.bgRange == BgRange.HIGH -> BoardKind.HIGH
        else                       -> BoardKind.IN_RANGE
    }
    val state = empty.copy(kind = kind, bg = bg, ageMinutes = (age / 60_000L).toInt())
    if (!kind.isLive) return state

    val run = input.run?.takeIf { input.runAt > 0L && input.now - input.runAt <= BoardRules.RUN_MAX_AGE_MS }
    val forecast = run?.let { forecastMgdl(it, input.now - input.runAt) }
    return state.copy(
        valuePlace = input.bgMgdl?.let { place(it) },
        forecastPlace = forecast?.let { place(it) },
        forecastMgdl = forecast,
        forecastRange = forecast?.let {
            when {
                it < input.lowMgdl  -> BgRange.LOW
                it > input.highMgdl -> BgRange.HIGH
                else                -> BgRange.IN_RANGE
            }
        },
        carbsNeeded = run?.carbsReq?.takeIf { it > 0 && input.lastCarbsAt < input.runAt } ?: 0
    )
}

/** The curve the algorithm leans on: COB while carbs are on board, else UAM, else IOB. The same as in the bolus advice. */
internal fun mainCurve(run: RT): List<Int> =
    (run.predBGs?.COB?.takeIf { (run.COB ?: 0.0) > 0.0 } ?: run.predBGs?.UAM ?: run.predBGs?.IOB).orEmpty()

/** The point of the main curve [BoardRules.FORECAST_MINUTES] from now. Null when the curve does not reach that far. */
private fun forecastMgdl(run: RT, runAgeMs: Long): Double? {
    val ahead = runAgeMs.coerceAtLeast(0L) + BoardRules.FORECAST_MINUTES * 60_000L
    return mainCurve(run).getOrNull((ahead.toDouble() / BoardRules.CURVE_STEP_MS).roundToInt())?.toDouble()
}

/** What the basal line of the board says. The words are in `GlucoseBoard`. */
enum class BoardBasal { PROFILE, RAISED, LOWERED, STOPPED, TEMP, SUSPENDED_BY_PUMP, PUMP_DISCONNECTED, NO_RECENT_DATA, NO_PROFILE }

fun boardBasalOf(basal: BasalCardState): BoardBasal = when (basal.status) {
    BasalStatus.PROFILE           -> BoardBasal.PROFILE
    BasalStatus.SUSPENDED_BY_PUMP -> BoardBasal.SUSPENDED_BY_PUMP
    BasalStatus.PUMP_DISCONNECTED -> BoardBasal.PUMP_DISCONNECTED
    BasalStatus.NO_RECENT_DATA    -> BoardBasal.NO_RECENT_DATA
    BasalStatus.NO_PROFILE        -> BoardBasal.NO_PROFILE

    BasalStatus.TBR               -> when {
        (basal.rate ?: 0.0) <= 0.0               -> BoardBasal.STOPPED
        basal.direction == BasalDirection.HIGHER -> BoardBasal.RAISED
        basal.direction == BasalDirection.LOWER  -> BoardBasal.LOWERED
        else                                     -> BoardBasal.TEMP
    }
}

/** What the pill of the loop says after the name of the mode. */
enum class BoardLoop {

    /** The loop works on data: when it last ran */
    RAN,

    /** The loop is on, but it has no glucose now, or it did not run for long */
    NO_DATA,

    /** Paused or off: the name of the mode says it all */
    MODE_ONLY
}

fun boardLoopOf(mode: RM.Mode?, kind: BoardKind, runIsOld: Boolean): BoardLoop = when (mode) {
    RM.Mode.CLOSED_LOOP, RM.Mode.CLOSED_LOOP_LGS, RM.Mode.OPEN_LOOP ->
        if (kind == BoardKind.LOST || kind == BoardKind.NO_DATA || runIsOld) BoardLoop.NO_DATA else BoardLoop.RAN

    else                                                            -> BoardLoop.MODE_ONLY
}

/** Room right of the high mark when it is so high that the usual scale would end at it */
private const val SCALE_ROOM = 1.15
