package app.aaps.ui.compose.manageSheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.keys.interfaces.ClientRole
import app.aaps.core.keys.interfaces.ElementVisibility
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.consumeOverscroll
import app.aaps.core.ui.compose.masterEditingEnabled
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.navigation.color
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
    contentPadding: PaddingValues = PaddingValues()
) {
    // True on a master / reachable client; false on a client whose master is unreachable or has control disabled.
    // Drives the banner AND the disabled state of the editors that write through the master.
    val editingEnabled = masterEditingEnabled()

    fun GridSectionScope.entry(elementType: ElementType, value: String? = null) = add(elementType) { card ->
        ActionCard(
            text = stringResourceOrNull(elementType.label()).orEmpty(),
            sub = value,
            icon = elementType.icon(),
            color = elementType.color(),
            enabled = editingEnabled || elementType.visibility != ElementVisibility.MASTER_OR_PAIRED_CLIENT,
            onClick = { onNavigate(NavigationRequest.Element(elementType)) },
            modifier = card
        )
    }

    val gridPadding = Modifier.padding(horizontal = AapsSpacing.large)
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

        GridSection(modifier = gridPadding, header = { SectionHeader(stringResource(UiStrings.manage_therapy)) }) {
            // Profiles are the exception: an unpaired client still needs to SEE them (it receives them
            // from Nightscout and calculates with them), so the entry stays and the screen opens
            // read-only there. Every other editor here can only write, so it is hidden instead.
            entry(ElementType.PROFILE_MANAGEMENT, profileName.ifEmpty { null })
            if (state.showMutatingActions) {
                entry(ElementType.INSULIN_MANAGEMENT)
                if (state.showTempTarget) entry(ElementType.TEMP_TARGET_MANAGEMENT)
                entry(ElementType.QUICK_WIZARD_MANAGEMENT)
                entry(ElementType.AUTOMATION_MANAGEMENT)
                entry(ElementType.SCENE_MANAGEMENT)
                entry(ElementType.FOOD_MANAGEMENT)
            }
            entry(ElementType.PROFILE_HELPER)
            entry(ElementType.HISTORY_BROWSER)
        }

        GridSection(modifier = gridPadding, header = { SectionHeader(stringResource(UiStrings.manage_devices)) }) {
            if (state.showPump) entry(ElementType.PUMP, state.pumpPlugin.name)
            if (bgSourcePlugin != null) add { card ->
                ActionCard(
                    text = stringResource(CoreUiStrings.configbuilder_bgsource),
                    sub = bgSourcePlugin.name,
                    icon = bgSourcePlugin.pluginDescription.icon ?: Icons.Default.Extension,
                    color = MaterialTheme.colorScheme.primary,
                    onClick = { onNavigate(NavigationRequest.Plugin(bgSourcePlugin::class.simpleName.orEmpty())) },
                    modifier = card
                )
            }
            // Rides the signed Client-Control channel like the therapy editors
            if (state.showMutatingActions) entry(ElementType.SITE_ROTATION)
            if (state.showAuthorizedClients) entry(ElementType.AUTHORIZED_CLIENTS)
            if (state.showPairWithMaster) entry(ElementType.PAIR_WITH_MASTER)
        }

        GridSection(modifier = gridPadding, header = { SectionHeader(stringResource(UiStrings.manage_app)) }) {
            entry(ElementType.SETTINGS)
            entry(ElementType.CONFIGURATION)
            entry(ElementType.MAINTENANCE)
            entry(ElementType.SETUP_WIZARD)
            entry(ElementType.ABOUT, versionName.ifEmpty { null })
            if (showExit) entry(ElementType.EXIT)
        }
    }
}
