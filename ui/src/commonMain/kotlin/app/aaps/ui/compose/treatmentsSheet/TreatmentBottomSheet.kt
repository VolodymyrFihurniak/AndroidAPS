package app.aaps.ui.compose.treatmentsSheet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.pump.actions.CustomAction
import app.aaps.core.keys.interfaces.ClientRole
import app.aaps.core.keys.interfaces.ElementVisibility
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.TonalIcon
import app.aaps.core.ui.compose.consumeOverscroll
import app.aaps.core.ui.compose.icons.IcAutomation
import app.aaps.core.ui.compose.icons.IcBolus
import app.aaps.core.ui.compose.icons.IcCancelExtendedBolus
import app.aaps.core.ui.compose.icons.IcCarbs
import app.aaps.core.ui.compose.icons.IcTbrCancel
import app.aaps.core.ui.compose.masterEditingEnabled
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.navigation.description
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.preference.PreferenceSheetContent
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.GlucoseStrip
import app.aaps.ui.compose.main.QuickWizardItem
import app.aaps.ui.compose.manageSheet.ActionCard
import app.aaps.ui.compose.manageSheet.DISABLED_ALPHA
import app.aaps.ui.compose.manageSheet.GridSection
import app.aaps.ui.compose.manageSheet.GridSectionScope
import app.aaps.ui.compose.manageSheet.ManageUiState
import app.aaps.ui.compose.manageSheet.ReadOnlyRoleBanner
import app.aaps.ui.compose.manageSheet.SectionHeader
import app.aaps.ui.compose.quickLaunch.QuickLaunchAction
import app.aaps.ui.compose.quickLaunch.ResolvedQuickLaunchItem
import app.aaps.ui.compose.quickLaunch.resolveItemColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreatmentBottomSheet(
    onDismiss: () -> Unit,
    // Visibility flags
    showCgm: Boolean,
    showCalibration: Boolean,
    showTreatment: Boolean,
    showInsulin: Boolean,
    showCarbs: Boolean,
    showCalculator: Boolean,
    isDexcomSource: Boolean,
    showSettingsIcon: Boolean,
    // QuickWizard
    quickWizardItems: List<QuickWizardItem>,
    // Callbacks
    onNavigate: (NavigationRequest) -> Unit,
    // For settings screen
    treatmentButtonsDef: PreferenceSubScreenDef? = null,
    // autoISF build: the redesign: the pump actions, the care records and the shortcuts are in this sheet too
    manage: ManageUiState? = null,
    isSimpleMode: Boolean = false,
    shortcuts: List<ResolvedQuickLaunchItem> = emptyList(),
    onShortcutClick: (QuickLaunchAction) -> Unit = {},
    onCancelTempBasalClick: () -> Unit = {},
    onCancelExtendedBolusClick: () -> Unit = {},
    onCustomActionClick: (CustomAction) -> Unit = {},
    /** autoISF build: opens the scenes and the automations started by hand. Null when there are none. */
    onScenesClick: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showSettings by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        if (showSettings && treatmentButtonsDef != null) {
            TreatmentSettingsContent(
                settingsDef = treatmentButtonsDef,
                onBack = { showSettings = false }
            )
        } else {
            TreatmentSelectionContent(
                onDismiss = onDismiss,
                onNavigate = onNavigate,
                quickWizardItems = quickWizardItems,
                showCgm = showCgm,
                showCalibration = showCalibration,
                showTreatment = showTreatment,
                showInsulin = showInsulin,
                showCarbs = showCarbs,
                showCalculator = showCalculator,
                isDexcomSource = isDexcomSource,
                showSettingsIcon = showSettingsIcon,
                onSettingsClick = { showSettings = true },
                manage = manage,
                isSimpleMode = isSimpleMode,
                shortcuts = shortcuts,
                onShortcutClick = onShortcutClick,
                onCancelTempBasalClick = onCancelTempBasalClick,
                onCancelExtendedBolusClick = onCancelExtendedBolusClick,
                onCustomActionClick = onCustomActionClick,
                onScenesClick = onScenesClick
            )
        }
    }
}

/**
 * autoISF build: the "Add" sheet of the + button. From the top: the shortcuts and quick wizards of the user, the doses
 * and the temp target as large cards, the actions of the pump, and the care records.
 *
 * @see TreatmentBottomSheetPreview
 */
@Composable
internal fun TreatmentSelectionContent(
    onDismiss: () -> Unit,
    onNavigate: (NavigationRequest) -> Unit,
    quickWizardItems: List<QuickWizardItem>,
    showCgm: Boolean,
    showCalibration: Boolean,
    showTreatment: Boolean,
    showInsulin: Boolean,
    showCarbs: Boolean,
    showCalculator: Boolean,
    isDexcomSource: Boolean,
    showSettingsIcon: Boolean,
    onSettingsClick: () -> Unit,
    manage: ManageUiState? = null,
    isSimpleMode: Boolean = false,
    shortcuts: List<ResolvedQuickLaunchItem> = emptyList(),
    onShortcutClick: (QuickLaunchAction) -> Unit = {},
    onCancelTempBasalClick: () -> Unit = {},
    onCancelExtendedBolusClick: () -> Unit = {},
    onCustomActionClick: (CustomAction) -> Unit = {},
    /** autoISF build: opens the scenes and the automations started by hand. Null when there are none. */
    onScenesClick: (() -> Unit)? = null
) {
    Column {
        // autoISF build: the glucose stays in sight
        GlucoseStrip()
        Column(
            modifier = Modifier
                .consumeOverscroll()
                .verticalScroll(rememberScrollState())
                .padding(bottom = AapsSpacing.xxLarge)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AapsSpacing.xxLarge, vertical = AapsSpacing.medium),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(CoreUiStrings.add),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                if (showSettingsIcon) {
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(CoreUiStrings.settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(AapsSpacing.chipIconSize)
                        )
                    }
                }
            }

            // True on a master / reachable client; false when the client's master is unreachable or has control disabled.
            // Drives the banner + disables the relayed treatment buttons (Insulin/Carbs/Wizard/Treatment/QuickWizard);
            // local CGM / Calibration stay enabled.
            val editingEnabled = masterEditingEnabled()
            // Explains offline vs. control-disabled; renders nothing when editing is enabled.
            MasterOfflineBanner(editingEnabled = editingEnabled)
            // A paired read-only client gets almost nothing here; say why. Not an error, so not the offline banner.
            if (LocalClientRole.current == ClientRole.ReadOnly && editingEnabled && manage?.showMutatingActions == true && LocalConfig.current.AAPSCLIENT)
                ReadOnlyRoleBanner()

            // False on a client that is not paired: it has shortcuts and local actions only
            val mayDose = manage?.showMutatingActions != false
            ShortcutRow(
                shortcuts = shortcuts.filterNot { it.action.elementType == ElementType.QUICK_LAUNCH_CONFIG },
                onClick = { onDismiss(); onShortcutClick(it) },
                onChange = { onDismiss(); onNavigate(NavigationRequest.Element(ElementType.QUICK_LAUNCH_CONFIG)) }
            )

            // QuickWizard entries (left out, with their divider, for a role below meal assistant)
            val quickWizardShown = if (mayDose && LocalClientRole.current.allows(ElementType.QUICK_WIZARD.role)) quickWizardItems else emptyList()
            quickWizardShown.forEach { item ->
                val itemEnabled = item.isEnabled && editingEnabled
                val itemIcon = when (item.mode) {
                    1    -> IcBolus    // INSULIN
                    2    -> IcCarbs    // CARBS
                    else -> ElementType.QUICK_WIZARD.icon() // WIZARD
                }
                val itemColor = when (item.mode) {
                    1    -> ElementType.INSULIN.color()
                    2    -> ElementType.CARBS.color()
                    else -> ElementType.QUICK_WIZARD.color()
                }
                val supportingText = if (itemEnabled) item.detail
                else item.disabledReason?.let { reason ->
                    if (item.detail != null) "${item.detail} — $reason" else reason
                } ?: item.detail
                ListItem(
                    headlineContent = {
                        Text(
                            text = item.buttonText,
                            color = if (itemEnabled) itemColor
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
                        )
                    },
                    supportingContent = supportingText?.let {
                        {
                            Text(
                                text = it,
                                color = if (itemEnabled) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_ALPHA)
                            )
                        }
                    },
                    leadingContent = {
                        TonalIcon(
                            icon = itemIcon,
                            color = if (itemEnabled) itemColor
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA),
                            enabled = itemEnabled
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = if (itemEnabled) Modifier.clickable {
                        onDismiss()
                        onNavigate(NavigationRequest.QuickWizard(item.guid))
                    } else Modifier
                )
            }

            fun open(elementType: ElementType): () -> Unit = { onDismiss(); onNavigate(NavigationRequest.Element(elementType)) }

            // A relayed action is off while the master cannot be reached
            fun usable(elementType: ElementType) = editingEnabled || elementType.visibility != ElementVisibility.MASTER_OR_PAIRED_CLIENT

            val mutating = manage?.showMutatingActions == true
            GridSection(modifier = Modifier.padding(horizontal = AapsSpacing.large, vertical = AapsSpacing.medium)) {
                fun big(elementType: ElementType, text: @Composable () -> String, sub: @Composable () -> String?) =
                    add(elementType) { modifier ->
                        ActionCard(
                            text = text(), sub = sub(), icon = elementType.icon(), color = elementType.color(), big = true,
                            enabled = usable(elementType), onClick = open(elementType), modifier = modifier
                        )
                    }
                if (mayDose && showInsulin) big(ElementType.INSULIN, { stringResource(UiStrings.bolus_card) }, { stringResource(UiStrings.add_bolus_sub) })
                if (mayDose && showCarbs) big(ElementType.CARBS, { stringResource(InterfacesStrings.carbs) }, { stringResource(UiStrings.add_carbs_sub) })
                if (mayDose && showCalculator) big(ElementType.BOLUS_WIZARD, { stringResource(UiStrings.add_calculator) }, { stringResource(UiStrings.add_calculator_sub) })
                if (mutating && manage?.showTempTarget == true)
                    big(ElementType.TEMP_TARGET_MANAGEMENT, { stringResource(UiStrings.add_temp_target) }, { stringResource(UiStrings.add_temp_target_sub) })
                if (onScenesClick != null) add(ElementType.SCENE) { modifier ->
                    ActionCard(
                        text = stringResource(CoreUiStrings.scenes), sub = stringResource(UiStrings.add_scenes_sub), icon = IcAutomation, color = ElementType.SCENE.color(), big = true,
                        onClick = { onDismiss(); onScenesClick() }, modifier = modifier
                    )
                }
                if (mayDose && showTreatment) big(ElementType.TREATMENT, { stringResourceOrNull(ElementType.TREATMENT.label()).orEmpty() }, { stringResourceOrNull(ElementType.TREATMENT.description()) })
            }

            fun GridSectionScope.small(elementType: ElementType, text: TextRef? = elementType.label()) = add(elementType) { modifier ->
                ActionCard(
                    text = stringResourceOrNull(text).orEmpty(), icon = elementType.icon(), color = elementType.color(),
                    enabled = usable(elementType), onClick = open(elementType), modifier = modifier
                )
            }

            val customActions = manage?.customActions.orEmpty()
            GridSection(
                modifier = Modifier.padding(horizontal = AapsSpacing.large),
                header = { SectionHeader(stringResource(CoreUiStrings.pump)) }
            ) {
                if (manage != null && mutating && !isSimpleMode) {
                    if (manage.showCancelTempBasal) add(ElementType.TEMP_BASAL) { modifier ->
                        ActionCard(
                            text = manage.cancelTempBasalText, icon = IcTbrCancel, color = ElementType.TEMP_BASAL.color(),
                            enabled = editingEnabled, onClick = { onDismiss(); onCancelTempBasalClick() }, modifier = modifier
                        )
                    } else if (manage.showTempBasal) small(ElementType.TEMP_BASAL)
                    if (manage.showCancelExtendedBolus) add(ElementType.EXTENDED_BOLUS) { modifier ->
                        ActionCard(
                            text = manage.cancelExtendedBolusText, icon = IcCancelExtendedBolus, color = ElementType.EXTENDED_BOLUS.color(),
                            enabled = editingEnabled, onClick = { onDismiss(); onCancelExtendedBolusClick() }, modifier = modifier
                        )
                    } else if (manage.showExtendedBolus) small(ElementType.EXTENDED_BOLUS)
                }
                customActions.forEach { action ->
                    add { modifier ->
                        ActionCard(
                            text = stringResource(action.name), icon = action.icon, color = ElementType.PUMP.color(),
                            onClick = { onDismiss(); onCustomActionClick(action) }, modifier = modifier
                        )
                    }
                }
            }

            GridSection(
                modifier = Modifier.padding(horizontal = AapsSpacing.large),
                header = { SectionHeader(stringResource(UiStrings.add_care)) }
            ) {
                if (mutating) {
                    small(ElementType.SENSOR_INSERT)
                    if (manage?.showFill == true) small(ElementType.FILL, UiStrings.add_fill) // its own label has a slash, too long for a card
                    if (manage?.showBatteryChange == true) small(ElementType.BATTERY_CHANGE)
                }
                if (showCgm) small(if (isDexcomSource) ElementType.CGM_DEX else ElementType.CGM_XDRIP)
                if (showCalibration) small(ElementType.CALIBRATION)
                if (mutating && !isSimpleMode) {
                    small(ElementType.BG_CHECK)
                    small(ElementType.EXERCISE)
                    small(ElementType.NOTE)
                    small(ElementType.QUESTION)
                    small(ElementType.ANNOUNCEMENT)
                }
            }
        }
    }
}

/** The shortcuts of the user as round buttons, and the link to change them. */
@Composable
private fun ShortcutRow(
    shortcuts: List<ResolvedQuickLaunchItem>,
    onClick: (QuickLaunchAction) -> Unit,
    onChange: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(end = AapsSpacing.large)) {
        Box(modifier = Modifier.weight(1f)) { SectionHeader(stringResource(UiStrings.add_shortcuts)) }
        TextButton(onClick = onChange) { Text(stringResource(CoreUiStrings.change)) }
    }
    if (shortcuts.isEmpty()) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = AapsSpacing.large)
    ) {
        for (item in shortcuts) ShortcutButton(item, onClick)
    }
}

/** One shortcut. A long press says what it does, for example the carbs of a quick wizard or the target of a preset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShortcutButton(item: ResolvedQuickLaunchItem, onClick: (QuickLaunchAction) -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip {
                Column {
                    Text(item.label, style = MaterialTheme.typography.labelMedium)
                    item.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        state = rememberTooltipState()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.small),
            modifier = Modifier
                // Wider with a big font, so a short name stays whole
                .widthIn(min = SHORTCUT_WIDTH, max = SHORTCUT_MAX_WIDTH)
                .clickable(enabled = item.enabled, role = Role.Button) { onClick(item.action) }
                .alpha(if (item.enabled) 1f else DISABLED_ALPHA)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(SHORTCUT_CIRCLE)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            ) {
                Icon(imageVector = item.icon, contentDescription = null, tint = resolveItemColor(item), modifier = Modifier.size(AapsSpacing.xxLarge))
            }
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private val SHORTCUT_WIDTH = 72.dp
private val SHORTCUT_MAX_WIDTH = 112.dp
private val SHORTCUT_CIRCLE = 48.dp

@Composable
internal fun TreatmentSettingsContent(
    settingsDef: PreferenceSubScreenDef,
    onBack: () -> Unit
) {
    // It scrolls itself, so the back button goes in its header rather than a scrolling column around it.
    PreferenceSheetContent(
        settingsDef = settingsDef,
        modifier = Modifier.padding(bottom = 24.dp),
        header = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 24.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(CoreUiStrings.back)
                    )
                }
            }
        }
    )
}
