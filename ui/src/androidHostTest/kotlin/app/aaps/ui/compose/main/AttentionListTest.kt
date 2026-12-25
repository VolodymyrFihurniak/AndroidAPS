package app.aaps.ui.compose.main

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.resources.TextRefIdRegistry
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.ui.UiStringIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.aaps.ui.R as UiR

/** autoISF build: what needs the user stands under the glucose board, all of it at once, the most urgent first. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h900dp")
class AttentionListTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()
    private val done = mutableListOf<String>()

    @Before
    fun setUp() = TextRefIdRegistry.register("ui") { name -> UiStringIds.idOf(name) }

    private fun plugin(name: String): PluginBase = mock<PluginBase>().also {
        whenever(it.pluginDescription).thenReturn(PluginDescription().mainType(PluginType.PUMP))
        whenever(it.name).thenReturn(name)
    }

    private fun show(loop: Boolean = false, source: PluginBase? = null, permissions: Boolean = false, pump: PluginBase? = null) = compose.setContent {
        MaterialTheme {
            AttentionList(
                attentionItems(
                    loopRequest = if (loop) ({ done += "loop" }) else null,
                    bgSetupPlugin = source, bgProblem = "no signal",
                    onPermissions = if (permissions) ({ done += "permissions" }) else null,
                    pumpSetupPlugin = pump,
                    onNavigate = { done += (it as NavigationRequest.Plugin)::class.simpleName.orEmpty() }
                )
            )
        }
    }

    private fun text(id: Int) = context.getString(id)

    @Test
    fun `everything that waits is shown at once, a request of the loop first`() {
        show(loop = true, source = plugin("Sensor"), permissions = true, pump = plugin("Dana"))

        val tops = listOf(UiR.string.attention_loop, UiR.string.attention_glucose_source, UiR.string.attention_permissions, UiR.string.attention_pump)
            .map { compose.onNodeWithText(text(it), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(tops.sorted(), tops)
        assertEquals(4, tops.distinct().size)
    }

    @Test
    fun `the glucose source says which one it is and what is wrong`() {
        show(source = plugin("Sensor"))

        compose.onNodeWithText("Sensor, no signal", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a press does what the row says`() {
        show(loop = true, permissions = true, pump = plugin("Dana"))

        for (id in listOf(UiR.string.attention_loop, UiR.string.attention_permissions, UiR.string.attention_pump)) compose.onNodeWithText(text(id)).performClick()
        assertEquals(listOf("loop", "permissions", "Plugin"), done)
    }

    @Test
    fun `with nothing to do there is no row`() {
        show()

        for (id in listOf(UiR.string.attention_loop, UiR.string.attention_glucose_source, UiR.string.attention_permissions, UiR.string.attention_pump))
            compose.onNodeWithText(text(id), useUnmergedTree = true).assertDoesNotExist()
        assertTrue(done.isEmpty())
    }
}
