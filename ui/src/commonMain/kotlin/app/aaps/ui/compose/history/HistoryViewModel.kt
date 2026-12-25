package app.aaps.ui.compose.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.time.SystemTimeZone
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.concurrent.aapsIoDispatcher
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.stats.TddCalculator
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.MidnightTime
import app.aaps.core.interfaces.workflow.CalculationWorkflow
import app.aaps.ui.compose.overview.graphs.GraphViewModel
import app.aaps.ui.compose.stats.AgpStatsData
import app.aaps.ui.compose.stats.calculateAgpStatsData
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** autoISF build: the shown day in numbers. */
data class HistoryDaySummary(
    val glucose: AgpStatsData,
    /** Insulin of the day in units, `null` without data. */
    val insulin: Double?,
    /** Hours of the day that have passed: 24, or less for today. */
    val hours: Int
)

// Registers itself: @ViewModelKey infers the key from the class. No graph entry, and deliberately
// unscoped so each screen gets its own.
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
@ViewModelKey
@Inject
class HistoryViewModel(
    private val historyScope: HistoryScope,
    private val calculationWorkflow: CalculationWorkflow,
    private val dateUtil: DateUtil,
    private val graphViewModelFactory: GraphViewModel.Factory,
    private val persistenceLayer: PersistenceLayer,
    private val tddCalculator: TddCalculator
) : ViewModel() {

    val progress: StateFlow<Int> = historyScope.signals.progress

    private val _uiState = MutableStateFlow(buildState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    // autoISF build: the shown day in numbers
    private val _summary = MutableStateFlow<HistoryDaySummary?>(null)
    val summary: StateFlow<HistoryDaySummary?> = _summary.asStateFlow()
    private var summaryJob: Job? = null

    init {
        // Always start at "today" on (re-)entry. The HistoryScope is app-scoped @SingleIn(AppScope::class)
        // so its time fields persist across VM lifetimes; reinitialising here avoids stale
        // windows flashing while the first calculation is in flight.
        setTime(dateUtil.now())
        runCalculation("init")
    }

    /** Creates the per-scope graph VM. Called by [HistoryScreen] via `viewModel(factory = …)`. */
    fun createGraphViewModel(): GraphViewModel =
        graphViewModelFactory.create(historyScope.cache, fullWindow = true)

    // One calendar day from the window's midnight, not WINDOW_MS from `fromTime`. `fromTime` carries
    // the nudge below, so stepping from it added the nudge again on every tap and the window drifted
    // 100 s later each day. And a day with a clock change is 23 or 25 hours long, so a fixed 24 hours
    // from its midnight lands in the wrong day.
    fun previousWindow() {
        setTime(MidnightTime.daysBack(windowMidnight(), 1, SystemTimeZone.current()))
        runCalculation("previousWindow")
    }

    fun nextWindow() {
        setTime(MidnightTime.daysBack(windowMidnight(), -1, SystemTimeZone.current()))
        runCalculation("nextWindow")
    }

    fun jumpToNow() {
        setTime(dateUtil.now())
        runCalculation("jumpToNow")
    }

    fun setDate(millis: Long) {
        setTime(dateUtil.mergeUtcDateToTimestamp(historyScope.overviewData.fromTime, millis))
        runCalculation("setDate")
    }

    fun onPause() {
        viewModelScope.launch { calculationWorkflow.stopCalculation(CalculationWorkflow.HISTORY_CALCULATION, "onPause") }
    }

    fun selectedDateMillis(): Long =
        dateUtil.getTimestampWithCurrentTimeOfDay(historyScope.overviewData.fromTime)

    override fun onCleared() {
        viewModelScope.launch { calculationWorkflow.stopCalculation(CalculationWorkflow.HISTORY_CALCULATION, "onCleared") }
        historyScope.onDestroy()
        super.onCleared()
    }

    // Round to start-of-day so windows snap to midnight.
    private fun setTime(start: Long) {
        adjustTimeRange(MidnightTime.before(start, SystemTimeZone.current()))
    }

    /** The midnight the current window starts at, without the nudge. */
    private fun windowMidnight(): Long = MidnightTime.before(historyScope.overviewData.fromTime, SystemTimeZone.current())

    // The nudge here comes from the legacy GraphView era where exact boundary
    // timestamps produced off-by-one rounding at axis labels. Compose/Vico doesn't need it,
    // but workers still expect this window to match what they were given, so we keep it
    // until the calculation pipeline itself gets cleaned up.
    private fun adjustTimeRange(start: Long) {
        historyScope.overviewData.fromTime = start + WINDOW_NUDGE_MS
        historyScope.overviewData.toTime = historyScope.overviewData.fromTime + WINDOW_MS
        historyScope.overviewData.endTime = historyScope.overviewData.toTime
        _uiState.value = buildState()
        loadSummary()
    }

    /** autoISF build: count the shown day again. A day that was left before it was counted is dropped. */
    private fun loadSummary() {
        summaryJob?.cancel()
        _summary.value = null
        val from = windowMidnight()
        val to = minOf(MidnightTime.daysBack(from, -1, SystemTimeZone.current()), dateUtil.now())
        summaryJob = viewModelScope.launch {
            _summary.value = withContext(aapsIoDispatcher) { daySummary(from, to) }
        }
    }

    private suspend fun daySummary(from: Long, to: Long): HistoryDaySummary {
        val readings = orNull { persistenceLayer.getBgReadingsDataFromTimeToTime(from, to, true) }.orEmpty()
        val insulin = orNull { tddCalculator.calculateInterval(from, to, allowMissingData = true) }
        return HistoryDaySummary(
            glucose = calculateAgpStatsData(
                readings = readings,
                lowMgdl = Constants.STATS_RANGE_LOW_MMOL * Constants.MMOLL_TO_MGDL,
                highMgdl = Constants.STATS_RANGE_HIGH_MMOL * Constants.MMOLL_TO_MGDL
            ),
            insulin = insulin?.totalAmount,
            hours = ((to - from).coerceAtLeast(0) / T.hours(1).msecs().toDouble()).roundToInt()
        )
    }

    /** A number that cannot be counted is shown as missing, the screen stays. */
    private suspend fun <T> orNull(block: suspend () -> T): T? =
        try {
            block()
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            null
        }

    // Launches rather than suspends: the five callers are UI callbacks, and the calculation is
    // fire-and-forget from their point of view.
    private fun runCalculation(from: String) = viewModelScope.launch {
        // Clear the old window before recalculating. The worker fills the cache one series at a time
        // and BG comes last, so without this the graph shows the new date over the previous day's
        // blood glucose for the several seconds the calculation takes - insulin and BG history that
        // never belonged to the day on the label. The progress bar already tells the user to wait.
        historyScope.cache.reset()
        calculationWorkflow.runCalculation(
            job = CalculationWorkflow.HISTORY_CALCULATION,
            iobCobCalculator = historyScope.iobCobCalculator,
            overviewData = historyScope.overviewData,
            cache = historyScope.cache,
            signals = historyScope.signals,
            reason = from,
            end = historyScope.overviewData.toTime,
            bgDataReload = true,
            triggeredByNewBG = false
        )
    }

    private fun buildState(): HistoryUiState {
        val fromTime = historyScope.overviewData.fromTime
        val toTime = historyScope.overviewData.toTime
        val text = if (fromTime == 0L) "" else dateUtil.dateString(fromTime)
        return HistoryUiState(
            dateText = text,
            isAtNow = toTime >= dateUtil.now()
        )
    }

    companion object {

        private val WINDOW_MS = T.hours(Constants.GRAPH_TIME_RANGE_HOURS.toLong()).msecs()

        /** How far after midnight a window starts. See `adjustTimeRange`. Internal for the tests. */
        internal const val WINDOW_NUDGE_MS = 100_000L
    }
}
