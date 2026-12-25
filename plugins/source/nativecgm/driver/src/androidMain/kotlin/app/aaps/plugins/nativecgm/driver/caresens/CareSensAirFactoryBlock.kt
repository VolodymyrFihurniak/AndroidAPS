package app.aaps.plugins.nativecgm.driver.caresens

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Puts the factory data the sensor sends in several parts into the block the calculation reads. The rules, also which part
 * may be how long, are those of Glucy 1.3.4-Alpha (cpp/air/java.cpp, buildManagedAirFactory). Where the sensor sends
 * nothing, only the values the calculation needs have their default here.
 *
 * @param sizes the length of each part in [wire], the first one with the header
 * @return null when the parts do not fit
 */
internal fun careSensAirFactoryBlock(startSeconds: Long, eapp: Float, vref: Float, wire: ByteArray, sizes: IntArray): ByteArray? {
    if (startSeconds !in 1..0xFFFFFFFFL || sizes.isEmpty() || sizes[0] !in HEADER..wire.size) return null
    val block = ByteArray(CareSensAirFactoryConfig.PACKED_BYTES)
    val values = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)
    values.putFloat(SLOPE_100, 3.5226f)
    block[LIBRARY] = 3
    values.putFloat(VREF, vref)
    values.putFloat(EAPP, eapp)
    values.putInt(CareSensAirFactoryConfig.START_OFFSET, startSeconds.toInt())
    var offset = 0
    if (wire[LIBRARY] >= 2) {
        wire.copyInto(block, 0, 0, HEADER)
        values.putShort(WARM_UP, 1800)
        offset = HEADER
    }
    var from = sizes[0]
    for (size in sizes.drop(1)) {
        if (size < 0 || size > wire.size - from) return null
        val most = if (block[LIBRARY] >= 2) (if (offset == HEADER) 157 else 205) else if (offset != 0) 125 else 202
        val count = minOf(most, size, block.size - offset)
        if (count > 0) {
            wire.copyInto(block, offset, from, from + count)
            offset += count
        }
        from += size
    }
    return block
}

private const val HEADER = 72
private const val SLOPE_100 = 5
private const val WARM_UP = 53
private const val LIBRARY = 71
private const val VREF = 434
private const val EAPP = 438
