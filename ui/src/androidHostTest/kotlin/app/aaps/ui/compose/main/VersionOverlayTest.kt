package app.aaps.ui.compose.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the version label stands inside the header, so it may not get higher with a big system font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class VersionOverlayTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the label keeps its height with a big system font`() {
        val fixture = AapsScreenFixture()
        whenever(fixture.config.APS).thenReturn(true)
        whenever(fixture.config.COMMITTED).thenReturn(true)
        whenever(fixture.config.VERSION_NAME).thenReturn("4.0.1")
        whenever(fixture.config.HEAD).thenReturn("abcdef")
        compose.setAapsContent(fixture) {
            CompositionLocalProvider(LocalDensity provides Density(2f, fontScale = 2f)) {
                VersionOverlay(Modifier.testTag("version"))
            }
        }

        val height = compose.onNodeWithTag("version").getUnclippedBoundsInRoot().height
        // A pixel may be added when the line is rounded up
        assertThat(height.value * 2).isAtMost(VERSION_LABEL_HEIGHT.value * 2 + 1f)
    }
}
