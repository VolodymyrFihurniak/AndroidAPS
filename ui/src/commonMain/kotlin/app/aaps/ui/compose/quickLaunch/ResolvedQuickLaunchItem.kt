package app.aaps.ui.compose.quickLaunch

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.icons.IcBolus
import app.aaps.core.ui.compose.icons.IcCarbs
import app.aaps.core.ui.compose.icons.IcTtActivity
import app.aaps.core.ui.compose.icons.IcTtEatingSoon
import app.aaps.core.ui.compose.icons.IcTtHypo
import app.aaps.core.ui.compose.navigation.color

/** A shortcut of the user with what is shown for it. autoISF build: the shortcuts are in the "Add" sheet. */
@Immutable
data class ResolvedQuickLaunchItem(
    val action: QuickLaunchAction,
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val description: String? = null
)

/** The colour of the icon of a shortcut: that of what it opens. */
@Composable
internal fun resolveItemColor(item: ResolvedQuickLaunchItem): Color {
    val action = item.action
    if (action is QuickLaunchAction.QuickWizardAction) return when (item.icon) {
        IcBolus -> ElementType.INSULIN.color()
        IcCarbs -> ElementType.CARBS.color()
        else    -> ElementType.QUICK_WIZARD.color()
    }
    if (action is QuickLaunchAction.TempTargetPreset) {
        val colors = AapsTheme.generalColors
        return when (item.icon) {
            IcTtActivity   -> colors.ttActivity
            IcTtEatingSoon -> colors.ttEatingSoon
            IcTtHypo       -> colors.ttHypoglycemia
            else            -> colors.ttCustom
        }
    }
    return action.elementType?.color() ?: MaterialTheme.colorScheme.primary
}
