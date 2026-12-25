package app.aaps.plugins.nativecgm.driver.libre3

import app.aaps.plugins.nativecgm.driver.SensorStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.SecureRandom

/**
 * What this phone needs for any Libre 3, kept for as long as the app is installed.
 *
 * A Libre 3 talks only to an app that shows a certificate of the maker and has the private key of it. They belong to
 * the maker, so AAPS has none and gets none: the user brings the file. It is private: never log or export it.
 */
class Libre3Keys(private val store: SensorStore, private val random: SecureRandom = SecureRandom()) {

    @Serializable
    private data class Kept(val receiver: Long = 0, val identities: String = "")

    private var kept: Kept = store.load()?.let { runCatching { JSON.decodeFromString(Kept.serializer(), it) }.getOrNull() } ?: Kept()
    private var parsed: List<Libre3AppIdentity>? = null

    val identities: List<Libre3AppIdentity>
        @Synchronized get() = parsed ?: (if (kept.identities.isEmpty()) emptyList() else runCatching { Libre3AppIdentity.parseJson(kept.identities) }.getOrDefault(emptyList())).also { parsed = it }

    /** A sensor answers later scans only with the number it was started with, so it is made once and kept. */
    val receiver: Long
        @Synchronized get() {
            if (kept.receiver == 0L) {
                var number = 0L
                while (number == 0L) number = random.nextInt().toLong() and 0xFFFFFFFFL
                keep(kept.copy(receiver = number))
            }
            return kept.receiver
        }

    /** Takes the file of the user. False when it is not such a file, and the one before stays. */
    @Synchronized
    fun take(file: String): Boolean {
        val identities = runCatching { Libre3AppIdentity.parseJson(file) }.getOrNull() ?: return false
        keep(kept.copy(identities = file))
        parsed = identities
        return true
    }

    private fun keep(new: Kept) {
        store.save(JSON.encodeToString(Kept.serializer(), new))
        kept = new
    }

    private companion object {

        val JSON = Json { ignoreUnknownKeys = true }
    }
}
