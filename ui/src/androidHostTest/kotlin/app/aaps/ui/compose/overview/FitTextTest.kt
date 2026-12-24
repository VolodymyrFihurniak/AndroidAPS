package app.aaps.ui.compose.overview

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A row of tiles must be high enough for all lines of [FitText], also after a change of the system font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FitTextTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theRowGrowsWithTheSystemFont() {
        var fontScale by mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                Row(Modifier.width(400.dp).height(IntrinsicSize.Min).testTag("row")) {
                    Column {
                        // The long one shrinks, the short ones keep their size
                        FitText("a very long title that never fits on one line of this tile", TextStyle(fontSize = 20.sp), Color.Black, Modifier.width(100.dp))
                        FitText("value", TextStyle(fontSize = 20.sp), Color.Black)
                        FitText("last", TextStyle(fontSize = 10.sp), Color.Black, Modifier.testTag("last"))
                    }
                }
            }
        }

        for (scale in listOf(1f, 2f, 1f, 1.3f)) {
            fontScale = scale
            compose.waitForIdle()

            val row = compose.onNodeWithTag("row").getUnclippedBoundsInRoot()
            val last = compose.onNodeWithTag("last").getUnclippedBoundsInRoot()
            // A line needs at least the size of its font. Android enlarges big fonts less than small ones, so ask it.
            val (big, small) = with(Density(1f, scale)) { 20.sp.toDp().value to 10.sp.toDp().value }
            assertThat(row.height.value).isAtLeast(2 * big + small)
            assertThat(last.height.value).isAtLeast(small)
            assertThat(last.bottom.value).isAtMost(row.bottom.value + 1f)
        }
    }
}
