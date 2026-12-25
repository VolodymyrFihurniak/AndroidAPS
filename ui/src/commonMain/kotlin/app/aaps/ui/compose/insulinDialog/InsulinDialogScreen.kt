package app.aaps.ui.compose.insulinDialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.ICfg
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.DateTimeSection
import app.aaps.core.ui.compose.InsulinSelector
import app.aaps.core.ui.compose.LabeledSwitch
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.TimeOffsetRow
import app.aaps.core.ui.compose.bottomBarSafeArea
import app.aaps.core.ui.compose.clearFocusOnTap
import app.aaps.core.ui.compose.consumeOverscroll
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog
import app.aaps.core.ui.compose.inkSegmentColors
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.preference.PreferenceSheetContent
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.EventDatePicker
import app.aaps.ui.compose.EventTimePicker
import app.aaps.ui.compose.components.DialogStatusBar
import app.aaps.ui.compose.components.RecordOnlyBanner
import app.aaps.ui.compose.components.SmbBeingDeliveredBanner
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.chips.isWarning
import app.aaps.ui.compose.overview.graphs.BgInfoUiState
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

@Composable
fun InsulinDialogScreen(
    viewModel: InsulinDialogViewModel = metroViewModel(),
    insulinButtonsDef: PreferenceSubScreenDef,
    bgInfoState: StateFlow<BgInfoUiState>,
    iobUiState: StateFlow<IobUiState>,
    cobUiState: StateFlow<CobUiState>,
    onNavigateBack: () -> Unit,
    onShowDeliveryError: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bgInfo by bgInfoState.collectAsStateWithLifecycle()
    val iob by iobUiState.collectAsStateWithLifecycle()
    val cob by cobUiState.collectAsStateWithLifecycle()

    // Dialog states
    // The master's prepared confirmation (bolusId + its merged lines), set via the ShowConfirmation side effect.
    var confirmation by remember { mutableStateOf<InsulinDialogViewModel.SideEffect.ShowConfirmation?>(null) }
    var showNoAction by rememberSaveable { mutableStateOf(false) }

    // Observe side effects
    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is InsulinDialogViewModel.SideEffect.ShowDeliveryError -> {
                    onShowDeliveryError(effect.comment)
                }

                is InsulinDialogViewModel.SideEffect.ShowNoActionDialog -> {
                    showNoAction = true
                }

                is InsulinDialogViewModel.SideEffect.ShowConfirmation -> {
                    // A newer prepare replaces one still shown (a second tap): drop the old one on the master.
                    confirmation?.let { viewModel.discard(it.bolusId) }
                    confirmation = effect
                }
            }
        }
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showButtonSettings by rememberSaveable { mutableStateOf(false) }

    // Confirmation dialog — renders the MASTER's prepared lines (set via the ShowConfirmation side effect after prepare()).
    confirmation?.let { shown ->
        ElementConfirmationDialog(
            elementType = ElementType.INSULIN,
            lines = shown.lines,
            onConfirm = {
                viewModel.commit(shown.bolusId)
                confirmation = null
                onNavigateBack()
            },
            onDismiss = {
                viewModel.discard(shown.bolusId)
                confirmation = null
            },
            closeAt = shown.closeAt
        )
    }

    // No action dialog
    if (showNoAction) {
        ElementConfirmationDialog(
            elementType = ElementType.INSULIN,
            message = stringResource(CoreUiStrings.no_action_selected),
            onConfirm = { showNoAction = false },
            onDismiss = { showNoAction = false }
        )
    }

    // Date picker
    if (showDatePicker) {
        EventDatePicker(
            eventTimeMillis = uiState.eventTime,
            onEventTimeChanged = { viewModel.updateEventTime(it) },
            onDismiss = { showDatePicker = false }
        )
    }

    // Time picker
    if (showTimePicker) {
        EventTimePicker(
            eventTimeMillis = uiState.eventTime,
            onEventTimeChanged = { viewModel.updateEventTime(it) },
            onDismiss = { showTimePicker = false }
        )
    }

    // Insulin button settings bottom sheet
    if (showButtonSettings) {
        InsulinButtonSettingsSheet(
            settingsDef = insulinButtonsDef,
            onDismiss = {
                showButtonSettings = false
                viewModel.refreshInsulinButtons()
            }
        )
    }

    InsulinDialogContent(
        uiState = uiState,
        bgInfo = bgInfo,
        iob = iob,
        cob = cob,
        dateString = viewModel.dateUtil.dateString(uiState.eventTime),
        timeString = viewModel.dateUtil.timeString(uiState.eventTime),
        bolusFormat = viewModel.decimalFormatter.pumpSupportedBolusFormat(uiState.displayStep),
        formatAmount = { viewModel.decimalFormatter.toPumpSupportedBolus(it, uiState.bolusStep) },
        onEatingSoonChange = viewModel::updateEatingSoonTt,
        onRecordOnlyChange = viewModel::updateRecordOnly,
        onInsulinChange = { viewModel.updateInsulin(it) },
        onAddInsulin = viewModel::addInsulin,
        onTimeOffsetChange = { viewModel.updateTimeOffset(it.toInt()) },
        onNotesChange = viewModel::updateNotes,
        onDateClick = { showDatePicker = true },
        onTimeClick = { showTimePicker = true },
        onSettingsClick = if (uiState.simpleMode) null else {
            { showButtonSettings = true }
        },
        onNavigateBack = onNavigateBack,
        onConfirmClick = { viewModel.prepareAndConfirm() },
        onInsulinTypeSelect = viewModel::selectInsulinType,
        onUseRecommendation = viewModel::useRecommendation
    )
}

/**
 * @see InsulinDialogScreenPreview
 */
@Composable
internal fun InsulinDialogContent(
    uiState: InsulinDialogUiState,
    bgInfo: BgInfoUiState,
    iob: IobUiState,
    cob: CobUiState,
    dateString: String,
    timeString: String,
    bolusFormat: NumberFormat,
    formatAmount: (Double) -> String,
    onEatingSoonChange: (Boolean) -> Unit,
    onRecordOnlyChange: (Boolean) -> Unit,
    onInsulinChange: (Double) -> Unit,
    onAddInsulin: (Double) -> Unit,
    onTimeOffsetChange: (Double) -> Unit,
    onNotesChange: (String) -> Unit,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    onInsulinTypeSelect: (ICfg) -> Unit,
    onSettingsClick: (() -> Unit)?,
    onNavigateBack: () -> Unit,
    onConfirmClick: () -> Unit,
    /** autoISF build: puts the advised dose into the amount field */
    onUseRecommendation: (Double) -> Unit = {}
) {
    val focusManager = LocalFocusManager.current

    Scaffold(
        topBar = {
            Column {
                AapsTopAppBar(
                    title = { Text((stringResourceOrNull(ElementType.INSULIN.label()) ?: "")) },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(CoreUiStrings.close)
                            )
                        }
                    },
                    actions = {
                        if (onSettingsClick != null) {
                            IconButton(onClick = onSettingsClick) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = stringResource(CoreUiStrings.settings),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                )
                DialogStatusBar(bgInfo = bgInfo, iob = iob, cob = cob)
                // Same as the treatment dialog. Here it was only a red label, so a screen reader user
                // was never told that this insulin will be recorded and NOT given by the pump.
                if (uiState.forcedRecordOnly) RecordOnlyBanner()
                if (uiState.waitsForSmb) SmbBeingDeliveredBanner()
            }
        },
        bottomBar = {
            // autoISF build: the button says what happens, "Give 0.80 U with the pump" or "Record 2.00 U without
            // the pump", and the screen reader reads the same text (a bare "Confirm" said neither the dose nor the
            // mode). A record-only dose has an outlined button in the warning colour, so the two do not look alike.
            val amountText = stringResource(InterfacesStrings.format_insulin_units, uiState.insulin)
            val confirmLabel = when {
                uiState.insulin <= 0.0     -> stringResource(if (uiState.confirmEnabled) CoreUiStrings.confirm else UiStrings.button_enter_value)
                uiState.recordOnlyChecked  -> stringResource(UiStrings.insulin_confirm_record, amountText)
                else                       -> stringResource(UiStrings.insulin_confirm_give, amountText)
            }
            val buttonModifier = Modifier
                .fillMaxWidth()
                .bottomBarSafeArea()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { contentDescription = confirmLabel }
            val onClick = {
                focusManager.clearFocus()
                onConfirmClick()
            }
            if (uiState.recordOnlyChecked && uiState.insulin > 0.0) {
                val warning = AapsTheme.generalColors.statusWarning
                OutlinedButton(
                    onClick = onClick,
                    enabled = uiState.confirmEnabled,
                    border = BorderStroke(2.dp, if (uiState.confirmEnabled) warning else MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = warning),
                    modifier = buttonModifier
                ) {
                    Icon(imageVector = Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(confirmLabel)
                }
            } else {
                Button(
                    onClick = onClick,
                    enabled = uiState.confirmEnabled,
                    modifier = buttonModifier
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(confirmLabel)
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeOverscroll()
                .verticalScroll(rememberScrollState())
                .clearFocusOnTap(focusManager)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // autoISF build: the amount field comes first. An advice that warns (low now, low predicted, carbs
            // needed, falling, too much) stays a full card above it, so it is read before a dose is typed. Any other
            // advice comes under the field, folded to two lines: "Why?" opens the same numbers as before.
            val loopWarns = uiState.recommendation?.kind?.isWarning() == true
            val modelWarns = uiState.modelAdvice?.let { it.isWarning() } == true
            if (loopWarns) uiState.recommendation?.let { BolusRecommendationCard(advice = it, onUse = onUseRecommendation) }
            if (modelWarns) uiState.modelAdvice?.let { ModelAdviceCard(advice = it) }

            // --- Card 1: Insulin amount ---
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    NumberInputRow(
                        labelRef = CoreUiStrings.overview_insulin_label,
                        value = uiState.insulin,
                        onValueChange = onInsulinChange,
                        valueRange = 0.0..uiState.maxInsulin,
                        step = uiState.bolusStep,
                        valueFormat = bolusFormat,
                        unitLabel = CoreUiStrings.insulin_unit_shortname
                    )
                    InsulinQuickAddButtons(
                        increment1 = uiState.insulinButtonIncrement1,
                        increment2 = uiState.insulinButtonIncrement2,
                        increment3 = uiState.insulinButtonIncrement3,
                        formatAmount = formatAmount,
                        onAddInsulin = onAddInsulin
                    )
                }
            }

            if (!loopWarns) uiState.recommendation?.let { BolusRecommendationCard(advice = it, onUse = onUseRecommendation, foldable = true) }
            if (!modelWarns) uiState.modelAdvice?.let { ModelAdviceCard(advice = it, foldable = true) }

            // --- Card 2: What to do with the dose, and the eating soon temp target ---
            // autoISF build: "Record only" was a switch next to the eating soon switch, easy to miss. It is now one
            // of two segments, and the chosen one is also named on the button. A forced record-only (the pump
            // cannot give it) selects "Record only" and locks both segments, as the switch was locked before.
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
                ) {
                    Text(
                        text = stringResource(UiStrings.insulin_mode_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DeliveryModeSegments(
                        recordOnly = uiState.recordOnlyChecked,
                        enabled = uiState.recordOnlyEnabled,
                        onRecordOnlyChange = onRecordOnlyChange
                    )
                    if (uiState.canSetTempTarget) {
                        val unit = stringResource(if (uiState.units == GlucoseUnit.MGDL) CoreUiStrings.mgdl else CoreUiStrings.mmol)
                        val target = if (uiState.units == GlucoseUnit.MGDL) uiState.eatingSoonTtTarget.roundToInt().toString()
                        else NumberFormat.withDecimals(1).format(uiState.eatingSoonTtTarget)
                        LabeledSwitch(
                            label = stringResource(
                                UiStrings.eating_soon_tt_with_values,
                                stringResource(UiStrings.start_eating_soon_tt),
                                "$target $unit",
                                stringResource(CoreUiStrings.format_mins, uiState.eatingSoonTtDuration)
                            ),
                            checked = uiState.eatingSoonTtChecked,
                            onCheckedChange = onEatingSoonChange
                        )
                    }
                }
            }

            // --- Card 3: Insulin type selection (visible when recordOnly) ---
            if (uiState.timeLayoutVisible) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            text = stringResource(CoreUiStrings.record_insulin_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        InsulinSelector(
                            insulins = uiState.insulins,
                            selected = uiState.selectedIcfg,
                            onSelect = onInsulinTypeSelect
                        )
                    }
                }
            }

            // --- Card 4: Time Selection (visible when recordOnly) ---
            // Folded at "Now" like the carb time: most doses are recorded when they are given.
            if (uiState.timeLayoutVisible) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    TimeOffsetRow(
                        labelRef = CoreUiStrings.time,
                        offsetMinutes = uiState.timeOffsetMinutes,
                        onOffsetChange = { onTimeOffsetChange(it.toDouble()) },
                        resolvedTimeText = if (uiState.timeOffsetMinutes != 0) timeString else null,
                        offsetRange = -12 * 60..12 * 60,
                        dateTimeContent = {
                            DateTimeSection(
                                dateString = dateString,
                                timeString = timeString,
                                eventTimeChanged = uiState.eventTimeChanged,
                                onDateClick = onDateClick,
                                onTimeClick = onTimeClick
                            )
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // --- Notes ---
            if (uiState.showNotesFromPreferences) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    TextField(
                        value = uiState.notes,
                        onValueChange = onNotesChange,
                        label = { Text(stringResource(CoreUiStrings.notes_label)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        singleLine = false,
                        maxLines = 3
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun InsulinQuickAddButtons(
    increment1: Double,
    increment2: Double,
    increment3: Double,
    formatAmount: (Double) -> String,
    onAddInsulin: (Double) -> Unit
) {
    val increments = listOf(increment1, increment2, increment3).filter { it != 0.0 }
    if (increments.isEmpty()) return

    val focusManager = LocalFocusManager.current

    // A FlowRow, so that with a big font a button that does not fit moves to the next line
    // instead of being squeezed until its text breaks.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        increments.forEach { amount ->
            val formatted = formatAmount(amount)
            val label = if (amount > 0) stringResource(CoreUiStrings.value_with_plus_sign, formatted) else formatted
            FilledTonalButton(onClick = {
                focusManager.clearFocus()
                onAddInsulin(amount)
            }) {
                Text(label)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InsulinButtonSettingsSheet(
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

/** autoISF build: "Give with the pump" / "Record only", in place of the record-only switch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeliveryModeSegments(recordOnly: Boolean, enabled: Boolean, onRecordOnlyChange: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
            colors = inkSegmentColors(),
            selected = !recordOnly,
            onClick = { onRecordOnlyChange(false) },
            enabled = enabled,
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            icon = {} // autoISF build: the choice is in ink, the tick did not fit with a big font
        ) { Text(stringResource(UiStrings.insulin_mode_give)) }
        SegmentedButton(
            colors = inkSegmentColors(),
            selected = recordOnly,
            onClick = { onRecordOnlyChange(true) },
            enabled = enabled,
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            icon = {}
        ) { Text(stringResource(UiStrings.insulin_mode_record)) }
    }
}

/** autoISF build: an advice of the model that is read before a dose is typed, so it is never folded */
internal fun ModelAdvice.isWarning(): Boolean =
    kind == ModelAdviceKind.LOW_NOW || kind == ModelAdviceKind.LOW_PREDICTED || kind == ModelAdviceKind.TOO_MUCH || kind == ModelAdviceKind.FALLING
