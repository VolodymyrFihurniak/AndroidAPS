package app.aaps.ui.compose.notificationsSheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.notifications.NotificationLevel
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/**
 * autoISF build: the bell of the header. It is there only while there are notifications. Its badge has the colour of
 * the most urgent one. It was a round button over the graph before.
 */
@Composable
fun NotificationBell(
    notificationCount: Int,
    highestLevel: NotificationLevel?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** autoISF build: on the glucose board the badge has the colours of the board. The urgency is in the sheet and spoken. */
    badgeColor: Color? = null,
    badgeContentColor: Color? = null
) {
    if (notificationCount <= 0) return
    // A screen reader heard only "3, button": the bell had no name and the urgency was only the
    // colour. Now "Notifications: 3, button", plus "critical" / "warning" when one needs attention.
    val spoken = stringResource(UiStrings.a11y_notifications, notificationCount)
    val urgency = highestLevel?.toDescription()?.let { stringResource(it) }

    // Not an IconButton: that one cuts its content to a circle, and the badge of a two digit count or with a big font
    // lost its edge, and part of the number.
    Box(
        contentAlignment = Alignment.Center,
        modifier = (if (urgency != null) modifier.semantics { stateDescription = urgency } else modifier)
            .size(BELL_SIZE)
            .clickable(interactionSource = null, indication = ripple(bounded = false, radius = BELL_SIZE / 2), role = Role.Button, onClick = onClick)
    ) {
        val density = LocalDensity.current
        BadgedBox(
            badge = {
                // The number does not follow the biggest system fonts, else the badge covers the bell
                CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_BADGE_FONT_SCALE))) {
                    Badge(
                        containerColor = badgeColor ?: highestLevel?.toColor() ?: AapsTheme.generalColors.notificationInfo,
                        contentColor = badgeContentColor ?: AapsTheme.generalColors.onNotification
                    ) {
                        // The count is part of the spoken name below.
                        Text(text = notificationCount.toString(), modifier = Modifier.clearAndSetSemantics { })
                    }
                }
            }
        ) {
            Icon(
                imageVector = Icons.Default.Notifications,
                contentDescription = spoken
            )
        }
    }
}

private val BELL_SIZE = 48.dp
private const val MAX_BADGE_FONT_SCALE = 1.3f
