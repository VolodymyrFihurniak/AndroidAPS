package app.aaps.ui.compose.history

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.test.core.app.ApplicationProvider
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.ui.compose.stats.AgpStatsData
import app.aaps.ui.compose.stats.AgpTirBreakdown
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.brokenWords
import app.aaps.ui.compose.testing.setAapsContent
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.aaps.ui.R as UiR

/** autoISF build: the shown day in three numbers */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h800dp")
class HistoryDayTilesTest {

    @get:Rule
    val compose = createComposeRule()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val screen = AapsScreenFixture()

    @Before
    fun setUp() {
        whenever(screen.profileUtil.units).thenReturn(GlucoseUnit.MMOL)
        whenever(screen.profileUtil.fromMgdlToStringInUnits(any(), any())).thenReturn("7.4")
    }

    private fun day(availableDays: Double = 0.98, insulin: Double? = 31.2, readings: Int = 280) = HistoryDaySummary(
        glucose = AgpStatsData(
            lowMgdl = 70.27,
            highMgdl = 180.16,
            readingCount = readings,
            availableDays = availableDays,
            averageMgdl = 133.0,
            tir = AgpTirBreakdown(inRange = 77.6)
        ),
        insulin = insulin,
        hours = 24
    )

    private fun show(summary: HistoryDaySummary?) = compose.setAapsContent(screen) { HistoryDayTiles(summary) }

    private fun text(id: Int, vararg args: Any) = ctx.getString(id, *args)

    @Test
    fun `the tiles show time in range, mean glucose and insulin`() {
        show(day())

        compose.onNodeWithText(text(UiR.string.stats_percent_whole, 78)).assertExists()
        compose.onNodeWithText("7.4").assertExists()
        compose.onNodeWithText("31.20 U").assertExists()
    }

    @Test
    fun `a day without data shows dashes`() {
        show(day(insulin = null, readings = 0))

        compose.onAllNodesWithText(text(UiR.string.history_no_value)).assertCountEquals(3)
    }

    @Test
    fun `readings that cover only part of the day are said`() {
        show(day(availableDays = 0.25))

        compose.onNodeWithText(text(UiR.string.history_coverage, 6, 24)).assertExists()
    }

    @Test
    fun `numbers are not shown while the day is loading`() {
        show(null)

        compose.onAllNodesWithText(text(UiR.string.history_loading_value)).assertCountEquals(3)
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp", fontScale = 1.6f)
    fun `no word is broken on a narrow screen with large text`() {
        show(day(availableDays = 0.25))

        assertThat(compose.brokenWords()).isEmpty()
        compose.onNodeWithText("31.20 U").assertExists()
    }
}
