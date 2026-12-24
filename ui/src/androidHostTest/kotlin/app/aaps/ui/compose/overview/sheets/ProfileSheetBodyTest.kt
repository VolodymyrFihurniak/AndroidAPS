package app.aaps.ui.compose.overview.sheets

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the profile sheet of a phone where no profile was activated yet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h900dp")
class ProfileSheetBodyTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `with no active profile the sheet says so and nothing is picked`() {
        var switchedTo = ""
        compose.setAapsContent(AapsScreenFixture()) {
            ProfileSheetBody(ProfileSheetState(names = listOf("Day", "Weekend"), isActive = false), true, { name, _, _ -> switchedTo = name }, {})
        }

        compose.onNodeWithText("No profile is active yet").assertExists()
        compose.onNodeWithText("100 %").assertExists()
        assertEquals(0, compose.onAllNodesWithText("100 % · now").fetchSemanticsNodes().size)
        compose.onNodeWithText("Switch").assertIsNotEnabled()
        val radios = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        radios.assertCountEquals(2)
        radios[0].assertIsNotSelected()
        radios[1].assertIsNotSelected()

        radios[1].performClick()
        compose.onNodeWithText("Switch").performClick()
        assertEquals("Weekend", switchedTo)
    }

    @Test
    fun `a picked profile can be switched to`() {
        var switchedTo = ""
        compose.setAapsContent(AapsScreenFixture()) {
            ProfileSheetBody(ProfileSheetState(names = listOf("Day"), activeName = "Day"), true, { name, _, _ -> switchedTo = name }, {})
        }

        compose.onNodeWithText("Switch").assertIsEnabled()
        compose.onNodeWithText("Switch").performClick()
        assertEquals("Day", switchedTo)
    }
}
