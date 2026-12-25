package app.aaps.ui.compose.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** autoISF build: items that do not fit on one row go to the next one */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WrapRowsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `rows are apart by the asked gap`() {
        compose.setContent {
            WrapRows(modifier = Modifier.width(100.dp), rowGap = 8.dp) {
                Box(Modifier.testTag("first").width(80.dp).height(20.dp))
                Box(Modifier.testTag("second").width(80.dp).height(20.dp))
            }
        }

        val first = compose.onNodeWithTag("first").getBoundsInRoot()
        val second = compose.onNodeWithTag("second").getBoundsInRoot()
        assertThat(second.top.value - first.bottom.value).isWithin(1f).of(8f)
    }
}
