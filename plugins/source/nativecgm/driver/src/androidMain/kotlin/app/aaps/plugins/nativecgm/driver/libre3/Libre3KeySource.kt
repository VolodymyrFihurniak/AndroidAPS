package app.aaps.plugins.nativecgm.driver.libre3

import org.tukaani.xz.XZInputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest

/**
 * An address the user has typed for the key file, with the checksum (SHA-256) of the file. AAPS knows no such address by
 * itself: the keys belong to the maker.
 */
class Libre3KeySource private constructor(private val url: String, private val sha256: String) {

    sealed interface Result {

        data class File(val text: String) : Result

        /** The file there is not the one the checksum is of. It was not looked into. */
        data object OtherFile : Result
        data class NoAnswer(val detail: String) : Result
    }

    /** Blocks. The checksum is of the file itself, also when the server has it packed (xz). */
    fun fetch(web: Web): Result = try {
        val answer = web.ask(url, mapOf("Accept" to "application/json, application/x-xz, */*"), null)
        if (answer.code != 200) Result.NoAnswer("HTTP ${answer.code}")
        else {
            val file = unpacked(answer.body)
            if (hex(MessageDigest.getInstance("SHA-256").digest(file)) == sha256) Result.File(file.decodeToString()) else Result.OtherFile
        }
    } catch (e: IOException) {
        Result.NoAnswer(e.javaClass.simpleName)
    }

    private fun unpacked(body: ByteArray): ByteArray =
        if (body.size >= XZ.size && body.copyOf(XZ.size).contentEquals(XZ)) XZInputStream(body.inputStream(), XZ_MEMORY_KB).use { HttpsWeb.read(it, LONGEST) }
        else body

    companion object {

        /** The file has a few hundred bytes for each key */
        const val LONGEST = 64 * 1024
        private const val XZ_MEMORY_KB = 80 * 1024
        private val XZ = byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0)
        private val SHA_256 = Regex("[0-9a-f]{64}")

        /** Null while the address is not an https one or the checksum is not whole. */
        fun of(url: String, sha256: String): Libre3KeySource? {
            val address = url.trim()
            val sum = sha256.filterNot { it.isWhitespace() || it == ':' }.lowercase()
            val uri = runCatching { URI(address) }.getOrNull()
            return if (uri?.scheme?.lowercase() == "https" && !uri.host.isNullOrEmpty() && SHA_256.matches(sum)) Libre3KeySource(address, sum) else null
        }

        private fun hex(bytes: ByteArray) = Libre3Bytes.hex(bytes)
    }
}
