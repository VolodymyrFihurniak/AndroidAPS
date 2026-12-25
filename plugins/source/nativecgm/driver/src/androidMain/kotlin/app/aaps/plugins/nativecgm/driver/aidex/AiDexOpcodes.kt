/* autoISF build: taken from Glucy 1.3.4-Alpha (GPL-3.0-or-later), tk.glucodata.drivers.aidex.native.protocol. See NOTICE. */
package app.aaps.plugins.nativecgm.driver.aidex

object AiDexOpcodes {

    /**
     * Official startup/device-info query.
     */
    const val GET_STARTUP_DEVICE_INFO: Int = 0x10

    /** Start new sensor (set activation datetime) */
    const val SET_NEW_SENSOR: Int = 0x20

    /** Get history range (briefStart, rawStart, newest offset) */
    const val GET_HISTORY_RANGE: Int = 0x22

    /** Get raw/calibrated history page (2-byte entries, 10-bit packed) */
    const val GET_HISTORIES_RAW: Int = 0x23

    /** Set calibration (send blood glucose reference to sensor) */
    const val SET_CALIBRATION: Int = 0x25

    /**
     * Enable sensor auto-update push mode.
     *
     * Confirmed from official `AidexXController.setAutoUpdateStatus()` native path:
     * controller opcode `0x34`, 1-byte payload set to `0x01`.
     */
    const val SET_AUTO_UPDATE_STATUS: Int = 0x34

    /**
     * Enable dynamic advertisement mode.
     *
     * Confirmed from official `AidexXController.setDynamicAdvMode(mode)` native path:
     * controller opcode `0x35`, 1-byte payload carrying the requested mode.
     */
    const val SET_DYNAMIC_ADV_MODE: Int = 0x35

    /** Length of a glucose data frame on F003 */
    const val DATA_FRAME_LENGTH: Int = 17

    /** 10-bit glucose mask for packed value extraction */
    const val GLUCOSE_MASK: Int = 0x03FF

    /** Maximum valid glucose reading in mg/dL */
    const val MAX_VALID_GLUCOSE: Int = 500

    /** Minimum valid glucose reading in mg/dL */
    const val MIN_VALID_GLUCOSE: Int = 20

    /** Sentinel value indicating invalid/no reading (10-bit max = 1023) */
    const val SENTINEL_GLUCOSE: Int = 1023

    /** Direct mg/dL reading opcodes, scaling factor = 1.0 */
    val DIRECT_OPCODES: Set<Int> = setOf(0xA1, 0xA4, 0x5B, 0xD7)

    /** Half-scale reading opcodes, scaling factor = 0.5 */
    val HALF_SCALE_OPCODES: Set<Int> = setOf(0xD2)

    /** Returns the scaling factor for a given opcode, or null if unknown */
    fun scalingFactor(opcode: Int): Float? {
        if (opcode in DIRECT_OPCODES) return 1.0f
        if (opcode in HALF_SCALE_OPCODES) return 0.5f
        return null
    }

    /** Row size for 0x23 calibrated history records (2 bytes per row) */
    const val HISTORY_RAW_ROW_SIZE: Int = 2
}
