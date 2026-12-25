/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

internal fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xff
internal fun ByteArray.u16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)
internal fun ByteArray.s16(at: Int): Int = u16(at).toShort().toInt()
internal fun ByteArray.u32(at: Int): Long = (u16(at).toLong() or (u16(at + 2).toLong() shl 16))
internal fun ByteArray.f32(at: Int): Float = Float.fromBits(u32(at).toInt())

internal fun ByteArray.put16(at: Int, value: Int) {
    this[at] = value.toByte()
    this[at + 1] = (value ushr 8).toByte()
}

internal fun ByteArray.put32(at: Int, value: Long) {
    put16(at, value.toInt() and 0xffff)
    put16(at + 2, (value ushr 16).toInt() and 0xffff)
}

internal fun ByteArray.putFloat(at: Int, value: Float) = put32(at, value.toRawBits().toLong() and 0xffffffffL)

/** Rounds half away from zero, as C's lround. */
internal fun lround(value: Double): Long =
    if (value >= 0) kotlin.math.floor(value + 0.5).toLong() else kotlin.math.ceil(value - 0.5).toLong()

/** The sensor's CRC-16: reflected 0x8408, initial 0xFFFF, result bit-reversed. */
internal fun libreCrc(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): Int {
    var crc = 0xffff
    for (i in from until to) {
        crc = crc xor bytes.u8(i)
        repeat(8) { crc = (crc ushr 1) xor (if (crc and 1 != 0) 0x8408 else 0) }
    }
    var reversed = 0
    repeat(16) {
        reversed = (reversed shl 1) or (crc and 1)
        crc = crc ushr 1
    }
    return reversed
}
