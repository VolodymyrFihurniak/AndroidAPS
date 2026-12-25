package app.aaps.ui.compose.testing

import app.aaps.core.data.iob.InMemoryGlucoseValue
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TB
import app.aaps.core.data.pump.defs.PumpDescription
import app.aaps.core.interfaces.aps.APSResult
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.aps.Predictions
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.profile.EffectiveProfile
import app.aaps.core.interfaces.profile.ProfileRepository
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.objects.constraints.ConstraintObject
import app.aaps.shared.tests.generatedTextResolver
import app.aaps.ui.UiStringsValues
import app.aaps.ui.compose.overview.sheets.TileSheetSource
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * autoISF build: a real [TileSheetSource] over made up data, so a sheet can be tested and drawn from what the app
 * really works out (and not from numbers typed into a test).
 *
 * The day: 28 Nov 2026, 20:40 UTC. The profile basal is 0.80 U/h until 12:00, 0.85 until 22:00 and 0.90 after.
 * The loop has set a temp basal every 10 minutes since 14:30, the last one (30 minutes) 10 minutes ago. The last run
 * of the algorithm, 3 minutes old, finds glucose 150 mg/dl going to 137 against the target 108 (see [lastRun]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TileSheetSourceFixture(val screen: AapsScreenFixture = AapsScreenFixture()) {

    val overview = OverviewViewModelFixture(screen)
    val profile: EffectiveProfile = mock()

    /** The temp basal that runs now, null when none runs */
    var running: TB? = null
    private val stored = mutableListOf<TB>()

    private val minute = 60_000L
    val now = NOW
    val midnight = now - now % DAY

    init {
        whenever(screen.dateUtil.now()).thenReturn(now)
        whenever(screen.dateUtil.beginOfDay(any())).thenAnswer { (it.arguments[0] as Long).let { t -> t - t % DAY } }
        whenever(screen.dateUtil.timeString(any<Long>())).thenAnswer {
            val minutes = ((it.arguments[0] as Long) % DAY / minute).toInt()
            "%02d:%02d".format(minutes / 60, minutes % 60)
        }
        whenever(profile.getBasal(any<Long>())).thenAnswer {
            val hour = ((it.arguments[0] as Long) % DAY / (60 * minute)).toInt()
            when {
                hour < 12 -> 0.80
                hour < 22 -> 0.85
                else      -> 0.90
            }
        }
        whenever(profile.getBasal()).thenReturn(0.85)
        runBlocking {
            whenever(overview.profileFunction.getProfile()).thenReturn(profile)
            whenever(overview.loop.runningMode()).thenReturn(RM.Mode.CLOSED_LOOP)
            whenever(overview.persistenceLayer.getRunningModeActiveAtOrNull(any())).thenReturn(null)
            whenever(overview.persistenceLayer.getTemporaryBasalsStartingFromTime(any(), any())).thenAnswer { stored.toList() }
            whenever(overview.processedTbrEbData.getTempBasalIncludingConvertedExtended(any())).thenAnswer { running }
        }
        overview.pumpDescription.apply {
            isTempBasalCapable = true
            tempBasalStyle = PumpDescription.PERCENT
            maxTempPercent = 500
            tempPercentStep = 10
            maxTempAbsolute = 10.0
            tempAbsoluteStep = 0.05
        }
        // The units of the tests are mg/dl, so a conversion changes nothing
        whenever(screen.profileUtil.convertToMgdl(any(), any())).thenAnswer { it.arguments[0] as Double }
        whenever(screen.profileUtil.fromMgdlToStringWithUnits(any())).thenAnswer { "${(it.arguments[0] as Double).roundToInt()} mg/dl" }
        whenever(screen.preferences.get(UnitDoubleKey.OverviewLowMark)).thenReturn(LOW_MGDL)
        whenever(screen.dateUtil.minAgo(any(), any())).thenAnswer { "${(now - (it.arguments[1] as Long)) / minute} min ago" }
        runBlocking {
            whenever(overview.constraintChecker.getMaxIOBAllowed()).thenReturn(ConstraintObject(MAX_IOB, overview.aapsLogger))
        }
        whenever(overview.constraintChecker.getMaxBasalPercentAllowed(any())).thenReturn(ConstraintObject(MAX_PERCENT, overview.aapsLogger))
        whenever(overview.constraintChecker.getMaxBasalAllowed(any())).thenReturn(ConstraintObject(MAX_RATE, overview.aapsLogger))
        pumpAnswered(minutesAgo = 2)
        loopDay()
        lastRun()
    }

    /**
     * The last run of the algorithm, [minutesAgo] minutes old. BG values are mg/dl. The prediction curve goes from [bg]
     * to [eventual] in 24 steps of 5 minutes, or is [curve] when given. With the defaults the loop still needs about
     * 0.28 U after its SMB: 130 % for 2 hours.
     */
    fun lastRun(
        bg: Double? = 150.0,
        eventual: Double = 137.0,
        target: Double = 108.0,
        sensitivity: Double = 50.0,
        smb: Double? = 0.3,
        minutesAgo: Long = 3,
        curve: List<Int>? = null
    ) {
        whenever(overview.iobCobCalculator.ads.actualBg()).thenReturn(bg?.let { InMemoryGlucoseValue(now, it) })
        val start = bg ?: eventual
        val points = curve ?: (0..24).map { (start + (eventual - start) * it / 24).roundToInt() }
        val rt = RT(runningDynamicIsf = false, eventualBG = eventual, targetBG = target, variable_sens = sensitivity, units = smb, IOB = 1.0, predBGs = Predictions(IOB = points))
        val result: APSResult = mock()
        whenever(result.algorithmResult).thenReturn(rt)
        val run = Loop.LastRun().apply {
            request = result
            lastAPSRun = now - minutesAgo * minute
        }
        whenever(overview.loop.lastRun).thenReturn(run)
    }

    /** No run of the loop at all */
    fun noRun() {
        whenever(overview.loop.lastRun).thenReturn(null)
    }

    /** The pump gave data this many minutes ago */
    fun pumpAnswered(minutesAgo: Long) {
        whenever(overview.activePump.lastDataTime).thenReturn(MutableStateFlow(now - minutesAgo * minute))
    }

    /** A percent temp basal that started [startMinutesAgo] minutes ago and lasts [durationMinutes] */
    fun percentTbr(startMinutesAgo: Long, durationMinutes: Long, percent: Int): TB =
        TB(timestamp = now - startMinutesAgo * minute, type = TB.Type.NORMAL, isAbsolute = false, rate = percent.toDouble(), duration = durationMinutes * minute)

    /**
     * The loop of the afternoon: a temp basal every 10 minutes from 14:30 (36 of them, each cut by the next), high after
     * a meal, zero while the SMBs work, then the last one with [runningPercent] and 30 minutes, started 10 minutes ago.
     */
    fun loopDay(runningPercent: Int = 110) {
        stored.clear()
        val percents = listOf(
            100, 100, 100, 100, 100, 100, 100, 100, 100, 100,
            140, 140, 100, 0, 0, 0, 80, 100, 100, 100,
            100, 100, 160, 220, 260, 200, 140, 100, 100, 60,
            0, 0, 0, 100, 120, 100
        )
        var startAgo = 370L
        for (p in percents) {
            stored += percentTbr(startAgo, 10, p)
            startAgo -= 10
        }
        val tbr = percentTbr(startAgo, 30, runningPercent)
        stored += tbr
        running = tbr
    }

    /** No temp basal runs now: the last one ended when the loop's last 10 minutes began */
    fun noTbrNow() {
        loopDay()
        stored.removeAt(stored.lastIndex)
        running = null
    }

    fun source(profileRepository: ProfileRepository = mock()): TileSheetSource = TileSheetSource(
        overview.persistenceLayer, overview.profileFunction, screen.profileUtil, profileRepository, overview.activePlugin, overview.loop,
        overview.iobCobCalculator, overview.processedTbrEbData, screen.preferences, screen.dateUtil,
        generatedTextResolver(overview.rh, "ui" to UiStringsValues::textOf), screen.decimalFormatter, overview.batchExecutor,
        mock(), overview.rxBus, screen.config, mock(), mock(), mock(), mock(), overview.processedDeviceStatusData, overview.constraintChecker,
        mock(), CoroutineScope(UnconfinedTestDispatcher())
    )

    companion object {

        /** 28 Nov 2026, 20:40 UTC */
        const val NOW = 1_795_898_400_000L
        const val DAY = 86_400_000L

        /** 4 mmol/l */
        const val LOW_MGDL = 72.0
        const val MAX_IOB = 7.0
        const val MAX_PERCENT = 500
        const val MAX_RATE = 4.0
    }
}
