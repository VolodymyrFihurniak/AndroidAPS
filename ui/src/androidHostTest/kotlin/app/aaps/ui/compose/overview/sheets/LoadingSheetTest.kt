package app.aaps.ui.compose.overview.sheets

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: a tile sheet opens with its data. Opened empty, it stayed at the bottom edge of the screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class LoadingSheetTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the sheet waits for its data`() {
        val data = CompletableDeferred<String>()
        compose.setContent { MaterialTheme { LoadingSheet(load = { data.await() }, onDismiss = {}) { Text(it) } } }

        compose.onNode(isDialog()).assertDoesNotExist()
        data.complete("loaded")
        compose.onNodeWithText("loaded").assertExists()
    }

    @Test
    fun `a sheet whose data cannot be loaded says so`() {
        compose.setContent { MaterialTheme { LoadingSheet<String>(load = { error("no data") }, onDismiss = {}) { Text(it) } } }

        compose.onNodeWithText("Could not load the data. Trying again.").assertExists()
    }
}
