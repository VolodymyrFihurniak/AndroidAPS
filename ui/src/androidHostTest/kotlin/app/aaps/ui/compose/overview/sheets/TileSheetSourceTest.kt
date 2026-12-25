package app.aaps.ui.compose.overview.sheets

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.aaps.core.data.model.EPS
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.model.PS
import app.aaps.core.data.model.RM
import app.aaps.core.data.pump.defs.PumpDescription
import app.aaps.core.interfaces.profile.ProfileRepository
import app.aaps.core.keys.IntKey
import app.aaps.core.objects.constraints.ConstraintObject
import app.aaps.ui.compose.testing.TileSheetSourceFixture
import app.aaps.ui.compose.testing.setAapsContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * autoISF build: what the basal sheet works out from stored data, and that an open sheet reads it again. The data is
 * the made up day of [TileSheetSourceFixture].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class TileSheetSourceTest {

    @get:Rule
    val compose = createComposeRule()

    private val fixture = TileSheetSourceFixture()
    private val minute = 60_000L

    private fun basal(): BasalSheetState = runBlocking { fixture.source().basalSheet() }

    @Test
    fun runningTempBasalIsTheRateNow() {
        val s = basal()
        assertEquals("0.94", s.rateText)
        assertTrue(s.percentText, s.percentText.contains("110"))
        assertNotNull(s.runningProgress)
        // 10 of 30 minutes are done
        assertEquals(1f / 3f, s.runningProgress!!, 0.01f)
        assertEquals(0.85, s.profileRate, 0.0001)
    }

    @Test
    fun chartHoldsSixHoursBackAndThreeAhead() {
        val c = basal().chart
        // Every 5 minutes, both ends included
        assertEquals(109, c.profile.size)
        assertEquals(109, c.given.size)
        assertEquals(72, c.nowIndex)
        // Now: the running temp basal, 110 % of 0.85
        assertEquals(0.935, c.given[c.nowIndex]!!, 0.001)
        // The temp basal runs 20 more minutes: points now+5 .. now+15 are given, the one after is not known
        assertNotNull(c.given[c.nowIndex + 3])
        assertNull(c.given[c.nowIndex + 4])
        // The loop gave 0 % from 17:20 to 17:50 (240 to 210 minutes ago)
        for (i in 24 until 30) assertEquals("point $i", 0.0, c.given[i]!!, 0.0001)
        // The profile line is the profile: 0.85 U/h all through the afternoon
        assertEquals(0.85, c.profile[10], 0.0001)
        // The hour marks of the axis
        assertTrue(c.ticks.isNotEmpty())
    }

    @Test
    fun todayIsTheGivenBasalAgainstTheProfile() {
        val s = basal()
        // The profile: 0.80 U/h for 12 h and 0.85 U/h for 8 h 40 min
        assertEquals(0.80 * 12 + 0.85 * (8 + 40 / 60.0), number(s.todayProfileText), 0.02)
        // The loop's temp basals: the sum of (percent - 100) of every 10 minutes, times 0.85 U/h, and the running 110 %
        val above = listOf(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            40, 40, 0, -100, -100, -100, -20, 0, 0, 0,
            0, 0, 60, 120, 160, 100, 40, 0, 0, -40,
            -100, -100, -100, 0, 20, 0
        ).sum() / 100.0 * 0.85 * 10 / 60.0 + 0.10 * 0.85 * 10 / 60.0
        assertEquals(above, number(s.todayDifferenceText), 0.03)
    }

    /** autoISF build: a phone where no profile was activated yet. The sheet must not offer a made up name. */
    @Test
    fun withoutAnActiveProfileNothingIsPicked() {
        val profiles: ProfileRepository = mock()
        whenever(profiles.profiles).thenReturn(MutableStateFlow(emptyList()))
        val s = runBlocking { fixture.source(profiles).profileSheet() }
        assertFalse(s.isActive)
        assertEquals("", s.activeName)
        assertEquals("", s.activeText)
    }

    @Test
    fun noTempBasalRunsTheProfile() {
        fixture.noTbrNow()
        val s = basal()
        assertEquals("0.85", s.rateText)
        assertEquals("", s.percentText)
        assertNull(s.runningProgress)
        assertEquals("", s.warningText)
        // The profile changes at 22:00
        assertTrue(s.nextChangeText, s.nextChangeText.contains("22:00"))
    }

    @Test
    fun aQuietPumpIsNoWarning() {
        // The loop did not call the pump for 20 minutes, which is normal
        fixture.pumpAnswered(minutesAgo = 20)
        assertEquals("", basal().warningText)
    }

    @Test
    fun oldPumpDataIsSaid() {
        fixture.pumpAnswered(minutesAgo = 45)
        val s = basal()
        assertTrue(s.warningText, s.warningText.contains("45"))
    }

    @Test
    fun theUnreachableTimeOfTheSettingsIsKept() {
        whenever(fixture.screen.preferences.get(IntKey.AlertsPumpUnreachableThreshold)).thenReturn(60)
        fixture.pumpAnswered(minutesAgo = 45)
        assertEquals("", basal().warningText)
        fixture.pumpAnswered(minutesAgo = 65)
        assertTrue(basal().warningText.isNotEmpty())
    }

    @Test
    fun aPumpThatNeverAnsweredIsSaid() {
        whenever(fixture.overview.activePump.lastDataTime).thenReturn(MutableStateFlow(0L))
        assertTrue(basal().warningText.isNotEmpty())
    }

    @Test
    fun aSuspendedPumpGivesNothing() {
        fixture.noTbrNow()
        runBlocking {
            whenever(fixture.overview.persistenceLayer.getRunningModeActiveAtOrNull(org.mockito.kotlin.any()))
                .thenReturn(RM(timestamp = fixture.now - 5 * minute, mode = RM.Mode.SUSPENDED_BY_PUMP, duration = 0))
        }
        val s = basal()
        assertEquals(0.0, number(s.rateText), 0.0)
        assertTrue(s.warningText.isNotEmpty())
    }

    @Test
    fun adviceFactsComeFromTheLastRun() {
        val facts = basal().adviceFacts!!
        assertTrue(facts.usable)
        // The prediction goes from 150 to 137 against the target 108. The loop gave 0.30 U, so about 0.28 U are still needed.
        assertEquals(0.28, facts.neededUnits, 0.01)
        assertEquals(0.30, facts.smbUnits, 0.0001)
        assertEquals("137 mg/dl", facts.basisText)
        assertEquals("108 mg/dl", facts.targetText)
        assertEquals("72 mg/dl", facts.lowText)
        assertEquals("3 min ago", facts.ageText)
    }

    @Test
    fun noRunGivesNoAdvice() {
        fixture.noRun()
        val facts = basal().adviceFacts!!
        assertEquals(false, facts.usable)
        assertEquals("", facts.ageText)
    }

    @Test
    fun anOldRunGivesNoAdvice() {
        fixture.lastRun(minutesAgo = 25)
        val facts = basal().adviceFacts!!
        assertEquals(false, facts.usable)
        assertEquals("25 min ago", facts.ageText)
    }

    @Test
    fun aPumpWithoutTempBasalHasNoAdvice() {
        fixture.overview.pumpDescription.isTempBasalCapable = false
        val s = basal()
        assertNull(s.adviceFacts)
        assertEquals(false, s.canSetTempBasal)
    }

    @Test
    fun theLimitIsTheOneOfThePump() {
        val limits = basal().limits
        assertTrue(limits.isPercentPump)
        assertEquals(10, limits.percentStep)
        assertEquals(500, limits.maxPercent)
        assertTrue(limits.maxIsPump)
    }

    @Test
    fun aLowerMaxBasalOfTheSettingsIsTheLimit() {
        whenever(fixture.overview.constraintChecker.getMaxBasalPercentAllowed(any()))
            .thenReturn(ConstraintObject(200, fixture.overview.aapsLogger))
        val limits = basal().limits
        assertEquals(200, limits.maxPercent)
        assertEquals(false, limits.maxIsPump)
    }

    @Test
    fun aPumpWithRateOnlyIsLimitedAsAPercentOfTheProfile() {
        fixture.overview.pumpDescription.apply {
            tempBasalStyle = PumpDescription.ABSOLUTE
            maxTempAbsolute = 5.0
            tempAbsoluteStep = 0.05
        }
        val limits = basal().limits
        assertEquals(false, limits.isPercentPump)
        assertEquals(0.05, limits.absoluteStep, 0.0001)
        // The settings allow 4.0 U/h, the pump 5.0 U/h. The profile basal is 0.85 U/h: 4.0 / 0.85 = 470 %.
        assertEquals(470, limits.maxPercent)
        assertEquals(false, limits.maxIsPump)
    }

    /** The time left of a temporary switch is the one of the PS in force: the EPS has no duration. */
    @Test
    fun aTemporaryProfileSwitchSaysTheTimeLeft() {
        val repository: ProfileRepository = mock()
        whenever(repository.profiles).thenReturn(MutableStateFlow(emptyList()))
        whenever(fixture.screen.dateUtil.untilString(any(), any(), any())).thenAnswer { "${((it.arguments[0] as Long) - fixture.now) / minute} min" }
        fun switch(durationMinutes: Long) = PS(
            timestamp = fixture.now - 20 * minute, basalBlocks = emptyList(), isfBlocks = emptyList(), icBlocks = emptyList(), targetBlocks = emptyList(),
            glucoseUnit = GlucoseUnit.MMOL, profileName = "Day", timeshift = 0, percentage = 70, duration = durationMinutes * minute, iCfg = ICfg("test", 0, 0)
        )
        // Without an EPS no profile is active, and the sheet has no percentage and no time
        val active = EPS(
            timestamp = fixture.now - 20 * minute, basalBlocks = emptyList(), isfBlocks = emptyList(), icBlocks = emptyList(), targetBlocks = emptyList(),
            glucoseUnit = GlucoseUnit.MMOL, originalProfileName = "Day", originalCustomizedName = "Day", originalTimeshift = 0, originalPercentage = 70,
            iCfg = ICfg("test", 0, 0)
        )
        fun text(running: PS?): String = runBlocking {
            whenever(fixture.overview.persistenceLayer.getEffectiveProfileSwitchActiveAt(any())).thenReturn(active)
            whenever(fixture.overview.profileFunction.getRequestedProfile()).thenReturn(running)
            fixture.source(repository).profileSheet().activeText
        }
        assertTrue(text(switch(90)), text(switch(90)).contains("70 min"))
        assertFalse(text(switch(0)).contains("min"))
        assertFalse(text(null).contains("min"))
    }

    @Test
    fun anOpenSheetReadsItsStateAgain() {
        var reads = 0
        compose.mainClock.autoAdvance = false
        compose.setAapsContent(fixture.screen) {
            LoadingSheet(load = { reads++; "read $reads" }, onDismiss = {}) { text -> Text(text) }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        // The sheet is still sliding in: it exists, it may not be fully on the screen yet
        compose.onNodeWithText("read 1").assertExists()
        compose.mainClock.advanceTimeBy(SHEET_REFRESH_MS + 1_000)
        compose.waitForIdle()
        compose.onNodeWithText("read 2").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(SHEET_REFRESH_MS)
        compose.waitForIdle()
        compose.onNodeWithText("read 3").assertIsDisplayed()
    }

    @Test
    fun aFailedReadKeepsTheLastState() {
        var reads = 0
        compose.mainClock.autoAdvance = false
        compose.setAapsContent(fixture.screen) {
            LoadingSheet(
                load = { reads++; if (reads == 2) error("read failed") else "read $reads" },
                onDismiss = {}
            ) { text -> Text(text) }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(SHEET_REFRESH_MS + 1_000)
        compose.waitForIdle()
        // The second read failed: the first state stays
        compose.onNodeWithText("read 1").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(SHEET_REFRESH_MS)
        compose.waitForIdle()
        compose.onNodeWithText("read 3").assertIsDisplayed()
    }

    /** The number in a text like "-0.70 U" */
    private fun number(text: String): Double = Regex("-?\\d+[.,]\\d+").find(text)!!.value.replace(',', '.').toDouble()
}
