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
import app.aaps.core.ui.compose.StatusLevel
import app.aaps.core.ui.compose.icons.IcCannulaChange
import app.aaps.core.ui.compose.icons.IcCgmInsert
import app.aaps.core.ui.compose.icons.IcPluginInsulin
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.overview.chips.BasalUiState
import app.aaps.ui.compose.overview.chips.BolusRecommendation
import app.aaps.ui.compose.overview.chips.BolusRecommendationKind
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.sheets.TileSheetKind
import app.aaps.ui.compose.overview.statusLights.StatusItem
import app.aaps.ui.compose.overview.statusLights.StatusUiState
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.brokenWords
import app.aaps.ui.compose.testing.setAapsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the six tiles of the home screen and the row of the devices. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp")
class OverviewTilesTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<TileSheetKind>()

    private fun tiles(
        cob: CobUiState = CobUiState(text = "0 g", activeText = "0 g"),
        reservoirLevel: StatusLevel = StatusLevel.NORMAL,
        cannulaLevel: StatusLevel = StatusLevel.NORMAL,
        cannulaAge: String = "2d3h",
        fontScale: Float = 1f,
        profileName: String = "Day",
        isProfileModified: Boolean = false,
        targetState: TempTargetChipState = TempTargetChipState.None,
        targetText: String = "5.5 - 6.0",
        advice: BolusRecommendation = BolusRecommendation(kind = BolusRecommendationKind.LOW_PREDICTED),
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
                        profileName = profileName, isProfileModified = isProfileModified, profileProgress = 0f, profileSceneManaged = false,
                        tempTargetText = targetText, tempTargetState = targetState, tempTargetProgress = 0f, tempTargetReason = null, tempTargetSceneManaged = false,
                        iobUiState = IobUiState(text = "2.28 U", iobTotal = 2.28, bolusText = "1.80 U"), cobUiState = cob,
                        basalUiState = BasalUiState(visible = true, rateText = "0.00 U/h", shortText = "28 min left"),
                        bolusRecommendation = advice,
                        statusState = StatusUiState(
                            sensorStatus = StatusItem(label = "Sensor", age = "6d0h", agePercent = 0.6f, icon = IcCgmInsert, tile = sensorTile),
                            sensorScreen = sensorScreen,
                            insulinStatus = StatusItem(label = "Insulin", age = "1d2h", agePercent = 0.2f, level = "50 U", levelPercent = 0.2f, levelStatus = reservoirLevel, icon = IcPluginInsulin),
                            cannulaStatus = StatusItem(label = "Cannula", age = cannulaAge, agePercent = 0.3f, ageStatus = cannulaLevel, icon = IcCannulaChange)
                        ),
                        showPump = true, commandsAllowed = true, onNavigate = onNavigate, onIobClick = {}, onOpenSheet = { opened += it }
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
    fun `the tiles are what works in the body now, then what the user can do, then the devices`() {
        tiles()

        assertRow("IOB", "COB", "Basal")
        assertRow("Bolus", "Target", "Profile")
        assertRow("pump", "sensor", "cannula")
        assertTrue(bounds("IOB").top < bounds("Bolus").top)
        assertTrue(bounds("Bolus").top < bounds("pump").top)
    }

    @Test
    fun `each tile has its short line`() {
        tiles()

        for (text in listOf("from profile", "bolus 1.80 U", "28 min left", "active", "Low predicted", "50 U", "6d0h", "2d3h", "100 %")) assertShown(text)
    }

    @Test
    fun `each tile opens the sheet of what it shows`() {
        tiles()

        for (text in listOf("IOB", "COB", "Basal", "Bolus", "Target", "Profile", "pump", "sensor", "cannula")) compose.onNodeWithText(text, useUnmergedTree = true).performClick()
        assertEquals(
            listOf(
                TileSheetKind.IOB, TileSheetKind.CARBS, TileSheetKind.BASAL, TileSheetKind.BOLUS, TileSheetKind.TARGET, TileSheetKind.PROFILE,
                TileSheetKind.PUMP, TileSheetKind.SUPPLIES, TileSheetKind.SUPPLIES
            ), opened
        )
    }

    @Test
    fun `carbs that are needed are said on the carbs tile`() {
        tiles(cob = CobUiState(text = "0 g 15 g required", activeText = "0 g", carbsReq = 15))

        assertShown("15 g needed")
    }

    @Test
    fun `a temporary target says so and how long it lasts`() {
        tiles(targetState = TempTargetChipState.Active, targetText = "8.0 (45 min)")

        assertShown("Temp target")
        assertShown("8.0")
        assertShown("45 min")
        compose.onNodeWithText("from profile", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the pump says when insulin is low`() {
        tiles(reservoirLevel = StatusLevel.WARNING)

        assertShown("pump, low")
    }

    @Test
    fun `a sensor AAPS reads itself says how it is doing and opens its screen`() {
        val asked = mutableListOf<NavigationRequest>()
        tiles(sensorTile = StatusItem.TileText("No values", "24 min, cold", StatusLevel.CRITICAL), sensorScreen = "NativeCgmPlugin", onNavigate = { asked += it })

        assertShown("sensor, 24 min, cold")
        compose.onNodeWithText("6d0h", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("No values", useUnmergedTree = true).performClick()
        assertEquals(listOf<NavigationRequest>(NavigationRequest.Plugin("NativeCgmPlugin")), asked)
    }

    @Test
    fun `without a cannula change its age is not known`() {
        tiles(cannulaAge = "-")

        compose.onNodeWithText("-", useUnmergedTree = true).assertDoesNotExist()
        assertShown("—")
    }

    @Test
    fun `with a big font two tiles stand side by side, and with a very big one they are a list`() {
        assertEquals(3, tileColumns(361.dp, 1f))
        assertEquals(2, tileColumns(361.dp, 1.4f))
        assertEquals(1, tileColumns(361.dp, 2f))
    }

    /** A broken word and a lost line were seen on the pictures of a 320 dp phone with the font at 1.3. */
    @Test
    @Config(sdk = [35], qualifiers = "uk-rUA-w480dp-h1400dp")
    fun `no word is broken and no line is lost in Ukrainian on any narrow screen`() {
        var width by mutableStateOf(320.dp)
        tiles(fontScale = 1.3f, width = { width })

        val problems = (320..420 step 4).flatMap { dp ->
            width = dp.dp
            compose.waitForIdle()
            val lost = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
                .filter { it.boundsInRoot.height < it.size.height - 1 || it.boundsInRoot.width < it.size.width - 1 || linesOf(it) > it.size.height + 1.5f }
                .map { "$dp dp: lost ${it.config[SemanticsProperties.Text]}" }
            compose.brokenWords().map { "$dp dp: broken $it" } + lost
        }

        assertEquals(emptyList<String>(), problems)
    }

    /** The height that the lines of a text need. More than the node has when its tile is too low. */
    private fun linesOf(node: SemanticsNode): Float {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.first().getLineBottom(results.first().lineCount - 1)
    }

    /** A number and its unit are joined with a space that does not break. */
    private fun assertShown(text: String) {
        val shown = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.Text] }.map { it.text.replace('\u00A0', ' ') }
        assertTrue("$text is not in $shown", text in shown)
    }

    @Test
    fun `the cannula says when it is due`() {
        tiles(cannulaLevel = StatusLevel.WARNING)

        assertShown("change cannula")
    }
}
