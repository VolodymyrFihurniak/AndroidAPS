package app.aaps.ui.compose.extendedBolusDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.ui.ConfirmationLine
import app.aaps.core.data.ui.ConfirmationRole
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.NoticeCard
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.bottomBarSafeArea
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.components.GlucoseStrip

@Composable
fun ExtendedBolusDialogScreen(
    viewModel: ExtendedBolusDialogViewModel = metroViewModel(),
    onNavigateBack: () -> Unit,
    onShowDeliveryError: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // The master's prepared confirmation (bolusId + its lines), set via the ShowConfirmation side effect.
    var confirmation by remember { mutableStateOf<Pair<Long, List<ConfirmationLine>>?>(null) }
    var showNoAction by rememberSaveable { mutableStateOf(false) }

    // Observe side effects
    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is ExtendedBolusDialogViewModel.SideEffect.ShowDeliveryError -> onShowDeliveryError(effect.comment)
                is ExtendedBolusDialogViewModel.SideEffect.ShowNoActionDialog -> showNoAction = true
                is ExtendedBolusDialogViewModel.SideEffect.ShowConfirmation -> confirmation = effect.bolusId to effect.lines
            }
        }
    }

    // Confirmation dialog — renders the MASTER's prepared lines (set via ShowConfirmation after prepare()).
    confirmation?.let { (bolusId, lines) ->
        ElementConfirmationDialog(
            elementType = ElementType.EXTENDED_BOLUS,
            // autoISF build: the warning stands on the page, so it is said once more where the dose is confirmed
            lines = if (uiState.showLoopStopWarning) lines + ConfirmationLine(ConfirmationRole.WARNING, stringResource(UiStrings.extended_bolus_stops_loop)) else lines,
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
            elementType = ElementType.EXTENDED_BOLUS,
            message = stringResource(CoreUiStrings.no_action_selected),
            onConfirm = { showNoAction = false },
            onDismiss = { showNoAction = false }
        )
    }

    ExtendedBolusDialogContent(
        uiState = uiState,
        onInsulinChange = viewModel::updateInsulin,
        onDurationChange = viewModel::updateDuration,
        onNavigateBack = onNavigateBack,
        onConfirmClick = { viewModel.prepareAndConfirm() }
    )
}

/**
 * @see ExtendedBolusDialogPreview
 */
@Composable
internal fun ExtendedBolusDialogContent(
    uiState: ExtendedBolusDialogUiState,
    onInsulinChange: (Double) -> Unit,
    onDurationChange: (Double) -> Unit,
    onNavigateBack: () -> Unit,
    onConfirmClick: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    Scaffold(
        topBar = {
            Column {
                AapsTopAppBar(
                    title = { Text((stringResourceOrNull(ElementType.EXTENDED_BOLUS.label()) ?: "")) },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(CoreUiStrings.close)
                            )
                        }
                    },
                    actions = {}
                )
                GlucoseStrip()
            }
        },
        bottomBar = {
            // One text for both the visible label and the screen reader, so the two cannot drift apart.
            // A Button merges its children, so the description must carry the amount too.
            val confirmText =
                if (uiState.insulin > 0.0) stringResource(CoreUiStrings.confirm_give, stringResource(InterfacesStrings.format_insulin_units, uiState.insulin)) // autoISF build: with the verb
                else stringResource(UiStrings.button_enter_value)
            val confirmDescription =
                stringResource(CoreUiStrings.confirm)
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onConfirmClick()
                },
                enabled = uiState.insulin > 0.0 && !uiState.isPreparing,
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomBarSafeArea()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { if (uiState.insulin <= 0.0) contentDescription = confirmDescription }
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
        val itemModifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 8.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // autoISF build: on the page, not a question over it. It stays in view while the dose is set.
            if (uiState.showLoopStopWarning)
                NoticeCard(
                    icon = Icons.Filled.Warning,
                    title = stringResource(UiStrings.extended_bolus_stops_loop),
                    text = stringResource(UiStrings.extended_bolus_stops_loop_text),
                    warning = true
                )
            // Single card: insulin + duration
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AapsSpacing.large),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    NumberInputRow(
                        labelRef = CoreUiStrings.overview_insulin_label,
                        value = uiState.insulin,
                        onValueChange = onInsulinChange,
                        valueRange = uiState.minInsulin..uiState.maxInsulin,
                        step = uiState.extendedStep,
                        valueFormat = NumberFormat.DECIMAL_2,
                        unitLabel = CoreUiStrings.insulin_unit_shortname,
                        modifier = itemModifier
                    )

                    NumberInputRow(
                        labelRef = CoreUiStrings.duration,
                        value = uiState.durationMinutes,
                        onValueChange = onDurationChange,
                        valueRange = uiState.extendedDurationStep..uiState.extendedMaxDuration,
                        step = uiState.extendedDurationStep,
                        valueFormat = NumberFormat.INTEGER,
                        unitLabel = CoreUiStrings.units_min,
                        modifier = itemModifier
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
