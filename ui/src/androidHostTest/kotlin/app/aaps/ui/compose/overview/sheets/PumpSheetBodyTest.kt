package app.aaps.ui.compose.overview.sheets

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.aaps.core.ui.compose.icons.IcCannulaChange
import app.aaps.core.ui.compose.icons.IcPluginInsulin
import app.aaps.ui.compose.overview.statusLights.StatusItem
import app.aaps.ui.compose.overview.statusLights.StatusUiState
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the pump sheet shows the ages that the pump tile on the home screen has no place for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h900dp")
class PumpSheetBodyTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the pump sheet names the pump and the ages of cannula and insulin`() {
        val status = StatusUiState(
            insulinStatus = StatusItem(label = "Insulin", age = "1d2h", level = "50 U", icon = IcPluginInsulin),
            cannulaStatus = StatusItem(label = "Cannula", age = "2d3h", icon = IcCannulaChange)
        )
        compose.setAapsContent(AapsScreenFixture()) {
            PumpSheetBody("Virtual Pump", null, status, PumpSheetState(), true, {}, {}, {}, {}, null)
        }

        compose.onNodeWithText("Virtual Pump").assertExists()
        compose.onNodeWithText("Cannula").assertExists()
        compose.onNodeWithText("2d3h").assertExists()
        compose.onNodeWithText("Insulin").assertExists()
        compose.onNodeWithText("1d2h").assertExists()
    }
}
