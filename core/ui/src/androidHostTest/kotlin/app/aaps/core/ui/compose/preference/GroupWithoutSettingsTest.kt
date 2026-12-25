package app.aaps.core.ui.compose.preference

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.aaps.core.interfaces.configuration.Config as AppConfig
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.IntKey
import app.aaps.core.keys.interfaces.AppPlatform
import app.aaps.core.keys.interfaces.PreferenceItem
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.LocalPreferences
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * autoISF build: simple mode hides settings, and the page "Loop" with its one setting opened empty. A group with nothing to
 * show has no row now.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class GroupWithoutSettingsTest {

    @get:Rule
    val compose = createComposeRule()

    private val prefs: Preferences = mock()
    private val config: AppConfig = mock()

    @Before
    fun setUp() {
        whenever(config.platform).thenReturn(AppPlatform.Android)
    }

    // Not PreviewTheme: it provides its own fake Preferences over these, and the test needs its own.
    private fun render(block: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalPreferences provides prefs, LocalConfig provides config) {
            MaterialTheme { ProvidePreferenceTheme { block() } }
        }
    }

    private fun group(key: String, vararg items: PreferenceItem) = PreferenceSubScreenDef(key = key, title = TextRef.Literal(key), items = items.toList())

    /** The same setting as in the loop plugin */
    private val loop = group("loop", IntKey.LoopOpenModeMinChange)
    private val safety = group("safety", IntKey.SafetyMaxCarbs)

    private fun shown(simpleMode: Boolean, vararg groups: PreferenceSubScreenDef): List<String> {
        whenever(prefs.get(BooleanKey.GeneralSimpleMode)).thenReturn(simpleMode)
        val shown = mutableListOf<String>()
        render { for (group in groups) if (group.hasShownItems()) shown += group.key }
        compose.waitForIdle()
        return shown.distinct()
    }

    @Test
    fun `simple mode leaves out a group with only hidden settings`() {
        assertThat(shown(true, loop, safety, group("outer", loop), group("mixed", loop, safety))).containsExactly("safety", "mixed").inOrder()
    }

    @Test
    fun `without simple mode every group is there`() {
        assertThat(shown(false, loop, safety, group("outer", loop))).containsExactly("loop", "safety", "outer").inOrder()
    }

    @Test
    fun `a group that draws itself stays`() {
        assertThat(shown(true, group("own"))).containsExactly("own")
    }
}
