package app.aaps.plugins.nativecgm.driver.libre3

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** One request to a server. An interface, so the tests need no server. */
fun interface Web {

    class Answer(val code: Int, val body: ByteArray)

    /** Blocks. Throws [IOException] when there is no answer. [body] null: a GET. */
    fun ask(url: String, headers: Map<String, String>, body: String?): Answer
}

/** Only https, also after a redirect, and only short answers. A request with a body is never sent on to another address. */
class HttpsWeb(private val longest: Int = LONGEST) : Web {

    override fun ask(url: String, headers: Map<String, String>, body: String?): Web.Answer {
        var target = URL(url)
        repeat(REDIRECTS) {
            if (target.protocol != "https") throw IOException("not https")
            val connection = target.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
                if (body != null) {
                    val bytes = body.encodeToByteArray()
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val code = connection.responseCode
                val next = if (code in MOVED) connection.getHeaderField("Location") else null
                if (next == null || body != null) {
                    val stream = if (code < 400) connection.inputStream else connection.errorStream
                    return Web.Answer(code, stream?.use { read(it, longest) } ?: ByteArray(0))
                }
                target = URL(target, next)
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    companion object {

        const val LONGEST = 1024 * 1024
        private const val TIMEOUT_MS = 20_000
        private const val REDIRECTS = 5
        private val MOVED = setOf(301, 302, 303, 307, 308)

        /** Throws [IOException] when there is more than [longest]. */
        fun read(from: InputStream, longest: Int): ByteArray {
            val out = ByteArrayOutputStream()
            val part = ByteArray(8192)
            while (true) {
                val size = from.read(part)
                if (size < 0) return out.toByteArray()
                if (out.size() + size > longest) throw IOException("more than $longest bytes")
                out.write(part, 0, size)
            }
        }
    }
}
