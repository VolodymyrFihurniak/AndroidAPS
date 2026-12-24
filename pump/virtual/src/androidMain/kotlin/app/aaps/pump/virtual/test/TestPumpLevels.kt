package app.aaps.pump.virtual.test

import app.aaps.core.data.time.T

/**
 * autoISF build: reservoir and battery of the test pump.
 *
 * Both go down like on a real pump and fill up again on their own at [LOW], so that the screens show every level
 * from full to almost empty.
 */
internal class TestPumpLevels(private var lastUpdate: Long) {

    var reservoir = 60.0
        private set
    var battery = 80.0
        private set

    /** Time passed: the basal ([basalRate] in U/h) and the battery went down. */
    fun passTime(now: Long, basalRate: Double) {
        val hours = (now - lastUpdate).coerceAtLeast(0L) / T.hours(1).msecs().toDouble()
        lastUpdate = now
        use(basalRate * hours)
        battery -= hours * BATTERY_PER_HOUR
        if (battery < LOW) battery = 100.0
    }

    fun use(units: Double) {
        reservoir -= units.coerceAtLeast(0.0)
        if (reservoir < LOW) reservoir = FULL_RESERVOIR
    }

    companion object {

        const val LOW = 4.0
        const val FULL_RESERVOIR = 200.0
        const val BATTERY_PER_HOUR = 5.0
    }
}
