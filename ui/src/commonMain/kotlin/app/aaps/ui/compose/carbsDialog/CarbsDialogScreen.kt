package app.aaps.ui.compose.carbsDialog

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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.ui.ConfirmationLine
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.DateTimeSection
import app.aaps.core.ui.compose.LabeledSwitch
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.QuickAddButtons
import app.aaps.core.ui.compose.TimeOffsetRow
import app.aaps.core.ui.compose.bottomBarSafeArea
import app.aaps.core.ui.compose.clearFocusOnTap
import app.aaps.core.ui.compose.consumeOverscroll
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.preference.PreferenceSheetContent
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.EventDatePicker
import app.aaps.ui.compose.EventTimePicker
import app.aaps.ui.compose.components.BigNumberRow
import app.aaps.ui.compose.components.Choice
import app.aaps.ui.compose.components.ChoiceChips
import app.aaps.ui.compose.components.DialogBlock
import app.aaps.ui.compose.components.DialogStatusBar
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.graphs.BgInfoUiState
import app.aaps.ui.food.rememberMealPhotoCapture
import kotlinx.coroutines.flow.StateFlow

@Composable
fun CarbsDialogScreen(
    viewModel: CarbsDialogViewModel = metroViewModel(),
    carbsButtonsDef: PreferenceSubScreenDef,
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

    // Dialog states (rememberSaveable to survive rotation)
    var showNoAction by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showButtonSettings by rememberSaveable { mutableStateOf(false) }
    // The master's prepared confirmation (bolusId + its merged lines), set via the ShowConfirmation side effect.
    var confirmation by remember { mutableStateOf<Pair<Long, List<ConfirmationLine>>?>(null) }
    // autoISF build: meal calculator
    var showFoodPicker by rememberSaveable { mutableStateOf(false) }
    var photoFailure by remember { mutableStateOf<CarbsDialogViewModel.SideEffect.PhotoFailed?>(null) }
    val photoCapture = rememberMealPhotoCapture { viewModel.analysePhoto(it) }

    // Observe side effects
    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is CarbsDialogViewModel.SideEffect.ShowDeliveryError -> {
                    onShowDeliveryError(effect.comment)
                }

                is CarbsDialogViewModel.SideEffect.ShowNoActionDialog -> {
                    showNoAction = true
                }

                is CarbsDialogViewModel.SideEffect.ShowConfirmation -> {
                    confirmation = effect.bolusId to effect.lines
                }

                is CarbsDialogViewModel.SideEffect.PhotoFailed -> {
                    photoFailure = effect
                }
            }
        }
    }

    // Confirmation dialog — renders the MASTER's prepared lines (set via the ShowConfirmation side effect after prepare()).
    confirmation?.let { (bolusId, lines) ->
        ElementConfirmationDialog(
            elementType = ElementType.CARBS,
            lines = lines,
            onConfirm = {
                viewModel.commit(bolusId)
                confirmation = null
                onNavigateBack()
            },
            onDismiss = { confirmation = null }
        )
    }

    // No action dialog
    if (showNoAction) {
        ElementConfirmationDialog(
            elementType = ElementType.CARBS,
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

    photoFailure?.let { failure ->
        ElementConfirmationDialog(
            elementType = ElementType.CARBS,
            message = when {
                failure.offline          -> stringResource(UiStrings.meal_photo_offline)
                failure.detail.isBlank() -> stringResource(UiStrings.meal_photo_failed)
                else                     -> stringResource(UiStrings.meal_photo_error, failure.detail)
            },
            onConfirm = { photoFailure = null },
            onDismiss = { photoFailure = null }
        )
    }

    if (showFoodPicker) {
        FoodPickerSheet(
            repository = viewModel.mealRepository,
            onPick = { food, grams ->
                viewModel.addMealPart(food, grams)
                showFoodPicker = false
            },
            onDismiss = { showFoodPicker = false }
        )
    }

    // Carbs button settings bottom sheet
    if (showButtonSettings) {
        CarbsButtonSettingsSheet(
            settingsDef = carbsButtonsDef,
            onDismiss = {
                showButtonSettings = false
                viewModel.refreshCarbsButtons()
            }
        )
    }

    CarbsDialogContent(
        uiState = uiState,
        bgInfo = bgInfo,
        iob = iob,
        cob = cob,
        dateString = viewModel.dateUtil.dateString(uiState.eventTime),
        timeString = viewModel.dateUtil.timeString(uiState.eventTime),
        onHypoChange = viewModel::updateHypoTt,
        onEatingSoonChange = viewModel::updateEatingSoonTt,
        onActivityChange = viewModel::updateActivityTt,
        onCarbsChange = { viewModel.updateCarbs(it.toInt()) },
        onAddCarbs = viewModel::addCarbs,
        onTimeOffsetChange = { viewModel.updateTimeOffset(it.toInt()) },
        onAlarmChange = viewModel::updateAlarm,
        onDurationChange = { viewModel.updateDuration(it.toInt()) },
        onBolusReminderChange = viewModel::updateBolusReminder,
        onNotesChange = viewModel::updateNotes,
        onDateClick = { showDatePicker = true },
        onTimeClick = { showTimePicker = true },
        onSettingsClick = if (uiState.simpleMode) null else {
            { showButtonSettings = true }
        },
        onNavigateBack = onNavigateBack,
        onConfirmClick = { viewModel.prepareAndConfirm() },
        onClearMeal = viewModel::clearMeal,
        mealContent = { modifier ->
            MealCard(
                uiState = uiState,
                onAddFood = { showFoodPicker = true },
                onPhoto = if (uiState.photoAvailable) photoCapture else null,
                onRemovePart = viewModel::removeMealPart,
                onFatChange = viewModel::updateFat,
                onProteinChange = viewModel::updateProtein,
                modifier = modifier
            )
        }
    )
}

/**
 * @see CarbsDialogScreenPreview
 */
@Composable
internal fun CarbsDialogContent(
    uiState: CarbsDialogUiState,
    bgInfo: BgInfoUiState,
    iob: IobUiState,
    cob: CobUiState,
    dateString: String,
    timeString: String,
    onHypoChange: (Boolean) -> Unit,
    onEatingSoonChange: (Boolean) -> Unit,
    onActivityChange: (Boolean) -> Unit,
    onCarbsChange: (Double) -> Unit,
    onAddCarbs: (Int) -> Unit,
    onTimeOffsetChange: (Double) -> Unit,
    onAlarmChange: (Boolean) -> Unit,
    onDurationChange: (Double) -> Unit,
    onBolusReminderChange: (Boolean) -> Unit,
    onNotesChange: (String) -> Unit,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    onSettingsClick: (() -> Unit)?,
    onNavigateBack: () -> Unit,
    onConfirmClick: () -> Unit,
    /** autoISF build: the meal calculator, above the carbs */
    mealContent: @Composable (Modifier) -> Unit = {},
    onClearMeal: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current

    Scaffold(
        topBar = {
            Column {
                AapsTopAppBar(
                    title = { Text((stringResourceOrNull(ElementType.CARBS.label()) ?: "")) },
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
            }
        },
        bottomBar = {
            val hasAction = uiState.carbs != 0 || uiState.fpu != null || uiState.hypoTtChecked || uiState.eatingSoonTtChecked || uiState.activityTtChecked
            // autoISF build: "Record 20 g" says what pressing it does. "OK" does not, so a screen reader also gets
            // the verb then.
            val confirmText =
                if (uiState.carbs > 0) stringResource(UiStrings.button_record, stringResource(InterfacesStrings.format_carbs, uiState.carbs))
                else stringResource(if (hasAction) CoreUiStrings.confirm else UiStrings.button_enter_value)
            val confirmDescription = stringResource(CoreUiStrings.confirm)
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onConfirmClick()
                },
                enabled = hasAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomBarSafeArea()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { if (uiState.carbs <= 0) contentDescription = confirmDescription }
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(confirmText)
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
            // autoISF build: a target the dialog ticked itself must be seen without scrolling
            val tempTarget: @Composable () -> Unit = {
                // Left out for a role that may enter carbs but not set a target
                if (uiState.canSetTempTarget) TempTargetBlock(uiState, onHypoChange, onEatingSoonChange, onActivityChange)
            }
            if (uiState.autoHypo) tempTarget()

            // --- autoISF build: the carbs, as the main number ---
            DialogBlock {
                BigNumberRow(
                    labelRef = InterfacesStrings.carbs,
                    value = uiState.carbs.toDouble(),
                    onValueChange = onCarbsChange,
                    // Lower bound = -COB (can't remove more than is on board); at COB 0 the minimum is 0.
                    valueRange = (-uiState.cobLimit).toDouble()..uiState.maxCarbs.toDouble(),
                    step = 1.0,
                    valueFormat = NumberFormat.INTEGER,
                    unitLabel = CoreUiStrings.shortgramm,
                    showName = false
                )
                // Removing carbs (negative): show the COB-bounded limit so the user understands why it can't go lower.
                if (uiState.carbs < 0) {
                    Text(
                        text = stringResource(CoreUiStrings.carbs_removal_cob_limit, uiState.cobLimit),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (uiState.mealParts.isNotEmpty()) {
                    Text(
                        text = stringResource(UiStrings.carbs_meal_sum_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onClearMeal) { Text(stringResource(UiStrings.carbs_meal_clear)) }
                }
                QuickAddButtons(
                    increment1 = uiState.carbsButtonIncrement1,
                    increment2 = uiState.carbsButtonIncrement2,
                    increment3 = uiState.carbsButtonIncrement3,
                    onAddCarbs = onAddCarbs
                )
            }

            // --- autoISF build: meal calculator ---
            if (uiState.carbs >= 0) DialogBlock { mealContent(Modifier.fillMaxWidth()) }

            // --- When the carbs are eaten and how long they take ---
            DialogBlock {
                CarbTimeChoice(uiState, dateString, timeString, onTimeOffsetChange, onAlarmChange, onDateClick, onTimeClick)
                DurationChoice(uiState, onDurationChange)
            }

            if (!uiState.autoHypo) tempTarget()

            if (uiState.showBolusReminder || uiState.showNotesFromPreferences) DialogBlock {
                if (uiState.showBolusReminder) {
                    LabeledSwitch(
                        label = stringResource(CoreUiStrings.bolus_reminder),
                        checked = uiState.bolusReminderChecked,
                        onCheckedChange = onBolusReminderChange
                    )
                }
                if (uiState.showNotesFromPreferences) {
                    TextField(
                        value = uiState.notes,
                        onValueChange = onNotesChange,
                        label = { Text(stringResource(CoreUiStrings.notes_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        maxLines = 3
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** autoISF build: the temporary target that goes with the carbs, one choice */
@Composable
private fun TempTargetBlock(
    uiState: CarbsDialogUiState,
    onHypoChange: (Boolean) -> Unit,
    onEatingSoonChange: (Boolean) -> Unit,
    onActivityChange: (Boolean) -> Unit
) {
    DialogBlock {
        Text(stringResource(UiStrings.add_temp_target), style = MaterialTheme.typography.titleSmall)
        ChoiceChips(
            listOf(
                Choice(
                    text = stringResource(UiStrings.carbs_tt_none),
                    selected = !uiState.hypoTtChecked && !uiState.eatingSoonTtChecked && !uiState.activityTtChecked,
                    onClick = {
                        if (uiState.hypoTtChecked) onHypoChange(false)
                        if (uiState.eatingSoonTtChecked) onEatingSoonChange(false)
                        if (uiState.activityTtChecked) onActivityChange(false)
                    }
                ),
                Choice(
                    text = stringResource(CoreUiStrings.hypo),
                    selected = uiState.hypoTtChecked,
                    description = stringResource(UiStrings.start_hypo_tt),
                    onClick = { onHypoChange(true) }
                ),
                Choice(
                    text = stringResource(CoreUiStrings.eatingsoon),
                    selected = uiState.eatingSoonTtChecked,
                    description = stringResource(UiStrings.start_eating_soon_tt),
                    onClick = { onEatingSoonChange(true) }
                ),
                Choice(
                    text = stringResource(CoreUiStrings.activity),
                    selected = uiState.activityTtChecked,
                    description = stringResource(UiStrings.start_activity_tt),
                    onClick = { onActivityChange(true) }
                )
            )
        )
    }
}

/** autoISF build: the usual carb times as chips. Any other time, the date and the alarm are behind "Other time". */
@Composable
private fun CarbTimeChoice(
    uiState: CarbsDialogUiState,
    dateString: String,
    timeString: String,
    onTimeOffsetChange: (Double) -> Unit,
    onAlarmChange: (Boolean) -> Unit,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit
) {
    var otherPicked by rememberSaveable { mutableStateOf(false) }
    val offset = uiState.timeOffsetMinutes
    val isPreset = if (offset == 0) !uiState.eventTimeChanged else offset in CARB_TIME_PRESETS
    val other = otherPicked || !isPreset

    Text(stringResource(UiStrings.carbs_when), style = MaterialTheme.typography.titleSmall)
    val presets = listOf(0) + CARB_TIME_PRESETS
    ChoiceChips(
        presets.map { minutes ->
            Choice(
                text = if (minutes == 0) stringResource(CoreUiStrings.carb_time_now)
                else stringResource(CoreUiStrings.value_with_plus_sign, stringResource(CoreUiStrings.format_mins, minutes)),
                selected = !other && offset == minutes,
                // Carbs that are removed cannot be later than now
                enabled = minutes == 0 || uiState.carbs >= 0,
                onClick = {
                    otherPicked = false
                    onTimeOffsetChange(minutes.toDouble())
                }
            )
        } + Choice(text = stringResource(UiStrings.carbs_time_other), selected = other, onClick = { otherPicked = true })
    )
    if (other) {
        TimeOffsetRow(
            labelRef = CoreUiStrings.wizard_carb_time,
            offsetMinutes = offset,
            onOffsetChange = { onTimeOffsetChange(it.toDouble()) },
            alarmChecked = uiState.alarmChecked,
            onAlarmChange = onAlarmChange,
            resolvedTimeText = if (offset != 0) timeString else null,
            // Negative carbs (COB removal) can't be future-dated — cap the forward range at 0 (now).
            offsetRange = -7 * 24 * 60..(if (uiState.carbs < 0) 0 else 12 * 60),
            dateTimeContent = {
                DateTimeSection(
                    dateString = dateString,
                    timeString = timeString,
                    eventTimeChanged = uiState.eventTimeChanged,
                    onDateClick = onDateClick,
                    onTimeClick = onTimeClick
                )
            }
        )
    } else if (offset > 0) {
        // A later time turns the alarm on, so it must be in sight
        LabeledSwitch(
            label = stringResource(CoreUiStrings.wizard_set_alarm),
            checked = uiState.alarmChecked,
            onCheckedChange = onAlarmChange
        )
    }
}

/** autoISF build: how long the carbs take, in hours. Longer than the chips offer is behind "More". */
@Composable
private fun DurationChoice(uiState: CarbsDialogUiState, onDurationChange: (Double) -> Unit) {
    var morePicked by rememberSaveable { mutableStateOf(false) }
    val duration = uiState.durationHours
    val more = morePicked || duration > DURATION_CHIPS
    val hourUnit = stringResource(InterfacesStrings.shorthour)

    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(CoreUiStrings.duration_label), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(CoreUiStrings.value_with_unit, duration.toString(), hourUnit),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    ChoiceChips(
        (0..DURATION_CHIPS).map { hours ->
            Choice(
                text = if (hours == 0) "0" else stringResource(CoreUiStrings.value_with_unit, hours.toString(), hourUnit),
                selected = !more && duration == hours,
                onClick = {
                    morePicked = false
                    onDurationChange(hours.toDouble())
                }
            )
        } + Choice(text = stringResource(UiStrings.carbs_duration_more), selected = more, onClick = { morePicked = true })
    )
    if (more) {
        NumberInputRow(
            labelRef = CoreUiStrings.duration_label,
            value = duration.toDouble(),
            onValueChange = onDurationChange,
            valueRange = 0.0..uiState.maxCarbsDurationHours.toDouble(),
            step = 1.0,
            valueFormat = NumberFormat.INTEGER,
            unitLabel = InterfacesStrings.shorthour
        )
    }
}

private val CARB_TIME_PRESETS = listOf(15, 30)
private const val DURATION_CHIPS = 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CarbsButtonSettingsSheet(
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
