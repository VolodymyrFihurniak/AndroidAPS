/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

/** What the 6 bytes a Libre sensor answers to the first NFC command say about it. */
class Libre2PatchInfo(bytes: ByteArray) {

    val bytes: ByteArray = bytes.copyOf()

    init {
        require(bytes.size == SIZE) { "patch info of ${bytes.size} bytes" }
    }

    private val type: Int get() = bytes.u8(2)

    /** 1 or 2: the way this Libre 2 encrypts NFC and Bluetooth. 0: not a Libre 2, or one with no Bluetooth. */
    val generation: Int
        get() = when (type shr 4) {
            3    -> if (type and 15 < 9) 1 else 2
            7    -> if (type and 15 < 4) 1 else 2
            else -> 0
        }

    /** The record of the sensor can still be read as the first generation, also with the login of the second. */
    internal val hasClassicPayload: Boolean get() = type in 0x30..0x38 || type in 0x70..0x78

    val family: Int get() = (type shr 4).takeIf { it == 3 || it == 7 } ?: 0

    val warmupMinutes: Int get() = 60

    /** How long the sensor is made to be worn: 14 days, 15 for a Libre 2 Plus, and other lengths of some regions. */
    val wearMinutes: Int get() = nominalWearMinutes(type)

    /** The word of the patch that takes part in the keys. */
    internal val keyWord: Int get() = bytes.u16(4)

    companion object {

        const val SIZE = 6
    }
}

/** The wear of a sensor by its type byte, which stands in the patch info and in the memory. */
internal fun nominalWearMinutes(type: Int): Int =
    24 * 60 * when (type) {
        4, 0x31, 0x36, 0x3a, 0x71, 0x7a -> 15
        6, 0x32, 0x37, 0x3b, 0x72, 0x7b -> 21
        0x33                            -> 30
        5, 0x34, 0x38, 0x3c, 0x74, 0x7c -> 10
        else                            -> 14
    }

/** The serial number printed on the sensor (11 characters), from the 8 bytes of its NFC id. */
fun libreSerial(family: Int, uid: ByteArray): String {
    require(uid.size == 8) { "NFC id of ${uid.size} bytes" }
    val b = IntArray(8) { uid.u8(it) }
    val digits = intArrayOf(
        family,
        b[5] shr 3,
        (b[4] shr 6) or ((b[5] and 7) shl 2),
        (b[4] shr 1) and 31,
        ((b[4] and 1) shl 4) or (b[3] shr 4),
        ((b[3] and 15) shl 1) or (b[2] shr 7),
        (b[2] shr 2) and 31,
        ((b[2] and 3) shl 3) or (b[1] shr 5),
        b[1] and 31,
        b[0] shr 3,
        (b[0] shl 2) and 31
    )
    return digits.map { SERIAL_DIGITS[it] }.toCharArray().concatToString()
}

private const val SERIAL_DIGITS = "0123456789ACDEFGHJKLMNPQRTUVWXYZ"
