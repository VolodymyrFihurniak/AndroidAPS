package app.aaps.ui.compose.stats

import kotlin.test.Test
import kotlin.test.assertEquals

/** autoISF build: a share of the day in minutes, exact where it matters (lows) and rounded for the long bands. */
class MinutesOfDayTest {

    @Test
    fun lowsAreExactToTheMinute() {
        assertEquals(0, minutesOfDay(0.0))
        assertEquals(9, minutesOfDay(0.6))
        assertEquals(49, minutesOfDay(3.4))
        assertEquals(58, minutesOfDay(4.0))
    }

    @Test
    fun longTimesAreInTens() {
        assertEquals(300, minutesOfDay(21.0))
        assertEquals(1020, minutesOfDay(71.0))
        assertEquals(1440, minutesOfDay(100.0))
    }
}
