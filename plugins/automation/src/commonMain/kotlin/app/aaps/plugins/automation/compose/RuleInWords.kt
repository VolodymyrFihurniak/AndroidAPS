package app.aaps.plugins.automation.compose

import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.ui.CoreUiStrings
import app.aaps.plugins.automation.AutomationEventObject
import app.aaps.plugins.automation.AutomationStrings
import app.aaps.plugins.automation.triggers.Trigger
import app.aaps.plugins.automation.triggers.TriggerConnector
import app.aaps.plugins.automation.triggers.TriggerRecurringTime
import app.aaps.plugins.automation.triggers.TriggerTime

/**
 * autoISF build: the whole rule read out as one sentence, "If glucose is lower than 4.0 and ..., then start scene Low".
 *
 * The list showed only coloured icons, so what a rule does could be seen only by opening it.
 */
internal fun AutomationEventObject.inWords(rh: TextResolver): String {
    val then = actions.joinToString(", ") { it.shortDescription().asPartOfSentence() }
    val only = trigger.list.singleOrNull()
    return when {
        trigger.size() == 0 && userAction                      -> rh.gs(AutomationStrings.rule_by_hand, then)
        trigger.size() == 0                                    -> then
        // "At 03:00: export the settings" reads better than "If at 03:00, then ..."
        only is TriggerTime || only is TriggerRecurringTime    -> rh.gs(AutomationStrings.rule_at_time, only.friendlyDescription(), then)
        else                                                   -> rh.gs(AutomationStrings.rule_if_then, trigger.inWords(rh).asPartOfSentence(), then)
    }
}

/** The conditions as they are said: "A and B", a group inside another group in brackets. */
internal fun Trigger.inWords(rh: TextResolver): String {
    if (this !is TriggerConnector) return friendlyDescription()
    if (list.size == 1) return list.first().inWords(rh)
    val joint = when (connectorType) {
        TriggerConnector.Type.AND -> " " + rh.gs(CoreUiStrings.and).lowercase() + " "
        TriggerConnector.Type.OR  -> " " + rh.gs(AutomationStrings.or).lowercase() + " "
        TriggerConnector.Type.XOR -> " " + rh.gs(AutomationStrings.rule_either) + " "
    }
    return list
        // An empty group says nothing
        .filterNot { it is TriggerConnector && it.size() == 0 }
        .mapIndexed { i, child ->
            val words = child.inWords(rh).let { if (i == 0) it else it.asPartOfSentence() }
            if (child is TriggerConnector && child.size() > 1) "($words)" else words
        }
        .joinToString(joint)
}

/** Small first letter, but names as COB, IOB, Pod or SMB stay as they are written */
internal fun String.asPartOfSentence(): String {
    val word = takeWhile { it.isLetter() }
    val isName = word.drop(1).any { it.isUpperCase() } || word in NAMES
    return if (isName || word.length < 1) this else replaceFirstChar { it.lowercase() }
}

private val NAMES = setOf("Pod", "Autosens", "Autotune", "Bluetooth")
