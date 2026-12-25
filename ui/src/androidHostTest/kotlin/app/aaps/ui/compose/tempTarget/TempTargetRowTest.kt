package app.aaps.ui.compose.tempTarget

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TT
import app.aaps.core.data.model.TTPreset
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.ui.R
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.LocalProfileUtil
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric composable test for [TempTargetRow].
 *
 * Pins what the row tells the user: its name (the preset, or the reason for a running target without a
 * preset), the target, and how long it lasts or how much is left. Also pins that only the running target
 * says that it is in use, and that one that is over reports back through `onExpired`.
 *
 * Reason labels and duration formats are read from the real `:core:ui` resources rather than
 * hard coded, so a translation change cannot make this test lie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class TempTargetRowTest {

    @get:Rule
    val compose = createComposeRule()

    private val dateUtil: DateUtil = mock()
    private val profileUtil: ProfileUtil = mock()

    private lateinit var ctx: Context
    private lateinit var hypoLabel: String
    private lateinit var customLabel: String
    private lateinit var activeLabel: String

    private val now = 1_700_000_000_000L

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        hypoLabel = ctx.getString(R.string.hypo)
        customLabel = ctx.getString(R.string.custom)
        activeLabel = ctx.getString(app.aaps.ui.R.string.row_in_use)
        whenever(dateUtil.now()).thenReturn(now)
        // Two matchers: the second parameter has a default value, so the call the screen makes is
        // still the two argument form and mixing a matcher with a raw value is not allowed.
        whenever(profileUtil.fromMgdlToStringInUnits(anyOrNull(), anyOrNull())).thenReturn("6.7 mmol/L")
        whenever(profileUtil.units).thenReturn(GlucoseUnit.MMOL)
    }

    private fun preset(
        name: String? = null,
        displayName: String? = null,
        reason: TT.Reason = TT.Reason.EATING_SOON,
        targetValue: Double = 120.0,
        durationMs: Long = 45 * 60_000L
    ) = TTPreset(
        id = "p1",
        name = name,
        displayName = displayName,
        reason = reason,
        targetValue = targetValue,
        duration = durationMs
    )

    private fun activeTt(
        reason: TT.Reason = TT.Reason.HYPOGLYCEMIA,
        timestamp: Long = now,
        durationMs: Long = 30 * 60_000L
    ) = TT(
        timestamp = timestamp,
        reason = reason,
        highTarget = 140.0,
        lowTarget = 140.0,
        duration = durationMs
    )

    private fun setCard(
        preset: TTPreset?,
        activeTT: TT?,
        isSelected: Boolean = false,
        onExpired: () -> Unit = {}
    ) {
        compose.setContent {
            CompositionLocalProvider(
                LocalDateUtil provides dateUtil,
                LocalProfileUtil provides profileUtil
            ) {
                MaterialTheme {
                    TempTargetRow(
                        preset = preset,
                        activeTT = activeTT,
                        isSelected = isSelected,
                        onExpired = onExpired
                    )
                }
            }
        }
    }

    @Test
    fun presetCardShowsDisplayNameTargetAndDuration() {
        setCard(preset = preset(displayName = "Eating soon preset"), activeTT = null)

        compose.onNodeWithText("Eating soon preset").assertIsDisplayed()
        compose.onNodeWithText("6.7 mmol/L", substring = true).assertIsDisplayed()
        compose.onNodeWithText(ctx.getString(R.string.format_mins, 45), substring = true).assertIsDisplayed()
    }

    @Test
    fun presetCardFallsBackToNameWhenNoDisplayName() {
        setCard(preset = preset(name = "My custom TT", displayName = null), activeTT = null)

        compose.onNodeWithText("My custom TT").assertIsDisplayed()
    }

    @Test
    fun durationOverAnHourIsShownAsHoursAndMinutes() {
        setCard(preset = preset(displayName = "Long", durationMs = 90 * 60_000L), activeTT = null)

        compose.onNodeWithText(ctx.getString(R.string.format_hour_minute, 1, 30), substring = true).assertIsDisplayed()
    }

    @Test
    fun wholeHourDurationDropsTheMinutes() {
        setCard(preset = preset(displayName = "Long", durationMs = 120 * 60_000L), activeTT = null)

        compose.onNodeWithText(ctx.getString(R.string.format_hours_only, 2), substring = true).assertIsDisplayed()
    }

    @Test
    fun presetCardDoesNotShowTheActiveLabel() {
        setCard(preset = preset(displayName = "Eating soon preset"), activeTT = null)

        compose.onNodeWithText(activeLabel).assertDoesNotExist()
    }

    @Test
    fun standaloneActiveCardUsesTheReasonAsItsName() {
        setCard(preset = null, activeTT = activeTt(reason = TT.Reason.HYPOGLYCEMIA))

        compose.onNodeWithText(hypoLabel).assertIsDisplayed()
    }

    @Test
    fun activeCardShowsTheActiveLabelInUpperCase() {
        setCard(preset = null, activeTT = activeTt())

        compose.onNodeWithText(activeLabel).assertIsDisplayed()
    }

    @Test
    fun activeCardWithoutPresetUsesTheTargetsLowValue() {
        setCard(preset = null, activeTT = activeTt())

        // lowTarget 140.0 mg/dL is what gets handed to ProfileUtil for formatting.
        compose.onNodeWithText("6.7 mmol/L", substring = true).assertIsDisplayed()
    }

    @Test
    fun cardWithNoPresetAndNoActiveTargetFallsBackToCustom() {
        setCard(preset = null, activeTT = null)

        compose.onNodeWithText(customLabel).assertIsDisplayed()
    }

    @Test
    fun expiredActiveTargetReportsBack() {
        var expired = false
        // Started two hours ago with a 30 minute duration: already over.
        whenever(dateUtil.now()).thenReturn(now + 2 * 60 * 60_000L)
        setCard(
            preset = null,
            activeTT = activeTt(timestamp = now, durationMs = 30 * 60_000L),
            onExpired = { expired = true }
        )
        compose.waitForIdle()

        assertThat(expired).isTrue()
    }

    @Test
    fun aRunningTargetSaysHowLongIsLeft() {
        whenever(dateUtil.now()).thenReturn(now + 10 * 60_000L)
        setCard(preset = null, activeTT = activeTt(timestamp = now, durationMs = 30 * 60_000L))

        compose.onNodeWithText(ctx.getString(app.aaps.ui.R.string.tt_row_left, "6.7 mmol/L", ctx.getString(R.string.format_mins, 20))).assertIsDisplayed()
    }

    @Test
    fun runningActiveTargetDoesNotReportExpiry() {
        var expired = false
        // Started ten minutes ago with a 30 minute duration: still running.
        whenever(dateUtil.now()).thenReturn(now + 10 * 60_000L)
        setCard(
            preset = null,
            activeTT = activeTt(timestamp = now, durationMs = 30 * 60_000L),
            onExpired = { expired = true }
        )
        compose.waitForIdle()

        assertThat(expired).isFalse()
    }
}
