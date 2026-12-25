package app.aaps.plugins.nativecgm.driver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SensorClockTest {

    private val start = 1_800_000_000_000L
    private fun at(minute: Int, extraMs: Long = 0) = start + minute * 60_000L + extraMs

    @Test
    fun aLateMessageDoesNotMoveTheReadings() {
        val clock = SensorClock.first(100, at(100)).heard(101, at(101, 45_000))
        assertTrue(clock.timeOf(101) - at(101) <= 900, "${clock.timeOf(101) - at(101)}")
    }

    @Test
    fun aLateFirstMessageIsCorrectedByTheNextOne() {
        val clock = SensorClock.first(100, at(100, 50_000)).heard(101, at(101))
        assertEquals(at(101), clock.timeOf(101))
    }

    @Test
    fun aSensorWithSlowMinutesStaysInStep() {
        var clock = SensorClock.first(0, start)
        // 0.8 % slower than the phone, over two days.
        for (m in 1..2880) {
            val now = start + m * 60_480L
            clock = clock.heard(m, now)
            assertTrue(now - clock.timeOf(m) in 0..1_000)
        }
    }

    @Test
    fun aChangedPhoneClockIsFollowed() {
        val clock = SensorClock.first(100, at(100))
        assertEquals(at(101) + 3_600_000, clock.heard(101, at(101) + 3_600_000).timeOf(101))
        assertEquals(at(101) - 3_600_000, clock.heard(101, at(101) - 3_600_000).timeOf(101))
    }

    @Test
    fun noReadingIsInTheFuture() {
        var clock = SensorClock.first(10, at(10, 20_000))
        for ((m, late) in listOf(11 to 0L, 12 to 59_000L, 13 to 5_000L, 40 to 100_000L, 41 to 0L)) {
            clock = clock.heard(m, at(m, late))
            assertTrue(clock.timeOf(m) <= at(m, late))
        }
    }
}
