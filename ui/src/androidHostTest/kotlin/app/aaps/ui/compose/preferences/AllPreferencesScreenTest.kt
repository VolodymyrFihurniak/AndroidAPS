package app.aaps.ui.compose.preferences

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.test.core.app.ApplicationProvider
import app.aaps.core.interfaces.aps.Sensitivity
import app.aaps.core.interfaces.configuration.ConfigBuilder
import app.aaps.core.interfaces.constraints.Safety
import app.aaps.core.interfaces.insulin.InsulinManager
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.pump.Pump
import app.aaps.core.interfaces.resources.TextRefIdRegistry
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.source.BgSource
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.IntKey
import app.aaps.core.keys.KeysStringIds
import app.aaps.core.keys.ProtectionType
import app.aaps.core.keys.StringKey
import app.aaps.core.keys.interfaces.AppPlatform
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.LocalSnackbarHostState
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.ui.search.BuiltInSearchables
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.aaps.core.interfaces.R as InterfacesR
import app.aaps.core.keys.R as KeysR
import app.aaps.core.ui.R as CoreUiR
import app.aaps.ui.R as UiR

/** autoISF build: settings in three groups, each section with its current value */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h2000dp")
class AllPreferencesScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val screen = AapsScreenFixture()
    private val preferences = screen.preferences

    private val safety = mock<PluginBase>(extraInterfaces = arrayOf(Safety::class)).also {
        whenever(it.isEnabled()).thenReturn(true)
        whenever(it.getPreferenceScreenContent()).thenReturn(
            PreferenceSubScreenDef(
                key = "safety_settings",
                title = TextRef.Literal("Safety"),
                items = listOf(DoubleKey.SafetyMaxBolus, IntKey.SafetyMaxCarbs)
            )
        )
    }
    private val off = mock<PluginBase>(
        extraInterfaces = arrayOf(
            BgSource::class,
            Sensitivity::class,
            Pump::class
        )
    )
    private val activePlugin: ActivePlugin = mock {
        on { activeSafety } doReturn (safety as Safety)
        on { activeBgSource } doReturn (off as BgSource)
        on { activeSensitivity } doReturn (off as Sensitivity)
        on { activePumpInternal } doReturn (off as Pump)
    }

    @Before
    fun setUp() {
        TextRefIdRegistry.register("keys") { KeysStringIds.idOf(it) }
        // A section with nothing to show has no row, and without a platform no setting is shown
        whenever(screen.config.platform).thenReturn(AppPlatform.Android)
        whenever(activePlugin.getSpecificPluginsList(any())).thenReturn(ArrayList())
        whenever(activePlugin.getSpecificPluginsListByInterface(any())).thenReturn(ArrayList())
        whenever(preferences.get(DoubleKey.SafetyMaxBolus)).thenReturn(3.0)
        whenever(preferences.get(IntKey.SafetyMaxCarbs)).thenReturn(48)
        whenever(preferences.get(StringKey.GeneralUnits)).thenReturn("mmol")
        whenever(preferences.get(StringKey.GeneralDarkMode)).thenReturn("dark")
        whenever(preferences.get(IntKey.ProtectionTypeBolus)).thenReturn(ProtectionType.CUSTOM_PIN.ordinal)
        whenever(preferences.get(BooleanKey.AlertPumpUnreachable)).thenReturn(true)
        whenever(preferences.get(IntKey.AlertsPumpUnreachableThreshold)).thenReturn(30)
    }

    private fun show() {
        val searchables = BuiltInSearchables(mock<TextResolver>(), mock<InsulinManager>(), mock<ProfileFunction>(), screen.config)
        compose.setAapsContent(screen) {
            CompositionLocalProvider(LocalSnackbarHostState provides SnackbarHostState()) {
                AllPreferencesScreen(activePlugin, mock<TextResolver>(), searchables, mock<ConfigBuilder>(), onBackClick = {})
            }
        }
    }

    private fun top(text: String): Dp = compose.onNodeWithText(text).getBoundsInRoot().top

    @Test
    fun theSectionsStandInThreeGroups() {
        show()

        val treatment = top(ctx.getString(UiR.string.settings_group_treatment))
        val devices = top(ctx.getString(UiR.string.settings_group_devices))
        val app = top(ctx.getString(UiR.string.settings_group_app))
        assertThat(top("Safety")).isGreaterThan(treatment)
        assertThat(top("Safety")).isLessThan(devices)
        assertThat(top(ctx.getString(CoreUiR.string.localalertsettings_title))).isGreaterThan(devices)
        assertThat(top(ctx.getString(CoreUiR.string.localalertsettings_title))).isLessThan(app)
        assertThat(top(ctx.getString(CoreUiR.string.protection))).isGreaterThan(app)
    }

    @Test
    fun aSectionSaysItsCurrentValues() {
        show()

        compose.onNodeWithText(
            ctx.getString(
                UiR.string.settings_value_safety,
                ctx.getString(InterfacesR.string.format_insulin_units, 3.0),
                ctx.getString(InterfacesR.string.format_carbs, 48)
            )
        ).assertExists()
        compose.onNodeWithText(ctx.getString(UiR.string.settings_value_pump_alarm, ctx.getString(CoreUiR.string.format_mins, 30))).assertExists()
        compose.onNodeWithText("mmol/L").assertExists()
        compose.onNodeWithText(ctx.getString(KeysR.string.pref_dark_theme)).assertExists()
        compose.onNodeWithText(ctx.getString(UiR.string.settings_value_bolus_protection, ctx.getString(KeysR.string.custom_pin))).assertExists()
    }

    @Test
    fun aSectionWithoutAValueKeepsTheNamesOfItsSettings() {
        show()

        compose.onNodeWithText(ctx.getString(CoreUiR.string.data_choices), substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = "w320dp-h2000dp", fontScale = 1.6f)
    fun aLongValueIsNotCutInANarrowWindowWithBigLetters() {
        show()

        val value = ctx.getString(
            UiR.string.settings_value_safety,
            ctx.getString(InterfacesR.string.format_insulin_units, 3.0),
            ctx.getString(InterfacesR.string.format_carbs, 48)
        )
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(value, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertThat((0 until layout.lineCount).any { layout.isLineEllipsized(it) }).isFalse()
    }
}
