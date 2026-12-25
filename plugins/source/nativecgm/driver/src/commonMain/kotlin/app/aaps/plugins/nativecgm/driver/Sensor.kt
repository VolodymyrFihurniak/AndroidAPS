package app.aaps.plugins.nativecgm.driver

import kotlinx.coroutines.flow.StateFlow

/** The sensors this module talks to by itself. One entry is added with each driver. */
enum class SensorFamily { LIBRE_2, LIBRE_3, DEXCOM_G7, MEDTRUM_NANO, CARESENS_AIR, ACCU_CHEK_SMARTGUIDE, SINOCARE_ICAN, SIBIONICS, AIDEX, ANYTIME, GLUTEC }

/** One glucose value of a sensor. */
data class SensorReading(
    /** When the sensor measured it, by the sensor's own minute counter. Never when it arrived. */
    val timeMs: Long,
    val mgdl: Double,
    /** mg/dL a minute, or null when the sensor does not know it. */
    val ratePerMinute: Double?,
    /** From the sensor's history, to fill a gap in which the phone heard nothing. */
    val fromHistory: Boolean
)

/** What the sensor in use does now, in the words of the user. */
enum class SensorPhase {

    /** Known, and no link yet since the driver started. */
    CONNECTING,

    /** Started less than its warm-up ago: no values yet. */
    WARMING_UP,
    WORKING,

    /** The link works, and the sensor or the checks give no usable value. See [SensorProblem]. */
    NO_VALUE,

    /** Nothing was heard for a while. The driver goes on trying. */
    SIGNAL_LOST,

    /** The sensor does not take the login of this phone any more: another app or phone has taken it. It must be scanned again. */
    NEEDS_SCAN,

    /** Its time is over. */
    ENDED,

    /** It has stopped itself. */
    FAILED
}

/** Why there is no value now, as far as it is known. */
enum class SensorProblem {

    /** The skin under the sensor is too cold for a right value. */
    TOO_COLD,

    /** The skin under the sensor is too warm for a right value. */
    TOO_WARM,

    /** The signal jumps, or the sensor reports a fault of its own. It often passes by itself. */
    UNSTABLE,

    /** The time on the phone does not fit the sensor. */
    PHONE_CLOCK,

    /** It gives no value until the user calibrates it with a fingerstick. */
    NEEDS_CALIBRATION,

    /** It was not started, or not with the maker's app, which gives it its factory calibration. */
    NOT_STARTED
}

/** What the user should know about the values of this sensor, all the time it is used. */
enum class SensorHint {

    /** The code of the sensor does not say how strong its signal is, so the maker's default stands in. The values can be wrong. */
    UNKNOWN_SENSITIVITY,

    /** The maker's app corrects its values with fingersticks. Here they are as the sensor sends them. */
    WITHOUT_CORRECTION
}

/** All a screen needs to show the sensor. */
data class SensorSnapshot(
    val family: SensorFamily,
    /** The sensor's own name, as Libre 2 Plus. */
    val model: String,
    val serial: String,
    val phase: SensorPhase,
    /** Whether a Bluetooth link is up now. */
    val linked: Boolean,
    val startedAtMs: Long,
    val warmupEndsAtMs: Long,
    val endsAtMs: Long,
    val lastReading: SensorReading?,
    /** When the sensor sent something last, also when there was no value in it. */
    val lastContactMs: Long?,
    val problem: SensorProblem? = null,
    /** Since when there is a [problem]. */
    val problemSinceMs: Long? = null,
    /** The temperature under the sensor in degrees Celsius, when the sensor measures it. */
    val temperature: Double? = null,
    val hint: SensorHint? = null
)

/** A driver of one sensor family. */
interface SensorDriver {

    val family: SensorFamily

    /** The sensor in use, or null when none is paired. */
    val snapshot: StateFlow<SensorSnapshot?>

    /** Keeps the link to the paired sensor, until it is cancelled. */
    suspend fun run()

    /** Ends the link and forgets the sensor. */
    suspend fun forget()

    /** Whether the sensor itself can be calibrated with a fingerstick. */
    val takesCalibration: Boolean get() = false

    /** Gives the sensor a fingerstick of [mgdl]. It takes it with its next message; when it refuses, that is an error. */
    suspend fun calibrate(mgdl: Double) = Unit
}

/** Where a driver keeps its sensor. The keys of the sensor are in it, so it must not be exported or logged. */
interface SensorStore {

    fun load(): String?

    /** Written when this returns. */
    fun save(value: String?)
}

/** Keeps the phone awake for a short work that must not wait until it wakes up by itself. */
interface KeepAwake {

    suspend fun <T> during(work: suspend () -> T): T

    object None : KeepAwake {

        override suspend fun <T> during(work: suspend () -> T): T = work()
    }
}
