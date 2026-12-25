package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.icons.IcAutomation
import app.aaps.core.ui.compose.icons.Pump
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.FitText

/**
 * autoISF build: the bar of the home screen. It has five places that never move: the treatment log, Statistics,
 * the "+" in the middle, one changing place (see below) and Manage. Before, the number of buttons and the place of the
 * "+" depended on how many setup buttons were visible, so the bar rearranged itself each time one of them went away,
 * for example when the objectives were finished.
 *
 * The fourth place shows the first of these that applies: a loop request waits, the glucose source has a problem,
 * permissions are missing, the pump needs setup, objectives are not finished, scenes exist. When none applies it
 * shows the history. When the first one goes away, the next one shows up.
 *
 * Manage is a page over the home screen, not a screen of its own: the bar stays, with Manage marked as chosen.
 *
 * Every label has one line and one size. The bar does not follow a big system font, five buttons do not fit then, and
 * a label that is still too long gets smaller (`FitText`) instead of breaking in the middle of a word.
 */
@Composable
fun MainNavigationBar(
    onManageClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** On a client, hide the mutating nav button (Scenes) until paired. Always true on master. */
    masterOrPairedClient: Boolean = true,
    /** autoISF build: the treatment history needs a profile */
    treatmentsHistoryEnabled: Boolean = true,
    /**
     * autoISF build: the "+" button in the middle of the bar, which opens the treatments sheet. Null leaves it out.
     */
    onTreatmentClick: (() -> Unit)? = null,
    onAutomationClick: () -> Unit = {},
    /** Total scenes + automation items defined — drives whether the nav button is shown at all. */
    automationTotal: Int = 0,
    /** Subset of [automationTotal] that the user can activate right now — drives the badge. */
    automationCount: Int = 0,
    pumpSetupPlugin: PluginBase? = null,
    bgSetupPlugin: PluginBase? = null,
    bgQualityBadgeIcon: ImageVector? = null,
    bgQualityBadgeTint: Color = Color.Unspecified,
    bgQualityBadgeDescription: String? = null,
    objectivesSetupPlugin: PluginBase? = null,
    objectivesProgressText: String? = null,
    /**
     * What [objectivesProgressText] means, in words. The badge glyph "9/10" cannot be spoken (see
     * [badgeState]), so the progress has to arrive here already worded by the caller that owns the
     * two counts.
     */
    objectivesProgressDescription: String? = null,
    onNavigate: (NavigationRequest) -> Unit = {},
    permissionsMissing: Boolean = false,
    onPermissionsClick: () -> Unit = {},
    loopActionAvailable: Boolean = false,
    onLoopActionClick: () -> Unit = {},
    /** autoISF build: the Manage page is open */
    manageSelected: Boolean = false,
    /** autoISF build: the user has shortcuts. They are behind the "+", so it stays for a role with no treatments. */
    hasShortcuts: Boolean = false
) {
    val navColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val plusColor = MaterialTheme.colorScheme.primary

    // A client whose role cannot use what a button opens does not get the button: the master would refuse it.
    val role = LocalClientRole.current
    val showTreatmentsSheet = onTreatmentClick != null && (hasShortcuts || (masterOrPairedClient && role.allows(ElementType.TREATMENT.role)))
    val showScenes = masterOrPairedClient && role.allows(ElementType.SCENE.role) && automationTotal > 0

    // The labels do not grow with the system font. Five buttons cannot take more on a phone.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = minOf(density.fontScale, MAX_LABEL_FONT_SCALE))) {
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            windowInsets = WindowInsets(0),
            modifier = modifier
        ) {
            // 1. The treatment log. It needs a profile.
            BarItem(
                icon = ElementType.TREATMENTS.icon(),
                label = stringResource(UiStrings.nav_treatments_log),
                onClick = { onNavigate(NavigationRequest.Element(ElementType.TREATMENTS)) },
                colors = navColors,
                enabled = treatmentsHistoryEnabled
            )
            // 2. Statistics
            BarItem(
                icon = ElementType.STATISTICS.icon(),
                label = stringResource(CoreUiStrings.statistics),
                onClick = { onNavigate(NavigationRequest.Element(ElementType.STATISTICS)) },
                colors = navColors
            )
            // 3. The "+" opens the treatments sheet. It is always in the middle.
            if (showTreatmentsSheet && onTreatmentClick != null) NavigationBarItem(
                selected = false,
                onClick = onTreatmentClick,
                // The pill is painted behind an icon slot of 24 dp, like the other icons. Its size does not count in the
                // layout, so its label stands on the same line as the others. 56 x 32 dp is the size of the M3 indicator.
                icon = {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(ICON_SIZE)
                            .drawBehind {
                                val pill = Size(TREATMENT_PILL_WIDTH.toPx(), TREATMENT_PILL_HEIGHT.toPx())
                                drawRoundRect(
                                    color = plusColor,
                                    topLeft = Offset((size.width - pill.width) / 2, (size.height - pill.height) / 2),
                                    size = pill,
                                    cornerRadius = CornerRadius(TREATMENT_PILL_HEIGHT.toPx() / 2)
                                )
                            }
                    ) {
                        Icon(imageVector = Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(ICON_SIZE))
                    }
                },
                label = { FitText(stringResource(CoreUiStrings.add), MaterialTheme.typography.labelMedium, LocalContentColor.current) },
                colors = navColors
            )

            // 4. The place that shows what needs the user now. The first that applies wins.
            val bgIcon = bgSetupPlugin?.pluginDescription?.icon
            val objectivesIcon = objectivesSetupPlugin?.pluginDescription?.icon
            when {
                // A suggestion of the open loop waits. The badge is a constant "1", spoken so it matches.
                loopActionAvailable                    -> BarItem(
                    icon = Icons.Default.PlayCircle,
                    label = stringResource(UiStrings.loop_accept_nav_label),
                    onClick = onLoopActionClick,
                    colors = navColors,
                    modifier = Modifier.badgeState(stringResource(UiStrings.a11y_badge_available, 1)),
                    badge = { Badge(containerColor = AapsTheme.generalColors.statusNormal, contentColor = Color.Black) { Text(text = "1") } }
                )

                // The BG quality check reports FLAT or DOUBLED
                bgSetupPlugin != null && bgIcon != null -> BarItem(
                    icon = bgIcon,
                    label = bgSetupPlugin.pluginDescription.pluginName?.let { stringResource(it) } ?: bgSetupPlugin.name,
                    onClick = { onNavigate(NavigationRequest.Plugin(bgSetupPlugin::class.simpleName.orEmpty())) },
                    colors = navColors,
                    // The quality problem, or a bare "action needed" when the badge is only an exclamation mark.
                    // It is set here because Material3 clears the semantics of the icon slot, so a description
                    // inside the badge is never spoken.
                    modifier = Modifier.badgeState(bgQualityBadgeDescription ?: stringResource(UiStrings.a11y_badge_attention)),
                    badge = {
                        if (bgQualityBadgeIcon != null) {
                            Badge(containerColor = Color.Transparent) {
                                // Decorative here: its meaning is on the item as a state.
                                Icon(imageVector = bgQualityBadgeIcon, contentDescription = null, tint = bgQualityBadgeTint, modifier = Modifier.size(BADGE_ICON_SIZE))
                            }
                        } else {
                            Badge { Text("!") }
                        }
                    }
                )

                // The badge is a bare dot, so there is nothing to read even in the unmerged tree
                permissionsMissing                     -> BarItem(
                    icon = Icons.Default.GppMaybe,
                    label = stringResource(UiStrings.permission_nav_label),
                    onClick = onPermissionsClick,
                    colors = navColors.copy(
                        unselectedIconColor = MaterialTheme.colorScheme.error,
                        unselectedTextColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.badgeState(stringResource(UiStrings.a11y_badge_attention)),
                    badge = { Badge() }
                )

                // The pump is not initialized and its plugin has a setup screen
                pumpSetupPlugin != null                -> BarItem(
                    icon = pumpSetupPlugin.pluginDescription.icon ?: Pump,
                    label = pumpSetupPlugin.pluginDescription.pluginName?.let { stringResource(it) } ?: pumpSetupPlugin.name,
                    onClick = { onNavigate(NavigationRequest.Plugin(pumpSetupPlugin::class.simpleName.orEmpty())) },
                    colors = navColors,
                    modifier = Modifier.badgeState(stringResource(UiStrings.a11y_badge_attention)),
                    badge = { Badge { Text("!") } }
                )

                // Some objective is not accomplished yet
                objectivesSetupPlugin != null && objectivesIcon != null -> BarItem(
                    icon = objectivesIcon,
                    label = objectivesSetupPlugin.pluginDescription.pluginName?.let { stringResource(it) } ?: objectivesSetupPlugin.name,
                    onClick = { onNavigate(NavigationRequest.Plugin(objectivesSetupPlugin::class.simpleName.orEmpty())) },
                    colors = navColors,
                    // "9 of 10 done", so a blind user hears why this button is on the screen at all
                    modifier = Modifier.badgeState(objectivesProgressDescription ?: stringResource(UiStrings.a11y_badge_attention)),
                    badge = {
                        Badge(containerColor = AapsTheme.generalColors.statusWarning, contentColor = Color.Black) { Text(text = objectivesProgressText ?: "!") }
                    }
                )

                // Scenes exist. The badge counts only the items the user can act on right now, the others are dimmed
                // with a reason inside the sheet.
                showScenes                             -> BarItem(
                    icon = IcAutomation,
                    label = stringResource(CoreUiStrings.scenes),
                    onClick = onAutomationClick,
                    colors = navColors,
                    modifier = Modifier.badgeState(if (automationCount > 0) stringResource(UiStrings.a11y_badge_available, automationCount) else null),
                    badge = {
                        if (automationCount > 0) {
                            Badge(containerColor = AapsTheme.generalColors.statusNormal, contentColor = Color.Black) { Text(text = automationCount.toString()) }
                        }
                    }
                )

                else                                   -> BarItem(
                    icon = ElementType.HISTORY_BROWSER.icon(),
                    label = stringResource(UiStrings.nav_history),
                    onClick = { onNavigate(NavigationRequest.Element(ElementType.HISTORY_BROWSER)) },
                    colors = navColors
                )
            }

            // 5. Manage, the menu of the app
            BarItem(
                icon = Icons.Default.ManageAccounts,
                label = stringResource(CoreUiStrings.manage),
                onClick = onManageClick,
                colors = navColors,
                selected = manageSelected
            )
        }
    }
}

/** One place of the bar: an icon with an optional badge and a label of one line. */
@Composable
private fun RowScope.BarItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    colors: NavigationBarItemColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    badge: (@Composable BoxScope.() -> Unit)? = null,
    selected: Boolean = false
) {
    NavigationBarItem(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
        icon = {
            if (badge == null) Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ICON_SIZE))
            else BadgedBox(badge = badge) { Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ICON_SIZE)) }
        },
        // The colour of the slot (grey, red for a warning, dimmed when disabled), because FitText does not take it itself
        label = { FitText(label, MaterialTheme.typography.labelMedium, LocalContentColor.current) },
        colors = colors
    )
}

/**
 * Speaks what a navigation button's badge shows, or changes nothing when there is no badge.
 *
 * None of the badges in this bar can be read by a screen reader. Material3's `NavigationBarItem`
 * wraps its whole icon slot in `clearAndSetSemantics {}` whenever a label is shown, and every item
 * here has a label, so the badge - the count, the progress, the dot - is dropped from the semantics
 * tree before it ever reaches the user. A blind user heard "Objectives" with no idea why it was
 * there, and the quality badge beside the glucose source was silent in the same way even though
 * someone had already given it a description.
 *
 * [stateDescription] rather than a content description, because this modifier lands on the
 * selectable node outside the cleared slot: a content description there is announced *before* the
 * item's own name instead of replacing it, which stutters the name, and clearing semantics would
 * take the click with it. No item with a badge is ever selected, so nothing is given up by
 * setting a state - on a genuinely selectable item this would need to keep the framework's
 * "Selected" as well.
 */
private fun Modifier.badgeState(state: String?): Modifier =
    if (state != null) semantics { stateDescription = state } else this

/** autoISF build: the labels do not follow a system font bigger than this. Five buttons would not fit. */
private const val MAX_LABEL_FONT_SCALE = 1.0f

private val ICON_SIZE = 24.dp
private val BADGE_ICON_SIZE = 16.dp

/** autoISF build: the "+" is a pill of the size of the M3 indicator, painted behind a normal icon slot. */
private val TREATMENT_PILL_WIDTH = 56.dp
private val TREATMENT_PILL_HEIGHT = 32.dp
