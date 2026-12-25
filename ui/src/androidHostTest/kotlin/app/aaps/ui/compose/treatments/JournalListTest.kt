package app.aaps.ui.compose.treatments

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.aaps.core.data.model.BS
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.model.PS
import app.aaps.core.data.model.TB
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TT
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.utils.Translator
import app.aaps.shared.tests.generatedTextResolver
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.brokenWords
import app.aaps.ui.compose.testing.setAapsContent
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The "all" list of the journal: one row per record, grouped by day, with the day totals */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h900dp")
class JournalListTest {

    @get:Rule
    val compose = createComposeRule()

    private val screen = AapsScreenFixture()
    private val translator: Translator = mock()
    private val rh: TextResolver = generatedTextResolver()

    private val today = T.days(100).msecs()
    private val yesterday = today - T.days(1).msecs()
    private val insulin = ICfg("insulin", insulinEndTime = T.hours(5).msecs(), insulinPeakTime = T.mins(75).msecs())

    private val opened = mutableListOf<JournalFilter>()

    init {
        whenever(screen.dateUtil.now()).thenReturn(today)
        whenever(screen.dateUtil.timeString(any())).thenReturn("15:20")
        whenever(screen.dateUtil.dateStringRelative(any(), any())).thenAnswer {
            if (it.getArgument<Long>(0) >= today) "Today" else "Yesterday"
        }
        whenever(translator.translate(TT.Reason.EATING_SOON)).thenReturn("Eating soon")
        whenever(translator.translate(TE.Type.NOTE)).thenReturn("Note")
    }

    private fun show(vararg entries: JournalEntry) {
        compose.setAapsContent(screen) { JournalList(entries.toList(), rh, translator) { opened += it } }
    }

    @Test
    fun eachDayHasItsOwnHeaderAndTotals() {
        show(
            JournalEntry.Bolus(BS(timestamp = today, amount = 1.5, type = BS.Type.NORMAL, iCfg = insulin), source = null),
            JournalEntry.Carbs(CA(timestamp = today, duration = 0L, amount = 20.0)),
            JournalEntry.Carbs(CA(timestamp = yesterday, duration = 0L, amount = 45.0))
        )

        compose.onNodeWithText("Today").assertIsDisplayed()
        compose.onNodeWithText("Boluses 1.50 U, carbs 20 g").assertIsDisplayed()
        compose.onNodeWithText("Yesterday").assertIsDisplayed()
        // The day has no bolus, so only the carbs are summed, and the zero is still said
        compose.onNodeWithText("Boluses 0.00 U, carbs 45 g").assertIsDisplayed()
    }

    @Test
    fun eachKindOfRecordSaysWhatItWas() {
        val profile: PS = mock()
        whenever(profile.timestamp).thenReturn(today)
        whenever(profile.profileName).thenReturn("Night")
        whenever(profile.percentage).thenReturn(90)
        whenever(profile.duration).thenReturn(T.hours(2).msecs())

        show(
            JournalEntry.Bolus(BS(timestamp = today, amount = 1.5, type = BS.Type.NORMAL, iCfg = insulin), source = null),
            JournalEntry.Basal(TB(timestamp = today, rate = 0.0, duration = T.mins(30).msecs(), type = TB.Type.NORMAL, isAbsolute = false), source = null),
            JournalEntry.Target(TT(timestamp = today, reason = TT.Reason.EATING_SOON, highTarget = 81.0, lowTarget = 81.0, duration = T.mins(45).msecs())),
            JournalEntry.ProfileChange(profile),
            JournalEntry.Event(TE(timestamp = today, type = TE.Type.NOTE, glucoseUnit = GlucoseUnit.MGDL, note = "long walk"))
        )

        compose.onNodeWithText("Bolus", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("1.50 U", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Temp basal", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("0%", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("30 min", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Temporary target", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("81", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Eating soon, 45 min", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Profile switch", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Night (90%), 120 min", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Note", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("long walk", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "uk-rUA-w320dp-h900dp", fontScale = 1.6f)
    fun noWordIsBrokenOnANarrowPhoneWithBigText() {
        show(
            JournalEntry.Bolus(BS(id = 1, timestamp = today, amount = 0.2, type = BS.Type.SMB, iCfg = insulin), source = TreatmentSource.Algorithm),
            JournalEntry.Bolus(BS(id = 2, timestamp = today, amount = 12.0, type = BS.Type.PRIMING, iCfg = insulin), source = TreatmentSource.Automation)
        )

        assertThat(compose.brokenWords()).isEmpty()
    }

    @Test
    fun tappingARecordOpensItsList() {
        show(JournalEntry.Carbs(CA(timestamp = today, duration = 0L, amount = 20.0)))

        compose.onNodeWithText("20 g", useUnmergedTree = true).performClick()

        assertThat(opened).containsExactly(JournalFilter.CARBS)
    }
}
