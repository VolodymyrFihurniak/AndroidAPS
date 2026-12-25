package app.aaps.plugins.nativecgm.driver

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** What went wrong with a sensor, the same words for every family. */
@Serializable
enum class SensorErrorKind {

    // Connecting it
    SCAN_MOVED,
    SCAN_NOT_STARTED,
    SCAN_NO_BLUETOOTH,
    SCAN_NOT_SUPPORTED,
    SCAN_OVER,

    // The link
    BLUETOOTH_OFF,

    /** The app may not use Bluetooth. */
    NOT_ALLOWED,

    /** The sensor was not found, or did not take the link. */
    NOT_FOUND,
    LINK_LOST,

    /** The link is up, and nothing comes. */
    SILENT,
    LOGIN_REFUSED,

    /** So many refused logins that the driver asks for a scan. */
    NEEDS_SCAN,

    // The messages and values
    DAMAGED,
    PHONE_CLOCK,
    TOO_COLD,
    TOO_WARM,

    /** The signal jumps, or the sensor reports a fault of its own. */
    UNSTABLE,

    /** AAPS could not store a value. */
    NOT_STORED,
    NEEDS_CALIBRATION,
    NOT_STARTED,

    /** The sensor did not take the calibration of the user. */
    CALIBRATION_REFUSED,

    // The sensor itself
    ENDED,
    FAILED
}

/** One error, or several of the same kind close together. */
@Serializable
data class SensorError(
    val kind: SensorErrorKind,
    /** What the sensor or the phone said, for whoever looks for the cause. Never a key, an address or a serial number. */
    val code: String,
    val firstMs: Long,
    val lastMs: Long,
    val count: Int
)

/**
 * The errors of the last days, the newest first, kept over a restart. The same error again and again is one entry with a
 * count, so a day without the sensor does not push out everything else.
 */
class SensorErrors(private val store: SensorStore, private val clock: () -> Long) {

    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<SensorError>> = _all

    fun add(kind: SensorErrorKind, code: String = "") {
        val now = clock()
        _all.update { with(it, kind, code, now) }
        save()
    }

    private fun with(old: List<SensorError>, kind: SensorErrorKind, code: String, now: Long): List<SensorError> {
        // Only among the entries of the last while: two kinds that take turns are two entries, not a hundred.
        val same = old.firstOrNull { it.kind == kind && now - it.lastMs in 0..TOGETHER_MS }
        val entry = same?.copy(code = code.take(CODE_LENGTH).ifEmpty { same.code }, lastMs = now, count = same.count + 1) ?: SensorError(kind, code.take(CODE_LENGTH), now, now, 1)
        return (listOf(entry) + old.filter { it !== same && now - it.lastMs < KEEP_MS }).take(MOST)
    }

    /** When it cannot be written, the list goes on in the memory: an error list must not cause an error. */
    private fun save() {
        val list = _all.value
        runCatching { store.save(JSON.encodeToString(LIST, list)) }
    }

    private fun load(): List<SensorError> = store.load()?.let { runCatching { JSON.decodeFromString(LIST, it) }.getOrNull() } ?: emptyList()

    private companion object {

        val JSON = Json { ignoreUnknownKeys = true }
        val LIST = ListSerializer(SensorError.serializer())
        const val TOGETHER_MS = 30 * 60_000L
        const val KEEP_MS = 21 * 24 * 60 * 60_000L
        const val MOST = 200
        const val CODE_LENGTH = 80
    }
}
