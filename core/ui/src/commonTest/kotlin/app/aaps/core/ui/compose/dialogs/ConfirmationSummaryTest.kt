package app.aaps.core.ui.compose.dialogs

import app.aaps.core.data.ui.ConfirmationLine
import app.aaps.core.data.ui.ConfirmationRole
import app.aaps.core.ui.compose.dialogs.ConfirmationSummary.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** autoISF build: the amount on the button of a confirmation is the one the producer made, and insulin is never missed. */
class ConfirmationSummaryTest {

    private val bolus = ConfirmationLine(ConfirmationRole.BOLUS, "Bolus: 3.45 U", amount = "3.45 U")
    private val carbs = ConfirmationLine(ConfirmationRole.CARBS, "Carbs: 45 g", amount = "45 g")
    private val limited = ConfirmationLine(ConfirmationRole.WARNING, "Limited: 3.45 U instead of 5.00 U")

    @Test fun insulinIsTheAmountEvenAfterCarbs() {
        val summary = confirmationSummaryOf(listOf(carbs, limited, bolus))
        assertEquals(Kind.GIVE_INSULIN, summary.kind)
        assertEquals("3.45 U", summary.amount)
        assertEquals(listOf(limited), summary.warnings)
        assertEquals(listOf(carbs), summary.others)
    }

    @Test fun recordedInsulinIsNotCalledGiven() {
        val summary = confirmationSummaryOf(listOf(bolus.copy(recordedOnly = true)))
        assertEquals(Kind.RECORD_INSULIN, summary.kind)
        assertEquals("3.45 U", summary.amount)
    }

    @Test fun carbsAndTempBasal() {
        assertEquals(Kind.RECORD_CARBS, confirmationSummaryOf(listOf(carbs)).kind)
        val basal = confirmationSummaryOf(listOf(ConfirmationLine(ConfirmationRole.PRIMARY, "Temp basal: 120%", "120%"), ConfirmationLine(ConfirmationRole.NORMAL, "Duration: 30 min")))
        assertEquals(Kind.START, basal.kind)
        assertEquals("120%", basal.amount)
    }

    /** An older master sends no amount. Then the button names nothing, and above all not only the carbs. */
    @Test fun aBolusWithoutAnAmountHidesNoDoseBehindTheCarbs() {
        val summary = confirmationSummaryOf(listOf(bolus.copy(amount = null), carbs))
        assertEquals(Kind.OTHER, summary.kind)
        assertNull(summary.amount)
        assertEquals(2, summary.others.size)
    }

    @Test fun aLineThatSaysMoreThanItsAmountStays() {
        val percent = ConfirmationLine(ConfirmationRole.BOLUS, "Bolus: 3.45 U (80%)", amount = "3.45 U")
        assertEquals(listOf(percent), confirmationSummaryOf(listOf(percent)).others)
        assertEquals(emptyList(), confirmationSummaryOf(listOf(bolus)).others)
    }

    @Test fun emptyLinesAreLeftOut() =
        assertEquals(1, confirmationSummaryOf(listOf(ConfirmationLine(ConfirmationRole.NORMAL, ""), ConfirmationLine(ConfirmationRole.NORMAL, "Note"))).others.size)
}
