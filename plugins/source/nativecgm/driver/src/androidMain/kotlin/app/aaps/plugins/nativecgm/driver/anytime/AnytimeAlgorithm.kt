package app.aaps.plugins.nativecgm.driver.anytime

import app.aaps.plugins.nativecgm.driver.anytime.AnytimeConstants.Family
import java.nio.ByteBuffer

/**
 * The glucose for the raw current of an Anytime sensor. Which model is used is that of Glucy 1.3.4-Alpha
 * (AnytimeAlgorithm). Its last fallback, a line with average numbers, is left out: it gives a value that looks real.
 *
 * It needs the records in order.
 *
 * @param k the sensitivity from the code of the sensor, or null when the code is not known
 */
class AnytimeAlgorithm(private val family: Family, private val k: Float?, private val r: Float?) {

    /** [errorCode] is 0 when the model has nothing to say about the signal. */
    data class Result(val mgdl: Double, val errorCode: Int)

    /** The next record it has not seen. */
    var next = 0
        private set

    private var maker = AnytimeNativeState()
    private var model = AnytimeCalibrator(k ?: AnytimeConstants.CT4_DEFAULT_K0)

    fun process(record: AnytimeRawRecord): Result {
        val previous = next - 1
        next = record.glucoseId + 1
        return when (family) {
            // The transmitter has no code. These are the numbers of the maker's app before a calibration
            Family.CT2              -> {
                val aged = record.iwNa + AnytimeConstants.CT14_AGING_NA_PER_DAY * record.glucoseId / RECORDS_PER_DAY
                Result((aged - AnytimeConstants.CT14_DEFAULT_INTERCEPT) / AnytimeConstants.CT14_DEFAULT_SLOPE * MGDL, 0)
            }

            Family.CT2_5, Family.CT4 -> Result(model.computeNext(record).toDouble() * MGDL, 0)

            else                    -> {
                val out = AnytimeNativeAlgorithm.process(
                    AnytimeNativeInput().also {
                        it.glucoseId = record.glucoseId
                        it.iw = record.iwNa
                        it.ib = record.ibNa
                        it.temperatureC = record.temperatureC
                        it.k0 = requireNotNull(k)
                        it.r = requireNotNull(r)
                    }, maker, previous.coerceAtLeast(0)
                )
                Result(out.mgdl.toDouble(), out.errorCode)
            }
        }
    }

    fun reset() {
        next = 0
        maker = AnytimeNativeState()
        model = AnytimeCalibrator(k ?: AnytimeConstants.CT4_DEFAULT_K0)
    }

    fun save(): ByteArray {
        val state = maker.encode().hexToByteArray()
        val at = model.snapshot()
        return ByteBuffer.allocate(16 + state.size).putInt(next).putFloat(at.tempSmoothPrev).putFloat(at.filteredPrev).putInt(at.lastGlucoseId).put(state).array()
    }

    fun load(saved: ByteArray): Boolean {
        if (saved.size != 16 + AnytimeNativeState.TOTAL_BYTES) return false
        val from = ByteBuffer.wrap(saved)
        val at = from.getInt()
        val calibrator = AnytimeCalibrator.State(from.getFloat(), from.getFloat(), from.getInt())
        maker = AnytimeNativeState.decode(saved.copyOfRange(16, saved.size).toHexString()) ?: return false
        if (calibrator.lastGlucoseId >= 0) model.restoreState(calibrator)
        next = at
        return true
    }

    private companion object {

        const val MGDL = 18.0
        const val RECORDS_PER_DAY = 480f
    }
}
