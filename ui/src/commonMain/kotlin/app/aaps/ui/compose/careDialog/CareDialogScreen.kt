package app.aaps.ui.compose.careDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TE
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.ExpandableNumberInputRow
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.rememberBringIntoViewOnExpand
import app.aaps.core.ui.compose.siteRotation.SiteLocationSummary
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.EVENT_TIME_OFFSET_RANGE_MINUTES
import app.aaps.ui.compose.EventDatePicker
import app.aaps.ui.compose.EventTimePicker
import app.aaps.ui.compose.components.BigNumberRow
import app.aaps.ui.compose.components.Choice
import app.aaps.ui.compose.components.ChoiceChips
import app.aaps.ui.compose.components.DialogBlock
import app.aaps.ui.compose.components.RecordForm
import app.aaps.ui.compose.components.RecordNotes
import app.aaps.ui.compose.components.RecordTime
import app.aaps.ui.compose.components.labelRef

@Composable
fun CareDialogScreen(
    viewModel: CareDialogViewModel = metroViewModel(),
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
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    // Confirmation dialog
    if (showConfirmation) {
        ElementConfirmationDialog(
            elementType = uiState.eventType.toElementType(),
            lines = viewModel.buildConfirmationSummary(),
            onConfirm = {
                viewModel.confirmAndSave()
                onNavigateBack()
            },
            onDismiss = { showConfirmation = false }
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

    CareDialogContent(
        uiState = uiState,
        eventType = uiState.eventType,
        dateString = viewModel.dateUtil.dateString(uiState.eventTime),
        timeString = viewModel.dateUtil.timeString(uiState.eventTime),
        onEventTypeChange = viewModel::updateEventType,
        onMeterTypeChange = viewModel::updateMeterType,
        onBgValueChange = viewModel::updateBgValue,
        onDurationChange = viewModel::updateDuration,
        onNotesChange = viewModel::updateNotes,
        onTimeOffsetChange = viewModel::updateTimeOffset,
        onNavigateBack = onNavigateBack,
        onConfirmClick = { showConfirmation = true },
        onDateClick = { showDatePicker = true },
        onTimeClick = { showTimePicker = true },
        onPickSiteLocation = onPickSiteLocation
    )
}

/**
 * @see CareDialogScreenPreview
 */
@Composable
internal fun CareDialogContent(
    uiState: CareDialogUiState,
    eventType: CareportalEventType,
    dateString: String,
    timeString: String,
    onMeterTypeChange: (TE.MeterType) -> Unit,
    onBgValueChange: (Double) -> Unit,
    onDurationChange: (Double) -> Unit,
    onNotesChange: (String) -> Unit,
    onTimeOffsetChange: (Int) -> Unit,
    onNavigateBack: () -> Unit,
    onConfirmClick: () -> Unit,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    onPickSiteLocation: () -> Unit = {},
    onEventTypeChange: (CareportalEventType) -> Unit = {}
) {
    val format = if (uiState.glucoseUnits == GlucoseUnit.MMOL) NumberFormat.DECIMAL_1 else NumberFormat.INTEGER
    RecordForm(
        title = stringResource(if (eventType in WORD_EVENTS) UiStrings.record_new else eventType.titleResId()),
        // The value on the button is the one that is written down
        confirmText = if (uiState.bgIsPrimary) stringResource(CoreUiStrings.confirm_record, stringResource(CoreUiStrings.value_with_unit, format.format(uiState.bgValue), stringResource(uiState.glucoseUnits.labelRef)))
        else stringResource(UiStrings.record_save),
        confirmEnabled = !uiState.bgIsPrimary || uiState.bgValue > 0.0,
        onClose = onNavigateBack,
        onConfirm = onConfirmClick
    ) {
        if (eventType in WORD_EVENTS) DialogBlock {
            Text(stringResource(UiStrings.record_what), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(WORD_EVENTS.map { type -> Choice(text = stringResource(type.titleResId()), selected = type == eventType, onClick = { onEventTypeChange(type) }) })
        }

        // Site rotation (for SENSOR_INSERT)
        if (uiState.showSiteRotationSection) DialogBlock {
            SiteLocationSummary(
                siteType = TE.Type.SENSOR_CHANGE,
                lastLocationString = uiState.lastSiteLocationString,
                selectedLocationString = uiState.selectedSiteLocationString,
                onPickSiteClick = onPickSiteLocation
            )
        }

        if (uiState.showBgSection) DialogBlock {
            BgSection(
                meterType = uiState.meterType,
                bgValue = uiState.bgValue,
                sensorBg = uiState.sensorBg,
                glucoseUnits = uiState.glucoseUnits,
                onMeterTypeChange = onMeterTypeChange,
                onBgValueChange = onBgValueChange,
                folded = !uiState.bgIsPrimary
            )
        }

        if (uiState.showDurationSection) DialogBlock {
            // An exercise has a duration, a note mostly has none
            DurationSection(duration = uiState.duration, onDurationChange = onDurationChange, folded = eventType != CareportalEventType.EXERCISE)
        }

        if (eventType == CareportalEventType.EXERCISE) DialogBlock {
            Text(stringResource(UiStrings.record_exercise_hint_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(UiStrings.record_exercise_hint), style = MaterialTheme.typography.bodyMedium)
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

        if (uiState.showNotesSection) RecordNotes(uiState.notes, onNotesChange)
    }
}

/**
 * The BG and how it was measured.
 *
 * @param folded true where the BG only comes along with the entry (a question, an announcement).
 *   The row then shows the value and the meter type, and opens for typing. A BG check is about the
 *   BG, so there it stays open.
 */
@Composable
private fun BgSection(
    meterType: TE.MeterType,
    bgValue: Double,
    sensorBg: Double,
    glucoseUnits: GlucoseUnit,
    onMeterTypeChange: (TE.MeterType) -> Unit,
    onBgValueChange: (Double) -> Unit,
    folded: Boolean,
    modifier: Modifier = Modifier
) {
    val (minBg, maxBg, step, format) = when (glucoseUnits) {
        GlucoseUnit.MMOL -> BgParams(2.0, 30.0, 0.1, NumberFormat.DECIMAL_1)
        GlucoseUnit.MGDL -> BgParams(36.0, 500.0, 1.0, NumberFormat.INTEGER)
    }
    val unitLabel = glucoseUnits.labelRef

    if (folded) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        val expandRequester = rememberBringIntoViewOnExpand(expanded)
        ExpandableNumberInputRow(
            labelRef = CoreUiStrings.bg_label,
            value = bgValue,
            onValueChange = onBgValueChange,
            valueRange = minBg..maxBg,
            step = step,
            valueFormat = format,
            unitLabel = unitLabel,
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = modifier.bringIntoViewRequester(expandRequester),
            // The meter type is shown with the value: a change of the value turns Sensor into
            // Finger, and that must not happen out of sight.
            valueContent = {
                Text(
                    text = stringResource(CoreUiStrings.value_with_unit, format.format(bgValue), stringResource(glucoseUnits.labelRef)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(CoreUiStrings.value_in_parentheses, meterTypeLabel(meterType)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            expandedContent = {
                MeterTypeSelector(meterType = meterType, onMeterTypeChange = onMeterTypeChange)
            }
        )
    } else {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            BigNumberRow(
                labelRef = CoreUiStrings.bg_label,
                value = bgValue,
                onValueChange = onBgValueChange,
                valueRange = minBg..maxBg,
                step = step,
                valueFormat = format,
                unitLabel = unitLabel
            )
            if (sensorBg > 0.0) Text(
                text = stringResource(UiStrings.record_sensor_says, stringResource(CoreUiStrings.value_with_unit, format.format(sensorBg), stringResource(glucoseUnits.labelRef))),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            MeterTypeSelector(meterType = meterType, onMeterTypeChange = onMeterTypeChange)
        }
    }
}

@Composable
private fun MeterTypeSelector(
    meterType: TE.MeterType,
    onMeterTypeChange: (TE.MeterType) -> Unit
) {
    ChoiceChips(
        listOf(TE.MeterType.FINGER, TE.MeterType.SENSOR, TE.MeterType.MANUAL).map { type ->
            Choice(text = meterTypeLabel(type), selected = meterType == type, onClick = { onMeterTypeChange(type) })
        }
    )
}

@Composable
private fun meterTypeLabel(type: TE.MeterType): String = when (type) {
    TE.MeterType.FINGER -> stringResource(UiStrings.bg_meter)
    TE.MeterType.SENSOR -> stringResource(UiStrings.bg_sensor)
    TE.MeterType.MANUAL -> stringResource(UiStrings.bg_other)
}

private data class BgParams(
    val min: Double,
    val max: Double,
    val step: Double,
    val format: NumberFormat
)

/** Folded where the entry mostly has no duration. */
@Composable
private fun DurationSection(
    duration: Double,
    onDurationChange: (Double) -> Unit,
    folded: Boolean,
    modifier: Modifier = Modifier
) {
    if (!folded) {
        NumberInputRow(
            labelRef = CoreUiStrings.duration_label,
            value = duration,
            onValueChange = onDurationChange,
            valueRange = Constants.ACTION_DURATION,
            step = 5.0,
            unitLabel = CoreUiStrings.units_min,
            modifier = modifier.fillMaxWidth()
        )
        return
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val expandRequester = rememberBringIntoViewOnExpand(expanded)
    ExpandableNumberInputRow(
        labelRef = CoreUiStrings.duration_label,
        value = duration,
        onValueChange = onDurationChange,
        valueRange = Constants.ACTION_DURATION,
        step = 10.0,
        unitLabel = CoreUiStrings.units_min,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier.bringIntoViewRequester(expandRequester)
    )
}

// Extension functions for EventType mapping

fun CareportalEventType.titleResId(): TextRef = when (this) {
    CareportalEventType.BGCHECK        -> CoreUiStrings.careportal_bgcheck
    CareportalEventType.SENSOR_INSERT  -> CoreUiStrings.cgm_sensor_insert
    CareportalEventType.BATTERY_CHANGE -> CoreUiStrings.pump_battery_change
    CareportalEventType.NOTE           -> CoreUiStrings.careportal_note
    CareportalEventType.EXERCISE       -> CoreUiStrings.careportal_exercise
    CareportalEventType.QUESTION       -> CoreUiStrings.careportal_question
    CareportalEventType.ANNOUNCEMENT   -> CoreUiStrings.careportal_announcement
}

fun CareportalEventType.toElementType(): ElementType = when (this) {
    CareportalEventType.BGCHECK        -> ElementType.BG_CHECK
    CareportalEventType.SENSOR_INSERT  -> ElementType.SENSOR_INSERT
    CareportalEventType.BATTERY_CHANGE -> ElementType.BATTERY_CHANGE
    CareportalEventType.NOTE           -> ElementType.NOTE
    CareportalEventType.EXERCISE       -> ElementType.EXERCISE
    CareportalEventType.QUESTION       -> ElementType.QUESTION
    CareportalEventType.ANNOUNCEMENT   -> ElementType.ANNOUNCEMENT
}
