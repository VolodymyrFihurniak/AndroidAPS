package app.aaps.ui.compose.stats

import android.content.Context
import androidx.collection.LongSparseArray
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import app.aaps.core.data.aps.AverageTDD
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TDD
import app.aaps.ui.compose.stats.viewmodels.StatsDetail
import app.aaps.ui.compose.stats.viewmodels.StatsUiState
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.brokenWords
import app.aaps.ui.compose.testing.setAapsContent
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.round
import app.aaps.ui.R as UiR

/** autoISF build: statistics on one page, for a chosen number of days */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1400dp")
class StatsOverviewTest {

    @get:Rule
    val compose = createComposeRule()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val screen = AapsScreenFixture()

    private val periods = mutableListOf<Int>()
    private val opened = mutableListOf<StatsDetail>()

    @Before
    fun setUp() {
        whenever(screen.profileUtil.units).thenReturn(GlucoseUnit.MMOL)
        whenever(screen.profileUtil.fromMgdlToStringInUnits(any(), any())).thenAnswer {
            val mmol = round((it.arguments[0] as Double) / 18.0156 * 10) / 10
            mmol.toString()
        }
    }

    private fun day(timestamp: Long, basal: Double, bolus: Double) =
        TDD(timestamp = timestamp, basalAmount = basal, bolusAmount = bolus, totalAmount = basal + bolus)

    private fun loaded(availableDays: Double = 13.9) = StatsUiState(
        periodDays = 14,
        periodGlucose = AgpStatsData(
            lowMgdl = 70.27,
            highMgdl = 180.16,
            readingCount = 4000,
            availableDays = availableDays,
            averageMgdl = 136.9,
            gmiPercent = 6.6,
            tir = AgpTirBreakdown(veryLow = 0.4, low = 3.0, inRange = 74.2, high = 18.4, veryHigh = 4.0)
        ),
        periodGlucoseLoading = false,
        periodTdd = TddStatsData(
            tdds = LongSparseArray<TDD>().apply {
                put(1L, day(1L, 18.0, 17.0))
                put(2L, day(2L, 19.0, 20.0))
            },
            averageTdd = AverageTDD(day(3L, 18.5, 18.5), true),
            todayTdd = null
        ),
        periodTddLoading = false
    )

    private fun show(state: StatsUiState) = compose.setAapsContent(screen) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            StatsOverview(state = state, onSelectPeriod = { periods += it }, onOpen = { opened += it }, onRetry = {})
        }
    }

    private fun text(id: Int, vararg args: Any) = ctx.getString(id, *args)

    private fun shows(value: String) = compose.onNodeWithText(value).assertExists()

    @Test
    fun `the page shows time in range, mean glucose, GMI and insulin per day`() {
        show(loaded())

        compose.onNodeWithText(text(UiR.string.stats_period_days, 14)).assertIsSelected()
        shows(text(UiR.string.stats_in_range_title, "3.9", "10.0"))
        shows(text(UiR.string.stats_percent_whole, 74))
        shows(text(UiR.string.stats_band_very_low))
        shows(text(UiR.string.agp_percent, 0.4))
        shows(text(UiR.string.stats_band_very_high))
        shows("7.6")
        shows(text(UiR.string.agp_percent, 6.6))
        shows(text(UiR.string.hba1c_mmol_mol, hba1cMmolMol(6.6)))
        shows(text(UiR.string.stats_insulin_average, "37.00 U", 2))
    }

    @Test
    fun `a period chip asks for that period`() {
        show(loaded())

        compose.onNodeWithText(text(UiR.string.stats_period_days, 90)).performClick()

        assertThat(periods).containsExactly(90)
    }

    @Test
    fun `each link opens its page`() {
        show(loaded())

        listOf(
            UiR.string.stats_link_tir_days,
            UiR.string.stats_link_insulin_days,
            UiR.string.stats_link_agp,
            UiR.string.stats_link_cycle
        ).forEach { compose.onNodeWithText(text(it)).performScrollTo().performClick() }

        assertThat(opened).containsExactly(StatsDetail.TIME_IN_RANGE, StatsDetail.INSULIN, StatsDetail.GLUCOSE, StatsDetail.CYCLE).inOrder()
    }

    @Test
    fun `missing data is said, not hidden`() {
        show(loaded(availableDays = 3.2))

        shows(text(UiR.string.stats_coverage, 3, 14))
    }

    @Test
    fun `a period without readings has no numbers`() {
        show(loaded().copy(periodGlucose = AgpStatsData(lowMgdl = 70.27, highMgdl = 180.16)))

        shows(text(UiR.string.agp_no_data))
        compose.onAllNodesWithText(text(UiR.string.stats_percent_whole, 0)).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w320dp-h2400dp", fontScale = 1.6f)
    fun `nothing is cut on a narrow screen with large text`() {
        show(loaded(availableDays = 3.2))

        listOf(
            text(UiR.string.stats_period_days, 90),
            text(UiR.string.stats_in_range_title, "3.9", "10.0"),
            text(UiR.string.stats_band_very_high),
            text(UiR.string.stats_mean_glucose, GlucoseUnit.MMOL.displayLabel),
            text(UiR.string.stats_gmi),
            text(UiR.string.stats_insulin_average, "37.00 U", 2),
            text(UiR.string.stats_link_insulin_days)
        ).forEach { value ->
            val results = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(value, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            // Not didOverflowWidth: that is also true for a wrapped text that fits (see OverviewSizeSweepTest)
            assertWithMessage(value).that(results.single().multiParagraph.didExceedMaxLines).isFalse()
            assertWithMessage(value).that((0 until results.single().lineCount).any { results.single().isLineEllipsized(it) }).isFalse()
        }
        assertThat(compose.brokenWords()).isEmpty()
    }
}
