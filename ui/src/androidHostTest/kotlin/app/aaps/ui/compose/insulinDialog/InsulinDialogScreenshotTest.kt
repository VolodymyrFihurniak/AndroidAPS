package app.aaps.ui.compose.insulinDialog

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.keys.StringKey
import app.aaps.ui.compose.overview.chips.BolusRecommendation
import app.aaps.ui.compose.overview.chips.BolusRecommendationKind
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.graphs.BgInfoUiState
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * autoISF build. Design review only, not a regression test: draws the Insulin dialog with made up data and writes PNGs
 * to `ui/build/screenshots` (insulin_*). Run with `./gradlew :ui:testAndroidHostTest --tests '*InsulinDialogScreenshotTest*'`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "uk-w393dp-h1000dp-port-xxhdpi")
class InsulinDialogScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var screen: AapsScreenFixture

    @Before
    fun setUp() {
        screen = AapsScreenFixture()
        whenever(screen.profileUtil.fromMgdlToStringWithUnits(anyOrNull())).thenAnswer { "${(it.arguments[0] as Double?)?.roundToInt()} mg/dL" }
    }

    private fun shot(name: String, dark: Boolean, uiState: InsulinDialogUiState) {
        if (dark) whenever(screen.preferences.observe(StringKey.GeneralDarkMode)).thenReturn(MutableStateFlow("dark"))
        compose.setAapsContent(screen) {
            InsulinDialogContent(
                uiState = uiState,
                bgInfo = BgInfoUiState(bgInfo = null, timeAgoText = ""),
                iob = IobUiState(),
                cob = CobUiState(),
                dateString = "2026-12-20",
                timeString = "12:00",
                bolusFormat = NumberFormat.DECIMAL_2,
                formatAmount = { it.toString() },
                onEatingSoonChange = {},
                onRecordOnlyChange = {},
                onInsulinChange = {},
                onAddInsulin = {},
                onTimeOffsetChange = {},
                onNotesChange = {},
                onDateClick = {},
                onTimeClick = {},
                onInsulinTypeSelect = {},
                onSettingsClick = {},
                onNavigateBack = {},
                onConfirmClick = {}
            )
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "insulin_${name}_${if (dark) "dark" else "light"}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val base = InsulinDialogUiState(
        maxInsulin = 10.0, bolusStep = 0.05, eatingSoonTtTarget = 80.0, eatingSoonTtDuration = 45, simpleMode = false
    )

    private val suggest = BolusRecommendation(
        kind = BolusRecommendationKind.SUGGEST, dose = 0.8, insulinNeeded = 0.8, eventualMgdl = 168.0, inOneHourMgdl = 150.0,
        isfMgdl = 45.0, resultAgeMs = 3 * 60_000L
    )

    /** Give: the advice of the loop and of the model are folded under the amount field */
    private fun give(dark: Boolean) = shot(
        "01_give", dark, base.copy(insulin = 0.8, recommendation = suggest, modelAdvice = ModelAdvice(ModelAdviceKind.MISSING, units = 0.4))
    )

    /** Record only: the outlined button in the warning colour and the insulin type and time */
    private fun record(dark: Boolean) = shot("02_record", dark, base.copy(insulin = 2.0, recordOnlyChecked = true))

    /** A low is predicted: the advice is a full card above the amount field */
    private fun low(dark: Boolean) = shot(
        "03_low", dark,
        base.copy(recommendation = BolusRecommendation(kind = BolusRecommendationKind.LOW_PREDICTED, minPredictedMgdl = 62.0, eventualMgdl = 90.0))
    )

    /** The pump cannot give it: record only is chosen and locked */
    private fun forced(dark: Boolean) = shot("04_forced", dark, base.copy(insulin = 1.0, forcedRecordOnly = true, recordOnlyChecked = true))

    @Test fun giveDark() = give(true)
    @Test fun giveLight() = give(false)
    @Test fun recordDark() = record(true)
    @Test fun recordLight() = record(false)
    @Test fun lowDark() = low(true)
    @Test fun forcedDark() = forced(true)
}
