package app.aaps.ui.compose.quickWizard

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.objects.wizard.QuickWizardEntry
import app.aaps.core.objects.wizard.QuickWizardMode
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.icons.IcBolus
import app.aaps.core.ui.compose.icons.IcCarbs
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/** autoISF build: one quick bolus in the list: what it gives, when it is offered, and how the dose is found. */
@Composable
fun QuickWizardRow(
    entry: QuickWizardEntry,
    modifier: Modifier = Modifier,
    orderButtons: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val dateUtil = LocalDateUtil.current
    val fromTime = dateUtil.timeString(dateUtil.secondsOfTheDayToMillisecondsOfHoursAndMinutes(entry.validFrom()))
    val toTime = dateUtil.timeString(dateUtil.secondsOfTheDayToMillisecondsOfHoursAndMinutes(entry.validTo()))
    val (icon, color, way) = when (entry.mode()) {
        QuickWizardMode.INSULIN -> Triple(IcBolus, ElementType.INSULIN.color(), stringResource(UiStrings.quick_row_fixed))
        QuickWizardMode.CARBS   -> Triple(IcCarbs, ElementType.CARBS.color(), stringResource(UiStrings.quick_row_carbs_only))
        QuickWizardMode.WIZARD  -> Triple(ElementType.QUICK_WIZARD.icon(), ElementType.CARBS.color(), stringResource(UiStrings.quick_row_calculated))
    }
    ListRow(
        title = entry.buttonText().ifEmpty { "?" },
        modifier = modifier,
        icon = icon,
        iconTint = color,
        text = listOf(buildCarbsText(entry), stringResource(InterfacesStrings.values_with_dash, fromTime, toTime), way).joinToString(", "),
        trailing = orderButtons,
        onClick = onClick
    )
}

/**
 * Build detail text based on mode
 */
@Composable
private fun buildCarbsText(entry: QuickWizardEntry): String = when (entry.mode()) {
    QuickWizardMode.INSULIN -> stringResource(InterfacesStrings.format_insulin_units, entry.insulin())
    QuickWizardMode.CARBS, QuickWizardMode.WIZARD -> {
        val carbs = stringResource(InterfacesStrings.format_carbs, entry.carbs())
        if (entry.useEcarbs() == QuickWizardEntry.ALWAYS) {
            stringResource(UiStrings.values_with_plus, carbs, stringResource(InterfacesStrings.wizard_ecarbs, entry.carbs2(), entry.duration(), entry.time()))
        } else {
            carbs
        }
    }
}
