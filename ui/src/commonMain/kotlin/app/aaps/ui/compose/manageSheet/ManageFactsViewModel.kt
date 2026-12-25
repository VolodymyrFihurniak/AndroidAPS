package app.aaps.ui.compose.manageSheet

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.aaps.core.interfaces.automation.Automation
import app.aaps.core.interfaces.concurrent.aapsIoDispatcher
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.scenes.ActiveSceneSync
import app.aaps.core.interfaces.scenes.SceneStore
import app.aaps.core.interfaces.tempTargets.toTTPresets
import app.aaps.core.keys.StringNonKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.objects.wizard.QuickWizard
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** autoISF build: what each row of the Manage page says about the state behind it. Null or empty: nothing is known yet. */
@Immutable
data class ManageFacts(
    val insulin: String? = null,
    val targetPresets: Int? = null,
    val quickBoluses: List<String>? = null,
    val scenes: Int? = null,
    val activeScene: String? = null,
    val automationEnabled: Int? = null,
    val automationTotal: Int = 0,
    val foods: Int? = null
)

/** autoISF build: reads [ManageFacts] each time the Manage page is opened. */
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
@ViewModelKey
@Stable
@Inject
class ManageFactsViewModel(
    private val preferences: Preferences,
    private val profileFunction: ProfileFunction,
    private val quickWizard: QuickWizard,
    private val sceneStore: SceneStore,
    private val activeSceneSync: ActiveSceneSync,
    private val automation: Automation,
    private val persistenceLayer: PersistenceLayer
) : ViewModel() {

    private val _facts = MutableStateFlow(ManageFacts())
    val facts: StateFlow<ManageFacts> = _facts.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            val events = automation.events.value
            _facts.value = ManageFacts(
                insulin = profileFunction.getProfile()?.iCfg?.insulinLabel,
                targetPresets = preferences.get(StringNonKey.TempTargetPresets).toTTPresets().size,
                quickBoluses = quickWizard.list().map { it.buttonText() },
                scenes = sceneStore.getScenes().size,
                activeScene = activeSceneSync.getActiveState()?.scene?.name,
                automationEnabled = events.count { it.isEnabled },
                automationTotal = events.size,
                foods = withContext(aapsIoDispatcher) { persistenceLayer.getFoods().count { it.isValid } }
            )
        }
    }
}
