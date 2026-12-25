package app.aaps.core.interfaces.source

import kotlinx.coroutines.flow.StateFlow

/**
 * autoISF build: a BG source that knows how its sensor is doing. The sensor tile of the overview shows this instead of the
 * time since the last recorded sensor change, and a tap on the tile opens the screen of the source.
 */
interface SensorTileSource {

    val sensorTile: StateFlow<SensorTileState>
}

/** @param state what the sensor does now */
data class SensorTileState(
    val state: State,
    val startedAtMs: Long = 0,
    val warmupEndsAtMs: Long = 0,
    val endsAtMs: Long = 0,
    /** Since when nothing is heard, or no value comes. */
    val sinceMs: Long? = null
) {

    enum class State {

        /** No sensor is connected. */
        NONE,
        CONNECTING,
        WARMING_UP,
        WORKING,
        SIGNAL_LOST,

        /** The link works, and the sensor gives no usable value. */
        NO_VALUE,
        NO_VALUE_COLD,
        NO_VALUE_WARM,

        /** The sensor does not answer this phone any more, and must be scanned again. */
        NEEDS_SCAN,

        /** Its time is over, or it has stopped itself. */
        ENDED
    }
}
