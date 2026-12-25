package app.aaps.ui.compose.overview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.interfaces.overview.graph.BgInfoData
import app.aaps.core.interfaces.overview.graph.BgRange
import app.aaps.core.ui.compose.StatusLevel
import app.aaps.core.ui.compose.icons.IcCannulaChange
import app.aaps.core.ui.compose.icons.IcCgmInsert
import app.aaps.core.ui.compose.icons.IcPluginInsulin
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.overview.chips.BasalUiState
import app.aaps.ui.compose.overview.chips.BolusRecommendation
import app.aaps.ui.compose.overview.chips.BolusRecommendationKind
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.ExerciseModeUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.chips.LoopUiState
import app.aaps.ui.compose.overview.chips.SensitivityUiState
import app.aaps.ui.compose.overview.statusLights.StatusItem
import app.aaps.ui.compose.overview.statusLights.StatusUiState
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.brokenWords
import app.aaps.ui.compose.testing.setAapsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.aaps.core.ui.R as CoreUiR

/** autoISF build: the tiles of the main screen: three lines each, grouped as insulin, food and system. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp")
class OverviewTilesTest {

    @get:Rule
    val compose = createComposeRule()

    private fun tiles(
        runningModeText: String = "Closed Loop",
        runningMode: RM.Mode = RM.Mode.CLOSED_LOOP,
        cob: CobUiState = CobUiState(text = "0 g", activeText = "0 g"),
        reservoirLevel: StatusLevel = StatusLevel.NORMAL,
        cannulaLevel: StatusLevel = StatusLevel.NORMAL,
        trend: String = "Flat",
        cannulaAge: String = "2d3h",
        fontScale: Float = 1f,
        profileName: String = "Day",
        isProfileModified: Boolean = false,
        targetState: TempTargetChipState = TempTargetChipState.None,
        exercise: Boolean = true,
        sensorTile: StatusItem.TileText? = null,
        sensorScreen: String? = null,
        onNavigate: (NavigationRequest) -> Unit = {},
        width: () -> Dp = { Dp.Unspecified }
    ) {
        compose.setAapsContent(AapsScreenFixture()) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            Box(Modifier.width(width())) {
            OverviewTiles(
                bgInfo = BgInfoData(
                    bgValue = 142.0, bgText = "7.9", bgRange = BgRange.IN_RANGE, isOutdated = false, timestamp = 0L,
                    trendArrow = TrendArrow.FLAT, trendDescription = trend,
                    delta = -4.0, deltaText = "-0.2", shortAvgDelta = -2.0, shortAvgDeltaText = "-0.1", longAvgDelta = 0.0, longAvgDeltaText = "+0.0"
                ),
                timeAgoText = "1m ago", profileName = profileName, isProfileModified = isProfileModified, profileProgress = 0f,
                profileSceneManaged = false, tempTargetText = "5.5 - 6.0", tempTargetState = targetState, tempTargetProgress = 0f,
                tempTargetReason = null, tempTargetSceneManaged = false, runningMode = runningMode, runningModeText = runningModeText,
                runningModeSceneManaged = false,
                iobUiState = IobUiState(text = "2.28 U", iobTotal = 2.28, bolusText = "1.80 U"), cobUiState = cob,
                basalUiState = BasalUiState(visible = true, rateText = "0.00 U/h", shortText = "28 min left"),
                loopUiState = LoopUiState("0m ago"), sensitivityUiState = SensitivityUiState(asText = "110%"),
                bolusRecommendation = BolusRecommendation(kind = BolusRecommendationKind.LOW_PREDICTED),
                exerciseModeUiState = ExerciseModeUiState(visible = exercise), onExerciseModeClick = {}, onStartActivity = {},
                onCancelTempTarget = {}, tileSheets = mock(),
                statusState = StatusUiState(
                    sensorStatus = StatusItem(label = "Sensor", age = "6d0h", agePercent = 0.6f, icon = IcCgmInsert, tile = sensorTile),
                    sensorScreen = sensorScreen,
                    insulinStatus = StatusItem(label = "Insulin", age = "1d2h", agePercent = 0.2f, level = "50 U", levelPercent = 0.2f, levelStatus = reservoirLevel, icon = IcPluginInsulin),
                    cannulaStatus = StatusItem(label = "Cannula", age = cannulaAge, agePercent = 0.3f, ageStatus = cannulaLevel, icon = IcCannulaChange)
                ),
                pumpName = "Virtual Pump", pumpIcon = null, showPump = true,
                statusLightsDef = PreferenceSubScreenDef(key = "statuslights", titleResId = CoreUiR.string.statuslights),
                commandsAllowed = true, onNavigate = onNavigate, onIobClick = {}
            )
            }
            }
        }
    }

    private fun bounds(text: String): Rect = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** The titles [texts] stand on one line, from left to right. */
    private fun assertRow(vararg texts: String) {
        val boxes = texts.map { bounds(it) }
        boxes.zipWithNext().forEach { (left, right) ->
            assertEquals("${texts.toList()} on one line", left.center.y, right.center.y, 2f)
            assertTrue("${texts.toList()} from left to right", left.right < right.left)
        }
    }

    @Test
    fun `the tiles are grouped as insulin, food and activity, and system`() {
        tiles()

        assertRow("Bolus", "IOB", "Basal")
        assertRow("Carbs", "Activity", "Loop")
        assertRow("Pump", "Sensor", "Profile")
        assertTrue(bounds("Bolus").top < bounds("Carbs").top)
        assertTrue(bounds("Carbs").top < bounds("Pump").top)
    }

    @Test
    fun `the glucose card has the age and the change of five minutes on their own lines`() {
        tiles()

        compose.onNodeWithText("1m ago", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("5 min: -0.2", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `each tile has its short line`() {
        tiles()

        compose.onNodeWithText("from profile", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("bolus 1.80 U", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("28 min left", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("active", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Closed", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("0m ago", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("50 U", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("cannula 2d3h", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("100 %", useUnmergedTree = true).assertExists()
        // The sensitivity is in the Loop sheet
        compose.onNodeWithText("110%", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `carbs that are needed are said on the carbs tile`() {
        tiles(cob = CobUiState(text = "0 g 15 g required", activeText = "0 g", carbsReq = 15))

        compose.onNodeWithText("0 g", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("15 g needed", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a temporary mode shows the mode and what is left of it`() {
        tiles(runningModeText = "Suspended (45 min)", runningMode = RM.Mode.SUSPENDED_BY_USER)

        compose.onNodeWithText("Suspended", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("45 min", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the pump tile says when insulin is low`() {
        tiles(reservoirLevel = StatusLevel.WARNING, cannulaLevel = StatusLevel.WARNING)

        compose.onNodeWithText("low insulin", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the tile of a sensor AAPS reads itself says how it is doing and opens its screen`() {
        val asked = mutableListOf<NavigationRequest>()
        tiles(sensorTile = StatusItem.TileText("No values", "24 min, cold", StatusLevel.CRITICAL), sensorScreen = "NativeCgmPlugin", onNavigate = { asked += it })

        compose.onNodeWithText("24 min, cold", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("6d0h", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("No values", useUnmergedTree = true).performClick()
        assertEquals(listOf<NavigationRequest>(NavigationRequest.Plugin("NativeCgmPlugin")), asked)
    }

    @Test
    fun `without a cannula change the pump tile has no line about the cannula`() {
        tiles(cannulaAge = "-")

        compose.onNodeWithText("cannula -", useUnmergedTree = true).assertDoesNotExist()
    }

    /** "Risi..." on a 320 dp screen with the font at 1.5. */
    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h900dp")
    fun `the trend and the loop mode are never cut`() {
        tiles(trend = "Rising quickly", fontScale = 1.5f)

        assertNotCut("Rising quickly")
        assertNotCut("Closed")
    }

    /** "стабільн-о" and no change of five minutes at all: seen on the pictures of a 320 dp phone with the font at 1.3. */
    @Test
    @Config(sdk = [35], qualifiers = "uk-rUA-w480dp-h1400dp")
    fun `no word is broken and no line is lost in Ukrainian on any narrow screen`() {
        var width by mutableStateOf(320.dp)
        tiles(trend = "стабільно", fontScale = 1.3f, width = { width })

        val problems = (320..420 step 4).flatMap { dp ->
            width = dp.dp
            compose.waitForIdle()
            val lost = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
                .filter { it.boundsInRoot.height < it.size.height - 1 || it.boundsInRoot.width < it.size.width - 1 || linesOf(it) > it.size.height + 1.5f }
                .map { "$dp dp: lost ${it.config[SemanticsProperties.Text]}" }
            compose.brokenWords().map { "$dp dp: broken $it" } + lost
        }

        assertEquals(emptyList<String>(), problems)
        compose.onNodeWithText("за 5 хв -0.2", useUnmergedTree = true).assertExists()
    }

    /** The height that the lines of a text need. More than the node has when its tile is too low. */
    private fun linesOf(node: SemanticsNode): Float {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.first().getLineBottom(results.first().lineCount - 1)
    }

    private fun assertNotCut(text: String) {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val result = results.first()
        assertFalse("$text is cut", (0 until result.lineCount).any { result.isLineEllipsized(it) })
        assertTrue("$text is wider than its place", (0 until result.lineCount).all { result.getLineRight(it) <= result.size.width + 1.5f })
    }

    @Test
    fun `the pump tile says when the cannula is due`() {
        tiles(cannulaLevel = StatusLevel.WARNING)

        compose.onNodeWithText("change cannula", useUnmergedTree = true).assertExists()
    }
}
