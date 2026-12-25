/* autoISF build: taken from Glucy 1.3.4-Alpha (GPL-3.0-or-later), tk.glucodata.drivers.aidex.native.crypto. See NOTICE. */
package app.aaps.plugins.nativecgm.driver.aidex

object Crc16CcittFalse {

    /**
     * Compute CRC-16/CCITT-FALSE over the given data.
     */
    fun checksum(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            for (i in 0 until 8) {
                crc = if (crc and 0x8000 != 0) {
                    (crc shl 1) xor 0x1021
                } else {
                    crc shl 1
                }
            }
            crc = crc and 0xFFFF
        }
        return crc
    }

    /**
     * Build a complete F002 command with CRC-16 trailer.
     *
     * Wire format: [opcode, ...params, CRC16_lo, CRC16_hi]
     */
    fun makeCommand(opcode: Int, vararg params: Int): ByteArray {
        val payload = ByteArray(1 + params.size)
        payload[0] = opcode.toByte()
        for (i in params.indices) {
            payload[i + 1] = params[i].toByte()
        }
        val crc = checksum(payload)
        return payload + byteArrayOf(
            (crc and 0xFF).toByte(),
            ((crc shr 8) and 0xFF).toByte()
        )
    }

    /**
     * Build a command with a u16 LE parameter.
     *
     * Wire format: [opcode, param_lo, param_hi, CRC16_lo, CRC16_hi]
     */
    fun makeCommandWithU16(opcode: Int, param: Int): ByteArray {
        return makeCommand(opcode, param and 0xFF, (param shr 8) and 0xFF)
    }

    /**
     * Validate CRC-16 trailer on an F002 response.
     *
     * Returns true if the last 2 bytes are a valid CRC-16/CCITT-FALSE
     * of all preceding bytes.
     */
    fun validateResponse(data: ByteArray): Boolean {
        if (data.size < 3) return false
        val payload = data.copyOfRange(0, data.size - 2)
        val expectedCrc = checksum(payload)
        val actualCrc = (data[data.size - 2].toInt() and 0xFF) or
                ((data[data.size - 1].toInt() and 0xFF) shl 8)
        return expectedCrc == actualCrc
    }
}
