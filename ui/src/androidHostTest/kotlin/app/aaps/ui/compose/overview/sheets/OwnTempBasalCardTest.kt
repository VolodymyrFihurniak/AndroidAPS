package app.aaps.ui.compose.overview.sheets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import app.aaps.core.data.pump.defs.PumpDescription
import app.aaps.core.objects.constraints.ConstraintObject
import app.aaps.ui.compose.testing.TileSheetSourceFixture
import app.aaps.ui.compose.testing.setAapsContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * autoISF build: the card "Own temp basal" of the basal sheet, drawn over the made up day of [TileSheetSourceFixture]
 * (profile basal 0.85 U/h, the loop needs 0.28 U after its SMB). The fixture's basal is 0.85 U/h, so 130 % is 1.11 U/h.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h1600dp-port-xxhdpi")
class OwnTempBasalCardTest {

    @get:Rule
    val compose = createComposeRule()

    private val fixture = TileSheetSourceFixture()
    private var started: Pair<Int, Int>? = null

    private fun show(allowed: Boolean = true) {
        val state = runBlocking { fixture.source().basalSheet() }
        compose.setAapsContent(fixture.screen) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OwnTempBasalCard(state, allowed) { percent, minutes -> started = percent to minutes }
            }
        }
        compose.waitForIdle()
    }

    private fun type(text: String) {
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.waitForIdle()
    }

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun see(text: String) = compose.onNodeWithText(text, substring = true).assertExists()

    /** The start button, found by the start of its text (the rate at the end is a rounding matter) */
    private fun start(label: String) = compose.onNodeWithText(label, substring = true)

    @Test
    fun itStartsEmptyAndThePickLabelIsDisabled() {
        show()
        compose.onNodeWithText("Pick a value").assertIsNotEnabled()
        see("Type a value, pick a chip or use the advice. Step of the pump: 10 %.")
    }

    @Test
    fun theAdviceIsForTheChosenDuration() {
        show()
        // 0.28 U over 1 h on 0.85 U/h: 133 %, down to 130 %
        see("Advice: 130 % for 1 h")
        click("2 h")
        // Over 2 h: 116 %, down to 110 %
        see("Advice: 110 % for 2 h")
        see("Prediction 137 mg/dl, target 108 mg/dl. About 0.28 U more is needed after the SMB of 0.30 U. Loop run 3 min ago.")
    }

    @Test
    fun useFillsTheFieldAndEnablesStart() {
        show()
        click("Use 130 %")
        start("Start 130 % for 1 h").assertIsEnabled()
    }

    @Test
    fun aChipShowsWhatItComesTo() {
        show()
        click("120 %")
        see("1.02 U/h · 0.17 U/h above the profile · 0.17 U more in 1 h")
        click("0 %")
        see("0.00 U/h · 0.85 U/h below the profile · 0.85 U less in 1 h")
        start("Start 0 % for 1 h").assertIsEnabled()
    }

    @Test
    fun aTypedValueIsShownAsThePumpWillTakeIt() {
        show()
        type("135")
        see("The pump works in steps of 10 %. It will be 140 %.")
        start("Start 140 % for 1 h").assertIsEnabled()
    }

    @Test
    fun startGivesThePercentAndTheMinutes() {
        show()
        click("2 h")
        type("120")
        start("Start 120 % for 2 h").performClick()
        assertEquals(120 to 120, started)
    }

    @Test
    fun aChipFillsTheField() {
        show()
        click("80 %")
        start("Start 80 % for 1 h").assertIsEnabled()
    }

    @Test
    fun theStepButtonsStartAtTheProfile() {
        show()
        click("+")
        start("Start 110 % for 1 h").assertIsEnabled()
        click("−")
        click("−")
        start("Start 90 % for 1 h").assertIsEnabled()
    }

    @Test
    fun aValueAboveTheLimitIsAnErrorAndStartIsOff() {
        show()
        type("600")
        see("Not more than 500 % (limit of the pump).")
        compose.onNodeWithText("Fix the value").assertIsNotEnabled()
    }

    @Test
    fun theLimitOfTheSettingsIsNamed() {
        whenever(fixture.overview.constraintChecker.getMaxBasalPercentAllowed(any()))
            .thenReturn(ConstraintObject(200, fixture.overview.aapsLogger))
        show()
        type("250")
        see("Not more than 200 % (max basal in the settings).")
    }

    @Test
    fun theUnitSwitchKeepsTheValue() {
        show()
        type("120")
        click("U/h")
        // 120 % of 0.85 U/h, in the field
        compose.onNode(hasSetTextAction()).assertTextContains("1.02")
        start("Start 120 % for 1 h").assertIsEnabled()
        // A rate in U/h turns into the nearest step of the pump: 1.06 U/h is 124.7 %, so 120 %
        compose.onNode(hasSetTextAction()).performTextReplacement("1.06")
        compose.waitForIdle()
        see("The pump works in steps of 10 %. It will be 120 %.")
    }

    @Test
    fun aValueFarFromTheAdviceIsWarnedAbout() {
        show()
        click("2 h")
        type("250")
        see("Advice is 110 %. You set more.")
        // A warning does not stop the start
        start("Start 250 % for 2 h").assertIsEnabled()
    }

    @Test
    fun raisingWhileLowIsWarnedAbout() {
        fixture.lastRun(curve = (0..24).map { if (it >= 6) 60 else 140 })
        show()
        see("Advice: 0 % for 1 h")
        type("120")
        see("Glucose or the prediction is below 72 mg/dl. Do not raise the basal.")
    }

    @Test
    fun aPredictionInRangeNeedsNoChange() {
        fixture.lastRun(eventual = 108.0, smb = 0.0)
        show()
        see("No change needed")
        // No button to use, the field still works
        compose.onNodeWithText("Use", substring = true).assertDoesNotExist()
        type("100")
        start("Start 100 % for 1 h").assertIsEnabled()
    }

    @Test
    fun anOldRunGivesNoAdvice() {
        fixture.lastRun(minutesAgo = 25)
        show()
        see("No advice")
        see("The last loop run was 25 min ago. The advice needs a run of the last 15 minutes.")
    }

    @Test
    fun noRunGivesNoAdvice() {
        fixture.noRun()
        show()
        see("No loop run or no glucose value.")
    }

    @Test
    fun anAbsolutePumpStartsInRate() {
        fixture.overview.pumpDescription.apply {
            tempBasalStyle = PumpDescription.ABSOLUTE
            maxTempAbsolute = 5.0
        }
        show()
        see("Step of the pump: 0.05 U/h.")
        type("1.12")
        // 1.12 U/h goes to 1.10 U/h = 129 % of 0.85 U/h
        see("The pump works in steps of 0.05 U/h. It will be 1.10 U/h.")
        start("Start 129 % for 1 h").assertIsEnabled()
    }

    @Test
    fun nothingWorksWhenCommandsAreNotAllowed() {
        show(allowed = false)
        compose.onNodeWithText("Pick a value").assertIsNotEnabled()
        compose.onNodeWithText("Use 130 %").assertIsNotEnabled()
    }
}
