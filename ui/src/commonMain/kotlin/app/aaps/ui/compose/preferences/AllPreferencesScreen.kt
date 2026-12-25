package app.aaps.ui.compose.preferences

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.autotune.Autotune
import app.aaps.core.interfaces.configuration.ConfigBuilder
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.IntKey
import app.aaps.core.keys.StringKey
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.ComposeScreenContent
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.LocalPreferences
import app.aaps.core.ui.compose.LocalSnackbarHostState
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.masterEditingEnabled
import app.aaps.core.ui.compose.preference.LocalNavigateToCompose
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.preference.ProvidePreferenceTheme
import app.aaps.core.ui.compose.preference.addPreferenceContent
import app.aaps.core.ui.compose.preference.rememberPreferenceSectionState
import app.aaps.core.ui.compose.preference.verticalScrollIndicators
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.labelRef
import app.aaps.ui.search.BuiltInSearchables
import kotlinx.coroutines.launch

/**
 * Screen for displaying all preferences from all plugins.
 *
 * Plugins are looked up via their interfaces through ActivePlugin, eliminating
 * direct dependencies on specific plugin implementations.
 *
 * @param activePlugin ActivePlugin instance for accessing plugins by interface
 * @param rh TextResolver instance
 * @param builtInSearchables BuiltInSearchables instance (single source of truth for built-in screens)
 * @param configBuilder ConfigBuilder for the synced-selection gate (client APS visibility)
 * @param onBackClick Callback when back button is clicked
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllPreferencesScreen(
    activePlugin: ActivePlugin,
    rh: TextResolver,
    builtInSearchables: BuiltInSearchables,
    configBuilder: ConfigBuilder,
    onBackClick: () -> Unit
) {
    val preferences = LocalPreferences.current
    val config = LocalConfig.current
    // Look up plugins by interface
    val autotunePlugin = activePlugin.getSpecificPluginsListByInterface(Autotune::class).firstOrNull()

    // Helper function to get preference content if plugin is enabled
    fun getPreferenceContentIfEnabled(plugin: PluginBase?, enabledCondition: Boolean = true): PreferenceSubScreenDef? {
        if (plugin == null) return null
        // Check simple mode visibility
        if (preferences.simpleMode && !plugin.pluginDescription.preferencesVisibleInSimpleMode && !config.isDev()) {
            return null
        }
        // Check if plugin is enabled
        if (!enabledCondition || !plugin.isEnabled()) {
            return null
        }
        // Only PreferenceSubScreenDef is supported
        return when (val content = plugin.getPreferenceScreenContent()) {
            is PreferenceSubScreenDef -> content
            else                      -> null
        }
    }

    // autoISF build: the sections stand in three groups, and most say their current value
    val treatment = buildList {
        // Safety plugin (always enabled)
        getPreferenceContentIfEnabled(activePlugin.activeSafety as PluginBase)?.let { add(SettingsSection(it) { safetyValue() }) }

        // LOOP type plugins (enabled only if APS is configured)
        activePlugin.getSpecificPluginsList(PluginType.LOOP).forEach { plugin ->
            getPreferenceContentIfEnabled(plugin, config.APS)?.let { add(SettingsSection(it)) }
        }

        // APS plugin — on a master when APS is configured; also on a client when the APS selection
        // syncs (its settings are Bidirectional-synced, so they are editable from the client)
        val apsAvailable = config.APS || (config.AAPSCLIENT && PluginType.APS in configBuilder.syncedSelectionTypes)
        (activePlugin.activeAPS as? PluginBase)?.let { aps ->
            getPreferenceContentIfEnabled(aps, apsAvailable)?.let { def -> add(SettingsSection(def) { apsValue(def) }) }
        }

        // Sensitivity plugin
        val sensitivity = activePlugin.activeSensitivity as PluginBase
        getPreferenceContentIfEnabled(sensitivity)?.let { add(SettingsSection(it) { sensitivity.name }) }

        // Automation settings (standalone feature, from BuiltInSearchables; master-only — the
        // location-provider setting only has effect where automation executes).
        if (config.APS) add(SettingsSection(builtInSearchables.automation))

        // Autotune plugin (found via interface)
        getPreferenceContentIfEnabled(autotunePlugin)?.let { add(SettingsSection(it)) }
    }

    val devices = buildList {
        // Pump plugin and BG source — master only: on a client they run on the master and can't be
        // changed or configured locally (mirrors the Configuration screen's category gate)
        if (!config.AAPSCLIENT) {
            getPreferenceContentIfEnabled(activePlugin.activePumpInternal as PluginBase)?.let { add(SettingsSection(it)) }
        }
        add(SettingsSection(builtInSearchables.pump))
        if (!config.AAPSCLIENT) {
            getPreferenceContentIfEnabled(activePlugin.activeBgSource as PluginBase)?.let { add(SettingsSection(it)) }
        }

        // SYNC type plugins
        activePlugin.getSpecificPluginsList(PluginType.SYNC).forEach { plugin ->
            getPreferenceContentIfEnabled(plugin)?.let { add(SettingsSection(it)) }
        }

        add(SettingsSection(builtInSearchables.alerts) { alertsValue() })
    }

    val app = listOf(
        SettingsSection(builtInSearchables.general) { generalValue() },
        SettingsSection(builtInSearchables.appearance) { appearanceValue() },
        SettingsSection(builtInSearchables.protection) { protectionValue() },
        SettingsSection(builtInSearchables.maintenance)
    )

    val snackbarHostState = LocalSnackbarHostState.current
    val snackbarScope = rememberCoroutineScope()
    val onShowMessage: (String) -> Unit = { message ->
        snackbarScope.launch { snackbarHostState.showSnackbar(message) }
    }
    var composeScreen: ComposeScreenContent? by remember { mutableStateOf(null) }

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = composeScreen != null,
        onBackCompleted = { composeScreen = null }
    )

    composeScreen?.let { screen ->
        screen.Content(onBack = { composeScreen = null })
        return
    }

    CompositionLocalProvider(
        LocalNavigateToCompose provides { screen -> composeScreen = screen }
    ) {
        ProvidePreferenceTheme {
            Scaffold(
                topBar = {
                    AapsTopAppBar(
                        title = {
                            Text(
                                text = stringResource(CoreUiStrings.settings),
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onBackClick) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(CoreUiStrings.back)
                                )
                            }
                        }
                    )
                }
            ) { paddingValues ->
                val listState = rememberLazyListState()
                val sectionState = rememberPreferenceSectionState()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .verticalScrollIndicators(listState),
                    state = listState
                ) {
                    item { MasterOfflineBanner(editingEnabled = masterEditingEnabled()) }
                    listOf(
                        UiStrings.settings_group_treatment to treatment,
                        UiStrings.settings_group_devices to devices,
                        UiStrings.settings_group_app to app
                    ).forEach { (title, sections) ->
                        item { GroupHeading(title) }
                        sections.forEach { section ->
                            addPreferenceContent(section.content, onShowMessage, sectionState, section.value)
                        }
                    }
                }
            }
        }
    }
}

/** autoISF build: one section of the settings and, when there is one to say, its current value */
private class SettingsSection(
    val content: PreferenceSubScreenDef,
    val value: (@Composable () -> String?)? = null
)

@Composable
private fun GroupHeading(title: TextRef) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)
    )
}

@Composable
private fun safetyValue(): String {
    val preferences = LocalPreferences.current
    return stringResource(
        UiStrings.settings_value_safety,
        stringResource(InterfacesStrings.format_insulin_units, preferences.get(DoubleKey.SafetyMaxBolus)),
        stringResource(InterfacesStrings.format_carbs, preferences.get(IntKey.SafetyMaxCarbs))
    )
}

@Composable
private fun apsValue(def: PreferenceSubScreenDef): String {
    val preferences = LocalPreferences.current
    // AMA has its own key for the most insulin on board
    val maxIob = if (DoubleKey.ApsAmaMaxIob in def.items) DoubleKey.ApsAmaMaxIob else DoubleKey.ApsSmbMaxIob
    return stringResource(
        UiStrings.settings_value_aps,
        stringResource(CoreUiStrings.pump_base_basal_rate, preferences.get(DoubleKey.ApsMaxBasal)),
        stringResource(InterfacesStrings.format_insulin_units, preferences.get(maxIob))
    )
}

@Composable
private fun alertsValue(): String {
    val preferences = LocalPreferences.current
    return if (preferences.get(BooleanKey.AlertPumpUnreachable))
        stringResource(UiStrings.settings_value_pump_alarm, stringResource(CoreUiStrings.format_mins, preferences.get(IntKey.AlertsPumpUnreachableThreshold)))
    else stringResource(UiStrings.settings_value_pump_alarm_off)
}

@Composable
private fun generalValue(): String? {
    val preferences = LocalPreferences.current
    // In the language of the app, the entries of the preference are English only
    val units = stringResource(GlucoseUnit.fromText(preferences.get(StringKey.GeneralUnits)).labelRef)
    return if (preferences.simpleMode) stringResource(UiStrings.settings_value_general_simple, units) else units
}

@Composable
private fun appearanceValue(): String? =
    StringKey.GeneralDarkMode.entries[LocalPreferences.current.get(StringKey.GeneralDarkMode)]?.let { stringResource(it) }

@Composable
private fun protectionValue(): String? =
    IntKey.ProtectionTypeBolus.entries[LocalPreferences.current.get(IntKey.ProtectionTypeBolus)]
        ?.let { stringResource(UiStrings.settings_value_bolus_protection, stringResource(it)) }
