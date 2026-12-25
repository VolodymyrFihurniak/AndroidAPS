package app.aaps.core.ui.compose.siteRotation

import app.aaps.core.data.model.TE
import kotlin.time.Duration.Companion.milliseconds

/**
 * autoISF build: how many whole days each site has rested since the last cannula or sensor on it, for the kinds that are
 * shown. A site with no record is left out: nobody knows how long it has rested.
 */
fun siteRestDays(entries: List<TE>, showPumpSites: Boolean, showCgmSites: Boolean, now: Long): Map<TE.Location, Int> =
    entries
        .filter { (showPumpSites && it.type == TE.Type.CANNULA_CHANGE) || (showCgmSites && it.type == TE.Type.SENSOR_CHANGE) }
        .filter { it.timestamp <= now }
        .mapNotNull { entry -> entry.location?.takeIf { it != TE.Location.NONE }?.let { it to entry.timestamp } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, times) -> (now - times.max()).milliseconds.inWholeDays.toInt() }

/** The site that has rested longest, when there are at least two to compare and it differs from the others. */
fun longestRest(days: Map<TE.Location, Int>): Pair<TE.Location, Int>? {
    if (days.size < 2) return null
    val longest = days.maxBy { it.value }
    return longest.toPair().takeIf { days.values.count { it == longest.value } == 1 }
}
