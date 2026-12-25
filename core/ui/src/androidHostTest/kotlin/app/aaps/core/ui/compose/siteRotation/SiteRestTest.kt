package app.aaps.core.ui.compose.siteRotation

import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TE
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SiteRestTest {

    private val day = 24 * 60 * 60_000L
    private val now = 1_000 * day

    private fun change(type: TE.Type, location: TE.Location?, daysAgo: Long) =
        TE(timestamp = now - daysAgo * day, type = type, glucoseUnit = GlucoseUnit.MGDL).also { it.location = location }

    private val entries = listOf(
        change(TE.Type.CANNULA_CHANGE, TE.Location.FRONT_LEFT_UPPER_ABDOMEN, 2),
        change(TE.Type.CANNULA_CHANGE, TE.Location.FRONT_LEFT_UPPER_ABDOMEN, 20),
        change(TE.Type.CANNULA_CHANGE, TE.Location.FRONT_RIGHT_UPPER_ABDOMEN, 9),
        change(TE.Type.CANNULA_CHANGE, TE.Location.NONE, 1),
        change(TE.Type.CANNULA_CHANGE, null, 1),
        change(TE.Type.SENSOR_CHANGE, TE.Location.BACK_LEFT_UPPER_ARM, 12)
    )

    @Test
    fun `the last use of a site counts, a record without a site does not`() {
        assertThat(siteRestDays(entries, showPumpSites = true, showCgmSites = false, now = now)).containsExactly(
            TE.Location.FRONT_LEFT_UPPER_ABDOMEN, 2,
            TE.Location.FRONT_RIGHT_UPPER_ABDOMEN, 9
        )
    }

    @Test
    fun `only the kinds that are shown count`() {
        assertThat(siteRestDays(entries, showPumpSites = false, showCgmSites = true, now = now)).containsExactly(TE.Location.BACK_LEFT_UPPER_ARM, 12)
        assertThat(siteRestDays(entries, showPumpSites = false, showCgmSites = false, now = now)).isEmpty()
    }

    @Test
    fun `the longest rest needs two sites to compare and no tie`() {
        assertThat(longestRest(siteRestDays(entries, true, false, now))).isEqualTo(TE.Location.FRONT_RIGHT_UPPER_ABDOMEN to 9)
        assertThat(longestRest(mapOf(TE.Location.BACK_LEFT_UPPER_ARM to 12))).isNull()
        assertThat(longestRest(mapOf(TE.Location.BACK_LEFT_UPPER_ARM to 3, TE.Location.BACK_RIGHT_UPPER_ARM to 3))).isNull()
    }
}
