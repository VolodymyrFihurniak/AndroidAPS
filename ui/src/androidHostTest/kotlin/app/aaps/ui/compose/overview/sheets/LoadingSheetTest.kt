package app.aaps.ui.compose.overview.sheets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LoadingSheet] must not open before it has something to show. A sheet that opened empty and was filled while it
 * was still moving stayed a strip at the lower edge of the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LoadingSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private val answer = CompletableDeferred<String>()

    private fun showSheet() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                LoadingSheet(load = { answer.await() }, onDismiss = {}) { text ->
                    Box(Modifier.fillMaxWidth().height(200.dp)) { Text(text) }
                }
            }
        }
    }

    @Test
    fun theSheetOpensWithItsContent() {
        showSheet()
        compose.mainClock.advanceTimeBy(SHEET_MAX_WAIT_MS / 2)
        // Only the screen itself, a sheet is a second root
        compose.onAllNodes(isRoot()).assertCountEquals(1)

        answer.complete("content")
        // The sheet slides in over several layouts, so the clock runs by itself from here
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onNodeWithText("content").assertIsDisplayed()
    }

    @Test
    fun aSlowReadStillOpensTheSheet() {
        showSheet()

        compose.mainClock.advanceTimeBy(SHEET_MAX_WAIT_MS + 1_000)

        compose.onAllNodes(isRoot()).assertCountEquals(2)
    }
}
