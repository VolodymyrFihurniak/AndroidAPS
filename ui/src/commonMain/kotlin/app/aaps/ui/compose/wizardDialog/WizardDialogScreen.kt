package app.aaps.ui.compose.wizardDialog

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.model.CarbsType
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.ExpandableNumberInputRow
import app.aaps.core.ui.compose.ExpandableRowHeader
import app.aaps.core.ui.compose.QuickAddButtons
import app.aaps.core.ui.compose.TimeOffsetRow
import app.aaps.core.ui.compose.bottomBarSafeArea
import app.aaps.core.ui.compose.clearFocusOnTap
import app.aaps.core.ui.compose.consumeOverscroll
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog
import app.aaps.core.ui.compose.inkChipColors
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.preference.PreferenceSheetContent
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.rememberBringIntoViewOnExpand
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.carbsDialog.FoodPickerSheet
import app.aaps.ui.compose.components.BigNumberRow
import app.aaps.ui.compose.components.Choice
import app.aaps.ui.compose.components.ChoiceChips
import app.aaps.ui.compose.components.DialogBlock
import app.aaps.ui.compose.components.GlucoseStrip
import app.aaps.ui.compose.components.RecordOnlyBanner
import app.aaps.ui.compose.components.SmbBeingDeliveredBanner
import app.aaps.ui.compose.components.labelRef
import kotlin.math.abs
import kotlinx.coroutines.launch

@Composable
fun WizardDialogScreen(
    viewModel: WizardDialogViewModel = metroViewModel(),
    wizardSettingsDef: PreferenceSubScreenDef,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Observe side effects
    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is WizardDialogViewModel.SideEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    // Dialog states (rememberSaveable to survive rotation)
    var showConfirmation by rememberSaveable { mutableStateOf(false) }
    var showNoAction by rememberSaveable { mutableStateOf(false) }
    var showRecordOnly by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // autoISF build: "From meal"
    var showFoodPicker by rememberSaveable { mutableStateOf(false) }

    if (showFoodPicker) {
        FoodPickerSheet(
            repository = viewModel.mealRepository,
            onPick = { food, grams ->
                viewModel.addFoodCarbs(food, grams)
                showFoodPicker = false
            },
            onDismiss = { showFoodPicker = false }
        )
    }

    // Settings bottom sheet
    if (showSettings) {
        WizardSettingsSheet(
            settingsDef = wizardSettingsDef,
            onDismiss = {
                showSettings = false
                viewModel.refreshAfterSettings()
            }
        )
    }

    // --- Confirmation flow ---
    if (showConfirmation) {
        showConfirmation = false
        when {
            !viewModel.hasAction()   -> showNoAction = true
            // Master can't deliver → log the wizard calc locally (record-only). Master-only; a client always delivers.
            uiState.forcedRecordOnly -> showRecordOnly = true
            // Deliver role-transparently: the master recomputes, caps + authors the confirmation and shows it on the
            // single app-level dialog (both roles); the advisor fork is decided from the master's prepared result.
            // The wizard stays open behind the confirmation — it closes only after the user confirms (via the
            // NavigateBack side effect from deliverManualWizard); Cancel keeps it open with inputs intact.
            else                     -> viewModel.deliverManualWizard()
        }
    }

    // No action dialog
    if (showNoAction) {
        ElementConfirmationDialog(
            elementType = ElementType.BOLUS_WIZARD,
            message = stringResource(CoreUiStrings.no_action_selected),
            onConfirm = { showNoAction = false },
            onDismiss = { showNoAction = false }
        )
    }

    // Record-only confirmation (master can't deliver): locally-built lines, persisted on confirm. The delivery path
    // shows the master-authored confirmation on the single app-level dialog instead (see deliverManualWizard).
    if (showRecordOnly) {
        ElementConfirmationDialog(
            elementType = ElementType.BOLUS_WIZARD,
            lines = viewModel.getConfirmationSummary(),
            onConfirm = {
                viewModel.recordOnly()
                onNavigateBack()
            },
            onDismiss = { showRecordOnly = false }
        )
    }

    WizardDialogContent(
        uiState = uiState,
        decimalFormatter = viewModel.decimalFormatter,
        unitsLabel = stringResource(uiState.units.labelRef),
        onBgChange = { viewModel.updateBg(it) },
        onCarbsChange = { viewModel.updateCarbs(it.toInt()) },
        onAddCarbs = viewModel::addCarbs,
        onCarbsTypeChange = viewModel::updateCarbsType,
        onPercentageChange = { viewModel.updatePercentage(it.toInt()) },
        onDirectCorrectionChange = { viewModel.updateDirectCorrection(it) },
        onCarbTimeChange = { viewModel.updateCarbTime(it.toInt()) },
        onNotesChange = viewModel::updateNotes,
        onProfileSelect = viewModel::selectProfile,
        onBgToggle = viewModel::toggleBg,
        onTTToggle = viewModel::toggleTT,
        onTrendToggle = viewModel::toggleTrend,
        onIOBToggle = viewModel::toggleIOB,
        onCOBToggle = viewModel::toggleCOB,
        onAlarmToggle = viewModel::toggleAlarm,
        onCalculationExpandToggle = viewModel::toggleCalculationExpanded,
        onNavigateBack = onNavigateBack,
        onConfirmClick = { showConfirmation = true },
        onSettingsClick = { showSettings = true },
        onFromMeal = { showFoodPicker = true }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WizardDialogContent(
    uiState: WizardDialogUiState,
    decimalFormatter: DecimalFormatter,
    unitsLabel: String,
    onBgChange: (Double) -> Unit,
    onCarbsChange: (Double) -> Unit,
    onAddCarbs: (Int) -> Unit,
    onCarbsTypeChange: (CarbsType) -> Unit,
    onPercentageChange: (Double) -> Unit,
    onDirectCorrectionChange: (Double) -> Unit,
    onCarbTimeChange: (Double) -> Unit,
    onNotesChange: (String) -> Unit,
    onProfileSelect: (Int) -> Unit,
    onBgToggle: (Boolean) -> Unit,
    onTTToggle: (Boolean) -> Unit,
    onTrendToggle: (Boolean) -> Unit,
    onIOBToggle: (Boolean) -> Unit,
    onCOBToggle: (Boolean) -> Unit,
    onAlarmToggle: (Boolean) -> Unit,
    onCalculationExpandToggle: () -> Unit,
    onNavigateBack: () -> Unit,
    onConfirmClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onFromMeal: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val inputScrollAnchor = remember(scrollState) { WizardInputScrollAnchor(scrollState) }
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) inputScrollAnchor.clear()
        }
    }

    Scaffold(
        topBar = {
            Column {
                AapsTopAppBar(
                    title = { Text((stringResourceOrNull(ElementType.BOLUS_WIZARD.label()) ?: "")) },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(CoreUiStrings.close)
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onSettingsClick) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(CoreUiStrings.settings),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
                GlucoseStrip()
                if (uiState.forcedRecordOnly) RecordOnlyBanner()
                if (uiState.waitsForSmb) SmbBeingDeliveredBanner()
            }
        },
        bottomBar = {
            // autoISF build: the button says what it does and how much, for example "Deliver 1.90 U". With nothing to give
            // it says so, and a screen reader gets the verb.
            val confirmDescription = stringResource(CoreUiStrings.confirm)
            val buttonText = wizardButtonText(uiState)
            val okText = stringResource(UiStrings.button_nothing_to_give)
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onConfirmClick()
                },
                enabled = uiState.okVisible && !uiState.waitsForSmb,
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomBarSafeArea()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { if (buttonText == null) contentDescription = confirmDescription }
            ) {
                Icon(
                    imageVector = if (uiState.totalInsulin > 0.0 && !uiState.forcedRecordOnly) ElementType.INSULIN.icon() else Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(buttonText ?: okText, textAlign = TextAlign.Center)
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeOverscroll()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    // verticalScroll has updated its limits, but has not placed the content yet.
                    inputScrollAnchor.restore()
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelative(0, 0)
                    }
                }
                .verticalScroll(scrollState)
                .clearFocusOnTap(focusManager)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // autoISF build: the carbs come first, then what they give
            val itemModifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 16.dp, vertical = 8.dp)

            val bgIsOld = !uiState.hasBgData || uiState.bgAgeMinutes > 9
            var bgExpanded by rememberSaveable { mutableStateOf(false) }
            var moreOpen by rememberSaveable { mutableStateOf(false) }
            // Wait for the real values. The first frames show the default state, which has no BG, so
            // without this check the BG input opened every time and stayed open for a fresh BG too.
            LaunchedEffect(uiState.initialized, bgIsOld) {
                if (uiState.initialized && bgIsOld) {
                    moreOpen = true
                    bgExpanded = true
                }
            }

            CarbsBlock(uiState, onCarbsChange, onAddCarbs, onCarbsTypeChange, onFromMeal)

            // Everything above the folded inputs, so a change of its height keeps the input in place
            Column(
                modifier = Modifier.onSizeChanged { inputScrollAnchor.updateCalculationHeight(it.height) },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val calculationExpandRequester = rememberBringIntoViewOnExpand(uiState.calculationExpanded)
                ResultCard(
                    uiState = uiState,
                    decimalFormatter = decimalFormatter,
                    unitsLabel = unitsLabel,
                    bgIsOld = bgIsOld,
                    onCalculationExpandToggle = onCalculationExpandToggle,
                    modifier = Modifier.bringIntoViewRequester(calculationExpandRequester)
                )
                IncludeBlock(uiState, onBgToggle, onTTToggle, onTrendToggle, onIOBToggle, onCOBToggle)
                MoreHeader(uiState, open = moreOpen, onClick = { moreOpen = !moreOpen })
            }

            // --- The folded inputs in one card (gap-as-divider pattern) ---
            // Scroll to the BG input only when the user opened it. When it opens by itself (old BG),
            // a scroll would move the top of the screen away before the user has read it.
            var bgExpandedByUser by remember { mutableStateOf(false) }
            var percentageExpanded by rememberSaveable { mutableStateOf(false) }

            if (moreOpen) Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Direct Correction: collapsed, so there is no second open field under the carbs
                    // one. They looked alike, and grams typed into this one were bolused as units
                    // (reported on Discord). Nudging still works from the collapsed row; the pencil
                    // opens the field for a value that would take too many steps.
                    ExpandableNumberInputRow(
                        labelRef = CoreUiStrings.wizard_correction,
                        value = uiState.directCorrection,
                        onValueChange = {
                            inputScrollAnchor.capture(WizardInput.CORRECTION)
                            onDirectCorrectionChange(it)
                        },
                        valueRange = -uiState.maxBolus..uiState.maxBolus,
                        step = uiState.bolusStep,
                        unitLabel = CoreUiStrings.insulin_unit_shortname,
                        decimalPlaces = 2,
                        modifier = itemModifier.onSizeChanged {
                            inputScrollAnchor.updateInputHeight(WizardInput.CORRECTION, it.height)
                        }
                    )

                    // Carb Time (compact row with popup dialog)
                    TimeOffsetRow(
                        labelRef = CoreUiStrings.wizard_carb_time,
                        offsetMinutes = uiState.carbTime,
                        onOffsetChange = { onCarbTimeChange(it.toDouble()) },
                        alarmChecked = uiState.alarmChecked,
                        onAlarmChange = onAlarmToggle,
                        modifier = itemModifier
                    )
                    // BG (collapsible, auto-expand when old/missing)
                    val bgExpandRequester = rememberBringIntoViewOnExpand(bgExpandedByUser)
                    ExpandableNumberInputRow(
                        labelRef = CoreUiStrings.wizard_bg_label,
                        value = uiState.bg,
                        onValueChange = onBgChange,
                        valueRange = uiState.bgRange,
                        step = uiState.bgStep,
                        unitLabel = TextRef.Literal(unitsLabel),
                        decimalPlaces = if (uiState.isMgdl) 0 else 1,
                        expanded = bgExpanded,
                        onExpandedChange = {
                            bgExpanded = it
                            if (it) bgExpandedByUser = true
                        },
                        modifier = itemModifier.bringIntoViewRequester(bgExpandRequester),
                        // More than the number: how old the reading is, red and spoken when stale,
                        // and a plain "not available" when there is none.
                        valueContent = {
                            if (uiState.hasBgData) {
                                val bgFormat = if (uiState.isMgdl) NumberFormat.INTEGER else NumberFormat.DECIMAL_1
                                Text(
                                    text = stringResource(CoreUiStrings.value_with_unit, bgFormat.format(uiState.bg), unitsLabel),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val ageText = stringResource(CoreUiStrings.value_in_parentheses, stringResource(CoreUiStrings.format_mins, uiState.bgAgeMinutes))
                                // Old is only the red colour on screen; a screen reader says it.
                                val ageSpoken = if (bgIsOld) stringResource(UiStrings.a11y_bg_age_old, ageText, stringResource(UiStrings.a11y_bg_old_reading)) else ageText
                                Text(
                                    text = ageText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (bgIsOld) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.semantics { contentDescription = ageSpoken }
                                )
                            } else {
                                Text(
                                    text = stringResource(UiStrings.wizard_no_glucose),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    )

                    // Percentage (collapsible)
                    val percentageExpandRequester = rememberBringIntoViewOnExpand(percentageExpanded)
                    ExpandableNumberInputRow(
                        labelRef = CoreUiStrings.wizard_use_percentage,
                        value = uiState.percentage.toDouble(),
                        onValueChange = {
                            inputScrollAnchor.capture(WizardInput.PERCENTAGE)
                            onPercentageChange(it)
                        },
                        valueRange = Constants.WIZARD_PERCENTAGE_RANGE,
                        step = 5.0,
                        unitLabel = TextRef.Literal("%"),
                        decimalPlaces = 0,
                        expanded = percentageExpanded,
                        onExpandedChange = { percentageExpanded = it },
                        modifier = itemModifier
                            .bringIntoViewRequester(percentageExpandRequester)
                            .onSizeChanged {
                                inputScrollAnchor.updateInputHeight(WizardInput.PERCENTAGE, it.height)
                            },
                        // The percent sign sits in its own format resource here, not after the number.
                        valueContent = {
                            Text(
                                text = stringResource(CoreUiStrings.units_format_percent, uiState.percentage),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    )

                    // Profile (hidden in simple mode)
                    if (!uiState.simpleMode) {
                        ProfileRow(
                            profileNames = uiState.profileNames,
                            selectedIndex = uiState.selectedProfileIndex,
                            onSelect = onProfileSelect,
                            modifier = itemModifier
                        )
                    }
                    // Notes
                    if (uiState.showNotes) {
                        TextField(
                            value = uiState.notes,
                            onValueChange = onNotesChange,
                            label = { Text(stringResource(CoreUiStrings.notes_label)) },
                            modifier = itemModifier,
                            singleLine = false,
                            maxLines = 3
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** autoISF build: what the button does, with the amounts. Null when there is nothing to name. */
@Composable
private fun wizardButtonText(uiState: WizardDialogUiState): String? {
    if (!uiState.okVisible) return null
    val insulin = if (uiState.totalInsulin > 0.0) stringResource(InterfacesStrings.format_insulin_units, uiState.totalInsulin) else null
    val carbs = when {
        uiState.eCarbs > 0         -> stringResource(CoreUiStrings.format_carbs_split, uiState.effectiveCarbs, uiState.eCarbs)
        uiState.effectiveCarbs > 0 -> stringResource(InterfacesStrings.format_carbs, uiState.effectiveCarbs)
        else                       -> null
    }
    return when {
        insulin != null && carbs != null ->
            stringResource(if (uiState.forcedRecordOnly) UiStrings.button_record_both else UiStrings.wizard_button_deliver_carbs, insulin, carbs)

        insulin != null                  -> stringResource(if (uiState.forcedRecordOnly) UiStrings.button_record else UiStrings.wizard_button_deliver, insulin)
        carbs != null                    -> stringResource(UiStrings.button_record, carbs)
        else                             -> null
    }
}

/** autoISF build: the carbs as the main number, with the quick amounts, a food and the carbs type */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CarbsBlock(
    uiState: WizardDialogUiState,
    onCarbsChange: (Double) -> Unit,
    onAddCarbs: (Int) -> Unit,
    onCarbsTypeChange: (CarbsType) -> Unit,
    onFromMeal: () -> Unit
) {
    DialogBlock {
        BigNumberRow(
            labelRef = InterfacesStrings.carbs,
            value = uiState.carbs.toDouble(),
            onValueChange = onCarbsChange,
            valueRange = 0.0..uiState.maxCarbs.toDouble(),
            step = 1.0,
            unitLabel = CoreUiStrings.shortgramm
        )
        QuickAddButtons(
            increment1 = uiState.carbsButtonIncrement1,
            increment2 = uiState.carbsButtonIncrement2,
            increment3 = uiState.carbsButtonIncrement3,
            onAddCarbs = onAddCarbs,
            trailing = { OutlinedButton(onClick = onFromMeal) { Text(stringResource(UiStrings.wizard_from_meal)) } }
        )
        // Carbs type: the name of the row with what the types mean, then the types as chips
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(UiStrings.wizard_food_type),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            val tooltipState = rememberTooltipState()
            val scope = rememberCoroutineScope()
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = {
                    PlainTooltip {
                        Column {
                            Text(
                                text = when (uiState.carbsType) {
                                    CarbsType.BREAD -> stringResource(CoreUiStrings.carbs_type_bread)
                                    CarbsType.CAKE  -> stringResource(CoreUiStrings.carbs_type_cake)
                                    CarbsType.PIZZA -> stringResource(CoreUiStrings.carbs_type_pizza)
                                }
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = carbsTypeEffect(uiState.carbsType),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                state = tooltipState
            ) {
                IconButton(onClick = { scope.launch { tooltipState.show() } }) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(CoreUiStrings.carousel_show_card),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        ChoiceChips(
            CarbsType.entries.map { type ->
                Choice(
                    // autoISF build (П5 of the UI review): words, not icons that have to be learned
                    text = stringResource(
                        when (type) {
                            CarbsType.BREAD -> UiStrings.wizard_carbs_type_normal
                            CarbsType.CAKE  -> UiStrings.wizard_carbs_type_some_fat
                            CarbsType.PIZZA -> UiStrings.wizard_carbs_type_fatty
                        }
                    ),
                    selected = uiState.carbsType == type,
                    // Was the enum name ("BREAD"), untranslated and saying nothing about what the choice
                    // does to the carbs.
                    description = carbsTypeEffect(type),
                    onClick = { onCarbsTypeChange(type) }
                )
            }
        )
    }
}

/** autoISF build: the dose and the parts that make it. "All calculation steps" shows the full calculation. */
@Composable
private fun ResultCard(
    uiState: WizardDialogUiState,
    decimalFormatter: DecimalFormatter,
    unitsLabel: String,
    bgIsOld: Boolean,
    onCalculationExpandToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    DialogBlock(modifier = modifier, color = MaterialTheme.colorScheme.primaryContainer) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(CoreUiStrings.wizard_calculation), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (uiState.hasResult) {
                if (uiState.totalInsulin <= 0.0 && uiState.carbsEquivalent > 0) {
                    Text(stringResource(UiStrings.missing_carbs, uiState.carbsEquivalent.toInt()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                } else {
                    Text(stringResource(InterfacesStrings.format_insulin_units, uiState.totalInsulin), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (uiState.hasResult) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (uiState.calculationExpanded) CalculationSteps(uiState, decimalFormatter)
                else ResultParts(uiState, unitsLabel, bgIsOld)
            }
        }
        TextButton(onClick = onCalculationExpandToggle) {
            Text(stringResource(UiStrings.wizard_result_steps))
            Icon(
                imageVector = if (uiState.calculationExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = stringResource(if (uiState.calculationExpanded) CoreUiStrings.collapse else CoreUiStrings.expand)
            )
        }
    }
}

/** autoISF build: the parts of the dose that are in use, each with its sign */
@Composable
private fun ResultParts(uiState: WizardDialogUiState, unitsLabel: String, bgIsOld: Boolean) {
    @Composable
    fun units(value: Double) = stringResource(CoreUiStrings.format_insulin_units_signed, withoutMinusZero(value))

    if (uiState.effectiveCarbs > 0 || uiState.eCarbs > 0) {
        CalcRow(
            label = stringResource(UiStrings.wizard_part, stringResource(InterfacesStrings.carbs), stringResource(InterfacesStrings.format_carbs, uiState.effectiveCarbs)),
            value = units(uiState.insulinFromCarbs)
        )
    }
    if (uiState.eCarbs > 0) {
        CalcRow(label = stringResource(InterfacesStrings.wizard_ecarbs, uiState.eCarbs, uiState.eCarbsDurationHours, uiState.eCarbsDelayMinutes), value = "")
    }
    if (uiState.useBg) {
        val bgLabel = stringResource(CoreUiStrings.wizard_bg_label)
        if (!uiState.hasBgData) {
            CalcRow(label = bgLabel, value = stringResource(UiStrings.wizard_no_glucose), warn = true)
        } else if (uiState.bg > 0) {
            val format = if (uiState.isMgdl) NumberFormat.INTEGER else NumberFormat.DECIMAL_1
            val reading = stringResource(UiStrings.wizard_part, bgLabel, stringResource(CoreUiStrings.value_with_unit, format.format(uiState.bg), unitsLabel))
            val age = stringResource(CoreUiStrings.value_in_parentheses, stringResource(CoreUiStrings.format_mins, uiState.bgAgeMinutes))
            CalcRow(label = stringResource(UiStrings.wizard_part, reading, age), value = units(uiState.insulinFromBG), warn = bgIsOld)
        }
    }
    if (uiState.useTrend && uiState.insulinFromTrend != 0.0) CalcRow(label = uiState.trendDetail, value = units(uiState.insulinFromTrend))
    if (uiState.useCOB && uiState.insulinFromCOB != 0.0) CalcRow(label = stringResource(CoreUiStrings.cob), value = units(uiState.insulinFromCOB))
    if (uiState.useIOB) CalcRow(label = stringResource(UiStrings.wizard_toggle_iob), value = units(uiState.totalIOB))
    if (uiState.insulinFromCorrection != 0.0) CalcRow(label = stringResource(CoreUiStrings.wizard_correction), value = units(uiState.insulinFromCorrection))
    if (uiState.percentage != 100) {
        CalcRow(label = stringResource(CoreUiStrings.wizard_use_percentage), value = stringResource(CoreUiStrings.units_format_percent, uiState.percentage))
    }
}

/** The full calculation, step by step */
@Composable
private fun CalculationSteps(uiState: WizardDialogUiState, decimalFormatter: DecimalFormatter) {
    // === Suggestion components (scaled by percentage) ===

    // BG
    if (uiState.useBg && uiState.bg > 0) {
        CalcRow(
            label = stringResource(UiStrings.wizard_calc_with_isf, stringResource(CoreUiStrings.wizard_bg_label), decimalFormatter.to1Decimal(uiState.isf)),
            value = stringResource(InterfacesStrings.format_insulin_units, uiState.insulinFromBG)
        )
    }

    // Trend
    if (uiState.useTrend) {
        CalcRow(
            label = uiState.trendDetail,
            value = stringResource(InterfacesStrings.format_insulin_units, uiState.insulinFromTrend)
        )
    }

    // COB
    if (uiState.useCOB) {
        CalcRow(
            label = stringResource(UiStrings.wizard_calc_with_ic, stringResource(CoreUiStrings.cob), decimalFormatter.to1Decimal(uiState.ic)),
            value = stringResource(InterfacesStrings.format_insulin_units, uiState.insulinFromCOB)
        )
    }

    // Carbs
    if (uiState.eCarbs > 0) {
        CalcRow(
            label = stringResource(
                UiStrings.wizard_calc_carbs_with_ic,
                stringResource(InterfacesStrings.carbs),
                stringResource(InterfacesStrings.format_carbs, uiState.effectiveCarbs),
                decimalFormatter.to1Decimal(uiState.ic)
            ),
            value = stringResource(InterfacesStrings.format_insulin_units, uiState.insulinFromCarbs)
        )
        CalcRow(
            label = stringResource(InterfacesStrings.wizard_ecarbs, uiState.eCarbs, uiState.eCarbsDurationHours, uiState.eCarbsDelayMinutes),
            value = ""
        )
    } else {
        CalcRow(
            label = stringResource(UiStrings.wizard_calc_with_ic, stringResource(InterfacesStrings.carbs), decimalFormatter.to1Decimal(uiState.ic)),
            value = stringResource(InterfacesStrings.format_insulin_units, uiState.insulinFromCarbs)
        )
    }

    if (uiState.percentage != 100) {
        // Show subtotal before percentage, then scaled result
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        val scaledSubtotal = uiState.insulinFromBG + uiState.insulinFromTrend +
            uiState.insulinFromCarbs + uiState.insulinFromCOB
        CalcRow(
            label = stringResource(CoreUiStrings.wizard_subtotal),
            value = stringResource(InterfacesStrings.format_insulin_units, scaledSubtotal)
        )
        val afterPercentage = scaledSubtotal * uiState.percentage / 100.0
        CalcRow(
            label = stringResource(CoreUiStrings.units_format_percent, uiState.percentage),
            value = stringResource(InterfacesStrings.format_insulin_units, afterPercentage)
        )
    }

    // === Fact components (not scaled by percentage) ===

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

    // IOB
    if (uiState.useIOB) {
        CalcRow(
            label = stringResource(CoreUiStrings.iob),
            value = stringResource(InterfacesStrings.format_insulin_units, withoutMinusZero(uiState.totalIOB))
        )
    }

    // Direct Correction
    if (uiState.insulinFromCorrection != 0.0) {
        CalcRow(
            label = stringResource(CoreUiStrings.wizard_correction),
            value = stringResource(InterfacesStrings.format_insulin_units, uiState.insulinFromCorrection)
        )
    }

    // === Total ===
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    CalcRow(
        label = stringResource(CoreUiStrings.wizard_total),
        value = stringResource(InterfacesStrings.format_insulin_units, uiState.totalInsulin)
    )
}

/** autoISF build: what the calculation takes into account, each with its word */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IncludeBlock(
    uiState: WizardDialogUiState,
    onBgToggle: (Boolean) -> Unit,
    onTTToggle: (Boolean) -> Unit,
    onTrendToggle: (Boolean) -> Unit,
    onIOBToggle: (Boolean) -> Unit,
    onCOBToggle: (Boolean) -> Unit
) {
    DialogBlock {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(UiStrings.wizard_include), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            val includeTooltipState = rememberTooltipState()
            val includeScope = rememberCoroutineScope()
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(stringResource(UiStrings.wizard_include_info)) } },
                state = includeTooltipState
            ) {
                IconButton(
                    onClick = { includeScope.launch { includeTooltipState.show() } },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(CoreUiStrings.carousel_show_card),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IncludeChip(
                text = stringResource(UiStrings.wizard_toggle_bg),
                description = stringResource(CoreUiStrings.wizard_include_bg),
                checked = uiState.useBg,
                onCheckedChange = onBgToggle
            )
            IncludeChip(
                text = stringResource(UiStrings.wizard_toggle_tt),
                description = stringResource(CoreUiStrings.wizard_include_tt),
                checked = uiState.useTT && uiState.hasTempTarget && uiState.useBg,
                enabled = uiState.hasTempTarget && uiState.useBg,
                onCheckedChange = onTTToggle
            )
            IncludeChip(
                text = stringResource(UiStrings.wizard_toggle_trend),
                description = stringResource(CoreUiStrings.wizard_include_trend),
                checked = uiState.useTrend,
                onCheckedChange = onTrendToggle
            )
            IncludeChip(
                text = stringResource(UiStrings.wizard_toggle_iob),
                description = stringResource(CoreUiStrings.wizard_include_iob),
                checked = uiState.useIOB,
                onCheckedChange = onIOBToggle
            )
            IncludeChip(
                text = stringResource(UiStrings.wizard_toggle_cob),
                description = stringResource(CoreUiStrings.wizard_include_cob),
                checked = uiState.useCOB,
                onCheckedChange = onCOBToggle
            )
        }
    }
}

/** autoISF build: [description] is what a screen reader says, it names the action in full */
@Composable
private fun IncludeChip(text: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true) {
    FilterChip(
        colors = inkChipColors(),
        selected = checked,
        onClick = { onCheckedChange(!checked) },
        enabled = enabled,
        label = { Text(text) },
        leadingIcon = if (checked) {
            { Icon(imageVector = Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else null,
        modifier = Modifier.semantics {
            role = Role.Checkbox
            contentDescription = description
        }
    )
}

/** autoISF build: the row that opens the inputs that are rarely changed, with their values */
@Composable
private fun MoreHeader(uiState: WizardDialogUiState, open: Boolean, onClick: () -> Unit) {
    val percentage = stringResource(CoreUiStrings.units_format_percent, uiState.percentage)
    val correction = stringResource(CoreUiStrings.format_insulin_units_signed, uiState.directCorrection)
    val values = if (uiState.carbTime == 0) stringResource(UiStrings.wizard_more_values, percentage, correction)
    else {
        val minutes = stringResource(CoreUiStrings.format_mins, abs(uiState.carbTime))
        val time = stringResource(if (uiState.carbTime > 0) CoreUiStrings.value_with_plus_sign else CoreUiStrings.value_with_minus_sign, minutes)
        stringResource(UiStrings.wizard_more_values_time, percentage, correction, time)
    }
    DialogBlock(modifier = Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(UiStrings.wizard_more), style = MaterialTheme.typography.bodyLarge)
                Text(values, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = stringResource(if (open) CoreUiStrings.collapse else CoreUiStrings.expand)
            )
        }
    }
}

private enum class WizardInput { CORRECTION, PERCENTAGE }

/** Restores the input position during measurement, before a changed calculation can be drawn. */
private class WizardInputScrollAnchor(private val scrollState: ScrollState) {

    private val inputHeights = mutableMapOf<WizardInput, Int>()
    private var calculationHeight = 0
    private var anchor: Anchor? = null

    fun updateCalculationHeight(height: Int) {
        calculationHeight = height
    }

    fun updateInputHeight(input: WizardInput, height: Int) {
        inputHeights[input] = height
    }

    fun capture(input: WizardInput) {
        val height = inputHeights[input] ?: return
        anchor = Anchor(input, scrollState.value, calculationHeight, height)
    }

    fun restore() {
        if (scrollState.isScrollInProgress) clear()
        val saved = anchor ?: return
        val height = inputHeights.getValue(saved.input)
        // Include the centered buttons when the open field changes height as its label moves.
        val target = saved.scrollOffset + calculationHeight - saved.calculationHeight +
            (height - saved.inputHeight) / 2f
        // Use the saved offset: shrinking content may already have clamped the current offset.
        scrollState.dispatchRawDelta(target - scrollState.value)
    }

    fun clear() {
        anchor = null
    }

    private data class Anchor(val input: WizardInput, val scrollOffset: Int, val calculationHeight: Int, val inputHeight: Int)
}

@Composable
private fun CalcRow(label: String, value: String, warn: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            // On the coloured result card the text takes the colour of the card
            color = if (warn) MaterialTheme.colorScheme.error else LocalContentColor.current,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (warn) MaterialTheme.colorScheme.error else LocalContentColor.current
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WizardSettingsSheet(
    settingsDef: PreferenceSubScreenDef,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        PreferenceSheetContent(
            settingsDef = settingsDef,
            modifier = Modifier.padding(bottom = 24.dp)
        )
    }
}

/**
 * `Profile: name   (chevron)`, with the chevron in the same column as on the number rows above it.
 * A tap anywhere on the row opens the list of profiles, as wide as the row, and a tap on a name
 * picks it and closes the list. So a change is two taps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileRow(
    profileNames: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = menuOpen,
        onExpandedChange = { menuOpen = it },
        modifier = modifier
    ) {
        // The whole row is the anchor: a tap on it opens the list, and the list takes its width.
        ExpandableRowHeader(
            label = stringResource(CoreUiStrings.profile),
            expanded = menuOpen,
            onExpand = { menuOpen = true },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                // One node for a screen reader ("Profile: name, drop-down list"). The expand and
                // collapse actions let it say whether the list is open.
                .semantics(mergeDescendants = true) {
                    if (menuOpen) collapse { menuOpen = false; true }
                    else expand { menuOpen = true; true }
                },
            // Only an icon, not a button: the row already takes the tap, and a second click
            // target inside it would toggle the list twice. Sized like the IconButton of the
            // number rows, so the chevrons line up.
            actions = {
                Box(
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (menuOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null
                    )
                }
            }
        ) {
            Text(
                text = profileNames.getOrElse(selectedIndex) { "" },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        ExposedDropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false }
        ) {
            profileNames.forEachIndexed { index, name ->
                val isSelected = index == selectedIndex
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        onSelect(index)
                        menuOpen = false
                    },
                    // The check is for the eye. A screen reader gets "selected" from the semantics.
                    trailingIcon = if (isSelected) {
                        { Icon(imageVector = Icons.Filled.Check, contentDescription = null) }
                    } else null,
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    modifier = Modifier.semantics { selected = isSelected }
                )
            }
        }
    }
}

/** What a carbs type does to the entered carbs, said on its button and shown in the info tooltip. */
@Composable
private fun carbsTypeEffect(type: CarbsType): String =
    if (type == CarbsType.BREAD) stringResource(UiStrings.wizard_carbs_type_bread_desc)
    else stringResource(
        UiStrings.wizard_carbs_type_desc,
        100 - type.carbsPercent,
        type.eCarbsPercent,
        type.eCarbsDelayMinutes,
        type.eCarbsDurationHours
    )

/** autoISF build: a value that rounds to nothing is shown as 0.00 and not as -0.00. For the screen only */
internal fun withoutMinusZero(units: Double): Double = if (abs(units) < 0.005) 0.0 else units
