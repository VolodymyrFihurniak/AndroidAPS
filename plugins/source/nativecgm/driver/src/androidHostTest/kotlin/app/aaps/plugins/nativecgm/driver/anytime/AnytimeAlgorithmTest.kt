package app.aaps.plugins.nativecgm.driver.anytime

import app.aaps.plugins.nativecgm.driver.anytime.AnytimeConstants.Family
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the numbers of the maker's library (see AnytimeNativeCt3Tests) do not reach: a whole sensor life. */
class AnytimeAlgorithmTest {

    private fun record(id: Int, current: Float) = AnytimeRawRecord(0, id, 1f, current, 34f + sin(id / 100f), ByteArray(0))
    private fun AnytimeAlgorithm.run(ids: IntRange, current: (Int) -> Float) = ids.map { process(record(it, current(it))) }

    @Test
    fun `a steady current stays a steady value for the whole life`() {
        val values = AnytimeAlgorithm(Family.CT3, 1.2f, 1f).run(0..6700) { 11f + 0.1f * (it % 3) }
        assertTrue(values.all { it.errorCode == 0 })
        assertTrue(values.drop(600).all { it.mgdl in 104.0..116.0 }, "${values.drop(600).minOf { it.mgdl }}..${values.drop(600).maxOf { it.mgdl }}")
    }

    @Test
    fun `follows the days, and a sensor that gets weaker`() {
        val day = { it: Int -> 13f + 4f * sin(it * 2 * PI / 480).toFloat() + 0.1f * (it % 3) }
        val fresh = AnytimeAlgorithm(Family.CT3, 1.2f, 1f).run(0..6700, day)
        val weaker = AnytimeAlgorithm(Family.CT3, 1.2f, 1f).run(0..6700) { day(it) * (1 - 0.3f * it / 6700f) }
        for (id in 600..6700 step 50) {
            val expected = day(id) * 0.9 / (1.2 * 1.35) * 18
            assertTrue(fresh[id].mgdl in expected * 0.8..expected * 1.2, "$id: ${fresh[id].mgdl}, $expected")
            assertTrue(weaker[id].mgdl in expected * 0.75..expected * 1.25, "$id: ${weaker[id].mgdl}, $expected")
        }
    }

    @Test
    fun `without a current there is no value`() {
        for (family in listOf(Family.CT3, Family.CT4)) {
            val algorithm = AnytimeAlgorithm(family, 1.2f, 1f)
            algorithm.run(0..700) { 11f }
            val gone = algorithm.run(701..760) { 0f }
            assertTrue(gone.drop(25).all { it.errorCode != 0 || it.mgdl < 20 }, "$family: ${gone.map { "${it.mgdl.toInt()}/${it.errorCode}" }}")
        }
    }

    @Test
    fun `goes on the same after it was saved`() {
        val current = { it: Int -> 13f + 4f * sin(it / 50f) }
        for (family in listOf(Family.CT3_PLUS, Family.CT4, Family.CT2)) {
            val whole = AnytimeAlgorithm(family, 1.2f, 1f).run(0..1500, current)
            val before = AnytimeAlgorithm(family, 1.2f, 1f).also { it.run(0..999, current) }
            val after = AnytimeAlgorithm(family, 1.2f, 1f)
            assertTrue(after.load(before.save()))
            assertEquals(1000, after.next)
            assertEquals(whole.drop(1000), after.run(1000..1500, current))
        }
    }
}
