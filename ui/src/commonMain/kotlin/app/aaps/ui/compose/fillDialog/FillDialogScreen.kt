package app.aaps.ui.compose.fillDialog

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.model.TE
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.LabeledSwitch
import app.aaps.core.ui.compose.LocalDecimalFormatter
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog
import app.aaps.core.ui.compose.insulin.SelectInsulin
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.preference.PreferenceSheetContent
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.siteRotation.SiteLocationSummary
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.EVENT_TIME_OFFSET_RANGE_MINUTES
import app.aaps.ui.compose.EventDatePicker
import app.aaps.ui.compose.EventTimePicker
import app.aaps.ui.compose.components.DialogBlock
import app.aaps.ui.compose.components.RecordForm
import app.aaps.ui.compose.components.RecordNotes
import app.aaps.ui.compose.components.RecordTime
import app.aaps.ui.compose.components.SmbBeingDeliveredBanner

/**
 * @see PreviewSiteChange
 * @see PreviewCartridgeChangeMultipleInsulins
 * @see PreviewPumpUnitsWarning
 * @see PreviewAapsClient
 * @see PreviewInsulinSelectionExpanded
 */
@Composable
fun FillDialogScreen(
    viewModel: FillDialogViewModel = metroViewModel(),
    fillButtonsDef: PreferenceSubScreenDef,
    onNavigateBack: () -> Unit,
    onPickSiteLocation: () -> Unit = {},
    siteLocationResult: Pair<String?, String?>? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Process site location result from picker screen
    LaunchedEffect(siteLocationResult) {
        siteLocationResult?.let { (locationName, arrowName) ->
            if (locationName != null) {
                val location = try {
                    TE.Location.valueOf(locationName)
                } catch (_: Exception) {
                    TE.Location.NONE
                }
                viewModel.updateSiteLocation(location)
            }
            if (arrowName != null) {
                val arrow = try {
                    TE.Arrow.valueOf(arrowName)
                } catch (_: Exception) {
                    TE.Arrow.NONE
                }
                viewModel.updateSiteArrow(arrow)
            }
        }
    }

    // Dialog states (rememberSaveable to survive rotation)
    var showConfirmation by rememberSaveable { mutableStateOf(false) }
    var showNoAction by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showButtonSettings by rememberSaveable { mutableStateOf(false) }

    // Observe side effects
    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is FillDialogViewModel.SideEffect.ShowNoActionDialog -> {
                    showNoAction = true
                }

            }
        }
    }

    // Confirmation dialog
    if (showConfirmation) {
        if (!uiState.hasAction) {
            showConfirmation = false
            showNoAction = true
        } else {
            ElementConfirmationDialog(
                elementType = ElementType.FILL,
                lines = viewModel.buildConfirmationSummary(),
                onConfirm = {
                    viewModel.confirmAndSave()
                    onNavigateBack()
                },
                onDismiss = { showConfirmation = false }
            )
        }
    }

    // No action dialog
    if (showNoAction) {
        ElementConfirmationDialog(
            elementType = ElementType.FILL,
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

    // Preset button settings bottom sheet
    if (showButtonSettings) {
        FillButtonSettingsSheet(
            settingsDef = fillButtonsDef,
            viewModel = viewModel,
            onDismiss = {
                showButtonSettings = false
                viewModel.refreshPresetButtons()
            }
        )
    }

    val dateString = remember(uiState.eventTime) { viewModel.dateUtil.dateString(uiState.eventTime) }
    val timeString = remember(uiState.eventTime) { viewModel.dateUtil.timeString(uiState.eventTime) }
    val bolusFormat = remember(uiState.bolusStep) { viewModel.decimalFormat() }

    FillDialogContent(
        uiState = uiState,
        dateString = dateString,
        timeString = timeString,
        bolusFormat = bolusFormat,
        onSiteChangeClick = { viewModel.updateSiteChange(!uiState.siteChange) },
        onCartridgeChangeClick = { viewModel.updateCartridgeChange(!uiState.insulinCartridgeChange) },
        onInsulinChange = viewModel::updateInsulin,
        onInsulinSelect = viewModel::selectInsulin,
        onNotesChange = viewModel::updateNotes,
        onTimeOffsetChange = viewModel::updateTimeOffset,
        onDateClick = { showDatePicker = true },
        onTimeClick = { showTimePicker = true },
        // The settings edit the prime presets, so they go with the prime.
        onSettingsClick = if (uiState.simpleMode || !uiState.primeAvailable) null else {
            { showButtonSettings = true }
        },
        onNavigateBack = onNavigateBack,
        onConfirmClick = { showConfirmation = true },
        onPickSiteLocation = onPickSiteLocation
    )
}

@Composable
internal fun FillDialogContent(
    uiState: FillDialogUiState,
    dateString: String,
    timeString: String,
    bolusFormat: NumberFormat,
    onSiteChangeClick: () -> Unit,
    onCartridgeChangeClick: () -> Unit,
    onInsulinChange: (Double) -> Unit,
    onInsulinSelect: (ICfg) -> Unit,
    onNotesChange: (String) -> Unit,
    onTimeOffsetChange: (Int) -> Unit,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    onSettingsClick: (() -> Unit)?,
    onNavigateBack: () -> Unit,
    onConfirmClick: () -> Unit,
    onPickSiteLocation: () -> Unit = {}
) {
    val prime = stringResource(InterfacesStrings.format_insulin_units, uiState.insulinAfterConstraints)
    RecordForm(
        title = stringResourceOrNull(ElementType.FILL.label()) ?: "",
        // autoISF build: the prime after the limits, as the pump will give it
        confirmText = if (uiState.hasPrime) stringResource(UiStrings.record_prime, prime) else stringResource(UiStrings.record_save),
        confirmEnabled = uiState.hasAction && !uiState.waitsForSmb,
        onClose = onNavigateBack,
        onConfirm = onConfirmClick,
        actions = {
            if (onSettingsClick != null) IconButton(onClick = onSettingsClick) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(CoreUiStrings.settings),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        banner = { if (uiState.waitsForSmb) SmbBeingDeliveredBanner() }
    ) {
        DialogBlock {
            LabeledSwitch(
                label = stringResource(UiStrings.record_pump_site_change),
                checked = uiState.siteChange,
                onCheckedChange = { onSiteChangeClick() }
            )
            if (uiState.siteChange && uiState.siteRotationEnabled) SiteLocationSummary(
                siteType = TE.Type.CANNULA_CHANGE,
                lastLocationString = uiState.lastSiteLocationString,
                selectedLocationString = uiState.selectedSiteLocationString,
                onPickSiteClick = onPickSiteLocation
            )
            LabeledSwitch(
                label = stringResource(UiStrings.record_insulin_cartridge_change),
                checked = uiState.insulinCartridgeChange,
                onCheckedChange = { onCartridgeChangeClick() }
            )
            AnimatedVisibility(visible = uiState.showInsulinChange) {
                SelectInsulin(
                    availableInsulins = uiState.availableInsulins,
                    selectedInsulin = uiState.selectedInsulin,
                    activeInsulinLabel = uiState.activeInsulinLabel,
                    onInsulinSelect = onInsulinSelect,
                    concentrationDropDownEnabled = uiState.concentrationEnabled
                )
            }
        }

        // Prime/fill amount + presets. On an AAPSCLIENT the prime can't be delivered remotely (it's a physical
        // at-the-pump action), so the input is shown but DISABLED (grayed); only the logging actions (site / cartridge /
        // insulin-type change) work on a client. showBolus = !AAPSCLIENT.
        // A patch pump primes in its own activation wizard, and its cannula is already in the body: a prime from here
        // would be insulin outside IOB, so the section is not shown at all there.
        if (uiState.primeAvailable) DialogBlock {
            NumberInputRow(
                labelRef = UiStrings.fill_prime_amount,
                value = uiState.insulin,
                onValueChange = onInsulinChange,
                valueRange = 0.0..uiState.maxInsulin,
                step = uiState.bolusStep,
                valueFormat = bolusFormat,
                unitLabel = CoreUiStrings.insulin_unit_shortname,
                enabled = uiState.showBolus
            )
            if (uiState.pumpUnitsWarning != null) Text(
                text = uiState.pumpUnitsWarning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            if (uiState.showBolus) PresetButtonsRow(
                presetButton1 = uiState.presetButton1,
                presetButton2 = uiState.presetButton2,
                presetButton3 = uiState.presetButton3,
                bolusStep = uiState.bolusStep,
                onPresetClick = onInsulinChange
            )
            Text(
                text = stringResource(UiStrings.record_prime_not_iob),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        RecordTime(
            offsetMinutes = uiState.timeOffsetMinutes,
            dateString = dateString,
            timeString = timeString,
            changed = uiState.eventTimeChanged,
            offsetRange = EVENT_TIME_OFFSET_RANGE_MINUTES,
            onOffsetChange = onTimeOffsetChange,
            onDateClick = onDateClick,
            onTimeClick = onTimeClick
        )

        if (uiState.showNotesFromPreferences) RecordNotes(uiState.notes, onNotesChange)
    }
}

@Composable
private fun PresetButtonsRow(
    presetButton1: Double,
    presetButton2: Double,
    presetButton3: Double,
    bolusStep: Double,
    onPresetClick: (Double) -> Unit
) {
    val presets = listOf(presetButton1, presetButton2, presetButton3).filter { it > 0 }
    if (presets.isEmpty()) return

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val decimalFormatter = LocalDecimalFormatter.current
        presets.forEach { amount ->
            val label = if (bolusStep <= 0.051) decimalFormatter.to2Decimal(amount) else decimalFormatter.to1Decimal(amount)
            FilledTonalButton(onClick = { onPresetClick(amount) }) {
                Text(label)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FillButtonSettingsSheet(
    settingsDef: PreferenceSubScreenDef,
    viewModel: FillDialogViewModel,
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
