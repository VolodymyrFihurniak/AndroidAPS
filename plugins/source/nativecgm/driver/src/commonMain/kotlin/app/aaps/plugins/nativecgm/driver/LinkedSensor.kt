package app.aaps.plugins.nativecgm.driver

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A sensor of a [LinkDriver] as it is kept over a restart. The keys of the sensor may be in [own], so it is never logged. */
@Serializable
data class LinkedSensor(
    val serial: String,
    /** The sensor's own name, for the screen. */
    val model: String,
    val warmupMs: Long,
    val lifeMs: Long,
    /** Where it was found last. Null until then. */
    val address: String? = null,
    /** 0 until the sensor has said it. */
    val startedAtMs: Long = 0,
    val lastReadingMs: Long = 0,
    val lastReadingMgdl: Double = 0.0,
    val lastContactMs: Long = 0,
    val ended: Boolean = false,
    val failed: Boolean = false,
    /** The sensor does not take the login: the user has to connect it again. */
    val needsScan: Boolean = false,
    /** What only its family needs: the code from the box, keys, counters. */
    val own: Map<String, String> = emptyMap()
) {

    /** 0 while the start is not known. */
    val warmupEndsAtMs: Long get() = if (startedAtMs == 0L) 0 else startedAtMs + warmupMs
    val endsAtMs: Long get() = if (startedAtMs == 0L) 0 else startedAtMs + lifeMs

    operator fun get(key: String): String? = own[key]

    fun with(vararg more: Pair<String, String?>): LinkedSensor =
        copy(own = more.fold(own) { all, (key, value) -> if (value == null) all - key else all + (key to value) })

    fun save(): String = JSON.encodeToString(serializer(), this)

    companion object {

        private val JSON = Json { ignoreUnknownKeys = true }

        fun load(text: String): LinkedSensor? = runCatching { JSON.decodeFromString(serializer(), text) }.getOrNull()
    }
}
