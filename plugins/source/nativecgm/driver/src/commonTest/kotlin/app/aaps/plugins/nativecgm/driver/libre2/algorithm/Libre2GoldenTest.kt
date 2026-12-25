package app.aaps.plugins.nativecgm.driver.libre2.algorithm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The calculation gives exactly what the programs it was translated from give. See [LIBRE2_GOLDEN]. */
class Libre2GoldenTest {

    private fun hex(text: String) = ByteArray(text.length / 2) { text.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    /** The last two bytes of a state are its checksum, so equal ones mean that the whole state is equal. */
    private fun check(rules: Libre2Rules, at: Int) {
        val algorithm = Libre2Algorithm(rules)
        var state: Libre2State? = null
        var values = 0
        for ((n, line) in LIBRE2_GOLDEN.withIndex()) {
            val f = line.split(" ")
            if (f[0] == "S") {
                state = assertNotNull(algorithm.started(Libre2Memory(hex(f[2])), Libre2PatchInfo(hex(f[1])), f[3].toLong()))
                assertEquals(f[4], checksum(state))
                continue
            }
            val before = assertNotNull(state)
            val outcome = run(algorithm, before, f)
            assertEquals(f[at] == "1", outcome is Libre2Outcome.Reading, "line $n")
            if (outcome is Libre2Outcome.Reading) {
                state = outcome.result.state
                assertEquals(f[at + 1].toInt(), outcome.result.glucose ?: 0, "line $n")
                if (outcome.result.glucose != null) values++
            }
            assertEquals(f[at + 2], checksum(assertNotNull(state)), "line $n")
        }
        assertTrue(values > 50, "$values")
    }

    private fun run(algorithm: Libre2Algorithm, state: Libre2State, f: List<String>) =
        if (f[0] == "N") algorithm.scan(state, Libre2Memory(hex(f[2])), f[1].toLong()) else algorithm.frame(state, hex(f[2]), f[1].toLong())

    private fun checksum(state: Libre2State): String =
        state.encode().takeLast(2).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    @Test
    fun asGlucy() = check(Libre2Rules.GLUCY, 3)

    @Test
    fun asJuggluco() = check(Libre2Rules.JUGGLUCO, 6)

    /** The rules of the loop give no value where Abbott's checks, as Juggluco has them, give none. */
    @Test
    fun theLoopIsNeverLessStrict() {
        val loop = Libre2Algorithm(Libre2Rules.LOOP)
        val strict = Libre2Algorithm(Libre2Rules.JUGGLUCO)
        var state: Libre2State? = null
        for ((n, line) in LIBRE2_GOLDEN.withIndex()) {
            val f = line.split(" ")
            if (f[0] == "S") {
                state = loop.started(Libre2Memory(hex(f[2])), Libre2PatchInfo(hex(f[1])), f[3].toLong())
                continue
            }
            val before = assertNotNull(state)
            val mine = run(loop, before, f)
            val theirs = run(strict, before, f)
            if (mine is Libre2Outcome.Reading) {
                if ((theirs as Libre2Outcome.Reading).result.glucose == null) assertNull(mine.result.glucose, "line $n")
                state = mine.result.state
            }
        }
    }
}
