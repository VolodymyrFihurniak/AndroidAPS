package app.aaps.ui.compose.manageSheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.keys.interfaces.ClientRole
import app.aaps.core.keys.interfaces.ElementVisibility
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.ListHeading
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.consumeOverscroll
import app.aaps.core.ui.compose.masterEditingEnabled
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings

/**
 * autoISF build: the "Manage" page, the only menu of the app: what belongs to the therapy, the devices and the app
 * itself. Before, a bottom sheet had the first part and a side menu had the rest.
 *
 * What gives insulin or writes a record is not here but in the "Add" sheet of the + button.
 *
 * A list and not 17 tiles: under each name stands what is in force now, so the page behind it often need not be opened.
 */
@Composable
internal fun ManageContent(
    state: ManageUiState,
    profileName: String,
    versionName: String,
    /** False where the app may not close itself. */
    showExit: Boolean,
    onNavigate: (NavigationRequest) -> Unit,
    modifier: Modifier = Modifier,
    /** The glucose source, when it has a screen of its own. */
    bgSourcePlugin: PluginBase? = null,
    facts: ManageFacts = ManageFacts(),
    /** How much insulin is in the pump and how long the sensor lasts, null when not known */
    pumpText: String? = null,
    sensorText: String? = null,
    /** The objectives and how many of them are done. Null where there are none (a client). */
    objectivesPlugin: PluginBase? = null,
    objectivesText: String? = null,
    contentPadding: PaddingValues = PaddingValues()
) {
    // True on a master / reachable client; false on a client whose master is unreachable or has control disabled.
    // Drives the banner AND the disabled state of the editors that write through the master.
    val editingEnabled = masterEditingEnabled()

    fun GridSectionScope.entry(elementType: ElementType, state: String? = null) = add(elementType) { row ->
        ListRow(
            title = stringResourceOrNull(elementType.label()).orEmpty(),
            text = state,
            icon = elementType.icon(),
            enabled = editingEnabled || elementType.visibility != ElementVisibility.MASTER_OR_PAIRED_CLIENT,
            onClick = { onNavigate(NavigationRequest.Element(elementType)) },
            modifier = row
        )
    }

    fun GridSectionScope.entry(plugin: PluginBase, title: TextRef, state: String?) = add { row ->
        ListRow(
            title = stringResource(title),
            text = state,
            icon = plugin.pluginDescription.icon ?: Icons.Default.Extension,
            onClick = { onNavigate(NavigationRequest.Plugin(plugin::class.simpleName.orEmpty())) },
            modifier = row
        )
    }

    // Read here: the entries below are only described, not drawn
    val scenes = facts.activeScene?.let { stringResource(UiStrings.manage_scene_active, it) }
        ?: facts.scenes?.let { if (it == 0) stringResource(UiStrings.manage_none) else stringResource(UiStrings.manage_scenes, it) }
    val automation = facts.automationEnabled?.let {
        if (facts.automationTotal == 0) stringResource(UiStrings.manage_none) else stringResource(UiStrings.manage_automation, it, facts.automationTotal)
    }
    val quick = facts.quickBoluses?.let { if (it.isEmpty()) stringResource(UiStrings.manage_none) else it.joinToString(", ") }
    val targets = facts.targetPresets?.let { stringResource(UiStrings.manage_targets, it) }
    val foods = facts.foods?.let { if (it == 0) stringResource(UiStrings.manage_none) else stringResource(UiStrings.manage_foods, it) }

    Column(
        modifier = modifier
            .fillMaxSize()
            // Outside the scroll: the header has no background, and the cards moved under its texts
            .padding(contentPadding)
            .consumeOverscroll()
            .verticalScroll(rememberScrollState())
            .padding(bottom = AapsSpacing.xxLarge)
    ) {
        // Explains offline vs. control-disabled; renders nothing when editing is enabled.
        MasterOfflineBanner(editingEnabled = editingEnabled)
        // A paired read-only client gets almost nothing here; say why. Not an error, so not the offline banner.
        // (The role first: it is Admin in previews, so LocalConfig, which previews do not provide, is never read there.)
        if (LocalClientRole.current == ClientRole.ReadOnly && editingEnabled && state.showMutatingActions && LocalConfig.current.AAPSCLIENT)
            ReadOnlyRoleBanner()

        ListSection(UiStrings.manage_therapy) {
            // Profiles are the exception: an unpaired client still needs to SEE them (it receives them
            // from Nightscout and calculates with them), so the entry stays and the screen opens
            // read-only there. Every other editor here can only write, so it is hidden instead.
            entry(ElementType.PROFILE_MANAGEMENT, profileName.ifEmpty { null })
            if (state.showMutatingActions) {
                entry(ElementType.INSULIN_MANAGEMENT, facts.insulin)
                if (state.showTempTarget) entry(ElementType.TEMP_TARGET_MANAGEMENT, targets)
                entry(ElementType.QUICK_WIZARD_MANAGEMENT, quick)
                entry(ElementType.AUTOMATION_MANAGEMENT, automation)
                entry(ElementType.SCENE_MANAGEMENT, scenes)
                entry(ElementType.FOOD_MANAGEMENT, foods)
            }
            entry(ElementType.PROFILE_HELPER)
            entry(ElementType.HISTORY_BROWSER)
        }

        ListSection(UiStrings.manage_devices) {
            if (state.showPump) entry(ElementType.PUMP, listOfNotNull(state.pumpPlugin.name, pumpText).joinToString(", "))
            if (bgSourcePlugin != null) entry(bgSourcePlugin, CoreUiStrings.configbuilder_bgsource, listOfNotNull(bgSourcePlugin.name, sensorText).joinToString(", "))
            // Rides the signed Client-Control channel like the therapy editors
            if (state.showMutatingActions) entry(ElementType.SITE_ROTATION)
            if (state.showAuthorizedClients) entry(ElementType.AUTHORIZED_CLIENTS)
            if (state.showPairWithMaster) entry(ElementType.PAIR_WITH_MASTER)
        }

        ListSection(UiStrings.manage_app) {
            entry(ElementType.SETTINGS)
            entry(ElementType.CONFIGURATION)
            if (objectivesPlugin != null) entry(objectivesPlugin, CoreUiStrings.objectives, objectivesText)
            entry(ElementType.MAINTENANCE)
            entry(ElementType.SETUP_WIZARD)
            entry(ElementType.ABOUT, versionName.ifEmpty { null })
            if (showExit) entry(ElementType.EXIT)
        }
    }
}

/** A group of rows on one surface, with its name. Nothing at all when this phone's role may use none of them. */
@Composable
private fun ListSection(title: TextRef, content: GridSectionScope.() -> Unit) {
    val items = GridSectionScope(LocalClientRole.current).apply(content).items
    if (items.isEmpty()) return
    ListHeading(stringResource(title))
    ListGroup { items.forEach { item -> item(Modifier) } }
}
