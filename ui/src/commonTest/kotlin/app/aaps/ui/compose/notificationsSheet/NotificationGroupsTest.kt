package app.aaps.ui.compose.notificationsSheet

import app.aaps.core.interfaces.notifications.AapsNotification
import app.aaps.core.interfaces.notifications.NotificationAction
import app.aaps.core.interfaces.notifications.NotificationId
import app.aaps.core.interfaces.notifications.NotificationLevel
import app.aaps.core.keys.interfaces.TextRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** autoISF build: an alarm must never stand under routine messages, and a message with an act of its own is no routine. */
class NotificationGroupsTest {

    private var next = 0
    private fun notification(text: String, level: NotificationLevel, date: Long, action: Boolean = false) = AapsNotification(
        id = NotificationId.entries.first(), instanceKey = next++, text = text, level = level, date = date,
        actions = if (action) listOf(NotificationAction(TextRef.Literal("Fix")) {}) else emptyList()
    )

    @Test
    fun whatNeedsTheUserStandsFirstByUrgencyThenByTime() {
        val (needAction, routine) = listOf(
            notification("info", NotificationLevel.INFO, 50),
            notification("folder", NotificationLevel.NORMAL, 60, action = true),
            notification("important", NotificationLevel.IMPORTANT, 40),
            notification("old alarm", NotificationLevel.URGENT, 10),
            notification("new alarm", NotificationLevel.URGENT, 20),
            notification("announcement", NotificationLevel.ANNOUNCEMENT, 70)
        ).byUrgency()

        assertEquals(listOf("new alarm", "old alarm", "important", "folder"), needAction.map { it.text })
        assertEquals(listOf("announcement", "info"), routine.map { it.text })
    }
}
