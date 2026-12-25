package app.aaps.ui.compose.insulinManagement

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.aaps.core.data.model.ICfg
import app.aaps.core.interfaces.R as InterfacesR
import app.aaps.core.ui.R as CoreUiR
import app.aaps.ui.R as UiR
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class InsulinRowTest {

    @get:Rule
    val compose = createComposeRule()

    private val iCfg = ICfg(insulinLabel = "Rapid Test Insulin", peak = 75, dia = 5.0, concentration = 1.0)

    @Test
    fun showsInsulinLabel() {
        compose.setContent {
            MaterialTheme {
                InsulinRow(iCfg = iCfg, isActive = false, isSelected = false)
            }
        }

        compose.onNodeWithText("Rapid Test Insulin").assertIsDisplayed()
    }

    @Test
    fun showsInsulinLabel_whenActive() {
        compose.setContent {
            MaterialTheme {
                InsulinRow(iCfg = iCfg, isActive = true, isSelected = false)
            }
        }

        compose.onNodeWithText("Rapid Test Insulin").assertIsDisplayed()
    }

    /** The row says which number is which, on screen and to a screen reader alike. */
    @Test
    fun peakDurationAndConcentrationAreNamed() {
        val context = RuntimeEnvironment.getApplication()
        compose.setContent {
            MaterialTheme {
                InsulinRow(iCfg = iCfg, isActive = false, isSelected = false)
            }
        }

        compose.onNodeWithText(
            context.getString(
                UiR.string.insulin_row,
                context.getString(CoreUiR.string.format_mins, 75),
                context.getString(CoreUiR.string.format_hours, 5.0),
                context.getString(InterfacesR.string.u100)
            )
        ).assertIsDisplayed()
    }
}
