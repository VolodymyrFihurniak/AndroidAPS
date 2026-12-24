package app.aaps.ui.compose.carbsDialog

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.aaps.core.interfaces.resources.TextRefIdRegistry
import app.aaps.ui.UiStringIds
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.graphs.BgInfoUiState
import app.aaps.ui.food.FoodItem
import app.aaps.ui.food.MealPart
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.aaps.core.interfaces.R as InterfacesR
import app.aaps.core.ui.R as CoreUiR
import app.aaps.ui.R as UiR

/** Robolectric composable test for [CarbsDialogContent]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class CarbsDialogContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    private var back = false
    private var hypo: Boolean? = null
    private var eatingSoon: Boolean? = null
    private var offset: Double? = null
    private var duration: Double? = null
    private var confirmed = false
    private var mealCleared = false

    @Before
    fun setUp() {
        // The app registers this at start. Without it every UiStrings text shows its key name.
        TextRefIdRegistry.register("ui") { name -> UiStringIds.idOf(name) }
    }

    @Test
    fun rendersAndFiresNavigateBack() {
        setCarbsDialog()
        compose.onNodeWithContentDescription(ctx.getString(CoreUiR.string.close)).assertIsDisplayed().performClick()
        assertThat(back).isTrue()
    }

    @Test
    fun theTempTargetIsOneChoice() {
        setCarbsDialog()
        compose.onNodeWithText(ctx.getString(CoreUiR.string.eatingsoon)).performScrollTo().performClick()
        assertThat(eatingSoon).isTrue()
    }

    @Test
    fun aTickedTempTargetIsSelectedAndNoneClearsIt() {
        setCarbsDialog(CarbsDialogUiState(hypoTtChecked = true))
        compose.onNodeWithText(ctx.getString(CoreUiR.string.hypo)).performScrollTo().assertIsSelected()
        compose.onNodeWithText(ctx.getString(UiR.string.carbs_tt_none)).performScrollTo().performClick()
        assertThat(hypo).isFalse()
    }

    @Test
    fun aRoleWithoutTempTargetsIsNotOfferedOne() {
        setCarbsDialog(CarbsDialogUiState(canSetTempTarget = false))
        compose.onNodeWithText(ctx.getString(CoreUiR.string.hypo)).assertDoesNotExist()
        compose.onNodeWithText(ctx.getString(UiR.string.carbs_tt_none)).assertDoesNotExist()
    }

    /** A hypo target ticked by the app must be seen without scrolling, so it comes first. */
    @Test
    fun aHypoTargetTickedByTheAppComesBeforeTheCarbs() {
        setCarbsDialog(CarbsDialogUiState(hypoTtChecked = true, autoHypo = true, maxCarbs = 100))
        val chip = compose.onNodeWithText(ctx.getString(CoreUiR.string.hypo)).fetchSemanticsNode().boundsInRoot
        val carbs = compose.onNodeWithContentDescription(carbsPlus()).fetchSemanticsNode().boundsInRoot
        assertThat(chip.bottom).isLessThan(carbs.top)
    }

    @Test
    fun theTimeChipsSetTheOffset() {
        setCarbsDialog()
        compose.onNodeWithText(later(15)).performScrollTo().performClick()
        assertThat(offset).isEqualTo(15.0)
    }

    /** The alarm is turned on by a later time, so it must be on the screen then. */
    @Test
    fun aLaterTimeShowsTheAlarm() {
        setCarbsDialog(CarbsDialogUiState(carbs = 10, timeOffsetMinutes = 15, alarmChecked = true))
        compose.onNodeWithText(later(15)).performScrollTo().assertIsSelected()
        compose.onNodeWithText(ctx.getString(CoreUiR.string.wizard_set_alarm)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun nowShowsNoAlarm() {
        setCarbsDialog(CarbsDialogUiState(carbs = 10))
        compose.onNodeWithText(ctx.getString(CoreUiR.string.carb_time_now)).performScrollTo().assertIsSelected()
        compose.onNodeWithText(ctx.getString(CoreUiR.string.wizard_set_alarm)).assertDoesNotExist()
    }

    @Test
    fun carbsThatAreRemovedCannotBeLater() {
        setCarbsDialog(CarbsDialogUiState(carbs = -5, cobLimit = 10))
        compose.onNodeWithText(later(15)).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun theDurationIsAChoiceOfHours() {
        setCarbsDialog()
        compose.onNodeWithText(hours(2)).performScrollTo().performClick()
        assertThat(duration).isEqualTo(2.0)
    }

    @Test
    fun moreOpensALongerDuration() {
        setCarbsDialog()
        compose.onNodeWithContentDescription(durationPlus()).assertDoesNotExist()
        compose.onNodeWithText(ctx.getString(UiR.string.carbs_duration_more)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(durationPlus()).performScrollTo().performClick()
        assertThat(duration).isEqualTo(1.0)
    }

    @Test
    fun theButtonNamesTheAmount() {
        setCarbsDialog(CarbsDialogUiState(carbs = 24, maxCarbs = 100))
        compose.onNodeWithText(ctx.getString(UiR.string.button_record, ctx.getString(InterfacesR.string.format_carbs, 24))).performClick()
        assertThat(confirmed).isTrue()
    }

    @Test
    fun theMealCanBeCleared() {
        val bread = FoodItem("Bread", carbsPer100 = 50.0, proteinPer100 = null, fatPer100 = null, defaultGrams = 40.0, source = FoodItem.Source.COMMON)
        setCarbsDialog(CarbsDialogUiState(carbs = 20, maxCarbs = 100, mealParts = listOf(MealPart(bread, 40.0))))
        compose.onNodeWithText(ctx.getString(UiR.string.carbs_meal_clear)).performScrollTo().performClick()
        assertThat(mealCleared).isTrue()
    }

    private fun later(minutes: Int): String =
        ctx.getString(CoreUiR.string.value_with_plus_sign, ctx.getString(CoreUiR.string.format_mins, minutes))

    private fun hours(count: Int): String =
        ctx.getString(CoreUiR.string.value_with_unit, count.toString(), ctx.getString(InterfacesR.string.shorthour))

    private fun carbsPlus(): String = ctx.getString(
        CoreUiR.string.a11y_plus_button_description,
        ctx.getString(InterfacesR.string.carbs),
        ctx.getString(CoreUiR.string.value_with_unit, "1", ctx.getString(CoreUiR.string.shortgramm))
    )

    private fun durationPlus(): String = ctx.getString(
        CoreUiR.string.a11y_plus_button_description,
        ctx.getString(CoreUiR.string.duration_label),
        hours(1)
    )

    private fun setCarbsDialog(uiState: CarbsDialogUiState = CarbsDialogUiState()) {
        compose.setContent {
            MaterialTheme {
                CarbsDialogContent(
                    uiState = uiState,
                    bgInfo = BgInfoUiState(bgInfo = null, timeAgoText = ""),
                    iob = IobUiState(),
                    cob = CobUiState(),
                    dateString = "2024-01-01",
                    timeString = "12:00",
                    onHypoChange = { hypo = it },
                    onEatingSoonChange = { eatingSoon = it },
                    onActivityChange = {},
                    onCarbsChange = {},
                    onAddCarbs = {},
                    onTimeOffsetChange = { offset = it },
                    onAlarmChange = {},
                    onDurationChange = { duration = it },
                    onBolusReminderChange = {},
                    onNotesChange = {},
                    onDateClick = {},
                    onTimeClick = {},
                    onSettingsClick = null,
                    onNavigateBack = { back = true },
                    onConfirmClick = { confirmed = true },
                    onClearMeal = { mealCleared = true }
                )
            }
        }
    }
}
