package app.aaps.ui.compose.notificationsSheet

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
    modifier: Modifier = Modifier
) {
    if (notificationCount <= 0) return
    // A screen reader heard only "3, button": the bell had no name and the urgency was only the
    // colour. Now "Notifications: 3, button", plus "critical" / "warning" when one needs attention.
    val spoken = stringResource(UiStrings.a11y_notifications, notificationCount)
    val urgency = highestLevel?.toDescription()?.let { stringResource(it) }

    IconButton(
        onClick = onClick,
        modifier = if (urgency != null) modifier.semantics { stateDescription = urgency } else modifier
    ) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = highestLevel?.toColor() ?: AapsTheme.generalColors.notificationInfo,
                    contentColor = AapsTheme.generalColors.onNotification
                ) {
                    // The count is part of the spoken name below.
                    Text(text = notificationCount.toString(), modifier = Modifier.clearAndSetSemantics { })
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
