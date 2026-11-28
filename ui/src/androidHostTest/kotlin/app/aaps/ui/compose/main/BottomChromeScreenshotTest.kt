package app.aaps.ui.compose.main

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.keys.StringKey
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.icons.IcBgCheck
import app.aaps.core.ui.compose.icons.IcPluginObjectives
import app.aaps.core.ui.compose.icons.Pump
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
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
 * Design review only, not a regression test: draws the real bottom bar ([MainNavigationBar]) in the states a phone
 * goes through (a new install, after the setup wizard and the objectives) and writes PNGs to `ui/build/screenshots`.
 * The overview screenshots never had the bars, so the bottom of the screen was never looked at. What must hold in
 * every state (five places, the "+" in the middle) is asserted in [MainNavigationBarTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BottomChromeScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var screen: AapsScreenFixture
    private lateinit var pump: PluginBase
    private lateinit var objectives: PluginBase
    private lateinit var bgSource: PluginBase

    @Before
    fun setUp() {
        screen = AapsScreenFixture()
        pump = mock<PluginBase>().also {
            whenever(it.pluginDescription).thenReturn(PluginDescription().icon(Pump).pluginName(CoreUiStrings.pump))
            whenever(it.name).thenReturn("Pump")
        }
        bgSource = mock<PluginBase>().also {
            whenever(it.pluginDescription).thenReturn(PluginDescription().icon(IcBgCheck))
            whenever(it.name).thenReturn("BG source")
        }
        objectives = mock<PluginBase>().also {
            whenever(it.pluginDescription).thenReturn(PluginDescription().icon(IcPluginObjectives).pluginName(CoreUiStrings.objectives))
            whenever(it.name).thenReturn("Objectives")
        }
    }

    private fun dark() {
        whenever(screen.preferences.observe(StringKey.GeneralDarkMode)).thenReturn(MutableStateFlow("dark"))
    }

    /** One row of the picture: a caption and the bar as the phone draws it in that state */
    @Composable
    private fun Caption(caption: String, bar: @Composable () -> Unit) {
        Text(caption, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp, top = 10.dp, bottom = 2.dp))
        bar()
    }

    @Composable
    private fun Bar(
        pumpSetup: Boolean = false,
        objectivesText: String? = null,
        permissions: Boolean = false,
        scenes: Int = 0,
        loopAction: Boolean = false,
        bgProblem: Boolean = false
    ) = MainNavigationBar(
        onManageClick = {},
        onTreatmentClick = {},
        automationTotal = scenes,
        automationCount = scenes,
        pumpSetupPlugin = if (pumpSetup) pump else null,
        bgSetupPlugin = if (bgProblem) bgSource else null,
        bgQualityBadgeIcon = if (bgProblem) Icons.Default.Warning else null,
        bgQualityBadgeTint = MaterialTheme.colorScheme.error,
        objectivesSetupPlugin = if (objectivesText != null) objectives else null,
        objectivesProgressText = objectivesText,
        permissionsMissing = permissions,
        loopActionAvailable = loopAction,
        modifier = Modifier.fillMaxWidth()
    )

    private fun render(name: String) {
        compose.setAapsContent(screen) {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column {
                    Caption("1 new install: permissions, pump, objectives 0/12 (permissions first)") { Bar(pumpSetup = true, objectivesText = "0/12", permissions = true) }
                    Caption("2 permissions given: pump setup, objectives 0/12") { Bar(pumpSetup = true, objectivesText = "0/12") }
                    Caption("3 pump ready, objectives 3/12") { Bar(objectivesText = "3/12") }
                    Caption("4 objectives done (the case of the complaint)") { Bar() }
                    Caption("5 objectives done, scenes exist") { Bar(scenes = 2) }
                    Caption("6 objectives 3/12 and scenes (objectives first)") { Bar(objectivesText = "3/12", scenes = 2) }
                    Caption("7 loop request waits (open loop), objectives 3/12") { Bar(objectivesText = "3/12", loopAction = true) }
                    Caption("8 glucose source problem, objectives 3/12") { Bar(objectivesText = "3/12", bgProblem = true) }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w393dp-h900dp-port-xxhdpi", fontScale = 1.0f)
    fun enW393Light() = render("bar_01_en_w393_light")

    @Test @Config(qualifiers = "w393dp-h900dp-port-night-xxhdpi", fontScale = 1.0f)
    fun enW393Dark() { dark(); render("bar_02_en_w393_dark") }

    @Test @Config(qualifiers = "uk-w393dp-h900dp-port-xxhdpi", fontScale = 1.0f)
    fun ukW393Light() = render("bar_03_uk_w393_light")

    @Test @Config(qualifiers = "uk-w360dp-h900dp-port-night-xxhdpi", fontScale = 1.15f)
    fun ukW360Font115Dark() { dark(); render("bar_04_uk_w360_font115_dark") }

    @Test @Config(qualifiers = "uk-w393dp-h1100dp-port-xxhdpi", fontScale = 1.3f)
    fun ukW393Font13() = render("bar_05_uk_w393_font13")

    @Test @Config(qualifiers = "uk-w360dp-h1200dp-port-xxhdpi", fontScale = 1.5f)
    fun ukW360Font15() = render("bar_06_uk_w360_font15")
}
