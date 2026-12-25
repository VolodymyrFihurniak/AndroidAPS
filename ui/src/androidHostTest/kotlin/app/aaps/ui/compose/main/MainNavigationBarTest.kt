package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.resources.TextRefIdRegistry
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.icons.IcPluginObjectives
import app.aaps.core.ui.compose.icons.Pump
import app.aaps.ui.R
import app.aaps.ui.UiStringIds
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What the badges in [MainNavigationBar] say to a screen reader.
 *
 * Material3's `NavigationBarItem` wraps its whole icon slot in `clearAndSetSemantics {}` whenever the
 * item has a label, and every item here has one, so no badge can be read: the count, the progress and
 * the warning dot are all dropped before they reach the user. A blind user heard "Objectives" with no
 * idea why the button was on her screen. Each badge's meaning is therefore set as a state on the item
 * itself, outside the cleared slot, and these tests pin that down - asserting on the badge's own text
 * would pass against the unmerged tree while a screen reader still heard nothing.
 *
 * It also pins the layout of the bar: five places that never move, the "+" in the middle, and one changing place
 * that shows the first thing that needs the user (autoISF build).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MainNavigationBarTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var availableThree: String
    private lateinit var availableOne: String
    private lateinit var attention: String
    private lateinit var objectivesProgress: String
    private lateinit var historyLabel: String
    private lateinit var permissionsLabel: String
    private lateinit var loopLabel: String

    @Before
    fun setUp() {
        // What MainApp does at startup: a TextRef owned by this module resolves through the registry,
        // and without it every one of these states would read as its raw resource name.
        TextRefIdRegistry.register("ui") { name -> UiStringIds.idOf(name) }
        val app = RuntimeEnvironment.getApplication()
        // Taken from the resources rather than hard coded, so editing the wording cannot make the
        // test lie about what is spoken.
        availableThree = app.getString(R.string.a11y_badge_available, 3)
        availableOne = app.getString(R.string.a11y_badge_available, 1)
        attention = app.getString(R.string.a11y_badge_attention)
        historyLabel = app.getString(R.string.nav_history)
        permissionsLabel = app.getString(R.string.permission_nav_label)
        loopLabel = app.getString(R.string.loop_accept_nav_label)
        objectivesProgress = app.getString(R.string.a11y_objectives_progress, 9, 10)
    }

    private fun objectivesPlugin(): PluginBase = mock<PluginBase>().also {
        whenever(it.pluginDescription).thenReturn(
            PluginDescription().icon(IcPluginObjectives).pluginName(CoreUiStrings.objectives)
        )
        whenever(it.name).thenReturn("Objectives")
    }

    @Test
    fun objectivesProgressIsSpokenAsAStateOnTheItem() {
        compose.setContent {
            MaterialTheme {
                MainNavigationBar(
                    onManageClick = {},
                    objectivesSetupPlugin = objectivesPlugin(),
                    objectivesProgressText = "9/10",
                    objectivesProgressDescription = objectivesProgress
                )
            }
        }

        compose.onNode(hasStateDescription(objectivesProgress)).assertIsDisplayed()
    }

    @Test
    fun aCountingBadgeIsSpokenAsAStateOnTheItem() {
        compose.setContent {
            MaterialTheme {
                // autoISF build: the treatments button left the bar, Scenes carries a counting badge too
                MainNavigationBar(onManageClick = {}, automationTotal = 3, automationCount = 3)
            }
        }

        compose.onNode(hasStateDescription(availableThree)).assertIsDisplayed()
    }

    @Test
    fun anItemWithoutABadgeGetsNoState() {
        compose.setContent {
            MaterialTheme {
                MainNavigationBar(onManageClick = {}, automationTotal = 3, automationCount = 0)
            }
        }

        // Scenes has no badge at a count of zero, and Manage never has one. A state on either
        // would be read out on every pass over the bar for no reason.
        val availableZero = RuntimeEnvironment.getApplication().getString(R.string.a11y_badge_available, 0)
        compose.onAllNodes(hasStateDescription(availableZero)).assertCountEquals(0)
    }

    private fun pumpPlugin(): PluginBase = mock<PluginBase>().also {
        whenever(it.pluginDescription).thenReturn(PluginDescription().icon(Pump))
        whenever(it.name).thenReturn("Pump")
    }

    /** The bar with the "+", as the home screen builds it, in one of the states a phone goes through */
    @Composable
    private fun StateBar(
        permissions: Boolean = false,
        pump: Boolean = false,
        objectives: Boolean = false,
        scenes: Int = 0,
        loopAction: Boolean = false
    ) = MainNavigationBar(
        onManageClick = {},
        onTreatmentClick = {},
        automationTotal = scenes,
        automationCount = scenes,
        pumpSetupPlugin = if (pump) pumpPlugin() else null,
        objectivesSetupPlugin = if (objectives) objectivesPlugin() else null,
        objectivesProgressText = if (objectives) "9/10" else null,
        objectivesProgressDescription = if (objectives) objectivesProgress else null,
        permissionsMissing = permissions,
        loopActionAvailable = loopAction
    )

    private fun show(bar: @Composable () -> Unit) {
        compose.setContent { MaterialTheme { bar() } }
    }

    @Test
    fun theFourthPlaceShowsTheFirstThatApplies() {
        // Everything that needs the user is on: the loop request wins, nothing else is shown in its place
        show { StateBar(permissions = true, pump = true, objectives = true, scenes = 2, loopAction = true) }

        compose.onNodeWithText(loopLabel).assertIsDisplayed()
        compose.onNodeWithText(permissionsLabel).assertDoesNotExist()
        compose.onNodeWithText(historyLabel).assertDoesNotExist()
        compose.onAllNodes(hasStateDescription(objectivesProgress)).assertCountEquals(0)
        compose.onAllNodes(hasStateDescription(availableThree)).assertCountEquals(0)
    }

    @Test
    fun missingPermissionsComeBeforeSetupAndObjectives() {
        show { StateBar(permissions = true, pump = true, objectives = true, scenes = 2) }

        compose.onNodeWithText(permissionsLabel).assertIsDisplayed()
        compose.onAllNodes(hasStateDescription(objectivesProgress)).assertCountEquals(0)
        compose.onNodeWithText(historyLabel).assertDoesNotExist()
    }

    @Test
    fun pumpSetupComesBeforeObjectives() {
        show { StateBar(pump = true, objectives = true, scenes = 2) }

        compose.onNodeWithText("Pump").assertIsDisplayed()
        compose.onAllNodes(hasStateDescription(attention)).assertCountEquals(1)
        compose.onAllNodes(hasStateDescription(objectivesProgress)).assertCountEquals(0)
    }

    @Test
    fun objectivesComeBeforeScenesAndHistory() {
        show { StateBar(objectives = true, scenes = 2) }

        compose.onNode(hasStateDescription(objectivesProgress)).assertIsDisplayed()
        compose.onAllNodes(hasStateDescription(availableThree)).assertCountEquals(0)
        compose.onNodeWithText(historyLabel).assertDoesNotExist()
    }

    @Test
    fun scenesComeBeforeHistory() {
        show { StateBar(scenes = 2) }

        compose.onAllNodes(hasStateDescription(RuntimeEnvironment.getApplication().getString(R.string.a11y_badge_available, 2))).assertCountEquals(1)
        compose.onNodeWithText(historyLabel).assertDoesNotExist()
    }

    @Test
    fun historyTakesTheFourthPlaceWhenNothingNeedsTheUser() {
        // The state after the objectives are done, which was the broken one
        show { StateBar() }

        compose.onNodeWithText(historyLabel).assertIsDisplayed()
        compose.onAllNodes(hasStateDescription(availableOne)).assertCountEquals(0)
    }

    @Test
    fun theFivePlacesNeverMoveAndThePlusIsInTheMiddle() {
        val states: List<@Composable () -> Unit> = listOf(
            { StateBar(permissions = true, pump = true, objectives = true) },
            { StateBar(pump = true, objectives = true) },
            { StateBar(objectives = true) },
            { StateBar() },
            { StateBar(scenes = 2) },
            { StateBar(loopAction = true) }
        )
        show {
            Column {
                states.forEachIndexed { i, bar -> Box(Modifier.testTag("bar$i")) { bar() } }
            }
        }

        val rootWidth = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
        val centers = states.indices.map { i ->
            compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("bar$i")))
                .fetchSemanticsNodes()
                .map { it.boundsInRoot }
                .sortedBy { it.left }
                .map { it.center.x }
        }
        centers.forEachIndexed { i, row ->
            assertEquals("state $i has five places", 5, row.size)
            // The "+" is the third of five: its centre is the centre of the bar
            assertEquals("state $i: the plus is in the middle", rootWidth / 2, row[2], 1f)
            // Every place is where it is in every other state
            row.forEachIndexed { place, x -> assertEquals("state $i place $place", centers[0][place], x, 1f) }
        }
    }

    @Test
    fun thePlusStaysForShortcutsOnAClientThatIsNotPaired() {
        // Without shortcuts there is nothing behind the "+" for it, with them it is the way to them
        show {
            Column {
                Box(Modifier.testTag("none")) { MainNavigationBar(onManageClick = {}, masterOrPairedClient = false, onTreatmentClick = {}) }
                Box(Modifier.testTag("some")) { MainNavigationBar(onManageClick = {}, masterOrPairedClient = false, onTreatmentClick = {}, hasShortcuts = true) }
            }
        }

        compose.onAllNodes(hasText("Add") and hasAnyAncestor(hasTestTag("none"))).assertCountEquals(0)
        compose.onAllNodes(hasText("Add") and hasAnyAncestor(hasTestTag("some"))).assertCountEquals(1)
    }

    @Test
    fun manageIsMarkedWhileItsPageIsOpen() {
        show { MainNavigationBar(onManageClick = {}, manageSelected = true) }

        compose.onNodeWithText("Manage").assertIsSelected()
    }
}
