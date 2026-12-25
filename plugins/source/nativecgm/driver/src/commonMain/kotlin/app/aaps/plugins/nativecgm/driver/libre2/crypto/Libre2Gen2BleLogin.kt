/*
 * From Glucy 1.3.4-Alpha (drivers/libre2/Libre2ManagedDriver.kt), GPL-3.0-or-later, moved to shared Kotlin.
 * Its protocol facts come from Juggluco, Copyright (C) 2021 Jaap Korthals Altes. See plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.crypto

/**
 * Gen2 BLE login and frame decryption for a single GATT link. The GATT
 * callback creates one per connection attempt and closes it when the link
 * ends, so a late notification from an earlier link has nothing to act on.
 */
internal class Libre2Gen2BleLogin(private val random: (ByteArray) -> Unit) {
    enum class Reply { NEED_MORE, ACCEPTED, REJECTED }

    private var exchange: Libre2Gen2Exchange? = null
    private val reply = ByteArray(Libre2Gen2Protocol.BLE_LOGIN_REPLY_BYTES)
    private var haveFirstPart = false

    /** Why the last step failed, for the connection status line. */
    var failure: String? = null
        private set

    val authenticated: Boolean get() = exchange?.authenticated == true

    /**
     * Answers the sensor's 14-byte challenge. [record] is the stored 10- or
     * 12-byte provisioning record. Returns the 19 bytes to write, or null.
     */
    fun answerChallenge(uid: ByteArray?, record: ByteArray?, challenge: ByteArray): ByteArray? {
        close()
        failure = null
        if (uid == null) return failed("No ident")
        val provisioning = Libre2Gen2Provisioning.parse(record) ?: return failed("No Auth")
        val rootSlot = provisioning.rootSlot ?: return failed("Root slot ${provisioning.storedRootSlot} unsupported")
        val opened = Libre2Gen2Exchange.open(rootSlot, uid, ble = true) ?: return failed("No sensor key")
        val hostRandom = ByteArray(Libre2Gen2Protocol.RANDOM_BYTES).also(random)
        val request = opened.buildBleRequest(provisioning, challenge, hostRandom)
        if (request == null) {
            opened.close()
            return failed("Bad challenge")
        }
        exchange = opened
        return request
    }

    /** Feeds the 7- and 18-byte halves of the sensor's answer, in order. */
    fun onReplyPart(value: ByteArray): Reply {
        val current = exchange
        if (current == null || current.authenticated) return rejected("Unexpected login reply")
        when (value.size) {
            7 -> {
                value.copyInto(reply, 0)
                haveFirstPart = true
                return Reply.NEED_MORE
            }
            18 -> {
                if (!haveFirstPart) return rejected("Login reply out of order")
                value.copyInto(reply, 7)
                haveFirstPart = false
                return if (current.acceptAuthentication(reply)) Reply.ACCEPTED else rejected("Sensor rejected login")
            }
            else -> return rejected("Login reply length ${value.size}")
        }
    }

    /** Decrypted 46-byte frame, or null when not logged in or the size is wrong. */
    fun decryptFrame(frame: ByteArray): ByteArray? = exchange?.decryptBleFrame(frame)

    fun close() {
        exchange?.close()
        exchange = null
        haveFirstPart = false
        reply.fill(0)
    }

    private fun failed(reason: String): ByteArray? {
        failure = reason
        return null
    }

    private fun rejected(reason: String): Reply {
        failure = reason
        return Reply.REJECTED
    }
}
