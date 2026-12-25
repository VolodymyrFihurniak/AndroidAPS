package app.aaps.ui.compose.manageSheet

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.brokenWords
import app.aaps.ui.compose.testing.setAapsContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the "Manage" page, the only menu of the app: therapy, devices and the app itself. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h2000dp")
class ManagePageContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val navigated = mutableListOf<NavigationRequest>()

    private fun plugin(pluginName: String): PluginBase {
        val description = PluginDescription().mainType(PluginType.BGSOURCE)
        return mock {
            on { name } doReturn pluginName
            on { pluginDescription } doReturn description
        }
    }

    private fun page(
        showMutatingActions: Boolean = true,
        showExit: Boolean = true,
        bgSourcePlugin: PluginBase? = null,
        header: Dp = 0.dp,
        facts: ManageFacts = ManageFacts(),
        objectives: PluginBase? = null
    ) {
        val state = ManageUiState(
            showTempTarget = true, showMutatingActions = showMutatingActions, pumpPlugin = plugin("Virtual Pump")
        )
        compose.setAapsContent(AapsScreenFixture()) {
            ManageContent(
                facts = facts, objectivesPlugin = objectives, objectivesText = "9 of 10 done", pumpText = "118 U",
                state = state, profileName = "Test profile", versionName = "4.0.1-aisf3.2.1", showExit = showExit,
                bgSourcePlugin = bgSourcePlugin, onNavigate = { navigated += it },
                contentPadding = PaddingValues(top = header)
            )
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun opened() = navigated.filterIsInstance<NavigationRequest.Element>().map { it.type }

    @Test
    fun `three groups with what the menu had`() {
        page()

        for (title in listOf("Therapy", "Devices", "App")) compose.onNodeWithText(title).assertExists()
        for (entry in listOf(
            "Profile", "Insulin settings", "Temp Target", "QuickWizard", "Automation", "Scenes", "Food", "Profile helper", "History browser",
            "Pump", "Site Rotation", "Settings", "Configuration", "Maintenance", "Setup Wizard", "About", "Exit"
        )) compose.onNodeWithText(entry).assertExists()
    }

    @Test
    fun `the rows say what is in use now`() {
        page()

        compose.onNodeWithText("Test profile").assertExists()
        compose.onNodeWithText("Virtual Pump, 118 U").assertExists()
        compose.onNodeWithText("4.0.1-aisf3.2.1").assertExists()
    }

    @Test
    fun `a row opens its screen`() {
        page()

        tap("Profile")
        tap("History browser")
        tap("Settings")

        assertEquals(listOf(ElementType.PROFILE_MANAGEMENT, ElementType.HISTORY_BROWSER, ElementType.SETTINGS), opened())
    }

    @Test
    fun `the glucose source opens its own screen`() {
        page(bgSourcePlugin = plugin("Random BG"))

        tap("BG Source")

        assertEquals(1, navigated.filterIsInstance<NavigationRequest.Plugin>().size)
    }

    @Test
    fun `a client that is not paired keeps the profile and the history`() {
        page(showMutatingActions = false)

        compose.onNodeWithText("Profile").assertExists()
        compose.onNodeWithText("History browser").assertExists()
        compose.onNodeWithText("Insulin settings").assertDoesNotExist()
        compose.onNodeWithText("Automation").assertDoesNotExist()
        compose.onNodeWithText("Site Rotation").assertDoesNotExist()
    }

    @Test
    fun `no Exit where the app cannot close itself`() {
        page(showExit = false)

        compose.onNodeWithText("Exit").assertDoesNotExist()
    }

    @Test
    fun `the state behind a row stands under its name`() {
        page(facts = ManageFacts(insulin = "Novorapid", targetPresets = 3, quickBoluses = listOf("Breakfast", "Lunch"), scenes = 8, automationEnabled = 2, automationTotal = 7, foods = 24))

        for (state in listOf("Novorapid", "3 presets", "Breakfast, Lunch", "8, none is running", "2 of 7 rules are on", "24 in the list"))
            compose.onNodeWithText(state).assertExists()
    }

    @Test
    fun `a running scene is named and empty lists say so`() {
        page(facts = ManageFacts(quickBoluses = emptyList(), scenes = 8, activeScene = "Sport", automationEnabled = 0, automationTotal = 0, foods = 0))

        compose.onNodeWithText("Sport is running").assertExists()
        compose.onAllNodesWithText("none yet").assertCountEquals(3)
    }

    @Test
    fun `the objectives are here with their progress`() {
        page(objectives = plugin("Objectives"))

        compose.onNodeWithText("9 of 10 done").assertExists()
        tap("Objectives")
        assertEquals(1, navigated.filterIsInstance<NavigationRequest.Plugin>().size)
    }

    @Test
    fun `no row for the objectives on a client`() {
        page()

        compose.onNodeWithText("9 of 10 done").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "uk-w320dp-h3000dp", fontScale = 1.6f)
    fun `a narrow phone with a big font has no word breaks`() {
        page()

        assertEquals(emptyList<String>(), compose.brokenWords())
    }

    /** The header has no background: cards that move under it lay over the name of the page. */
    @Test
    @Config(qualifiers = "w393dp-h500dp")
    fun `the rows do not move under the header`() {
        page(header = 64.dp)

        compose.onNodeWithText("Exit").performScrollTo()

        val page = compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        assertEquals(64f, page.top.value, 1f)
    }
}
