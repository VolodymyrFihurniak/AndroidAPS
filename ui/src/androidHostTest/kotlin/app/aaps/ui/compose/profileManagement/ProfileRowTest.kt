package app.aaps.ui.compose.profileManagement

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.EPS
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.model.PS
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.ui.compose.LocalDateUtil
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ProfileRowTest {

    private val dateUtil: DateUtil = mock()

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun showsProfileName() {
        compose.setContent {
            CompositionLocalProvider(LocalDateUtil provides dateUtil) {
            MaterialTheme {
                ProfileRow(
                    profileName = "Weekday Profile",
                    basalSum = 24.0,
                    isActive = false,
                    hasErrors = false,
                    pumpIncompatible = false,
                    activeProfileSwitch = null,
                    nextProfileName = null,
                    formatBasalSum = { "24.0 U" }
                )
            }
            }
        }

        compose.onNodeWithText("Weekday Profile").assertIsDisplayed()
    }

    @Test
    fun showsFormattedBasalSum() {
        compose.setContent {
            CompositionLocalProvider(LocalDateUtil provides dateUtil) {
            MaterialTheme {
                ProfileRow(
                    profileName = "Weekday Profile",
                    basalSum = 24.0,
                    isActive = false,
                    hasErrors = false,
                    pumpIncompatible = false,
                    activeProfileSwitch = null,
                    nextProfileName = null,
                    formatBasalSum = { "24.0 U" }
                )
            }
            }
        }

        compose.onNodeWithText("24.0 U", substring = true).assertIsDisplayed()
    }

    @Test
    fun temporaryProfile_showsPercentTimeshiftAndRemainingTime() {
        // Switched 20 min ago for 3 h -> 2 h 40 min left.
        whenever(dateUtil.now()).thenReturn(NOW)
        compose.setContent {
            CompositionLocalProvider(LocalDateUtil provides dateUtil) {
                MaterialTheme {
                    ProfileRow(
                        profileName = "Weekday Profile",
                        basalSum = 24.0,
                        isActive = true,
                        hasErrors = false,
                        pumpIncompatible = false,
                        activeProfileSwitch = switch(percentage = 110, timeshiftHours = 2),
                        temporarySwitch = temporary(durationMinutes = 180),
                        nextProfileName = null,
                        formatBasalSum = { "24.0 U" }
                    )
                }
            }
        }

        compose.onNodeWithText("110% +2 h · 2 h 40 min", substring = true).assertIsDisplayed()
    }

    @Test
    fun temporaryProfile_withoutPercentOrTimeshift_stillShowsRemainingTime() {
        // Before, this case had only the progress bar and no text at all.
        whenever(dateUtil.now()).thenReturn(NOW)
        compose.setContent {
            CompositionLocalProvider(LocalDateUtil provides dateUtil) {
                MaterialTheme {
                    ProfileRow(
                        profileName = "Weekday Profile",
                        basalSum = 24.0,
                        isActive = true,
                        hasErrors = false,
                        pumpIncompatible = false,
                        activeProfileSwitch = switch(percentage = 100, timeshiftHours = 0),
                        temporarySwitch = temporary(durationMinutes = 180),
                        nextProfileName = null,
                        formatBasalSum = { "24.0 U" }
                    )
                }
            }
        }

        compose.onNodeWithText("2 h 40 min", substring = true).assertIsDisplayed()
    }

    // --- Long profile names (#5457) ---

    /** autoISF build: a row grows with its texts, so neither the name nor the lines under it are ever cut. */
    @Test
    fun nothingIsCutInANarrowRowAtAnyFont() {
        var fontScale by mutableFloatStateOf(1f)
        val name = LONG_NAME.repeat(2)
        whenever(dateUtil.now()).thenReturn(NOW)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDateUtil provides dateUtil, LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.width(ROW_WIDTH)) {
                        ProfileRow(
                            profileName = name,
                            basalSum = 24.0,
                            isActive = true,
                            hasErrors = false,
                            pumpIncompatible = false,
                            activeProfileSwitch = switch(percentage = 110, timeshiftHours = 2),
                            temporarySwitch = temporary(durationMinutes = 180),
                            nextProfileName = "Weekend",
                            formatBasalSum = { "24.0 U" }
                        )
                    }
                }
            }
        }
        for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
            fontScale = scale
            compose.waitForIdle()
            for (text in listOf(name, "24.0 U")) {
                val layout = textLayout(text)
                assertThat((0 until layout.lineCount).any { layout.isLineEllipsized(it) }).isFalse()
            }
        }
    }

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    private fun switch(percentage: Int, timeshiftHours: Int) = EPS(
        timestamp = NOW - T.mins(20).msecs(),
        basalBlocks = emptyList(),
        isfBlocks = emptyList(),
        icBlocks = emptyList(),
        targetBlocks = emptyList(),
        glucoseUnit = GlucoseUnit.MMOL,
        originalProfileName = "Weekday Profile",
        originalCustomizedName = "Weekday Profile",
        originalTimeshift = T.hours(timeshiftHours.toLong()).msecs(),
        originalPercentage = percentage,
        iCfg = ICfg("test", 0, 0)
    )

    /** The requested switch that holds the duration, started at the same moment: the EPS has none */
    private fun temporary(durationMinutes: Int) = PS(
        timestamp = NOW - T.mins(20).msecs(),
        basalBlocks = emptyList(),
        isfBlocks = emptyList(),
        icBlocks = emptyList(),
        targetBlocks = emptyList(),
        glucoseUnit = GlucoseUnit.MMOL,
        profileName = "Weekday Profile",
        timeshift = 0,
        percentage = 100,
        duration = T.mins(durationMinutes.toLong()).msecs(),
        iCfg = ICfg("test", 0, 0)
    )

    companion object {

        private const val NOW = 1_700_000_000_000L
        private const val LONG_NAME = "New U200 basal - 16-2u per day with a long name"
        private val ROW_WIDTH = 284.dp
    }
}
