package app.aaps.ui.compose.treatments.viewmodels

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.aaps.core.data.model.BS
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.EB
import app.aaps.core.data.model.PS
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TB
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TT
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.db.observeChanges
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.EventShowSnackbar
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.objects.extensions.toTemporaryBasal
import app.aaps.ui.compose.treatments.JournalEntry
import app.aaps.ui.compose.treatments.TreatmentSources
import app.aaps.ui.compose.treatments.viewmodels.TreatmentConstants.TREATMENT_HISTORY_DAYS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * autoISF build: every record of the last weeks in one list, newest first. It only reads: a record is removed, and
 * removed records are shown, in the list of its own kind.
 */
@Stable
class JournalViewModel(
    private val persistenceLayer: PersistenceLayer,
    private val profileFunction: ProfileFunction,
    private val activePlugin: ActivePlugin,
    private val dateUtil: DateUtil,
    private val aapsLogger: AAPSLogger,
    private val rxBus: RxBus
) : ViewModel() {

    private val _uiState = MutableStateFlow(JournalUiState())
    val uiState: StateFlow<JournalUiState> = _uiState.asStateFlow()

    private var loading: Job? = null

    init {
        loadData()
        observeChanges()
    }

    fun loadData() {
        loading?.cancel()
        loading = viewModelScope.launch {
            try {
                val entries = readEntries(dateUtil.now() - T.days(TREATMENT_HISTORY_DAYS).msecs())
                _uiState.update { it.copy(entries = entries, isLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                aapsLogger.error(LTag.UI, "Failed to load the journal", e)
                _uiState.update { it.copy(isLoading = false) }
                rxBus.send(EventShowSnackbar(e.message ?: "Unknown error loading the journal", EventShowSnackbar.Type.Error))
            }
        }
    }

    private suspend fun readEntries(since: Long): List<JournalEntry> {
        val sources = try {
            TreatmentSources(persistenceLayer.getUserEntryDataFromTime(since))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Extra information only: when the log cannot be read, the history is shown without it
            aapsLogger.error(LTag.UI, "Failed to read the user entry log", e)
            TreatmentSources(emptyList())
        }
        val pump = activePlugin.activePump
        val extendedBoluses = persistenceLayer.getExtendedBolusesStartingFromTime(since, false)
        // A pump that fakes temp basals with extended boluses: they are listed as temp basals, as in the temp basal list
        val fakedBasals =
            if (pump.isFakingTempsByExtendedBoluses)
                // The converted row has no id of its own, so it keeps the one of the extended bolus, as in the temp basal list
                extendedBoluses.mapNotNull { eb -> profileFunction.getProfile(eb.timestamp)?.let { eb.toTemporaryBasal(it).copy(id = eb.id) } }
            else emptyList()
        val basals = persistenceLayer.getTemporaryBasalsStartingFromTime(since, false) + fakedBasals

        val entries = buildList {
            persistenceLayer.getBolusesFromTime(since, false).forEach { add(JournalEntry.Bolus(it, sources.ofBolus(it))) }
            persistenceLayer.getCarbsFromTime(since, false).forEach { add(JournalEntry.Carbs(it)) }
            basals.forEach { add(JournalEntry.Basal(it, sources.ofTempBasal(it.timestamp))) }
            if (!pump.isFakingTempsByExtendedBoluses) extendedBoluses.forEach { add(JournalEntry.Extended(it)) }
            persistenceLayer.getTemporaryTargetDataFromTime(since, false).forEach { add(JournalEntry.Target(it)) }
            persistenceLayer.getProfileSwitchesFromTime(since, false).forEach { add(JournalEntry.ProfileChange(it)) }
            persistenceLayer.getTherapyEventDataFromTime(since, false).forEach { add(JournalEntry.Event(it)) }
            persistenceLayer.getRunningModesFromTime(since, false).forEach { add(JournalEntry.Mode(it)) }
        }
        return entries.sortedByDescending { it.timestamp }
    }

    @OptIn(FlowPreview::class)
    private fun observeChanges() {
        merge(
            persistenceLayer.observeChanges<BS>().map { },
            persistenceLayer.observeChanges<CA>().map { },
            persistenceLayer.observeChanges<TB>().map { },
            persistenceLayer.observeChanges<EB>().map { },
            persistenceLayer.observeChanges<TT>().map { },
            persistenceLayer.observeChanges<PS>().map { },
            persistenceLayer.observeChanges<TE>().map { },
            persistenceLayer.observeChanges<RM>().map { }
        )
            .debounce(1000L)
            .onEach { loadData() }
            .launchIn(viewModelScope)
    }
}

/** autoISF build: what the list of every record shows */
@Immutable
data class JournalUiState(
    val entries: List<JournalEntry> = emptyList(),
    val isLoading: Boolean = true
)
