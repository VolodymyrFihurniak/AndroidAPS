package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.FitText

/**
 * autoISF build: the bar of the home screen. Its five places never change: Home, the treatment log, the "+" in the
 * middle, Statistics and Manage. Before, one place showed whatever was urgent (permissions, a pump to set up, scenes),
 * so the same spot opened something else from day to day, and there was no button that leads home. What is urgent is
 * now said in words under the glucose board, see `AttentionList`.
 *
 * It stays on all four pages and marks the one that is open. The log and the statistics are screens of their own, they
 * have it from [PlaceBar].
 *
 * Every label has one line and one size. The bar does not follow a big system font, five buttons do not fit then, and
 * a label that is still too long gets smaller (`FitText`) instead of breaking in the middle of a word.
 */
@Composable
fun MainNavigationBar(
    onHomeClick: () -> Unit,
    onManageClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** On a client that is not paired nothing can be entered. Always true on master. */
    masterOrPairedClient: Boolean = true,
    /** autoISF build: the treatment history needs a profile */
    treatmentsHistoryEnabled: Boolean = true,
    /** The "+" button in the middle of the bar, which opens the treatments sheet. Null leaves it out. */
    onTreatmentClick: (() -> Unit)? = null,
    onNavigate: (NavigationRequest) -> Unit = {},
    /** The page that is open. Its button does nothing, except Home, which closes the search as well. */
    place: MainPlace = MainPlace.HOME,
    /** The user has shortcuts. They are behind the "+", so it stays for a role with no treatments. */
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
    val lineColor = MaterialTheme.colorScheme.outlineVariant

    // A client whose role cannot use what a button opens does not get the button: the master would refuse it.
    val role = LocalClientRole.current
    val showTreatmentsSheet = onTreatmentClick != null && (hasShortcuts || (masterOrPairedClient && role.allows(ElementType.TREATMENT.role)))

    // The labels do not grow with the system font. Five buttons cannot take more on a phone.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = minOf(density.fontScale, MAX_LABEL_FONT_SCALE))) {
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            // Flat, with a line over it: the raised bar got a grey of its own that nothing else has
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0),
            modifier = modifier.drawBehind { drawLine(lineColor, Offset.Zero, Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
        ) {
            // 1. Home
            BarItem(
                icon = Icons.Outlined.Home,
                label = stringResource(UiStrings.nav_home),
                onClick = onHomeClick,
                colors = navColors,
                selected = place == MainPlace.HOME
            )
            // 2. The treatment log. It needs a profile.
            BarItem(
                icon = ElementType.TREATMENTS.icon(),
                label = stringResource(UiStrings.nav_treatments_log),
                onClick = { if (place != MainPlace.LOG) onNavigate(NavigationRequest.Element(ElementType.TREATMENTS)) },
                colors = navColors,
                selected = place == MainPlace.LOG,
                enabled = treatmentsHistoryEnabled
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
                label = { FitText(stringResource(CoreUiStrings.add), MaterialTheme.typography.labelMedium, LocalContentColor.current, LABEL_EDGE) },
                colors = navColors
            )

            // 4. Statistics
            BarItem(
                icon = ElementType.STATISTICS.icon(),
                label = stringResource(CoreUiStrings.statistics),
                onClick = { if (place != MainPlace.STATISTICS) onNavigate(NavigationRequest.Element(ElementType.STATISTICS)) },
                colors = navColors,
                selected = place == MainPlace.STATISTICS
            )
            // 5. Manage, the menu of the app
            BarItem(
                icon = Icons.Default.Tune,
                label = stringResource(CoreUiStrings.manage),
                onClick = onManageClick,
                colors = navColors,
                selected = place == MainPlace.MANAGE
            )
        }
    }
}

/** One place of the bar: an icon and a label of one line. */
@Composable
private fun RowScope.BarItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    colors: NavigationBarItemColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false
) {
    NavigationBarItem(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
        icon = {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ICON_SIZE))
        },
        // The colour of the slot (grey, red for a warning, dimmed when disabled), because FitText does not take it itself
        label = { FitText(label, MaterialTheme.typography.labelMedium, LocalContentColor.current, LABEL_EDGE) },
        colors = colors
    )
}

/** autoISF build: the labels do not follow a system font bigger than this. Five buttons would not fit. */
private const val MAX_LABEL_FONT_SCALE = 1.0f

private val ICON_SIZE = 24.dp

/** autoISF build: the "+" is a pill of the size of the M3 indicator, painted behind a normal icon slot. */
private val TREATMENT_PILL_WIDTH = 56.dp
private val TREATMENT_PILL_HEIGHT = 32.dp

/** autoISF build: on a small screen the label of the last button touched the edge of the screen. */
private val LABEL_EDGE = Modifier.padding(horizontal = 1.dp)
