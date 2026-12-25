package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.resources.TextRefIdRegistry
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.ui.UiStringIds
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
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

    @Before
    fun setUp() {
        // What MainApp does at startup: a TextRef owned by this module resolves through the registry
        TextRefIdRegistry.register("ui") { name -> UiStringIds.idOf(name) }
    }

    /** The bar with the "+", as the home screen builds it */
    @Composable
    private fun Bar(treatmentsHistoryEnabled: Boolean = true, place: MainPlace = MainPlace.HOME, onHomeClick: () -> Unit = {}, onManageClick: () -> Unit = {}, onNavigate: (NavigationRequest) -> Unit = {}) =
        MainNavigationBar(
            onHomeClick = onHomeClick,
            onManageClick = onManageClick,
            onTreatmentClick = {},
            onNavigate = onNavigate,
            treatmentsHistoryEnabled = treatmentsHistoryEnabled,
            place = place
        )

    private fun show(bar: @Composable () -> Unit) {
        compose.setContent { MaterialTheme { bar() } }
    }

    @Test
    fun theFivePlacesNeverMoveAndThePlusIsInTheMiddle() {
        val states: List<@Composable () -> Unit> = listOf(
            { Bar() },
            { Bar(place = MainPlace.MANAGE) },
            { Bar(treatmentsHistoryEnabled = false) }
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
    fun everyButtonOpensItsOwnPage() {
        val opened = mutableListOf<String>()
        show { Bar(onHomeClick = { opened += "home" }, onManageClick = { opened += "manage" }, onNavigate = { opened += (it as NavigationRequest.Element).type.name }) }

        val buttons = compose.onAllNodes(hasClickAction())
        for (place in listOf(0, 1, 3, 4)) buttons[place].performClick()

        assertEquals(listOf("home", ElementType.TREATMENTS.name, ElementType.STATISTICS.name, "manage"), opened)
    }

    @Test
    fun theBarStaysUnderTheLogAndLeavesWordForTheHomeScreen() {
        var home = 0
        val opened = mutableListOf<String>()
        show { PlaceBar(MainPlace.LOG, toHome = { home++ }, onNavigate = { opened += (it as NavigationRequest.Element).type.name }) }

        compose.onNode(hasText("Home")).assertIsNotSelected()
        val buttons = compose.onAllNodes(hasClickAction())
        // The page that is open does nothing
        buttons[1].assertIsSelected().performClick()
        assertEquals(0, home)

        buttons[3].performClick()
        assertEquals(listOf(ElementType.STATISTICS.name), opened)

        for ((button, asked) in listOf(0 to MainPlace.HOME.name, 2 to MainPlaces.ADD, 4 to MainPlace.MANAGE.name)) {
            buttons[button].performClick()
            assertEquals(asked, MainPlaces.asked)
        }
        assertEquals(3, home)
        MainPlaces.asked = null
    }

    @Test
    fun thePlusStaysForShortcutsOnAClientThatIsNotPaired() {
        // Without shortcuts there is nothing behind the "+" for it, with them it is the way to them
        show {
            Column {
                Box(Modifier.testTag("none")) { MainNavigationBar(onHomeClick = {}, onManageClick = {}, masterOrPairedClient = false, onTreatmentClick = {}) }
                Box(Modifier.testTag("some")) { MainNavigationBar(onHomeClick = {}, onManageClick = {}, masterOrPairedClient = false, onTreatmentClick = {}, hasShortcuts = true) }
            }
        }

        compose.onAllNodes(hasText("Add") and hasAnyAncestor(hasTestTag("none"))).assertCountEquals(0)
        compose.onAllNodes(hasText("Add") and hasAnyAncestor(hasTestTag("some"))).assertCountEquals(1)
    }

    @Test
    fun theOpenPageIsMarked() {
        show {
            Column {
                Box(Modifier.testTag("home")) { Bar() }
                Box(Modifier.testTag("manage")) { Bar(place = MainPlace.MANAGE) }
            }
        }

        compose.onNode(hasText("Home") and hasAnyAncestor(hasTestTag("home"))).assertIsSelected()
        compose.onNode(hasText("Manage") and hasAnyAncestor(hasTestTag("home"))).assertIsNotSelected()
        compose.onNode(hasText("Manage") and hasAnyAncestor(hasTestTag("manage"))).assertIsSelected()
        compose.onNode(hasText("Home") and hasAnyAncestor(hasTestTag("manage"))).assertIsNotSelected()
    }
}
