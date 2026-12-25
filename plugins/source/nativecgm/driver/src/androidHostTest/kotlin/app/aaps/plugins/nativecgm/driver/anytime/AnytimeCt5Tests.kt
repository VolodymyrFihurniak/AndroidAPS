/* autoISF build: taken from Glucy 1.3.4-Alpha (GPL-3.0-or-later), tk.glucodata.drivers.anytime. See NOTICE. */
package app.aaps.plugins.nativecgm.driver.anytime

import kotlin.math.roundToInt
import app.aaps.plugins.nativecgm.driver.assertEquals
import app.aaps.plugins.nativecgm.driver.assertFalse
import app.aaps.plugins.nativecgm.driver.assertNotEquals
import app.aaps.plugins.nativecgm.driver.assertNotNull
import app.aaps.plugins.nativecgm.driver.assertNull
import app.aaps.plugins.nativecgm.driver.assertTrue
import kotlin.test.Test

/**
 * CT5 Auto behaviour: warm-up, profile, gap repair, interrupted history and
 * end-cycle framing.
 *
 * Hardware reference is the 2026-08-17 trace (fresh activation through
 * `id=288 -> GATT 147 -> reconnect -> id=291`).
 */
class AnytimeCt5Tests {

    private val key = 0x5A

    // ---- Frame fixtures -------------------------------------------------

    /** 11-byte plaintext CT5 record chunk. glucoseMgdl 0 == warm-up, no glucose yet. */
    private fun chunk(
        ibNa: Float,
        iwNa: Float,
        temperatureC: Float,
        trend: Int,
        glucoseMgdl: Int,
        error: Int = 0,
    ): ByteArray {
        val ibRaw = (ibNa * 100f).roundToInt()
        val iwRaw = (iwNa * 100f).roundToInt()
        val tInt = temperatureC.toInt()
        val tFrac = ((temperatureC - tInt) * 100f).roundToInt()
        return byteArrayOf(
            ((ibRaw shr 8) and 0xFF).toByte(),
            (ibRaw and 0xFF).toByte(),
            ((iwRaw shr 8) and 0xFF).toByte(),
            (iwRaw and 0xFF).toByte(),
            (tInt + AnytimeConstants.TEMP_INT_OFFSET).toByte(),
            tFrac.toByte(),
            (((trend and 0x0F) shl 4) or ((glucoseMgdl shr 8) and 0x0F)).toByte(),
            (glucoseMgdl and 0xFF).toByte(),
            error.toByte(),
            0x00,
            0x00,
        )
    }

    private fun livePushFrame(glucoseId: Int, payload: ByteArray): ByteArray {
        val encrypted = AnytimeFrames.ct5Decode(payload, key)
        val frame = ByteArray(4 + encrypted.size)
        frame[0] = AnytimeConstants.RX_CT5_PUSH_GLUCOSE
        frame[1] = (glucoseId and 0xFF).toByte()
        frame[2] = ((glucoseId shr 8) and 0xFF).toByte()
        encrypted.copyInto(frame, destinationOffset = 3)
        frame[frame.lastIndex] = AnytimeFrames.sum(frame, 0, frame.lastIndex - 1)
        return frame
    }

    /** `trailingMarkers` are appended verbatim; the sensor pads a partial batch this way. */
    private fun seriesFrame(
        startId: Int,
        chunks: List<ByteArray>,
        trailingMarkers: List<ByteArray> = emptyList(),
    ): ByteArray {
        val plain = chunks.fold(ByteArray(0)) { acc, c -> acc + c }
        val encrypted = AnytimeFrames.ct5Decode(plain, key)
        val tail = trailingMarkers.fold(ByteArray(0)) { acc, c -> acc + c }
        val frame = ByteArray(4 + encrypted.size + tail.size)
        frame[0] = AnytimeConstants.RX_CT5_SERIES
        frame[1] = (startId and 0xFF).toByte()
        frame[2] = ((startId shr 8) and 0xFF).toByte()
        encrypted.copyInto(frame, destinationOffset = 3)
        tail.copyInto(frame, destinationOffset = 3 + encrypted.size)
        frame[frame.lastIndex] = AnytimeFrames.sum(frame, 0, frame.lastIndex - 1)
        return frame
    }

    private fun marker(value: Int) = ByteArray(AnytimeConstants.CT5_RAW_CHUNK_SIZE) { value.toByte() }

    // ---- Fresh activation / warm-up -------------------------------------

    @Test
    fun warmupRecordsAreProtocolValidAndCarryNoGlucose() {
        // Observed fresh CT5: ids 0..13 are real telemetry with no glucose,
        // first usable glucose lands on id=14.
        for (id in 0..13) {
            val frame = livePushFrame(id, chunk(ibNa = 0f, iwNa = 3.20f, temperatureC = 32.5f, trend = 0, glucoseMgdl = 0))

            val rec = AnytimeFrames.parseCt5CurrentRecord(frame, key)

            assertNotNull("warm-up id=$id must parse, not look malformed", rec)
            rec!!
            assertEquals(id, rec.glucoseId)
            assertFalse("warm-up id=$id must not claim glucose", rec.hasGlucose)
            assertEquals(0, rec.gluMgdl)
            assertEquals(3.20f, rec.iwNa, 0.001f)
            assertEquals(32.5f, rec.temperatureC, 0.01f)
            assertEquals(0, rec.errorCode)
        }
    }

    @Test
    fun firstGlucoseRecordTransitionsOutOfWarmup() {
        val frame = livePushFrame(14, chunk(ibNa = 0f, iwNa = 6.72f, temperatureC = 33.5f, trend = 4, glucoseMgdl = 96))

        val rec = AnytimeFrames.parseCt5CurrentRecord(frame, key)

        assertNotNull(rec)
        rec!!
        assertEquals(14, rec.glucoseId)
        assertTrue(rec.hasGlucose)
        assertEquals(96, rec.gluMgdl)
    }

    @Test
    fun malformedFrameIsStillRejected() {
        val frame = livePushFrame(7, chunk(ibNa = 0f, iwNa = 3f, temperatureC = 32f, trend = 0, glucoseMgdl = 0))
        frame[frame.lastIndex] = (frame[frame.lastIndex] + 1).toByte()

        assertNull("a bad sum is malformed, not warm-up", AnytimeFrames.parseCt5CurrentRecord(frame, key))
    }

    // ---- CT5 profile ----------------------------------------------------

    // ---- Reconnect gap repair -------------------------------------------

    // ---- Interrupted / transient history --------------------------------

    // ---- App/process restart --------------------------------------------

    // ---- Reconnect churn -------------------------------------------------

    // ---- Interrupted bind -------------------------------------------------

    // ---- History parsing ------------------------------------------------

    @Test
    fun parsesAFullFifteenRecordBatch() {
        val chunks = (0 until 15).map { i ->
            chunk(ibNa = 0f, iwNa = 6.0f + i, temperatureC = 33.0f, trend = 4, glucoseMgdl = 100 + i)
        }

        val records = AnytimeFrames.parseCt5SeriesRecords(seriesFrame(45, chunks), key)

        assertEquals(15, records.size)
        assertEquals(45, records.first().glucoseId)
        assertEquals(59, records.last().glucoseId)
        assertEquals(100, records.first().gluMgdl)
        assertEquals(114, records.last().gluMgdl)
        assertTrue(records.all { it.hasGlucose })
    }

    @Test
    fun warmupRecordsSurviveHistoryParsingWithoutGlucose() {
        val chunks = listOf(
            chunk(ibNa = 0f, iwNa = 3.1f, temperatureC = 32.0f, trend = 0, glucoseMgdl = 0),
            chunk(ibNa = 0f, iwNa = 3.2f, temperatureC = 32.1f, trend = 0, glucoseMgdl = 0),
            chunk(ibNa = 0f, iwNa = 6.7f, temperatureC = 33.5f, trend = 4, glucoseMgdl = 96),
        )

        val records = AnytimeFrames.parseCt5SeriesRecords(seriesFrame(12, chunks), key)

        assertEquals(3, records.size)
        assertEquals(listOf(12, 13, 14), records.map { it.glucoseId })
        assertEquals(listOf(false, false, true), records.map { it.hasGlucose })
        assertEquals(0, records[0].gluMgdl)
        assertEquals(96, records[2].gluMgdl)
    }

    @Test
    fun trailingPaddingAndEndMarkersAreIgnored() {
        val chunks = listOf(
            chunk(ibNa = 0f, iwNa = 6.7f, temperatureC = 33.5f, trend = 4, glucoseMgdl = 96),
            chunk(ibNa = 0f, iwNa = 6.8f, temperatureC = 33.6f, trend = 4, glucoseMgdl = 97),
        )

        val padded = AnytimeFrames.parseCt5SeriesRecords(
            seriesFrame(289, chunks, trailingMarkers = listOf(marker(0xFF), marker(0xFC))),
            key,
        )

        assertEquals(2, padded.size)
        assertEquals(listOf(289, 290), padded.map { it.glucoseId })
    }

    @Test
    fun caughtUpResponseParsesAsEmpty() {
        val emptyFrame = byteArrayOf(AnytimeConstants.RX_CT5_SERIES, 0x21, 0x01, 0x00)
        emptyFrame[3] = AnytimeFrames.sum(emptyFrame, 0, 2)

        assertTrue(AnytimeFrames.parseCt5SeriesRecords(emptyFrame, key).isEmpty())
        assertTrue(
            AnytimeFrames.parseCt5SeriesRecords(
                seriesFrame(300, emptyList(), trailingMarkers = listOf(marker(0xFC))),
                key,
            ).isEmpty()
        )
    }

    // ---- History must never cost the connection --------------------------

    // ---- End cycle ------------------------------------------------------

    @Test
    fun endCycleReRegistrationRestatesTheSameIdAndCalibration() {
        // The re-registration exists to close a gap between generating the id and
        // the transmitter receiving it, so it must carry the id verbatim and must
        // not disturb the calibration already stored on the transmitter.
        val frame = AnytimeFrames.Builders.ct5SetParameters(k = 6f, r = 1.5f, cipherKey = key, tempId = "9787")
        val plain = AnytimeFrames.ct5Encode(frame.copyOfRange(1, frame.size - 1), key)

        assertEquals(AnytimeConstants.TX_CT5_SET_PARAMETERS, frame[0])
        assertEquals(14, frame.size)
        assertTrue(AnytimeFrames.verifySum(frame))
        assertEquals(
            listOf(0x39, 0x37, 0x38, 0x37),
            plain.copyOfRange(8, 12).map { it.toInt() and 0xFF },
        )
        assertEquals(6, plain[0].toInt() and 0xFF)
        assertEquals(1, plain[2].toInt() and 0xFF)
    }

    @Test
    fun bindStateQueryIsTheSharedCt2_5ResetFrame() {
        // ProtocolTools.reset_request routes CT5 to resetRequest_CT2_5.
        assertEquals(
            listOf(0x11, 0x55, 0xAA, 0x10),
            AnytimeFrames.Builders.ct5BindStateQuery().map { it.toInt() and 0xFF },
        )
    }

    @Test
    fun bindStateReadsTheUnboundFlagAndItsReason() {
        // byte 2 == 0 is "unbound"; byte 12 == 0x22 makes byte 8 the reason.
        val unbound = ct5BindStateFrame(boundByte = 0x00, tipByte = 0x22, reasonByte = 0x01)

        val state = AnytimeFrames.parseCt5BindState(unbound)

        assertEquals(false, state?.isBound)
        assertEquals(1, state?.unbindReason)
    }

    @Test
    fun bindStateReportsBoundWhenTheTransmitterKeptTheSession() {
        val bound = ct5BindStateFrame(boundByte = 0x01, tipByte = 0x00, reasonByte = 0x00)

        val state = AnytimeFrames.parseCt5BindState(bound)

        assertEquals(true, state?.isBound)
        assertEquals(-1, state?.unbindReason)
    }

    @Test
    fun bindStateWithoutTheTipByteDoesNotInventAReason() {
        val unbound = ct5BindStateFrame(boundByte = 0x00, tipByte = 0x00, reasonByte = 0x01)

        val state = AnytimeFrames.parseCt5BindState(unbound)

        assertEquals(false, state?.isBound)
        assertEquals(-1, state?.unbindReason)
    }

    @Test
    fun bindStateRejectsShortOrCorruptAnswers() {
        val valid = ct5BindStateFrame(boundByte = 0x00, tipByte = 0x22, reasonByte = 0x00)

        // The vendor's TransmitterReset throws below 14 bytes rather than guessing,
        // and an unbind we cannot verify must not be reported as successful.
        assertNull(AnytimeFrames.parseCt5BindState(valid.copyOf(13)))

        val badSum = valid.copyOf()
        badSum[badSum.lastIndex] = (badSum[badSum.lastIndex] + 1).toByte()
        assertNull(AnytimeFrames.parseCt5BindState(badSum))

        val wrongOpcode = valid.copyOf()
        wrongOpcode[0] = 0x0A
        assertNull(AnytimeFrames.parseCt5BindState(wrongOpcode))
    }

    /** 14-byte 0x11 answer shaped like the vendor's `TransmitterReset` input. */
    private fun ct5BindStateFrame(boundByte: Int, tipByte: Int, reasonByte: Int): ByteArray {
        val frame = ByteArray(14)
        frame[0] = AnytimeConstants.RX_RESET
        frame[1] = 0x55
        frame[2] = boundByte.toByte()
        frame[8] = reasonByte.toByte()
        frame[12] = tipByte.toByte()
        frame[13] = AnytimeFrames.sum(frame, 0, 12)
        return frame
    }

    // ---- Timeline anchoring ---------------------------------------------

    // ---- Electrode voltages (the six bytes the parser used to drop) ------

    @Test
    fun voltageChunkYieldsElectrodePotentialsAndBattery() {
        // Real terminal frame, 2026-09-04 01:20 trace, session cipher 72.
        val frame = hex("35 EF 1F 1D 1D 1C CF DB 1A 1D 1D 1C 86 86 80 C7 1F 0F 34")

        val rec = AnytimeFrames.parseCt5CurrentRecord(frame, 72)

        assertNotNull(rec)
        rec!!
        assertEquals(8175, rec.glucoseId)
        // BE/WE/RE are potentiostat setpoints and held these exact values across
        // 1479 frames and 17 days; a change in them is a front-end fault, not drift.
        assertEquals(1032, rec.beVoltageMv)
        assertEquals(1032, rec.weVoltageMv)
        assertEquals(996, rec.reVoltageMv)
        assertEquals(660, rec.ceVoltageMv)
        assertEquals(1591, rec.batteryRaw)
    }

    @Test
    fun aChunkWithoutVoltagesReportsThemAbsentRatherThanZero() {
        // 15-byte frame: the raw chunk carries no voltages, and zero would read as
        // a real measurement of 0 mV — a lost potentiostat — rather than "not sent".
        val plain = chunk(ibNa = 0f, iwNa = 6.5f, temperatureC = 33f, trend = 4, glucoseMgdl = 90)
        val frame = livePushFrame(4242, plain)

        val rec = requireNotNull(AnytimeFrames.parseCt5CurrentRecord(frame, key))

        assertEquals(Int.MIN_VALUE, rec.ceVoltageMv)
        assertEquals(Int.MIN_VALUE, rec.batteryRaw)
        assertEquals(6.5f, rec.iwNa, 0.01f)
    }

    private fun hex(spaced: String): ByteArray =
        spaced.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    // ---- Cipher fallback (unchanged behaviour) --------------------------

    @Test
    fun realHardwareLivePushStillRecoversItsCipher() {
        // First 0x35 of the 2026-08-17 trace; the log decoded it as
        // id=256 mgdl=76 Iw=6.72nA Ib=0.00nA T=33.5C trend=4 err=0.
        val frame = byteArrayOf(
            0x35, 0x00, 0x01,
            0x1D, 0x1D, 0x1C, 0x82.toByte(), 0xDA.toByte(), 0x0E, 0xDD.toByte(), 0x26,
            0xE2.toByte(), 0x86.toByte(), 0x86.toByte(), 0x80.toByte(), 0xCF.toByte(),
            0x1F, 0x0C, 0x61,
        )

        val candidate = AnytimeFrames.inferCt5CipherFromCurrentRecord(frame)

        assertNotNull(candidate)
        candidate!!
        assertEquals(256, candidate.record.glucoseId)
        assertEquals(76, candidate.record.gluMgdl)
        assertTrue(candidate.record.hasGlucose)
        assertEquals(4, candidate.record.trend)
        assertEquals(0, candidate.record.errorCode)
        assertEquals(6.72f, candidate.record.iwNa, 0.01f)
        assertEquals(0.0f, candidate.record.ibNa, 0.01f)
        assertEquals(33.5f, candidate.record.temperatureC, 0.05f)
    }
}
