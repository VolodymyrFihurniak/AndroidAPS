package app.aaps.ui.compose.overview

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.RM
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.OverviewViewModelFixture
import app.aaps.ui.compose.testing.setAapsContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The window the two wide layouts are actually used in. `OverviewScreenSplit` is phone landscape and
 * `OverviewScreenTablet` is a tablet; on the default (portrait phone) Robolectric window their side
 * by side columns collapse and widgets report as "not displayed", which says nothing about the
 * layout.
 */
private const val WIDE = "w1280dp-h800dp"

/**
 * Robolectric composable tests for the three overview layouts.
 *
 * All three take the same view model set, so they are fed one [OverviewViewModelFixture] and exactly
 * the same data - which is what lets a difference these tests find be attributed to the layout
 * rather than to the fixture. What is pinned is what a user would notice if the three drifted apart:
 *  - autoISF build: all three show the same tiles (`OverviewMainCards`): the BG tile with its "time ago",
 *    the sensor tile that opens the status sheet, and the pump tile that opens the pump screen. Before,
 *    a turned phone showed the old screen.
 *  - only the tablet layout carries a [LargeClock], with the time only (the BG card has the age).
 *  - with no BG reading, the BG card shows the "---" placeholder rather than nothing.
 *
 * Every label is read from the real resources, so a translation edit cannot make the test lie.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class OverviewScreenVariantsTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var screen: AapsScreenFixture
    private lateinit var viewModels: OverviewViewModelFixture
    private lateinit var context: Context

    private lateinit var suppliesHeading: String
    private lateinit var sensorLabel: String
    private lateinit var pumpLabel: String
    private lateinit var noGlucose: String

    private val clockText = OverviewViewModelFixture.CLOCK_TIME + OverviewViewModelFixture.CLOCK_AGO

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        screen = AapsScreenFixture()
        viewModels = OverviewViewModelFixture(screen)
        context = RuntimeEnvironment.getApplication()
        suppliesHeading = context.getString(app.aaps.ui.R.string.sheet_supplies)
        sensorLabel = context.getString(app.aaps.ui.R.string.device_sensor)
        pumpLabel = context.getString(app.aaps.ui.R.string.device_pump)
        noGlucose = context.getString(app.aaps.ui.R.string.board_no_data)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val statusLightsDef = PreferenceSubScreenDef(
        key = "statuslights",
        titleResId = app.aaps.core.ui.R.string.statuslights
    )

    private val navigated = mutableListOf<NavigationRequest>()

    private enum class Variant { STACKED, SPLIT, TABLET }

    private fun setScreen(variant: Variant) {
        val graph = viewModels.graphViewModel
        val chips = viewModels.chipsViewModel
        val manage = viewModels.manageViewModel
        val status = viewModels.awaitStatusItems()
        compose.setAapsContent(screen) {
            when (variant) {
                Variant.STACKED -> OverviewScreenStacked(
                    header = null, profileName = PROFILE_NAME, isProfileModified = false, profileProgress = 0f,
                    tempTargetText = TT_TEXT, tempTargetState = TempTargetChipState.None,
                    tempTargetProgress = 0f, tempTargetReason = null,
                    runningMode = RM.Mode.OPEN_LOOP, runningModeText = RM_TEXT,
                    isSimpleMode = true,
                    graphViewModel = graph, chipsViewModel = chips, manageViewModel = manage,
                    statusViewModel = status, statusLightsDef = statusLightsDef,
                    onNavigate = { navigated += it }, onIobChipClick = {},
                    paddingValues = PaddingValues(0.dp)
                )

                Variant.SPLIT   -> OverviewScreenSplit(
                    header = null, profileName = PROFILE_NAME, isProfileModified = false, profileProgress = 0f,
                    tempTargetText = TT_TEXT, tempTargetState = TempTargetChipState.None,
                    tempTargetProgress = 0f, tempTargetReason = null,
                    runningMode = RM.Mode.OPEN_LOOP, runningModeText = RM_TEXT,
                    isSimpleMode = true,
                    graphViewModel = graph, chipsViewModel = chips, manageViewModel = manage,
                    statusViewModel = status, statusLightsDef = statusLightsDef,
                    onNavigate = { navigated += it }, onIobChipClick = {},
                    paddingValues = PaddingValues(0.dp)
                )

                Variant.TABLET  -> OverviewScreenTablet(
                    header = null, profileName = PROFILE_NAME, isProfileModified = false, profileProgress = 0f,
                    tempTargetText = TT_TEXT, tempTargetState = TempTargetChipState.None,
                    tempTargetProgress = 0f, tempTargetReason = null,
                    runningMode = RM.Mode.OPEN_LOOP, runningModeText = RM_TEXT,
                    isSimpleMode = true,
                    graphViewModel = graph, chipsViewModel = chips, manageViewModel = manage,
                    statusViewModel = status, statusLightsDef = statusLightsDef,
                    onNavigate = { navigated += it }, onIobChipClick = {},
                    paddingValues = PaddingValues(0.dp)
                )
            }
        }
    }

    // ---------------------------------------------------------------- BG circle

    @Test
    fun `stacked layout says that there is no glucose yet when there is no BG reading`() {
        setScreen(Variant.STACKED)

        compose.onNodeWithText(noGlucose).assertIsDisplayed()
        compose.onNodeWithText(OverviewViewModelFixture.BG_TEXT).assertDoesNotExist()
    }

    /** The value, the change and the age are one sentence of the board for a screen reader. */
    private fun assertBoard() {
        listOf(OverviewViewModelFixture.BG_TEXT, OverviewViewModelFixture.DELTA_TEXT, BOARD_AGE).forEach {
            compose.onNodeWithContentDescription(it, substring = true).assertIsDisplayed()
        }
        compose.onNodeWithText(noGlucose).assertDoesNotExist()
    }

    @Test
    fun `stacked layout shows the BG value, its change and its age once a reading arrives`() {
        viewModels.withBg()
        setScreen(Variant.STACKED)
        assertBoard()
    }

    @Test
    @Config(qualifiers = WIDE)
    fun `split layout shows the BG value, its change and its age`() {
        viewModels.withBg()
        setScreen(Variant.SPLIT)
        assertBoard()
    }

    @Test
    @Config(qualifiers = WIDE)
    fun `tablet layout shows the BG value, its change and its age`() {
        viewModels.withBg()
        setScreen(Variant.TABLET)
        assertBoard()
    }

    // ---------------------------------------------------------------- clock

    @Test
    fun `stacked layout has no large clock`() {
        viewModels.withBg()
        setScreen(Variant.STACKED)

        compose.onNodeWithText(clockText).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = WIDE)
    fun `split layout has no large clock`() {
        viewModels.withBg()
        setScreen(Variant.SPLIT)

        compose.onNodeWithText(OverviewViewModelFixture.CLOCK_TIME).assertDoesNotExist()
        compose.onNodeWithText(clockText).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = WIDE)
    fun `tablet layout shows the clock without the age of the BG reading`() {
        viewModels.withBg()
        setScreen(Variant.TABLET)

        // The glucose board under it already shows the age, see `tablet layout shows the BG value, its change and its age`.
        compose.onNodeWithText(OverviewViewModelFixture.CLOCK_TIME).assertIsDisplayed()
        compose.onNodeWithText(clockText).assertDoesNotExist()
    }

    // ---------------------------------------------------------------- status sheet

    @Test
    fun `stacked layout opens the status sheet from the sensor tile`() = assertStatusSheet(Variant.STACKED)

    @Test
    @Config(qualifiers = WIDE)
    fun `split layout opens the status sheet from the sensor tile`() = assertStatusSheet(Variant.SPLIT)

    @Test
    @Config(qualifiers = WIDE)
    fun `tablet layout opens the status sheet from the sensor tile`() = assertStatusSheet(Variant.TABLET)

    /** autoISF build: the status row is gone; its content (sensor change, fill, ...) is the supplies sheet behind the sensor tile. */
    private fun assertStatusSheet(variant: Variant) {
        setScreen(variant)
        compose.onNodeWithText(suppliesHeading).assertDoesNotExist()

        compose.onNodeWithText(sensorLabel).assertIsDisplayed().performClick()
        compose.waitForIdle()

        compose.onNodeWithText(suppliesHeading).assertIsDisplayed()
    }

    // ---------------------------------------------------------------- pump button

    @Test
    fun `stacked layout pump button opens the pump screen`() = assertPumpButton(Variant.STACKED)

    @Test
    @Config(qualifiers = WIDE)
    fun `split layout pump button opens the pump screen`() = assertPumpButton(Variant.SPLIT)

    @Test
    @Config(qualifiers = WIDE)
    fun `tablet layout pump button opens the pump screen`() = assertPumpButton(Variant.TABLET)

    /** autoISF build: a tap opens the pump sheet, a long press the pump screen. */
    private fun assertPumpButton(variant: Variant) {
        setScreen(variant)

        compose.onNodeWithText(pumpLabel).assertIsDisplayed().performTouchInput { longClick() }
        assertEquals(listOf<NavigationRequest>(NavigationRequest.Element(ElementType.PUMP)), navigated)
    }

    // ---------------------------------------------------------------- tiles

    /** autoISF build: a tap on a tile opens its sheet; a long press still opens the full screen. */
    @Test
    fun `bolus tile long press opens the insulin dialog`() {
        setScreen(Variant.STACKED)

        compose.onNodeWithText(context.getString(app.aaps.ui.R.string.bolus_card)).performTouchInput { longClick() }
        assertEquals(listOf<NavigationRequest>(NavigationRequest.Element(ElementType.INSULIN)), navigated)
    }

    @Test
    fun `target tile shows the target and a long press opens the temp targets`() {
        setScreen(Variant.STACKED)

        compose.onNodeWithText(TT_TEXT).assertIsDisplayed()
        compose.onNodeWithText(context.getString(app.aaps.ui.R.string.target_tile)).performTouchInput { longClick() }
        assertEquals(listOf<NavigationRequest>(NavigationRequest.Element(ElementType.TEMP_TARGET_MANAGEMENT)), navigated)
    }

    companion object {

        private const val PROFILE_NAME = "Profile A"
        private const val TT_TEXT = "100"
        private const val RM_TEXT = "Open Loop"
        private const val BOARD_AGE = "5m ago"
    }
}
