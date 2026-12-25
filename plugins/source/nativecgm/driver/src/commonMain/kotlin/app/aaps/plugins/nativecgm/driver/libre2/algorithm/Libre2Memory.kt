/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

import kotlin.math.floor
import kotlin.math.min

/**
 * The memory of a Libre 2 (344 bytes, decrypted), as an NFC scan reads it: the factory data, the last 16 minutes and the
 * last 8 hours in steps of 15 minutes.
 */
class Libre2Memory(fram: ByteArray) {

    internal val fram: ByteArray = fram.copyOf()

    init {
        require(fram.size == SIZE) { "sensor memory of ${fram.size} bytes" }
    }

    /** What the sensor says of itself. */
    enum class Phase { NOT_STARTED, WARMING_UP, RUNNING, ENDED, FAILED, UNKNOWN }

    private val phaseByte: Int get() = fram.u8(4)
    internal val framAge: Int = fram.u16(316)
    private val footerAge: Int = fram.u16(0x146)
    private val trendPointer: Int = fram.u8(26)
    private val historyPointer: Int = fram.u8(27)
    internal val factory: FactoryMetadata = FactoryMetadata.of(this.fram)

    /** The minutes since the start, by the sensor's own counter. */
    val ageMinutes: Int get() = framAge

    val phase: Phase
        get() = when (phaseByte) {
            1    -> Phase.NOT_STARTED
            2    -> Phase.WARMING_UP
            3    -> Phase.RUNNING
            4, 5 -> Phase.ENDED
            6    -> Phase.FAILED
            else -> Phase.UNKNOWN
        }

    internal val readable: Boolean get() = phaseByte in 2..4

    /** The sensor has written its last record. */
    internal val finalReadings: Boolean get() = footerAge != 0 && framAge >= footerAge
    private val readingAge: Int get() = if (finalReadings) footerAge else framAge

    private val pointersValid: Boolean
        get() = trendPointer < 16 && historyPointer < 32 && ((readingAge - trendPointer) and 15) <= min(readingAge, 5)

    private val checksumsValid: Boolean
        get() = BLOCKS.all { (from, to) -> libreCrc(fram, from + 2, to) == fram.u16(from) }

    /** All three checksums are right: the memory was read and decrypted whole. */
    val valid: Boolean by lazy { checksumsValid && pointersValid }

    /** A sensor that was never started. */
    val needsActivation: Boolean get() = phaseByte == 1 && valid && framAge == 0

    /** The minute of the newest record. The counter can be ahead of it while the sensor writes. */
    internal val minute: Int get() = (readingAge - ((readingAge - trendPointer) and 15)) and 0xffff

    /** When the sensor was started, by its own counter and the clock correction its factory data gives. */
    fun estimatedStart(nowSeconds: Long): Long {
        val clockWord = footerAge
        if (clockWord == 0) return nowSeconds
        val clockDays = when (nominalWearMinutes(fram.u8(0x142)) / (24 * 60)) {
            10   -> 10.36
            15   -> 15.54
            21   -> 21.75
            30   -> 31.07
            else -> 14.5
        }
        var scale = clockDays * 24.0
        scale *= 60.0
        scale /= clockWord.toDouble()
        var elapsed = framAge.toDouble() * scale
        elapsed *= 1.0075
        elapsed *= 60.0
        return nowSeconds - floor(elapsed + 0.5).toLong()
    }

    /** The raw records in the order of time, as the state keeps them. */
    internal fun trendCache(): IntArray {
        val count = min(minute, 16)
        val start = if (minute < 16) (16 - trendPointer) % 16 else 0
        return ring(28, 16, trendPointer, count, start)
    }

    internal fun historyCache(): IntArray {
        val count = min(Libre2Numeric.completedHistoryIndex(minute), 32)
        val start = if (minute < 482) (32 - historyPointer) % 32 else 0
        return ring(124, 32, historyPointer, count, start)
    }

    private fun ring(at: Int, size: Int, pointer: Int, count: Int, start: Int): IntArray {
        val out = IntArray(size * WORDS)
        for (i in 0 until count) unpack(at + 6 * ((pointer + (start + i) % size) % size)).copyInto(out, WORDS * i)
        return out
    }

    private fun unpack(at: Int): IntArray {
        var bits = 0L
        for (i in 0 until 6) bits = bits or (fram.u8(at + i).toLong() shl (8 * i))
        val delta = ((bits shr 38) and 0x1ff).toInt()
        val reference = factory.temperatureReference + if (bits shr 47 != 0L) -delta else delta
        return intArrayOf(
            (bits and 0x3fff).toInt(), ((bits shr 26) and 0xfff).toInt(), ((bits shr 14) and 0xc00).toInt(), reference and 0xffff, ((bits shr 14) and 0x3ff).toInt()
        )
    }

    companion object {

        const val SIZE = 344

        /** Three parts, each with its checksum in the first two bytes. */
        private val BLOCKS = listOf(0 to 24, 24 to 320, 320 to 344)
    }
}
