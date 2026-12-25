package app.aaps.plugins.nativecgm.driver.libre3

import app.aaps.plugins.nativecgm.driver.SensorStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.UUID

/**
 * What this phone needs for any Libre 3, kept for as long as the app is installed.
 *
 * A Libre 3 talks only to an app that shows a certificate of the maker and has the private key of it. They belong to
 * the maker, so AAPS has none and gets none: the user brings the file. It is private: never log or export it.
 */
class Libre3Keys(private val store: SensorStore, private val random: SecureRandom = SecureRandom()) {

    @Serializable
    private data class Kept(
        /** The number of this phone */
        val receiver: Long = 0,
        val identities: String = "",
        /** The number of the LibreView account, 0: none */
        val account: Long = 0,
        val useAccount: Boolean = false,
        /** What this phone is for LibreView */
        val device: String = "",
        /** The number each sensor was connected with, by serial, the newest last */
        val sensors: Map<String, Long> = emptyMap()
    )

    private var kept: Kept = store.load()?.let { runCatching { JSON.decodeFromString(Kept.serializer(), it) }.getOrNull() } ?: Kept()
    private var parsed: List<Libre3AppIdentity>? = null

    val identities: List<Libre3AppIdentity>
        @Synchronized get() = parsed ?: (if (kept.identities.isEmpty()) emptyList() else runCatching { Libre3AppIdentity.parseJson(kept.identities) }.getOrDefault(emptyList())).also { parsed = it }

    /** The number of this phone. A sensor answers later scans only with the number it was started with, so it is made once and kept. */
    private val own: Long
        get() {
            if (kept.receiver == 0L) {
                var number = 0L
                while (number == 0L) number = random.nextInt().toLong() and 0xFFFFFFFFL
                keep(kept.copy(receiver = number))
            }
            return kept.receiver
        }

    val hasAccount: Boolean @Synchronized get() = kept.account != 0L

    /** Whether sensors are connected with the number of the account, and not with the one of this phone. */
    var useAccount: Boolean
        @Synchronized get() = hasAccount && kept.useAccount
        @Synchronized set(value) = keep(kept.copy(useAccount = value))

    /** The number new sensors are connected with. */
    val receiver: Long @Synchronized get() = if (useAccount) kept.account else own

    /** [number]: see [LibreViewLogin.numberOf]. Null forgets it. The sensors that AAPS has connected keep their number. */
    @Synchronized
    fun setAccount(number: Long?) = keep(kept.copy(account = number ?: 0, useAccount = number != null))

    /**
     * The numbers to try on a sensor that was already started, the likeliest first. One that this phone has connected
     * before is asked with the same number first, whatever the user has chosen since.
     */
    @Synchronized
    fun receiversFor(serial: String): List<Long> = listOfNotNull(kept.sensors[serial], receiver, own, kept.account.takeIf { it != 0L }).distinct()

    @Synchronized
    fun connected(serial: String, number: Long) =
        keep(kept.copy(sensors = ((kept.sensors - serial) + (serial to number)).entries.toList().takeLast(SENSORS).associate { it.key to it.value }))

    /** The ID of this phone for LibreView. */
    val device: String
        @Synchronized get() {
            if (kept.device.isEmpty()) keep(kept.copy(device = UUID.randomUUID().toString()))
            return kept.device
        }

    /** Takes the file of the user. False when it is not such a file, and the one before stays. */
    @Synchronized
    fun take(file: String): Boolean {
        val identities = runCatching { Libre3AppIdentity.parseJson(file) }.getOrNull() ?: return false
        keep(kept.copy(identities = file))
        parsed = identities
        return true
    }

    @Synchronized
    fun removeIdentities() {
        keep(kept.copy(identities = ""))
        parsed = null
    }

    private fun keep(new: Kept) {
        store.save(JSON.encodeToString(Kept.serializer(), new))
        kept = new
    }

    private companion object {

        const val SENSORS = 20
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
