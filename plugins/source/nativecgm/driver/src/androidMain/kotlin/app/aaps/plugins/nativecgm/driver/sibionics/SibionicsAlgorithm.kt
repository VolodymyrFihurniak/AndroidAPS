package app.aaps.plugins.nativecgm.driver.sibionics

import app.aaps.plugins.nativecgm.driver.sibionics.v116a.SibionicsExactV116ACore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.abs

/** What the cores tell about their inside. Kept because the copied cores fill it, and their tests check it. */
internal data class SibionicsChemicalSignal(val mmol: Float, val qualityFlags: Int)

internal data class SibionicsSensorObservation(
    val calibratedMmol: Float,
    val chemicalMmol: Float,
    val sensorStateCompensationMmol: Float,
    val qualityFlags: Int,
    val factorySensitivity: Float,
    val activeSensitivity: Float,
    val sensorAgeMinutes: Int,
    val family: Int
)

/**
 * Glucose from the raw current of the sensor, with the maker's own algorithm: V1.1.6A for some types, V1.1.5G for the
 * others. It is that of Glucy 1.3.4-Alpha (SibionicsAlgorithmContext) without its own models.
 *
 * The maker works out a value every fifth minute. The minutes between take the last difference from the raw value, as the
 * maker's library does. Unlike there, a raw value is never given in place of a value of the algorithm.
 */
internal class SibionicsAlgorithm(variant: SibionicsConstants.Variant, private val sensitivity: Float) {

    private val v116 = if (variant.usesV116AAlgorithm) SibionicsExactV116ACore(sensitivity) else null
    private val v115 = if (variant.usesV116AAlgorithm) null else SibionicsExactV115GCore().also { it.configure(sensitivity) }

    /** The value of the algorithm less the raw one, as of its last value. */
    private var delta = Float.NaN

    fun reset() {
        v116?.reset()
        v115?.reset()
        delta = Float.NaN
    }

    /** Glucose in mmol/L, or null while the algorithm has none. Has to be called once for each minute, in order. */
    fun process(rawMmol: Float, temperatureC: Float, index: Int): Float? {
        if (!rawMmol.isFinite() || rawMmol <= 0f) return null
        val worked = v116?.process(rawMmol, temperatureC, index) ?: v115?.process(rawMmol, temperatureC, index)
        val value = if (worked != null && worked.isFinite() && worked > LEAST && worked <= SibionicsConstants.MAX_ALGORITHM_GLUCOSE_MMOL) {
            delta = worked - rawMmol
            worked
        } else tenths(rawMmol + delta)
        return value.takeIf { it.isFinite() && it > 0f && it <= SibionicsConstants.MAX_ALGORITHM_GLUCOSE_MMOL && abs(delta) < MOST_DELTA }
    }

    fun save(): ByteArray = ByteArrayOutputStream().use { bytes ->
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.writeFloat(sensitivity)
            out.writeFloat(delta)
            val core = v116?.snapshot() ?: checkNotNull(v115).snapshot()
            out.writeInt(core.size)
            out.write(core)
        }
        bytes.toByteArray()
    }

    /** False when [saved] does not fit. The algorithm is as new then. */
    fun load(saved: ByteArray): Boolean {
        val fits = runCatching {
            DataInputStream(ByteArrayInputStream(saved)).use { input ->
                if (input.readInt() != VERSION || input.readFloat() != sensitivity) return@use false
                val savedDelta = input.readFloat()
                val core = ByteArray(input.readInt().also { require(it in 1..MOST_BYTES) })
                input.readFully(core)
                val loaded = v116?.restore(core) ?: checkNotNull(v115).restore(core)
                if (loaded) delta = savedDelta
                loaded
            }
        }.getOrDefault(false)
        if (!fits) reset()
        return fits
    }

    private fun tenths(value: Float): Float = if (value.isFinite()) (value * 10f + 0.5f).toInt() / 10f else Float.NaN

    companion object {

        private const val VERSION = 1
        private const val MOST_BYTES = 64 * 1024
        private const val LEAST = 1f
        private const val MOST_DELTA = 40f
    }
}
