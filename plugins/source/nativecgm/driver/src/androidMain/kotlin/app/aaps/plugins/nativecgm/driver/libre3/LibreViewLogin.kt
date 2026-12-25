package app.aaps.plugins.nativecgm.driver.libre3

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URI

/**
 * Asks LibreView for the ID of the user's account. A sensor that was started in Abbott's app answers only the number made
 * of this ID, so with it such a sensor can move to AAPS.
 *
 * The same requests as Juggluco and Glucy make (Libreview.java, GPL-3.0). The password goes into one request to the
 * maker's own server, and is not kept, logged or shown anywhere. Nothing else of the account is read.
 *
 * @param device the ID of this phone for LibreView, always the same one
 * @param language for example uk-UA
 */
class LibreViewLogin(private val web: Web, private val device: String, private val language: String, private val androidRelease: String, private val log: (String) -> Unit = {}) {

    sealed interface Result {

        /** [number] is what a sensor knows the account by. */
        data class Account(val number: Long) : Result

        /** The account is in use on another phone. To go on, this phone takes its place. */
        data object OtherPhone : Result

        /** Too many tries: LibreView takes none for this time. */
        data class Locked(val seconds: Int) : Result

        /** Wrong email or password, or anything else LibreView does not accept. [reason] is its own short word for it. */
        data class Refused(val reason: String) : Result

        /** No connection, or an answer that is not understood. */
        data class NoAnswer(val detail: String) : Result
    }

    /** Blocks. [replaceOther]: the user has agreed that this phone takes the place of another one. */
    fun account(email: String, password: String, replaceOther: Boolean): Result {
        val result = try {
            ask(email.trim(), password, replaceOther)
        } catch (e: IOException) {
            // The text of the error can hold the address, so only its kind
            Result.NoAnswer(e.javaClass.simpleName)
        } catch (e: IllegalArgumentException) {
            Result.NoAnswer(e.javaClass.simpleName)
        }
        log(
            "LibreView: " + when (result) {
                is Result.Account  -> "account ID received"
                is Result.Locked   -> "locked for ${result.seconds} s"
                is Result.Refused  -> "refused, ${result.reason}"
                is Result.NoAnswer -> "no answer, ${result.detail}"
                Result.OtherPhone  -> "account is on another phone"
            }
        )
        return result
    }

    private fun ask(email: String, password: String, replaceOther: Boolean): Result {
        val start = get(START)
        val configuration = get(start.text("Configuration") ?: return Result.NoAnswer("configuration"))
        val server = configuration.text("newYuUrl")?.trimEnd('/') ?: return Result.NoAnswer("server")
        // The password goes nowhere else, whatever the configuration says
        if (!isMakers(server)) return Result.NoAnswer("server")
        val body = buildJsonObject {
            put("Culture", language)
            put("DeviceId", device)
            put("Password", password)
            put("SetDevice", replaceOther)
            put("UserName", email)
            put("Domain", "Libreview")
            put("GatewayType", "FSLibreLink3.Android")
        }
        val headers = mapOf(
            "Content-Type" to "application/json",
            "Platform" to "Android",
            "Version" to APP,
            "Abbott-ADC-App-Platform" to "Android/$androidRelease/FSL3/$APP_BUILD",
            "Accept-Language" to language,
            "x-api-key" to configuration.text("newYuApiKey").orEmpty(),
            "x-newyu-token" to ""
        )
        val answer = web.ask("$server/api/nisperson/getauthentication", headers, body.toString())
        if (answer.code != OK) return Result.NoAnswer("HTTP ${answer.code}")
        val said = parse(answer.body)
        val data = said["data"] as? JsonObject
        return when (val status = said.number("status")) {
            0      -> (said["result"] as? JsonObject)?.text("AccountId")?.let { numberOf(it) }?.let { Result.Account(it) } ?: Result.NoAnswer("account")
            LOCKED -> Result.Locked((data?.get("data") as? JsonObject)?.number("lockout") ?: LOCKED_SECONDS)
            null   -> Result.NoAnswer("status")
            else   -> {
                val reason = said.text("reason") ?: data?.text("message")
                if (status == WRONG_DEVICE && reason == "wrongDeviceForUser" && !replaceOther) Result.OtherPhone
                else Result.Refused(reason.orEmpty().filter { it.isLetterOrDigit() || it in " _-." }.take(LONGEST_REASON).ifBlank { "$status" })
            }
        }
    }

    private fun get(url: String): JsonObject {
        if (!isMakers(url)) throw IOException("address")
        val answer = web.ask(url, emptyMap(), null)
        if (answer.code != OK) throw IOException("HTTP ${answer.code}")
        return parse(answer.body)
    }

    private fun parse(body: ByteArray): JsonObject = Json.parseToJsonElement(body.decodeToString().removePrefix("\uFEFF")).jsonObject

    private fun JsonObject.text(name: String): String? = runCatching { get(name)?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }
    private fun JsonObject.number(name: String): Int? = runCatching { get(name)?.jsonPrimitive?.intOrNull }.getOrNull()

    companion object {

        private const val START = "https://fsll3.freestyleserver.com/Payloads/Mobile/FSLibre3/Android/Assets/3.3.0/DE.json"
        private const val APP = "3.3.0"
        private const val APP_BUILD = "3.3.0.9092"
        private const val OK = 200
        private const val WRONG_DEVICE = 20
        private const val LOCKED = 429
        private const val LOCKED_SECONDS = 300
        private const val LONGEST_REASON = 60
        private val MAKERS = listOf("freestyleserver.com", "libreview.io", "libreview.com", "libreview.ru")
        private val ACCOUNT_ID = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

        internal fun isMakers(url: String): Boolean = runCatching { URI(url) }.getOrNull()?.let { uri ->
            uri.scheme == "https" && uri.userInfo == null && uri.port == -1 && MAKERS.any { uri.host == it || uri.host?.endsWith(".$it") == true }
        } == true

        /** The account ID as LibreView writes it, or already the number a sensor knows it by. Null when [typed] is neither. */
        fun numberOf(typed: String): Long? {
            val text = typed.trim().lowercase()
            if (ACCOUNT_ID.matches(text)) return text.fold(0L) { sum, char -> ((sum * 0x811C9DC5L) xor char.code.toLong()) and 0xFFFFFFFFL }.takeIf { it != 0L }
            return text.takeIf { it.isNotEmpty() && it.all { char -> char in '0'..'9' } }?.toLongOrNull()?.takeIf { it in 1..0xFFFFFFFFL }
        }
    }
}
