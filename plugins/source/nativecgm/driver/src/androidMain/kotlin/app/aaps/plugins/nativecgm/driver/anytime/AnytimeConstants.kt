/* autoISF build: taken from Glucy 1.3.4-Alpha (GPL-3.0-or-later), tk.glucodata.drivers.anytime. See NOTICE. */
// JugglucoNG — Anytime / Yuwell 4 / 4H (CT3) CGM Driver
// AnytimeConstants.kt
//
// Reverse-engineered from com.anytime.rus / com.kamin.cgmblelib + ist.com.sdk
// (see docs/ for full RE notes). Two co-existing BLE topologies:
//
//   • CT2 family (legacy, Telink chip) — 16-bit UUIDs 0xFFF0/FFF1/FFF2
//   • CT2.5 / CT3 / CT3_PLUS / CT3_YUWELL / CT3_ULTRASONIC / CT4 / CT5 —
//     proprietary 128-bit UUID block 00001000-1212-efde-1523-785feabcd123
//
// Frame format: no header, no preamble. Some opcodes carry a trailing sum
// byte; CT3-family commands are typically 1–7 bytes with no sum at all.
// CRC: never used. Integrity is "byte 0 == known opcode + structured length".

package app.aaps.plugins.nativecgm.driver.anytime

import java.util.Locale

object AnytimeConstants {

    // ---- CT3 opcode catalog (TX → sensor) ----
    //
    // All bytes shown LSB-first.

    /** Sync clock. Body: {0x03, year-1900, mon+1, day, hour, min, sec}. */
    const val TX_SET_DATE: Byte = 0x03

    /** Battery / temperature / IW health check. Body: {0x05}. */
    const val TX_CHECK: Byte = 0x05

    /** Init handshake (after setDate). Body: {0x06}. */
    const val TX_INIT: Byte = 0x06

    /** Pull next glucose record by id. Body: {0x08, idLo, idHi}. */
    const val TX_PULL_GLUCOSE: Byte = 0x08

    /** Pull a counted raw-history series. Body: {0x22, idLo, idHi, count, sum}. */
    const val TX_PULL_GLUCOSE_SERIES: Byte = 0x22

    /** Switch transmitter to low-power. Body: {0x0F}. */
    const val TX_LOW_POWER: Byte = 0x0F

    /** Reset session. Body: {0x11}. */
    const val TX_RESET: Byte = 0x11

    /** Voltage switch (CT3_PLUS / CT3_YUWELL / CT3_ULTRASONIC / CT4). 12 bytes. */
    const val TX_MODIFY_VOLTAGE: Byte = 0x15

    /** Formal version request (CT3_x / CT4 — selects voltage path). */
    const val TX_TRANSMITTER_FORMAL: Byte = 0x20

    /** CT5 identity challenge. Body: {0x30, randomB[4], convolve(randomB, randomA)[4], sum}. */
    const val TX_CT5_SET_ID: Byte = 0x30

    /** CT5 reconnect identity check. Body: {0x31, randomB[4], sum}. */
    const val TX_CT5_CHECK_ID: Byte = 0x31

    /** CT5 push ACK. Body: {0x35, 0x55, 0xAA, sum}. */
    const val TX_CT5_PUSH_ACK: Byte = 0x35

    /** CT5 series-history pull. Body: {0x37, idLo, idHi, count, sum}. */
    const val TX_CT5_PULL_SERIES: Byte = 0x37

    /** CT5 encrypted K/R and temporary ID setup. */
    const val TX_CT5_SET_PARAMETERS: Byte = 0x38

    /** CT5 encrypted QR/KR query. Body: {0x3F, 0x55, 0xAA, sum}. */
    const val TX_CT5_QUERY_SSN: Byte = 0x3F

    // ---- Sensor → phone notification opcodes (RX) ----

    /** Two echo opcodes the firmware uses for setDate ack. */
    const val RX_SET_DATE_ACK_A: Byte = 0x03
    const val RX_SET_DATE_ACK_B: Byte = 0x04

    /** Check response — battery, sensor age, IW. ≥11 bytes. */
    const val RX_CHECK: Byte = 0x05

    /** Init ack. Body: {0x06}. */
    const val RX_INIT: Byte = 0x06

    /** TX-pushed glucose. 9-byte records (raw current + temp). */
    const val RX_PUSH_GLUCOSE: Byte = 0x07

    /** Pull response. Same 9-byte raw format as RX_PUSH_GLUCOSE. */
    const val RX_PULL_GLUCOSE: Byte = 0x08

    /** Input-BG ack. */
    const val RX_INPUT_BG_ACK: Byte = 0x09

    /** Reset response — bytes[2] != 0 ⇒ device was bound. */
    const val RX_RESET: Byte = 0x11

    /** Voltage-switch ack — bytes[1] is the voltage echo. */
    const val RX_MODIFY_VOLTAGE: Byte = 0x15

    /** Formal version response (≥6 bytes — version string starts at byte 1). */
    const val RX_TRANSMITTER_FORMAL: Byte = 0x20

    /** Counted CT2.5/CT3A/CT4 raw-history series response. */
    const val RX_SERIES: Byte = 0x22

    /** Legacy unsolicited CT2.5/CT3A/CT4 raw-history dump, same payload layout as RX_SERIES. */
    const val RX_LEGACY_RAW_DUMP: Byte = 0x0D

    /** CT5 reconnect identity check response. */
    const val RX_CT5_CHECK_ID: Byte = 0x31

    /** CT5 transmitter-computed live push. */
    const val RX_CT5_PUSH_GLUCOSE: Byte = 0x35

    /** CT5 encrypted history series response. */
    const val RX_CT5_SERIES: Byte = 0x37

    /** CT5 encrypted K/R setup response. */
    const val RX_CT5_SET_PARAMETERS: Byte = 0x38

    /** CT5 encrypted QR/KR response. */
    const val RX_CT5_QUERY_SSN: Byte = 0x3F

    // ---- CT2 opcode catalog — ASCII-letter opcodes, distinct numbering from CT3/CT2.5 ----
    // Confirmed live on SN08402458, 2026-09-07 (see docs/ct-driver-plan.md §B0-B1).

    /** Handshake with the device's own advertised name. Body: {0x48, ASCII(name), sum}. */
    const val TX_CT2_HANDSHAKE: Byte = 0x48

    /** Sync clock. Body: {0x54, yearHi, yearLo, month, day, hour, min, sec, sum}. */
    const val TX_CT2_SET_DATE: Byte = 0x54

    /** Pull one record by id. Body: {0x55, idHi, idLo, sum}. */
    const val TX_CT2_PULL_GLUCOSE: Byte = 0x55

    /** Handshake ACK — fixed frame {0x48, 0x55, 0xAA, sum}. */
    const val RX_CT2_HANDSHAKE_ACK: Byte = 0x48

    /** setDate ACK — fixed frame {0x54, 0x55, 0xAA, sum}. */
    const val RX_CT2_SET_DATE_ACK: Byte = 0x54

    /** Init ACK (echoes the init opcode). */
    const val RX_CT2_INIT_ACK: Byte = 0x53

    /** Live glucose push — 15-byte record, battery byte carries real charge. */
    const val RX_CT2_PUSH_GLUCOSE: Byte = 0x44

    /**
     * Pull response — same 15-byte layout as RX_CT2_PUSH_GLUCOSE but byte 13 is
     * always 0xFF (no live battery). Confirmed live: NOT derivable from
     * TX_CT2_PULL_GLUCOSE (0x55) arithmetically; hard-coded, never computed.
     */
    const val RX_CT2_PULL_RESPONSE: Byte = 0x47

    // ---- 9-byte / 11-byte raw-current records (RX_PUSH_GLUCOSE / RX_PULL_GLUCOSE) ----

    const val RAW_RECORD_SIZE = 9
    const val WIDE_RAW_RECORD_SIZE = 11
    const val WIDE_RAW_SERIES_CHUNK_SIZE = 6
    const val CT5_RAW_CHUNK_SIZE = 11
    const val CT5_VOLTAGE_CHUNK_SIZE = 15

    // Continuation records inside one notification skip the leading opcode byte
    // (the parser sees N records of 8 bytes after the initial 9-byte header).
    const val RAW_RECORD_CONTINUATION_SIZE = 8

    /** Temperature-encoding offset (sensor adds 40 to the integer part). */
    const val TEMP_INT_OFFSET = 40

    // ---- Lifecycle / cadence defaults (overridden per family in AnytimeProfile) ----

    /** Sensor rated lifetime. CT3 is 14, 15 or 16 days depending on chemistry. */
    const val DEFAULT_RATED_LIFETIME_DAYS = 16

    /**
     * CT5 warm-up. Hardware evidence (fresh activation trace 2026-08-17): live
     * records start at glucoseId=0 and carry valid telemetry but no glucose;
     * the first non-zero glucose arrived at id=14, i.e. 14 x 3 min = 42 min.
     * 45 minutes is the vendor-rounded window that covers it.
     */
    const val CT5_WARMUP_MINUTES = 40

    /**
     * K/R sent in CT5 setParameters when neither the transmitter SSN nor a scanned
     * code yields a calibration. Both SSNs seen so far decode to R=1.0 with
     * K=1.09 and K=1.15; the transmitter computes Auto glucose from these, so a
     * scanned code replaces them as soon as the user has one.
     */
    const val CT5_DEFAULT_K = 1.10f
    const val CT5_DEFAULT_R = 1.0f

    // ---- CT-14 empirical model (Apex/Blueberry reference, 2026-09-14) ----
    //
    // "CT-14" is the product (transmitter names SN04/SN08/SN20/SN48/SN50/SN52 in
    // the CT2 protocol family — see FAMILY_TABLE). Derived from the Blueberry app's
    // own CT-14 series: 3085 records with iw/ib/t and the model's rawGlucose/glucose.
    // `rawGlucose` fits `Iw + CT14_AGING_NA_PER_DAY * elapsedDays` with a 0.0002
    // residual, and `glucose = (raw - intercept) / slope`. With no user calibration
    // the app used slope/intercept below; `Ib` does not participate at all (rows
    // differing only in Ib gave identical rawGlucose).

    /** Sensor-aging drift of the raw current, nA per day since the session start. */
    const val CT14_AGING_NA_PER_DAY = 0.4f

    /** Default CT-14 calibration line, used until the user enters a fingerstick. */
    const val CT14_DEFAULT_SLOPE = 1.667f
    const val CT14_DEFAULT_INTERCEPT = 3.33f

    // ---- CT4 MK4 reference K0 (docs/MK4_FINAL_SUMMARY.md §2, §8) ----
    //
    // CT4 has no factory QR (like CT2), so `qr.k` is usually 0. The reference
    // chain needs a real K0; the MK4 logs pin it at 1.13 (K_BASE = 1.2 * 1.13 =
    // 1.356). Used only when no user/factory K is available.
    const val CT4_DEFAULT_K0 = 1.13f

    // ---- Device family enum (`EDevice` equivalent) ----

    /**
     * Sensor family. Determines:
     *   - which BLE service variant (legacy 0xFFF0 vs proprietary 128-bit)
     *   - voltage-switching needed at first pair
     *   - rated lifetime (some sub-prefixes are 8 days, most are 14–16)
     *
     * Names mirror `EGattMessage` from the SDK.
     */
    enum class Family(val needsLegacyUuids: Boolean) {
        CT2(true),
        CT2_5(false),
        CT3(false),
        CT3_PLUS(false),
        CT3_YUWELL(false),
        CT3_ULTRASONIC(false),
        CT4(false),
        CT5(false),
        UNKNOWN(false),
    }

    /**
     * Per-prefix descriptor. `endNumber` is the vendor's nominal record horizon (vendor tables include
     * a small initialization allowance). CT5 firmware may continue emitting
     * live ids beyond this value, so it is not a hard BLE/history boundary.
     */
    data class FamilyEntry(
        val prefix: String,
        val family: Family,
        val endNumber: Int,
    ) {
        val ratedLifetimeDays: Int
            get() = endNumber / 20 / 24 // 20 readings/hour × 24 hours

        val matchUpper: String get() = prefix.uppercase(Locale.US)
    }

    val FAMILY_TABLE: List<FamilyEntry> = listOf(
        // ---- CT2 (legacy 0xFFF0 chip) ----
        FamilyEntry("SN04", Family.CT2, 6740),
        FamilyEntry("SN06", Family.CT2, 3420),
        FamilyEntry("SN08", Family.CT2, 6720),
        FamilyEntry("SN12", Family.CT2, 4800),
        FamilyEntry("SN18", Family.CT2, 3380),
        FamilyEntry("SN20", Family.CT2, 6740),
        FamilyEntry("SN22", Family.CT2, 4800),
        FamilyEntry("SN48", Family.CT2, 6740),
        FamilyEntry("SN50", Family.CT2, 6740),
        FamilyEntry("SN52", Family.CT2, 6740),
        // ---- CT2.5 ----
        FamilyEntry("SN30", Family.CT2_5, 6740),
        FamilyEntry("SN32", Family.CT2_5, 3380),
        FamilyEntry("SN36", Family.CT2_5, 6740),
        FamilyEntry("SN38", Family.CT2_5, 6740),
        FamilyEntry("SN40", Family.CT2_5, 6740),
        // ---- CT3 (target — 4/4H is SN16) ----
        FamilyEntry("SN16", Family.CT3, 6740),
        // ---- CT3 Yuwell ----
        FamilyEntry("SN26", Family.CT3_YUWELL, 6740),
        FamilyEntry("SN28", Family.CT3_YUWELL, 3380),
        FamilyEntry("SN42", Family.CT3_YUWELL, 6740),
        FamilyEntry("SN46", Family.CT3_YUWELL, 6740),
        // ---- CT3 Plus ----
        FamilyEntry("SN56", Family.CT3_PLUS, 6740),
        FamilyEntry("SN58", Family.CT3_PLUS, 3380),
        FamilyEntry("SN60", Family.CT3_PLUS, 6740),
        FamilyEntry("SN62", Family.CT3_PLUS, 6740),
        FamilyEntry("SN66", Family.CT3_PLUS, 6740),
        FamilyEntry("SN68", Family.CT3_PLUS, 6740),
        FamilyEntry("SN70", Family.CT3_PLUS, 6740),
        // ---- CT3 Ultrasonic ----
        FamilyEntry("SN17", Family.CT3_ULTRASONIC, 6740),
        FamilyEntry("SN27", Family.CT3_ULTRASONIC, 6740),
        FamilyEntry("SN29", Family.CT3_ULTRASONIC, 3380),
        FamilyEntry("SN43", Family.CT3_ULTRASONIC, 6740),
        FamilyEntry("SN47", Family.CT3_ULTRASONIC, 6740),
        FamilyEntry("SN91", Family.CT3_ULTRASONIC, 6740),
        FamilyEntry("SN96", Family.CT3_ULTRASONIC, 6740),
        FamilyEntry("SN98", Family.CT3_ULTRASONIC, 6740),
        // ---- CT4 (voltage-switching) ----
        FamilyEntry("SN72", Family.CT4, 7220),
        FamilyEntry("SN76", Family.CT4, 7220),
        FamilyEntry("SN78", Family.CT4, 7220),
        FamilyEntry("SN80", Family.CT4, 7220),
        FamilyEntry("SN82", Family.CT4, 3860),
        FamilyEntry("SN86", Family.CT4, 3860),
        FamilyEntry("SN87", Family.CT4, 7220),
        FamilyEntry("SN88", Family.CT4, 7220),
        FamilyEntry("SN90", Family.CT4, 4820),
        // ---- CT5 (integrated transmitter/sensor, encrypted identity/data layer) ----
        FamilyEntry("Anytime", Family.CT5, 7695),
    )

    /** Default fallback when the advertised name doesn't match any known prefix. */
    val FAMILY_UNKNOWN: FamilyEntry = FamilyEntry("UNKNOWN", Family.UNKNOWN, 6740)

    fun resolveFamily(deviceName: String?): FamilyEntry {
        val trimmed = deviceName?.trim().orEmpty()
        if (trimmed.length < 4) return FAMILY_UNKNOWN
        val upper = trimmed.uppercase(Locale.US)
        // Most prefixes are 4 chars (SN##); CT5 is "Anytime" (7 chars).
        FAMILY_TABLE.firstOrNull { entry -> upper.startsWith(entry.matchUpper) }
            ?.let { return it }
        return FAMILY_UNKNOWN
    }

}
