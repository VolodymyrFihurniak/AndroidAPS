package app.aaps.ui.compose.overview.board

import app.aaps.core.data.model.RM
import app.aaps.core.interfaces.aps.Predictions
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.overview.graph.BgInfoData
import app.aaps.core.interfaces.overview.graph.BgRange
import app.aaps.ui.compose.overview.chips.BasalCardState
import app.aaps.ui.compose.overview.chips.BasalDirection
import app.aaps.ui.compose.overview.chips.BasalStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** autoISF build: every state of the glucose board: in range, high, low, old value, lost signal, no data. */
class GlucoseBoardStateTest {

    private val now = 1_700_000_000_000L
    private val minute = 60_000L

    private fun bg(range: BgRange, ageMinutes: Long, outdated: Boolean = ageMinutes >= 9) = BgInfoData(
        bgValue = 0.0, bgText = "x", bgRange = range, isOutdated = outdated, timestamp = now - ageMinutes * minute,
        trendArrow = null, trendDescription = "", delta = null, deltaText = null,
        shortAvgDelta = null, shortAvgDeltaText = null, longAvgDelta = null, longAvgDeltaText = null
    )

    /** A curve that rises by 1 mg/dl with every point, so the value tells which point was taken */
    private fun run(start: Int = 100, points: Int = 48, carbs: Int = 0) =
        RT(runningDynamicIsf = false, carbsReq = carbs, predBGs = Predictions(IOB = List(points) { start + it }))

    private fun board(
        range: BgRange = BgRange.IN_RANGE, age: Long = 1, mgdl: Double = 115.0, run: RT? = null, runAge: Long = 1,
        lastCarbsAt: Long = 0L, high: Double = 180.0
    ) = glucoseBoardOf(BoardInput(now, bg(range, age), mgdl, 72.0, high, run, if (run != null) now - runAge * minute else 0L, lastCarbsAt))

    @Test fun kindFollowsTheRangeWhileTheValueIsNew() {
        assertEquals(BoardKind.IN_RANGE, board(BgRange.IN_RANGE).kind)
        assertEquals(BoardKind.HIGH, board(BgRange.HIGH).kind)
        assertEquals(BoardKind.LOW, board(BgRange.LOW).kind)
        assertNotNull(board().valuePlace)
    }

    @Test fun anOldValueLosesTheColourOfItsRange() {
        for (range in BgRange.entries) {
            val state = board(range, age = 10, run = run(carbs = 15))
            assertEquals(BoardKind.STALE, state.kind)
            assertNull(state.valuePlace)
            assertNull(state.forecastMgdl)
            assertEquals(0, state.carbsNeeded)
        }
    }

    @Test fun afterFifteenMinutesTheSignalIsLost() {
        assertEquals(BoardKind.STALE, board(age = 14).kind)
        for (range in BgRange.entries) {
            val state = board(range, age = 15, run = run(carbs = 15))
            assertEquals(BoardKind.LOST, state.kind)
            assertEquals(15, state.ageMinutes)
            assertNull(state.valuePlace)
            assertNull(state.forecastPlace)
            // The last value stays known, for "last 3.2 at 12:55"
            assertNotNull(state.bg)
        }
    }

    @Test fun lostWinsEvenWhenTheFlagOfTheValueWasNotUpdated() =
        assertEquals(BoardKind.LOST, glucoseBoardOf(BoardInput(now, bg(BgRange.LOW, 40, outdated = false), 60.0, 72.0, 180.0)).kind)

    @Test fun noReadingAtAll() {
        assertEquals(BoardKind.NO_DATA, glucoseBoardOf(BoardInput(now, null, null, 72.0, 180.0)).kind)
        assertEquals(BoardKind.NO_DATA, glucoseBoardOf(BoardInput(now, bg(BgRange.LOW, 1).copy(timestamp = 0L), 60.0, 72.0, 180.0)).kind)
    }

    @Test fun aReadingFromTheFutureIsNew() = board(age = -3, mgdl = 100.0).let {
        assertEquals(BoardKind.IN_RANGE, it.kind)
        assertEquals(0, it.ageMinutes)
    }

    @Test fun forecastCountsFromNowNotFromTheRun() {
        assertEquals(106.0, board(run = run(), runAge = 0).forecastMgdl)
        assertEquals(107.0, board(run = run(), runAge = 5).forecastMgdl)
        assertEquals(108.0, board(run = run(), runAge = 10).forecastMgdl)
        // Too old a run, and a curve that ends before
        assertNull(board(run = run(), runAge = 16).forecastMgdl)
        assertNull(board(run = run(points = 5)).forecastMgdl)
    }

    @Test fun forecastSaysWhenItLeavesTheRange() {
        assertEquals(BgRange.LOW, board(run = run(start = 50)).forecastRange)
        assertEquals(BgRange.IN_RANGE, board(run = run(start = 100)).forecastRange)
        assertEquals(BgRange.HIGH, board(run = run(start = 200)).forecastRange)
    }

    @Test fun carbsCurveOnlyWhileCarbsAreOnBoard() {
        val curves = Predictions(IOB = List(20) { 100 }, UAM = List(20) { 120 }, COB = List(20) { 150 })
        assertEquals(150.0, board(run = RT(runningDynamicIsf = false, COB = 10.0, predBGs = curves)).forecastMgdl)
        assertEquals(120.0, board(run = RT(runningDynamicIsf = false, COB = 0.0, predBGs = curves)).forecastMgdl)
    }

    @Test fun carbsAreAdvisedUntilTheyAreEntered() {
        assertEquals(15, board(BgRange.LOW, run = run(carbs = 15), runAge = 3).carbsNeeded)
        assertEquals(0, board(BgRange.LOW, run = run(carbs = 15), runAge = 3, lastCarbsAt = now - minute).carbsNeeded)
        assertEquals(0, board(BgRange.LOW, run = run(carbs = 15), runAge = 20).carbsNeeded)
    }

    @Test fun placesOnTheScaleKeepTheirOrder() {
        for (high in listOf(140.0, 180.0, 400.0)) {
            val state = board(mgdl = 100.0, run = run(start = 110), high = high)
            assertTrue(0f < state.lowPlace)
            assertTrue(state.lowPlace < state.valuePlace!!)
            assertTrue(state.valuePlace < state.forecastPlace!!)
            assertTrue(state.forecastPlace < state.highPlace)
            assertTrue(state.highPlace < 1f)
        }
        assertEquals(1f, board(BgRange.HIGH, mgdl = 500.0).valuePlace)
        assertEquals(0f, board(BgRange.LOW, mgdl = 20.0).valuePlace)
    }

    private fun basal(status: BasalStatus, rate: Double? = 0.5, direction: BasalDirection = BasalDirection.SAME) =
        boardBasalOf(BasalCardState(status, rate, null, direction, 0.5, null, null, 30, 1, null))

    @Test fun basalWords() {
        assertEquals(BoardBasal.PROFILE, basal(BasalStatus.PROFILE))
        assertEquals(BoardBasal.STOPPED, basal(BasalStatus.TBR, 0.0, BasalDirection.LOWER))
        assertEquals(BoardBasal.LOWERED, basal(BasalStatus.TBR, 0.2, BasalDirection.LOWER))
        assertEquals(BoardBasal.RAISED, basal(BasalStatus.TBR, 1.2, BasalDirection.HIGHER))
        assertEquals(BoardBasal.TEMP, basal(BasalStatus.TBR))
        // Never "the pump gives the profile" when that is not known
        assertEquals(BoardBasal.NO_RECENT_DATA, basal(BasalStatus.NO_RECENT_DATA, null))
        assertEquals(BoardBasal.PUMP_DISCONNECTED, basal(BasalStatus.PUMP_DISCONNECTED, 0.0))
        assertEquals(BoardBasal.SUSPENDED_BY_PUMP, basal(BasalStatus.SUSPENDED_BY_PUMP, 0.0))
    }

    @Test fun loopIsNotCalledRunningWithoutGlucose() {
        for (mode in listOf(RM.Mode.CLOSED_LOOP, RM.Mode.OPEN_LOOP, RM.Mode.CLOSED_LOOP_LGS)) {
            assertEquals(BoardLoop.RAN, boardLoopOf(mode, BoardKind.IN_RANGE, runIsOld = false))
            assertEquals(BoardLoop.NO_DATA, boardLoopOf(mode, BoardKind.LOST, runIsOld = false))
            assertEquals(BoardLoop.NO_DATA, boardLoopOf(mode, BoardKind.NO_DATA, runIsOld = false))
            assertEquals(BoardLoop.NO_DATA, boardLoopOf(mode, BoardKind.IN_RANGE, runIsOld = true))
        }
        assertEquals(BoardLoop.MODE_ONLY, boardLoopOf(RM.Mode.DISABLED_LOOP, BoardKind.LOST, runIsOld = true))
        assertEquals(BoardLoop.MODE_ONLY, boardLoopOf(null, BoardKind.LOST, runIsOld = true))
    }
}
