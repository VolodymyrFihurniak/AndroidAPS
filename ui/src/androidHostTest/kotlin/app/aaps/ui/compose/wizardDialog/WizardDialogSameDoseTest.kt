package app.aaps.ui.compose.wizardDialog

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.pump.defs.PumpDescription
import app.aaps.core.interfaces.automation.Automation
import app.aaps.core.data.iob.CobInfo
import app.aaps.core.interfaces.aps.IobTotal
import app.aaps.core.interfaces.aps.AutosensDataStore
import app.aaps.core.interfaces.configuration.Config as AapsConfig
import app.aaps.core.interfaces.constraints.Constraint
import app.aaps.core.interfaces.constraints.ConstraintsChecker
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.data.iob.InMemoryGlucoseValue
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.profile.EffectiveProfile
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.profile.ProfileRepository
import app.aaps.core.interfaces.profile.ProfileStore
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.insulin.ConcentrationHelper
import app.aaps.core.interfaces.queue.CommandQueue
import app.aaps.core.interfaces.resources.TextRefIdRegistry
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.EventAutosensCalculationFinished
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.BooleanNonKey
import app.aaps.core.keys.IntKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.objects.runningMode.RunningModeGuard
import app.aaps.core.objects.wizard.BolusWizard
import app.aaps.core.data.model.BolusWizardData
import app.aaps.core.interfaces.bolus.WizardExecutor
import app.aaps.ui.UiStringIds
import app.aaps.ui.food.FoodItem
import app.aaps.ui.food.MealRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.mockingDetails
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.aaps.core.ui.R as CoreUiR
import app.aaps.ui.R as UiR

/**
 * autoISF build: the calculator got a new screen, its arithmetic did not change. This test does the same things on the
 * screen as a user and checks what the calculation is asked for. It passed on the old screen and must pass on the new
 * one: the same entry asks for the same dose.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class WizardDialogSameDoseTest {

    @get:Rule
    val compose = createComposeRule()

    private val wizards = mutableListOf<BolusWizard>()
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        TextRefIdRegistry.register("ui") { name -> UiStringIds.idOf(name) }
    }

    @Test
    fun theSameEntryAsksTheCalculationForTheSameDose() {
        val viewModel = viewModel()
        compose.setContent {
            MaterialTheme {
                WizardDialogScreen(viewModel = viewModel, wizardSettingsDef = mock(), onNavigateBack = {})
            }
        }
        compose.waitForIdle()

        click(ctx.getString(CoreUiR.string.value_with_plus_sign, "5"))
        click(ctx.getString(CoreUiR.string.value_with_plus_sign, "5"))
        clickDescription(ctx.getString(CoreUiR.string.wizard_include_trend))
        clickDescription(ctx.getString(CoreUiR.string.wizard_include_cob))
        openFoldIfThere()
        clickDescription(step(CoreUiR.string.wizard_correction, increase = true, step = "0.10", unit = "U"))
        clickDescription(step(CoreUiR.string.wizard_use_percentage, increase = false, step = "5", unit = "%"))
        compose.waitForIdle()

        val args = mockingDetails(wizards.last()).invocations.single { it.method.name == "doCalc" }.arguments
        // carbs, cob, bg, correction, percentage, useBg, useCob, useIob, useBasalIob, useSuperBolus, useTt, useTrend, useAlarm, notes, carbTime
        assertThat(args.toList().subList(3, 18)).containsExactly(
            10, 12.0, 110.0, 0.1, 95, true, true, true, true, false, true, true, false, "", 0
        ).inOrder()
    }

    /** autoISF build: "From meal" only types the carbs of the food. The calculation then runs as for typed carbs. */
    @Test
    fun theCarbsOfAFoodAreAddedLikeTypedCarbs() {
        val viewModel = viewModel()
        compose.waitForIdle()
        val bread = FoodItem("Bread", carbsPer100 = 40.0, proteinPer100 = 8.0, fatPer100 = 3.0, defaultGrams = 40.0, source = FoodItem.Source.COMMON)

        compose.runOnIdle { viewModel.addFoodCarbs(bread, 40.0) }
        compose.waitForIdle()

        assertThat(viewModel.uiState.value.carbs).isEqualTo(16)
    }

    private fun click(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun clickDescription(description: String) {
        compose.onNodeWithContentDescription(description).performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** The new screen folds the correction and the percentage. The old one did not. */
    private fun openFoldIfThere() {
        val title = ctx.getString(UiR.string.wizard_more)
        if (compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()) click(title)
    }

    private fun step(labelId: Int, increase: Boolean, step: String, unit: String): String =
        ctx.getString(
            if (increase) CoreUiR.string.a11y_plus_button_description else CoreUiR.string.a11y_min_button_description,
            ctx.getString(labelId),
            ctx.getString(CoreUiR.string.value_with_unit, step, unit)
        )

    private fun viewModel(): WizardDialogViewModel {
        val profileStore = mock<ProfileStore> { on { getProfileList() } doReturn ArrayList() }
        val profileRepository = mock<ProfileRepository> { on { profile } doReturn MutableStateFlow(profileStore) }
        val profileFunction = mock<ProfileFunction>()
        profileFunction.stub {
            on { getUnits() } doReturn GlucoseUnit.MGDL
            on { getProfile() } doReturn mock<EffectiveProfile>()
            on { getProfileName() } doReturn "Test"
        }
        val maxCarbs = mock<Constraint<Int>> { on { value() } doReturn 100 }
        val maxBolus = mock<Constraint<Double>> { on { value() } doReturn 10.0 }
        val constraintChecker = mock<ConstraintsChecker>()
        constraintChecker.stub {
            on { getMaxCarbsAllowed() } doReturn maxCarbs
            on { getMaxBolusAllowed() } doReturn maxBolus
            on { applyCarbsConstraints(any()) }.thenAnswer { it.arguments[0] }
        }
        val activePlugin = mock<ActivePlugin>(defaultAnswer = org.mockito.Mockito.RETURNS_DEEP_STUBS)
        whenever(activePlugin.activePump.pumpDescription).thenReturn(PumpDescription().apply { bolusStep = 0.1 })
        val ads = mock<AutosensDataStore> { on { actualBg() } doReturn InMemoryGlucoseValue(timestamp = NOW, value = 110.0) }
        val iobCobCalculator = mock<IobCobCalculator> { on { this.ads } doReturn ads }
        iobCobCalculator.stub {
            on { calculateIobFromBolus() } doReturn IobTotal(NOW)
            on { calculateIobFromTempBasalsIncludingConvertedExtended() } doReturn IobTotal(NOW)
            on { getCobInfo(any()) } doReturn CobInfo(NOW, 12.0, 0.0)
        }
        val preferences = mock<Preferences>()
        whenever(preferences.get(BooleanNonKey.WizardIncludeTrend)).thenReturn(false)
        whenever(preferences.get(BooleanNonKey.WizardIncludeCob)).thenReturn(false)
        whenever(preferences.get(BooleanKey.OverviewShowNotesInDialogs)).thenReturn(false)
        whenever(preferences.get(BooleanKey.OverviewUseBolusAdvisor)).thenReturn(false)
        whenever(preferences.get(IntKey.OverviewBolusPercentage)).thenReturn(100)
        whenever(preferences.get(IntKey.OverviewCarbsButtonIncrement1)).thenReturn(5)
        whenever(preferences.get(IntKey.OverviewCarbsButtonIncrement2)).thenReturn(10)
        whenever(preferences.get(IntKey.OverviewCarbsButtonIncrement3)).thenReturn(20)
        val rh = mock<TextResolver>(defaultAnswer = { if (it.method.returnType == String::class.java) "Active" else RETURNS_DEFAULTS.answer(it) })
        val dateUtil = mock<DateUtil> { on { now() } doReturn NOW }
        val rxBus = mock<RxBus> { on { toFlow(EventAutosensCalculationFinished::class) } doReturn MutableSharedFlow() }
        val commandQueue = mock<CommandQueue> { on { smbBeingDelivered } doReturn MutableStateFlow(false) }
        val config = mock<AapsConfig> { on { AAPSCLIENT } doReturn true }
        val runningModeGuard = mock<RunningModeGuard>()
        val bolusWizardProvider = {
            mock<BolusWizard>(defaultAnswer = { invocation ->
                if (invocation.method.name == "doCalc") invocation.mock else RETURNS_DEFAULTS.answer(invocation)
            }).also { wizard ->
                whenever(wizard.data).thenReturn(mock<BolusWizardData>())
                wizards += wizard
            }
        }
        return WizardDialogViewModel(
            SavedStateHandle(), bolusWizardProvider, constraintChecker, profileFunction, mock<ProfileUtil>(),
            profileRepository, activePlugin, mock<ConcentrationHelper>(), iobCobCalculator, mock<PersistenceLayer>(),
            preferences, config, rh, dateUtil, mock<DecimalFormatter>(), mock<AAPSLogger>(), runningModeGuard,
            mock<Automation>(), mock<WizardExecutor>(), rxBus, CoroutineScope(Dispatchers.Unconfined), commandQueue,
            mock<MealRepository>()
        )
    }

    private companion object {

        const val NOW = 1_700_000_000_000L
    }
}
