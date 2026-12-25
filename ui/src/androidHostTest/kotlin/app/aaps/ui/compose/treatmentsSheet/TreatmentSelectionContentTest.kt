package app.aaps.ui.compose.treatmentsSheet

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.ui.compose.icons.IcBolus
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.ui.compose.manageSheet.ManageUiState
import app.aaps.ui.compose.quickLaunch.QuickLaunchAction
import app.aaps.ui.compose.quickLaunch.ResolvedQuickLaunchItem
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.brokenWords
import app.aaps.ui.compose.testing.setAapsContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the "Add" sheet of the + button: shortcuts, the doses, the pump actions and the care records. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h2000dp")
class TreatmentSelectionContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val navigated = mutableListOf<NavigationRequest>()
    private val shortcutClicks = mutableListOf<QuickLaunchAction>()
    private var cancelledTempBasal = 0
    private var settingsClicked = false

    private val pumpPlugin: PluginBase = mock()

    private fun manage(
        showCancelTempBasal: Boolean = false,
        showMutatingActions: Boolean = true
    ) = ManageUiState(
        showTempTarget = true, showTempBasal = true, showCancelTempBasal = showCancelTempBasal, showExtendedBolus = true,
        showBatteryChange = true, showFill = true, showMutatingActions = showMutatingActions,
        cancelTempBasalText = "Cancel temp basal 0.20 U/h", pumpPlugin = pumpPlugin
    )

    private fun sheet(
        manage: ManageUiState = manage(),
        isSimpleMode: Boolean = false,
        shortcuts: List<ResolvedQuickLaunchItem> = emptyList()
    ) {
        compose.setAapsContent(AapsScreenFixture()) {
            TreatmentSelectionContent(
                onDismiss = {}, onNavigate = { navigated += it }, quickWizardItems = emptyList(),
                showCgm = false, showCalibration = false, showTreatment = true, showInsulin = true, showCarbs = true, showCalculator = true,
                isDexcomSource = false, showSettingsIcon = true, onSettingsClick = { settingsClicked = true },
                manage = manage, isSimpleMode = isSimpleMode, shortcuts = shortcuts, onShortcutClick = { shortcutClicks += it },
                onCancelTempBasalClick = { cancelledTempBasal++ }
            )
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun opened() = navigated.filterIsInstance<NavigationRequest.Element>().map { it.type }

    @Test
    fun `the sheet is titled Add and has the settings of its buttons`() {
        sheet()

        compose.onNodeWithText("Add").assertExists()
        compose.onNodeWithContentDescription("Settings").performClick()
        assertEquals(true, settingsClicked)
    }

    @Test
    fun `the doses and the temp target open their screens`() {
        sheet()

        tap("Bolus")
        tap("Carbs")
        tap("Calculator")
        tap("Temp target")

        assertEquals(listOf(ElementType.INSULIN, ElementType.CARBS, ElementType.BOLUS_WIZARD, ElementType.TEMP_TARGET_MANAGEMENT), opened())
    }

    @Test
    fun `the pump actions and the care records are here`() {
        sheet()

        for (title in listOf("Pump", "Care and records")) compose.onNodeWithText(title).assertExists()
        tap("Temp basal")
        tap("Extended bolus")
        tap("Sensor Insert")
        tap("Pump Battery Change")
        tap("BG Check")
        tap("Note")

        assertEquals(
            listOf(ElementType.TEMP_BASAL, ElementType.EXTENDED_BOLUS, ElementType.SENSOR_INSERT, ElementType.BATTERY_CHANGE, ElementType.BG_CHECK, ElementType.NOTE),
            opened()
        )
    }

    @Test
    fun `a running temp basal is cancelled from the sheet`() {
        sheet(manage(showCancelTempBasal = true))

        tap("Cancel temp basal 0.20 U/h")

        assertEquals(1, cancelledTempBasal)
        compose.onNodeWithText("Temp basal").assertDoesNotExist()
    }

    @Test
    fun `simple mode has no temp basal and no careportal records`() {
        sheet(isSimpleMode = true)

        compose.onNodeWithText("Temp basal").assertDoesNotExist()
        compose.onNodeWithText("Note").assertDoesNotExist()
        compose.onNodeWithText("Sensor Insert").assertExists()
    }

    @Test
    fun `a client that is not paired has no pump actions and no records`() {
        sheet(manage(showMutatingActions = false))

        compose.onNodeWithText("Temp basal").assertDoesNotExist()
        compose.onNodeWithText("Sensor Insert").assertDoesNotExist()
        compose.onNodeWithText("Temp target").assertDoesNotExist()
    }

    @Test
    fun `the shortcuts stand at the top and can be changed`() {
        sheet(
            shortcuts = listOf(
                ResolvedQuickLaunchItem(QuickLaunchAction.QuickWizardAction("a"), "Breakfast", IcBolus),
                ResolvedQuickLaunchItem(QuickLaunchAction.StaticAction(ElementType.QUICK_LAUNCH_CONFIG), "Quick launch", IcBolus)
            )
        )

        compose.onNodeWithText("My shortcuts").assertExists()
        tap("Breakfast")
        assertEquals(listOf<QuickLaunchAction>(QuickLaunchAction.QuickWizardAction("a")), shortcutClicks)
        // The button that only opens the settings of the shortcuts is the "Change" link
        compose.onNodeWithText("Quick launch").assertDoesNotExist()
        tap("Change")
        assertEquals(listOf(ElementType.QUICK_LAUNCH_CONFIG), opened())
    }

    @Test
    fun `a shortcut that cannot be used now is off`() {
        sheet(shortcuts = listOf(ResolvedQuickLaunchItem(QuickLaunchAction.QuickWizardAction("a"), "Breakfast", IcBolus, enabled = false)))

        compose.onNodeWithText("Breakfast").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "uk-w320dp-h3000dp", fontScale = 1.6f)
    fun `a narrow phone with a big font breaks no word`() {
        sheet(shortcuts = listOf(ResolvedQuickLaunchItem(QuickLaunchAction.QuickWizardAction("a"), "Сніданок", IcBolus)))

        assertEquals(emptyList<String>(), compose.brokenWords())
    }
}
