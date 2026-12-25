package app.aaps.ui.compose.treatments

import app.aaps.core.data.model.BS
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.EB
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.time.T
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class JournalEntryTest {

    private val insulin = ICfg("insulin", insulinEndTime = T.hours(5).msecs(), insulinPeakTime = T.mins(75).msecs())

    private fun bolus(amount: Double, type: BS.Type) =
        JournalEntry.Bolus(BS(timestamp = 1L, amount = amount, type = type, iCfg = insulin), source = null)

    @Test
    fun `day totals add the boluses and the carbs, without the priming`() {
        val totals = journalTotals(
            listOf(
                bolus(1.5, BS.Type.NORMAL),
                bolus(0.2, BS.Type.SMB),
                bolus(0.3, BS.Type.PRIMING),
                JournalEntry.Extended(EB(timestamp = 1L, amount = 1.0, duration = T.mins(60).msecs())),
                JournalEntry.Carbs(CA(timestamp = 1L, duration = 0L, amount = 24.0)),
                JournalEntry.Carbs(CA(timestamp = 1L, duration = 0L, amount = 6.0))
            )
        )

        assertThat(totals.insulin).isWithin(0.001).of(2.7)
        assertThat(totals.carbs).isWithin(0.001).of(30.0)
    }
}
