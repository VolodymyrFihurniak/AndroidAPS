package app.aaps.plugins.automation.compose

import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.ui.CoreUiStrings
import app.aaps.plugins.automation.AutomationStrings
import app.aaps.plugins.automation.elements.Comparator
import app.aaps.plugins.automation.triggers.Trigger
import app.aaps.plugins.automation.triggers.TriggerBg
import app.aaps.plugins.automation.triggers.TriggerConnector
import app.aaps.plugins.automation.triggers.TriggerIob
import app.aaps.plugins.automation.triggers.TriggerRecurringTime
import app.aaps.plugins.automation.triggers.TriggerTestBase
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever

/** autoISF build: a rule has to say in words exactly what it does, so nobody has to open it to know. */
class RuleInWordsTest : TriggerTestBase() {

    @BeforeEach fun units() {
        whenever(profileFunction.getUnits()).thenReturn(GlucoseUnit.MMOL)
        doReturn("And").whenever(rh).gs(CoreUiStrings.and)
        doReturn("Or").whenever(rh).gs(AutomationStrings.or)
        doReturn("or only").whenever(rh).gs(AutomationStrings.rule_either)
    }

    private val low: Trigger get() = TriggerBg(triggerDeps).setUnits(GlucoseUnit.MMOL).setValue(4.0).comparator(Comparator.Compare.IS_LESSER)
    private val iob: Trigger get() = TriggerIob(triggerDeps).setValue(1.5).comparator(Comparator.Compare.IS_GREATER)

    private fun group(type: TriggerConnector.Type, vararg children: Trigger) = TriggerConnector(triggerDeps, type).apply { list.addAll(children) }

    @Test fun `one condition is said as it is`() {
        assertThat(group(TriggerConnector.Type.AND, low).inWords(text)).isEqualTo(low.friendlyDescription())
    }

    @Test fun `conditions are joined by the word of their group`() {
        assertThat(group(TriggerConnector.Type.AND, low, iob).inWords(text)).contains(" and ")
        assertThat(group(TriggerConnector.Type.OR, low, iob).inWords(text)).contains(" or ")
        assertThat(group(TriggerConnector.Type.XOR, low, iob).inWords(text)).contains(" or only ")
    }

    @Test fun `a group inside a group stands in brackets`() {
        val words = group(TriggerConnector.Type.AND, low, group(TriggerConnector.Type.OR, low, iob)).inWords(text)

        assertThat(words).contains(" and (")
        assertThat(words).endsWith(")")
    }

    @Test fun `an empty group is left out`() {
        val words = group(TriggerConnector.Type.AND, low, group(TriggerConnector.Type.OR)).inWords(text)

        assertThat(words).isEqualTo(low.friendlyDescription())
    }

    @Test fun `the unit is written as people know it`() {
        assertThat(low.friendlyDescription()).contains("mmol/")
        assertThat(low.friendlyDescription()).doesNotContain("MMOL")
    }

    @Test fun `every day is said in one word and not as seven days`() {
        val daily = TriggerRecurringTime(triggerDeps).time(180)
        daily.days.weekdays.fill(true)
        assertThat(daily.friendlyDescription()).startsWith("Every day at ")

        daily.days.weekdays.fill(false)
        daily.days.weekdays[0] = true
        assertThat(daily.friendlyDescription()).contains(" at ")
        assertThat(daily.friendlyDescription()).doesNotContain("Every day")
    }

    @Test fun `names keep their capital letters inside the sentence`() {
        assertThat("COB is greater than 5".asPartOfSentence()).isEqualTo("COB is greater than 5")
        assertThat("Pod activated".asPartOfSentence()).isEqualTo("Pod activated")
        assertThat("Glucose is low".asPartOfSentence()).isEqualTo("glucose is low")
        assertThat("".asPartOfSentence()).isEqualTo("")
    }
}
