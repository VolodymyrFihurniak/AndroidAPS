/* autoISF build: taken from Glucy 1.3.4-Alpha (GPL-3.0-or-later), tk.glucodata.drivers.aidex.native.protocol. See NOTICE. */
package app.aaps.plugins.nativecgm.driver.aidex


object AiDexParser {

    data class StartupDeviceInfo(
        val firmwareVersion: String,
        val hardwareVersion: String,
        val wearDays: Int,
        val modelName: String,
    )

    data class LocalStartTime(
        val year: Int,
        val month: Int,
        val day: Int,
        val hour: Int,
        val minute: Int,
        val second: Int,
        val tzQuarters: Int,
        val dstQuarters: Int,
    ) {
        val isAllZeros: Boolean =
            year == 0 && month == 0 && day == 0 && hour == 0 && minute == 0 && second == 0
    }

    /**
     * Parse a 17-byte F003 data frame.
     *
     * Layout:
     *   byte[0]: opcode
     *   bytes[1..3]: unidentified (observed non-zero and varying per frame)
     *   bytes[4..5]: timeOffsetMinutes (u16 LE) — minutes since sensor start
     *   bytes[6..7]: glucosePacked (u16 LE), glucose = packed & 0x03FF
     *   bytes[8..9]: i1 raw channel (u16 LE / 100)
     *   bytes[10..11]: i2 raw channel (u16 LE / 100)
     *   bytes[15..16]: CRC-16 (u16 LE)
     *
     * The offset used to be read as a u32 LE of *seconds* at bytes[1..4]. That produced values
     * in the tens of millions of minutes on every firmware, which is why the driver carried a
     * "garbage timing bytes" workaround that re-derived the offset from session metadata.
     * The field is really the same u16 LE minute offset that the `0x23`/`0x24`/`0x27` history
     * and calibration payloads use, and it sits at bytes[4..5]. See
     * `AiDexParserDataFrameTests` for the evidence this is decoded from.
     */
    fun parseDataFrame(data: ByteArray): GlucoseFrame? {
        if (data.size != AiDexOpcodes.DATA_FRAME_LENGTH) return null

        val opcode = data[0].toInt() and 0xFF
        val timeOffsetMinutes = u16LE(data, 4)
        val glucosePacked = u16LE(data, 6)
        val rawGlucose = glucosePacked and AiDexOpcodes.GLUCOSE_MASK
        val i1Raw = u16LE(data, 8)
        val i2Raw = u16LE(data, 10)
        val crc16 = u16LE(data, 15)

        val i1 = i1Raw / 100f
        val i2 = i2Raw / 100f

        val scaling = AiDexOpcodes.scalingFactor(opcode)
        val glucoseMgDl = if (scaling != null) rawGlucose * scaling else rawGlucose.toFloat()

        val isSentinel = rawGlucose == AiDexOpcodes.SENTINEL_GLUCOSE
        val isInRange = rawGlucose >= AiDexOpcodes.MIN_VALID_GLUCOSE &&
                rawGlucose <= AiDexOpcodes.MAX_VALID_GLUCOSE
        val isValid = !isSentinel && isInRange

        return GlucoseFrame(
            opcode = opcode,
            timeOffsetMinutes = timeOffsetMinutes,
            glucoseMgDl = glucoseMgDl,
            rawGlucosePacked = glucosePacked,
            i1 = i1,
            i2 = i2,
            crc16 = crc16,
            isValid = isValid,
        )
    }

    /**
     * Parse a 0x23 response payload (after opcode+status bytes and before CRC).
     *
     * Format:
     *   bytes[0..1]: startOffset (u16 LE) — time offset in minutes
     *   body: N * 2-byte rows
     *     row glucose = b0 | ((b1 & 0x03) << 8) — 10-bit packed
     *     row status bit = (b1 & 0x04)
     */
    fun parseHistoryResponse(data: ByteArray): List<CalibratedHistoryEntry> {
        if (data.size < 4) return emptyList()

        val startOffset = u16LE(data, 0)
        val bodyOffset = 2
        val bodySize = data.size - bodyOffset
        val rowCount = bodySize / AiDexOpcodes.HISTORY_RAW_ROW_SIZE

        return (0 until rowCount).map { i ->
            val off = bodyOffset + i * AiDexOpcodes.HISTORY_RAW_ROW_SIZE
            val b0 = data[off].toInt() and 0xFF
            val b1 = data[off + 1].toInt() and 0xFF

            val glucose = b0 or ((b1 and 0x03) shl 8)
            val statusBit = (b1 and 0x04) != 0
            val isSentinel = glucose == AiDexOpcodes.SENTINEL_GLUCOSE

            CalibratedHistoryEntry(
                timeOffsetMinutes = startOffset + i,
                glucoseMgDl = glucose,
                statusBit = statusBit,
                isSentinel = isSentinel,
            )
        }
    }

    /**
     * Parse the payload returned by raw `0x10` startup/device-info.
     *
     * Vendor wrapper traces expose this as 16 bytes after the response header:
     *   [status_lo, status_hi, fw_major, fw_minor, hw_major, hw_minor,
     *    wear_days, model_code, model_ascii...]
     */
    fun parseStartupDeviceInfoPayload(payload: ByteArray): StartupDeviceInfo? {
        if (payload.size < 16) return null
        if (u16LE(payload, 0) != 0) return null
        return parseStartupDeviceInfoBody(payload)
    }

    private fun parseStartupDeviceInfoBody(payload: ByteArray): StartupDeviceInfo? {
        if (payload.size < 16) return null

        val fwMajor = payload[2].toInt() and 0xFF
        val fwMinor = payload[3].toInt() and 0xFF
        val hwMajor = payload[4].toInt() and 0xFF
        val hwMinor = payload[5].toInt() and 0xFF
        val wearDays = payload[6].toInt() and 0xFF
        val modelBytes = payload.copyOfRange(8, payload.size)
        val nullIdx = modelBytes.indexOf(0.toByte())
        val modelName = (
            if (nullIdx >= 0) String(modelBytes, 0, nullIdx, Charsets.US_ASCII)
            else String(modelBytes, Charsets.US_ASCII)
        ).trim()

        if (modelName.isBlank()) return null

        return StartupDeviceInfo(
            firmwareVersion = "$fwMajor.$fwMinor",
            hardwareVersion = "$hwMajor.$hwMinor",
            wearDays = wearDays,
            modelName = modelName,
        )
    }

    fun parseStartupDeviceInfoFrame(
        frame: ByteArray,
        payloadEndExclusive: Int = frame.size,
    ): StartupDeviceInfo? {
        if (payloadEndExclusive <= 1 || payloadEndExclusive > frame.size) return null
        val payload = frame.copyOfRange(1, payloadEndExclusive)
        parseStartupDeviceInfoPayload(payload)?.let { return it }
        if (payloadEndExclusive <= 2) return null
        val body = frame.copyOfRange(2, payloadEndExclusive)
        parseStartupDeviceInfoPayload(body)?.let { return it }
        // Live sensors answer [0x10, 0x01 ACK, ...]. Upstream Juggluco (aidexx deviceInfo) reads
        // the next u16 as a device-model code, not a status: a fw 1.7.1 Lumi GX-01S sends 0x8000.
        // Accept a non-zero code only after the ACK byte and with a readable model name.
        if ((frame[1].toInt() and 0xFF) != 0x01) return null
        return parseStartupDeviceInfoBody(body)
            ?.takeIf { info -> info.modelName.all { it in ' '..'~' } }
    }

    /**
     * Parse a local/session start-time payload.
     *
     * Shared by standard CGM `2AAA`, legacy raw `0x21`, and the upstream
     * zero-start-time recovery branch. Returns null unless the payload is
     * either all zeros or a plausible timestamp.
     */
    fun parseLocalStartTimePayload(payload: ByteArray): LocalStartTime? {
        if (payload.size < 7) return null

        val parsed = LocalStartTime(
            year = u16LE(payload, 0),
            month = payload[2].toInt() and 0xFF,
            day = payload[3].toInt() and 0xFF,
            hour = payload[4].toInt() and 0xFF,
            minute = payload[5].toInt() and 0xFF,
            second = payload[6].toInt() and 0xFF,
            tzQuarters = if (payload.size >= 8) payload[7].toInt() else 0,
            dstQuarters = if (payload.size >= 9) payload[8].toInt() and 0xFF else 0,
        )

        if (parsed.isAllZeros) return parsed

        val plausibleDate = parsed.year in 2020..2040 &&
            parsed.month in 1..12 &&
            parsed.day in 1..31 &&
            parsed.hour in 0..23 &&
            parsed.minute in 0..59 &&
            parsed.second in 0..59

        return parsed.takeIf { plausibleDate }
    }

    private fun u16LE(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xFF) or
                ((data[offset + 1].toInt() and 0xFF) shl 8)
    }

}

/** A 17 byte live frame. */
data class GlucoseFrame(
    val opcode: Int,
    /** Minutes since the start of the sensor. */
    val timeOffsetMinutes: Int,
    val glucoseMgDl: Float,
    val rawGlucosePacked: Int,
    val i1: Float,
    /** The second channel is the temperature of the skin in degrees Celsius. */
    val i2: Float,
    val crc16: Int,
    /** False for the mark that there is no value, and for one out of range. */
    val isValid: Boolean,
)

/** One minute of the history of finished values. */
data class CalibratedHistoryEntry(
    val timeOffsetMinutes: Int,
    val glucoseMgDl: Int,
    val statusBit: Boolean,
    val isSentinel: Boolean,
)
