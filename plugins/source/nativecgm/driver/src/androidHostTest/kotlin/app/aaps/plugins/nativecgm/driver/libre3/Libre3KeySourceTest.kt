package app.aaps.plugins.nativecgm.driver.libre3

import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class Libre3KeySourceTest {

    private val file = """{"made":"up"}"""
    private val sum = sumOf(file.encodeToByteArray())

    private fun sumOf(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun packed(bytes: ByteArray) = ByteArrayOutputStream().also { out -> XZOutputStream(out, LZMA2Options()).use { it.write(bytes) } }.toByteArray()
    private fun fetch(body: ByteArray, code: Int = 200, sha256: String = sum) = assertNotNull(Libre3KeySource.of(URL, sha256)).fetch { url, _, sent ->
        assertEquals(URL, url)
        assertNull(sent)
        Web.Answer(code, body)
    }

    @Test
    fun `takes the file of the checksum, also packed`() {
        assertEquals(Libre3KeySource.Result.File(file), fetch(file.encodeToByteArray()))
        assertEquals(Libre3KeySource.Result.File(file), fetch(packed(file.encodeToByteArray())))
        // As people copy it
        assertEquals(Libre3KeySource.Result.File(file), fetch(file.encodeToByteArray(), sha256 = " " + sum.uppercase().chunked(8).joinToString(" ") + "\n"))
    }

    @Test
    fun `takes nothing else`() {
        assertEquals(Libre3KeySource.Result.OtherFile, fetch("$file ".encodeToByteArray()))
        assertEquals(Libre3KeySource.Result.OtherFile, fetch(ByteArray(0)))
        assertEquals(Libre3KeySource.Result.NoAnswer("HTTP 404"), fetch(file.encodeToByteArray(), 404))
        // Small when packed, much too long when unpacked
        val long = ByteArray(5_000_000)
        assertIs<Libre3KeySource.Result.NoAnswer>(fetch(packed(long), sha256 = sumOf(long)))
        assertIs<Libre3KeySource.Result.NoAnswer>(fetch(packed(file.encodeToByteArray()).copyOf(20)))
        assertEquals(Libre3KeySource.Result.NoAnswer("IOException"), Libre3KeySource.of(URL, sum)!!.fetch { _, _, _ -> throw IOException("x") })
    }

    @Test
    fun `needs an https address and a whole checksum`() {
        listOf("http://example.com/x", "example.com/x", "file:///x", "https://", "https:// x", "").forEach { assertNull(Libre3KeySource.of(it, sum), it) }
        listOf("", sum.dropLast(1), sum + "0", sum.dropLast(1) + "g").forEach { assertNull(Libre3KeySource.of(URL, it), it) }
        assertNotNull(Libre3KeySource.of(" $URL ", sum))
    }

    private companion object {

        const val URL = "https://example.com/keys?x=1"
    }
}
