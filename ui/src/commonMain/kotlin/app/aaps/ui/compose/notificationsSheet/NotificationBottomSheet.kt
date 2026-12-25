package app.aaps.ui.compose.notificationsSheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.aaps.core.interfaces.notifications.AapsNotification
import app.aaps.core.interfaces.notifications.NotificationCategory
import app.aaps.core.interfaces.notifications.NotificationLevel
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.ListHeading
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.NoticeCard
import app.aaps.core.ui.compose.icons.IcCgmInsert
import app.aaps.core.ui.compose.icons.IcLoopClosed
import app.aaps.core.ui.compose.icons.IcPluginAutomation
import app.aaps.core.ui.compose.icons.IcPluginMaintenance
import app.aaps.core.ui.compose.icons.IcPluginNsClient
import app.aaps.core.ui.compose.icons.IcPluginVirtualPump
import app.aaps.core.ui.compose.icons.IcProfile
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.ui.UiStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationBottomSheet(
    notifications: List<AapsNotification>,
    onDismissSheet: () -> Unit,
    onDismissNotification: (AapsNotification) -> Unit,
    onNotificationActionClick: (AapsNotification) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismissSheet,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        NotificationSheetContent(notifications, onDismissNotification, onNotificationActionClick)
    }
}

/**
 * autoISF build: two groups, what the user has to do something about and what is only good to know. Before, all stood in
 * one list by time, and only the tint of an icon told an alarm from a routine message.
 */
@Composable
internal fun NotificationSheetContent(
    notifications: List<AapsNotification>,
    onDismissNotification: (AapsNotification) -> Unit,
    onNotificationActionClick: (AapsNotification) -> Unit
) {
    val (needAction, routine) = notifications.byUrgency()
    LazyColumn(contentPadding = PaddingValues(bottom = AapsSpacing.large)) {
        if (needAction.isNotEmpty()) {
            item(key = "action") { ListHeading(stringResource(UiStrings.notifications_action)) }
            items(items = needAction, key = { it.itemKey() }) { notification ->
                Box(modifier = Modifier.animateItem()) {
                    NotificationCard(
                        notification = notification,
                        onDismiss = { onDismissNotification(notification) },
                        onActionClick = { onNotificationActionClick(notification) }
                    )
                }
            }
        }
        if (routine.isNotEmpty()) {
            item(key = "info") { ListHeading(stringResource(UiStrings.notifications_info)) }
            items(items = routine, key = { it.itemKey() }) { notification ->
                ListGroup(modifier = Modifier.animateItem()) {
                    ListRow(
                        title = notification.text,
                        text = LocalDateUtil.current.timeString(notification.date),
                        icon = notification.id.category.toIcon(),
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        trailing = {
                            IconButton(onClick = { onDismissNotification(notification) }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(CoreUiStrings.dismiss))
                            }
                        }
                    )
                }
            }
            // Dismisses only this group: what asks for attention is never dismissed by it
            if (routine.size > 1) item(key = "dismissAll") {
                TextButton(onClick = { routine.forEach(onDismissNotification) }, modifier = Modifier.fillMaxWidth().padding(horizontal = AapsSpacing.large)) {
                    Text(stringResource(UiStrings.notifications_dismiss_all, routine.size))
                }
            }
        }
        if (notifications.isEmpty()) item {
            Text(
                text = stringResource(UiStrings.notifications_none),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(AapsSpacing.extraLarge)
            )
        }
    }
}

private fun AapsNotification.itemKey() = "${id.name}_$instanceKey"

@Composable
private fun NotificationCard(
    notification: AapsNotification,
    onDismiss: () -> Unit,
    onActionClick: () -> Unit
) {
    // The urgency is said in a word as well, for a screen reader
    val levelState = stringResourceOrNull(notification.level.toDescription())
    NoticeCard(
        icon = notification.id.category.toIcon(),
        title = notification.text,
        text = LocalDateUtil.current.timeString(notification.date),
        // Red for what is urgent, yellow for the rest that waits for the user, so the group is not all grey
        strong = levelState != null,
        warning = levelState == null,
        modifier = if (levelState != null) Modifier.semantics { stateDescription = levelState } else Modifier
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
            modifier = Modifier.padding(top = AapsSpacing.small)
        ) {
            notification.actions.forEach { action ->
                Button(onClick = {
                    action.action()
                    onActionClick()
                    onDismiss()
                }) { Text(stringResource(action.buttonText)) }
            }
            if (notification.actions.isEmpty()) OutlinedButton(
                onClick = onDismiss,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current)
            ) { Text(stringResource(CoreUiStrings.dismiss)) }
        }
    }
}

/** What needs the user, the most urgent and newest first, and the rest, the newest first. */
internal fun List<AapsNotification>.byUrgency(): Pair<List<AapsNotification>, List<AapsNotification>> {
    val (routine, needAction) = partition { it.isRoutine() }
    fun rank(level: NotificationLevel) = when (level) {
        NotificationLevel.URGENT    -> 0
        NotificationLevel.IMPORTANT -> 1
        else                        -> 2
    }
    return needAction.sortedWith(compareBy<AapsNotification> { rank(it.level) }.thenByDescending { it.date }) to routine.sortedByDescending { it.date }
}

/** autoISF build: what "Dismiss all" may dismiss: not urgent, not important, and no action of its own */
internal fun AapsNotification.isRoutine(): Boolean =
    level != NotificationLevel.URGENT && level != NotificationLevel.IMPORTANT && actions.isEmpty()

/**
 * How urgent a notification is, in words, for a screen reader. Kept beside [toColor] because the
 * colour was the only place this lived.
 *
 * Only the two tiers that ask for attention get a word. Saying "normal" on every routine entry would
 * make the ordinary case the noisiest thing in the list, which is the opposite of the point - the
 * same reason [app.aaps.core.ui.compose.statusLevelToDescription] stays quiet for NORMAL.
 */
fun NotificationLevel.toDescription(): TextRef? = when (this) {
    NotificationLevel.URGENT       -> CoreUiStrings.critical
    NotificationLevel.IMPORTANT    -> CoreUiStrings.warning
    NotificationLevel.NORMAL,
    NotificationLevel.LOW,
    NotificationLevel.INFO,
    NotificationLevel.ANNOUNCEMENT -> null
}

@Composable
fun NotificationLevel.toColor(): Color = when (this) {
    NotificationLevel.URGENT       -> AapsTheme.generalColors.notificationUrgent
    NotificationLevel.IMPORTANT    -> AapsTheme.generalColors.notificationUrgent
    NotificationLevel.NORMAL       -> AapsTheme.generalColors.notificationNormal
    NotificationLevel.LOW          -> AapsTheme.generalColors.notificationLow
    NotificationLevel.INFO         -> AapsTheme.generalColors.notificationInfo
    NotificationLevel.ANNOUNCEMENT -> AapsTheme.generalColors.notificationAnnouncement
}

fun NotificationCategory.toIcon(): ImageVector = when (this) {
    NotificationCategory.PUMP       -> IcPluginVirtualPump
    NotificationCategory.PROFILE    -> IcProfile
    NotificationCategory.CGM        -> IcCgmInsert
    NotificationCategory.LOOP       -> IcLoopClosed
    NotificationCategory.SYNC       -> IcPluginNsClient
    NotificationCategory.SYSTEM     -> IcPluginMaintenance
    NotificationCategory.AUTOMATION -> IcPluginAutomation
    NotificationCategory.GENERAL    -> Icons.Default.Notifications
}
