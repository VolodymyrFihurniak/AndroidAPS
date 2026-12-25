package app.aaps.ui.compose.insulinManagement

import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.aaps.core.data.model.ICfg
import app.aaps.core.interfaces.insulin.ConcentrationType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/** autoISF build: one insulin in the list. "Peak 75 min, lasts 8 h, U100" says which number is which, on screen and aloud. */
@Composable
fun InsulinRow(
    iCfg: ICfg,
    isActive: Boolean,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    ListRow(
        title = iCfg.insulinLabel,
        modifier = modifier.semantics { selected = isSelected },
        leading = { RadioButton(selected = isSelected, onClick = null) },
        text = stringResource(
            UiStrings.insulin_row,
            stringResource(CoreUiStrings.format_mins, iCfg.peak),
            stringResource(CoreUiStrings.format_hours, iCfg.dia),
            stringResource(ConcentrationType.fromDouble(iCfg.concentration).label)
        ),
        value = if (isActive) stringResource(UiStrings.row_in_use) else null,
        opensPage = false,
        onClick = onClick
    )
}
