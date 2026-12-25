package app.aaps.plugins.nativecgm.driver.libre3

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Against a made up server that answers as Glucy expects it. The real one was not asked. */
class LibreViewLoginTest {

    private class Server : Web {

        class Request(val url: String, val headers: Map<String, String>, val body: String?)

        val asked = mutableListOf<Request>()
        var url = "https://api.libreview.io"
        var code = 200
        var fails: IOException? = null
        var answer = """{"status":0,"result":{"UserToken":"t","AccountId":"$ID","FirstName":"x","DateOfBirth":"1"}}"""

        override fun ask(url: String, headers: Map<String, String>, body: String?): Web.Answer {
            asked += Request(url, headers, body)
            fails?.let { throw it }
            return when {
                url.endsWith("/DE.json")     -> answer(200, """{"Configuration":"https://fsll3.freestyleserver.com/config.json","TermsOfUseVersion":"x"}""")
                url.endsWith("/config.json") -> answer(200, "\uFEFF{\"newYuUrl\":\"${this.url}\",\"newYuApiKey\":\"made-up\"}")
                else                         -> answer(code, answer)
            }
        }

        private fun answer(code: Int, text: String) = Web.Answer(code, text.encodeToByteArray())
    }

    private val server = Server()
    private val log = mutableListOf<String>()
    private val login = LibreViewLogin(server, "phone", "uk-UA", "15") { log += it }

    private fun ask(replaceOther: Boolean = false) = login.account(" me@example.com ", PASSWORD, replaceOther)

    @Test
    fun `asks once with the password, and gives the number of the account`() {
        assertEquals(LibreViewLogin.Result.Account(LibreViewLogin.numberOf(ID)!!), ask())
        assertEquals(listOf(null, null), server.asked.dropLast(1).map { it.body })
        val last = server.asked.last()
        assertEquals("https://api.libreview.io/api/nisperson/getauthentication", last.url)
        assertEquals("made-up", last.headers["x-api-key"])
        assertEquals("Android/15/FSL3/3.3.0.9092", last.headers["Abbott-ADC-App-Platform"])
        val body = Json.parseToJsonElement(last.body!!).jsonObject
        assertEquals(PASSWORD, body.getValue("Password").jsonPrimitive.content)
        assertEquals("me@example.com", body.getValue("UserName").jsonPrimitive.content)
        assertEquals("phone", body.getValue("DeviceId").jsonPrimitive.content)
        assertEquals("FSLibreLink3.Android", body.getValue("GatewayType").jsonPrimitive.content)
        assertFalse(body.getValue("SetDevice").jsonPrimitive.boolean)
        assertTrue(log.none { PASSWORD in it || "example" in it || ID in it }, "$log")
    }

    @Test
    fun `the password goes only to the maker, over https`() {
        listOf("http://api.libreview.io", "https://libreview.io.example.com", "https://notlibreview.io", "https://a@example.com", "https://api.libreview.io:444", "https://api.libreview.io@example.com", "", "x").forEach { url ->
            server.url = url
            server.asked.clear()
            assertIs<LibreViewLogin.Result.NoAnswer>(ask(), url)
            assertTrue(server.asked.none { it.body != null }, url)
        }
    }

    @Test
    fun `takes the place of another phone only when the user agrees`() {
        server.answer = """{"status":20,"reason":"wrongDeviceForUser"}"""
        assertEquals(LibreViewLogin.Result.OtherPhone, ask())
        assertEquals(1, server.asked.count { it.body != null })
        assertIs<LibreViewLogin.Result.Refused>(ask(replaceOther = true))
        assertTrue(Json.parseToJsonElement(server.asked.last().body!!).jsonObject.getValue("SetDevice").jsonPrimitive.boolean)
    }

    @Test
    fun `says why there is no account, and does not try again by itself`() {
        fun answer(text: String): LibreViewLogin.Result {
            server.answer = text
            server.asked.clear()
            return ask().also { assertEquals(1, server.asked.count { it.body != null }) }
        }
        assertEquals(LibreViewLogin.Result.Locked(120), answer("""{"status":429,"data":{"code":60,"data":{"lockout":120},"message":"locked"}}"""))
        assertEquals(LibreViewLogin.Result.Locked(300), answer("""{"status":429}"""))
        assertEquals(LibreViewLogin.Result.Refused("notAuthenticated"), answer("""{"status":2,"reason":"notAuthenticated"}"""))
        assertEquals(LibreViewLogin.Result.Refused("bad scripta hrefx"), answer("""{"status":2,"data":{"message":"bad <script>a href='x'"}}"""))
        assertEquals(LibreViewLogin.Result.Refused("7"), answer("""{"status":7}"""))
        listOf("[]", "", "<html>", "{}", """{"status":0}""", """{"status":0,"result":{"AccountId":"x"}}""", """{"status":0,"result":[]}""").forEach {
            assertIs<LibreViewLogin.Result.NoAnswer>(answer(it), it)
        }
        server.code = 503
        assertEquals(LibreViewLogin.Result.NoAnswer("HTTP 503"), answer("{}"))
        server.fails = SocketTimeoutException("https://secret")
        assertEquals(LibreViewLogin.Result.NoAnswer("SocketTimeoutException"), ask())
    }

    @Test
    fun `understands an account ID and a number that are typed`() {
        // The two worked out by hand: h = h * 0x811C9DC5 xor char, 32 bits
        assertEquals(slow(ID), LibreViewLogin.numberOf(ID))
        assertEquals(LibreViewLogin.numberOf(ID), LibreViewLogin.numberOf("  ${ID.uppercase()} "))
        assertEquals(4294967295, LibreViewLogin.numberOf("4294967295"))
        listOf("", "0", "4294967296", "-1", "1.5", "abc", ID.dropLast(1), "$ID-", "٣").forEach { assertNull(LibreViewLogin.numberOf(it), it) }
    }

    private fun slow(id: String): Long {
        var h = java.math.BigInteger.ZERO
        for (c in id) h = h.multiply(java.math.BigInteger("811C9DC5", 16)).mod(java.math.BigInteger.TWO.pow(32)).xor(java.math.BigInteger.valueOf(c.code.toLong()))
        return h.toLong()
    }

    private companion object {

        const val ID = "0a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9"
        const val PASSWORD = "made \"up\" \\ пароль"
    }
}
