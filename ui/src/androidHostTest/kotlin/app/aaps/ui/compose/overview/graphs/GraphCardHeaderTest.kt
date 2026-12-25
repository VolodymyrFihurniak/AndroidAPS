package app.aaps.ui.compose.overview.graphs

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the top of the graph card: the ranges and one "Layers" button with the switches in its sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h900dp")
class GraphCardHeaderTest {

    @get:Rule
    val compose = createComposeRule()

    private val toggled = mutableListOf<SeriesType>()

    private fun header(learned: Boolean = false, canToggle: Boolean = true, fontScale: Float = 1f) {
        compose.setAapsContent(AapsScreenFixture()) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                GraphCardHeader(
                    rangeMinutes = 360.0,
                    onRangeSelected = {},
                    bgOverlays = listOf(SeriesType.PREDICTIONS),
                    learnedAvailable = learned,
                    onToggleLayer = if (canToggle) ({ toggled += it }) else null
                )
            }
        }
    }

    @Test
    fun `the card has the ranges and one Layers button`() {
        header()

        for (label in listOf("3 h", "6 h", "12 h", "24 h", "Layers")) compose.onNodeWithText(label).assertExists()
        compose.onNodeWithText("Predictions").assertDoesNotExist()
        compose.onNodeWithContentDescription("History").assertDoesNotExist()
    }

    @Test
    fun `simple mode says why the switches are grey`() {
        header(canToggle = false)
        compose.onNodeWithText("Layers").performClick()
        compose.onNodeWithText("Simple mode has a fixed set", substring = true).assertExists()
    }

    @Test
    fun `the sheet of Layers switches a layer and stays open`() {
        header()

        compose.onNodeWithText("Layers").performClick()
        compose.onNodeWithText("Predictions").assertIsOn()
        compose.onNodeWithText("IOB").assertIsOff()
        compose.onNodeWithText("IOB").performClick()

        assertEquals(listOf(SeriesType.IOB), toggled)
        compose.onNodeWithText("Predictions").assertExists()
    }

    @Test
    fun `in simple mode the switches cannot be changed`() {
        header(canToggle = false)

        compose.onNodeWithText("Layers").performClick()

        compose.onNodeWithText("IOB").assertIsNotEnabled()
    }

    @Test
    fun `the learned layers are offered only while the plugin is on`() {
        header(learned = false)

        compose.onNodeWithText("Layers").performClick()

        compose.onNodeWithText("Parabola").assertExists()
        compose.onNodeWithText("GRU").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp")
    fun `on a narrow screen with a big font the button is the icon alone`() {
        header(fontScale = 2f)

        compose.onNodeWithText("Layers").assertDoesNotExist()
        compose.onNodeWithContentDescription("Layers").assertExists()
        compose.onNodeWithText("12 h").assertExists()
    }
}
