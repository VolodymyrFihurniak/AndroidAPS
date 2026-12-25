package app.aaps.core.ui.compose.dialogs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: no word on the buttons of a dose is broken. On a phone the Ukrainian "Cancel" was, its share of the row was too small. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DialogButtonsTest {

    @get:Rule val compose = createComposeRule()

    private fun show(width: Dp, confirm: String) = compose.setContent {
        MaterialTheme { Box(Modifier.width(width)) { DialogButtons(confirmText = confirm, cancelText = CANCEL, onConfirm = {}, onDismiss = {}) } }
    }

    private fun bounds(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun `both stand in one row while each fits on one line`() {
        show(272.dp, "Ввести 1,0 Од")
        val cancel = bounds(CANCEL)
        val confirm = bounds("Ввести 1,0 Од")

        assertThat((cancel.bottom - cancel.top).value).isLessThan(ONE_LINE)
        assertThat((confirm.bottom - confirm.top).value).isLessThan(ONE_LINE)
        assertThat(cancel.top.value).isWithin(1f).of(confirm.top.value)
        assertThat(cancel.right.value).isLessThan(confirm.left.value)
    }

    @Test fun `a long action goes under Cancel`() {
        show(272.dp, "Ввести 12,50 Од і записати 110 г")
        val cancel = bounds(CANCEL)

        assertThat((cancel.bottom - cancel.top).value).isLessThan(ONE_LINE)
        assertThat(bounds("Ввести 12,50 Од і записати 110 г").top.value).isGreaterThan(cancel.bottom.value)
    }

    private companion object {

        const val CANCEL = "Скасувати"
        const val ONE_LINE = 30f
    }
}
