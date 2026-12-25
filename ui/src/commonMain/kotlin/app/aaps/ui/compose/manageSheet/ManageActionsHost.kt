package app.aaps.ui.compose.manageSheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.compose.dialogs.ElementConfirmationDialog

/**
 * Renders the confirmation dialog for cancelling a temp basal or an extended bolus and reports their errors.
 *
 * Cancel goes through the master via [ManageViewModel.cancelTempBasal] / [ManageViewModel.cancelExtendedBolus]:
 * the master prepares + authors the confirmation, the user confirms its lines here, and [ManageViewModel.commitCancel]
 * applies it (signed round-trip on a client, local on a master).
 *
 * autoISF build: the buttons that start these actions are in the "Add" sheet. This part stays at the level of the
 * screen, so the dialog can show after the sheet is closed.
 */
@Composable
fun ManageActionsHost(
    manageViewModel: ManageViewModel,
    onActionsError: (String, String) -> Unit
) {
    // The master's prepared cancel confirmation (element type + bolusId + its lines + round-trip label), set via the
    // ShowConfirmation side effect.
    var confirmation by remember { mutableStateOf<ManageViewModel.SideEffect.ShowConfirmation?>(null) }

    LaunchedEffect(Unit) {
        manageViewModel.sideEffect.collect { effect ->
            when (effect) {
                is ManageViewModel.SideEffect.ShowConfirmation -> confirmation = effect
                is ManageViewModel.SideEffect.ShowError        -> onActionsError(effect.comment, effect.elementType.deliveryErrorTitle())
            }
        }
    }

    // Confirmation dialog — renders the MASTER's prepared lines; confirm commits the parked cancel exactly once.
    confirmation?.let { c ->
        ElementConfirmationDialog(
            elementType = c.elementType,
            lines = c.lines,
            onConfirm = {
                manageViewModel.commitCancel(c.bolusId, c.elementType, c.label)
                confirmation = null
            },
            onDismiss = { confirmation = null }
        )
    }
}

/** Alarm title for a failed cancel relay, by action — mirrors the previous per-button titles. */
private fun ElementType.deliveryErrorTitle(): String = when (this) {
    ElementType.EXTENDED_BOLUS -> "Extended bolus delivery error"
    else                       -> "Temp basal delivery error"
}
