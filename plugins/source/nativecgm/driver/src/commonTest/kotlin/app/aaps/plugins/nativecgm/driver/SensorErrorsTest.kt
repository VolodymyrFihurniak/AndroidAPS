package app.aaps.plugins.nativecgm.driver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SensorErrorsTest {

    private var now = 1_800_000_000_000L
    private var saved: String? = null
    private var broken = false
    private val store = object : SensorStore {
        override fun load(): String? = saved
        override fun save(value: String?) {
            check(!broken) { "no room" }
            saved = value
        }
    }

    private fun errors() = SensorErrors(store) { now }

    @Test
    fun theSameErrorCloseTogetherIsOneEntry() {
        val errors = errors()
        repeat(90) {
            errors.add(SensorErrorKind.NOT_FOUND, "TIMEOUT")
            now += 60_000
        }
        val one = errors.all.value.single()
        assertEquals(90, one.count)
        assertEquals(89 * 60_000L, one.lastMs - one.firstMs)
        now += 2 * 60 * 60_000
        errors.add(SensorErrorKind.NOT_FOUND)
        assertEquals(listOf(1, 90), errors.all.value.map { it.count })
    }

    @Test
    fun theNewestIsFirstAndAllAreKeptOverARestart() {
        errors().add(SensorErrorKind.LINK_LOST, "NO_LINK, status 8")
        now += 60_000
        errors().add(SensorErrorKind.DAMAGED)
        val again = errors().all.value
        assertEquals(listOf(SensorErrorKind.DAMAGED, SensorErrorKind.LINK_LOST), again.map { it.kind })
        assertEquals("NO_LINK, status 8", again[1].code)
    }

    @Test
    fun oldEntriesGoAndTheListStaysShort() {
        val errors = errors()
        errors.add(SensorErrorKind.ENDED)
        now += 22L * 24 * 60 * 60_000
        errors.add(SensorErrorKind.DAMAGED)
        assertEquals(1, errors.all.value.size)
        repeat(300) {
            now += 31 * 60_000
            errors.add(SensorErrorKind.DAMAGED)
        }
        assertEquals(200, errors.all.value.size)
    }

    @Test
    fun aStorageThatFailsOrIsDamagedDoesNoHarm() {
        saved = "[{"
        val errors = errors()
        assertTrue(errors.all.value.isEmpty())
        broken = true
        errors.add(SensorErrorKind.TOO_COLD)
        assertEquals(1, errors.all.value.size)
    }
}
