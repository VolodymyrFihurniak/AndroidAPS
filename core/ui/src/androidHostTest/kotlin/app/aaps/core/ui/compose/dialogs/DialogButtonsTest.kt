package app.aaps.core.ui.compose.dialogs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: "Скасувати" was broken into two lines beside the button with the dose. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DialogButtonsTest {

    @get:Rule
    val compose = createComposeRule()

    private fun buttons(width: Int, font: Float, confirm: String): Pair<DpRect, DpRect> {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                    Box(Modifier.width(width.dp)) { DialogButtons(confirmText = confirm, onConfirm = {}, onDismiss = {}, cancelText = CANCEL) }
                }
            }
        }
        return compose.onNodeWithText(CANCEL).getUnclippedBoundsInRoot() to compose.onNodeWithText(confirm).getUnclippedBoundsInRoot()
    }

    @Test
    fun `both words stay whole side by side`() {
        val (cancel, confirm) = buttons(width = 270, font = 1f, confirm = "Ввести 1,0 Од")
        assertThat(confirm.top).isEqualTo(cancel.top)
        assertThat(confirm.left).isGreaterThan(cancel.right)
        assertThat(cancel.height).isLessThan(ONE_LINE)
        assertThat(confirm.height).isLessThan(ONE_LINE)
    }

    @Test
    fun `with a big font they stand under each other`() {
        val (cancel, confirm) = buttons(width = 232, font = 1.3f, confirm = "Записати 1,50 Од і 45 г")
        assertThat(confirm.top).isGreaterThan(cancel.bottom)
        assertThat(cancel.height).isLessThan(ONE_LINE)
        assertThat(confirm.height).isLessThan(ONE_LINE)
    }

    private companion object {

        const val CANCEL = "Скасувати"
        val ONE_LINE = 52.dp
    }
}
