package app.aaps.plugins.nativecgm.driver.libre2

import app.aaps.plugins.nativecgm.driver.SensorClock
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2PatchInfo
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2State
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.libreSerial
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

/**
 * A paired Libre 2: what a scan found, the login for Bluetooth and where the calculation is. It is kept over a restart.
 *
 * With [enableTime] or [login] and [uid] anyone can read the sensor by Bluetooth, so this goes to no log and no export.
 */
@Serializable
data class Libre2Sensor(
    /** The 8 bytes of the NFC id. */
    val uid: String,
    val patchInfo: String,
    val startedAtMs: Long,
    /** The state of the calculation. */
    val state: String,
    /** The Bluetooth address, when the sensor gave one. */
    val address: String? = null,
    /** First generation: the time Bluetooth was switched on at, which is part of the login. */
    val enableTime: Int = 0,
    /** First generation: how often the phone has logged in. The sensor refuses a number it has seen. */
    val unlockCount: Int = 0,
    /** Second generation: the record the sensor gave when Bluetooth was switched on. */
    val login: String? = null,
    /** The last minute of the sensor that was handled. */
    val lastMinute: Int = 0,
    val clockOriginMs: Long = 0,
    /** The minutes whose readings were given to AAPS, the newest last. Only as far back as the sensor's history goes. */
    val given: List<Int> = emptyList(),
    val lastReadingMs: Long = 0,
    val lastReadingMgdl: Double = 0.0,
    val lastContactMs: Long = 0,
    val needsScan: Boolean = false,
    val ended: Boolean = false,
    val failed: Boolean = false
) {

    val uidBytes: ByteArray get() = Base64.decode(uid)
    val patch: Libre2PatchInfo get() = Libre2PatchInfo(Base64.decode(patchInfo))
    val loginBytes: ByteArray? get() = login?.let { Base64.decode(it) }
    val serial: String get() = libreSerial(patch.family, uidBytes)
    val streaming: Boolean get() = if (patch.generation == 2) login != null else enableTime != 0
    val endsAtMs: Long get() = startedAtMs + patch.wearMinutes * SensorClock.MINUTE_MS
    val warmupEndsAtMs: Long get() = startedAtMs + patch.warmupMinutes * SensorClock.MINUTE_MS

    val model: String get() = modelOf(patch)

    val clock: SensorClock? get() = if (clockOriginMs == 0L) null else SensorClock(clockOriginMs, lastMinute)

    fun decodedState(): Libre2State? = Libre2State.decode(Base64.decode(state))

    fun save(): String = JSON.encodeToString(serializer(), this)

    /** Without the keys. */
    override fun toString(): String = "Libre2Sensor($serial, minute $lastMinute)"

    companion object {

        private val JSON = Json { ignoreUnknownKeys = true }

        /** Null for text that is not a sensor, or whose state is damaged. */
        fun load(text: String): Libre2Sensor? =
            runCatching { JSON.decodeFromString(serializer(), text).takeIf { it.uidBytes.size == 8 && it.patch.generation != 0 && it.decodedState() != null } }.getOrNull()

        /** "Libre 2" or "Libre 2 Plus": the Plus is the one for 15 days. */
        internal fun modelOf(patch: Libre2PatchInfo): String = if (patch.wearMinutes == 15 * 24 * 60) "Libre 2 Plus" else "Libre 2"

        internal fun text(bytes: ByteArray): String = Base64.encode(bytes)
    }
}
