package app.aaps.ui.compose.treatments

import app.aaps.core.data.model.BS
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.ICfg
import app.aaps.core.data.model.TB
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** autoISF build: the loop's decisions are folded, and nothing a person did may be folded with them. */
class JournalItemsTest {

    private val insulin = ICfg("insulin", insulinEndTime = 18_000_000, insulinPeakTime = 4_500_000)

    private fun basal(time: Long, source: TreatmentSource? = TreatmentSource.Algorithm) =
        JournalEntry.Basal(TB(timestamp = time, type = TB.Type.NORMAL, isAbsolute = true, rate = 1.0, duration = 1_800_000), source)

    private fun smb(time: Long, amount: Double) = JournalEntry.Bolus(BS(timestamp = time, amount = amount, type = BS.Type.SMB, iCfg = insulin), TreatmentSource.Algorithm)
    private fun bolus(time: Long) = JournalEntry.Bolus(BS(timestamp = time, amount = 4.0, type = BS.Type.NORMAL, iCfg = insulin), TreatmentSource.User(app.aaps.core.data.ue.Sources.InsulinDialog))
    private fun carbs(time: Long) = JournalEntry.Carbs(CA(timestamp = time, duration = 0, amount = 20.0))

    @Test
    fun decisionsThatFollowEachOtherAreOneItem() {
        val items = journalItems(listOf(basal(5), smb(4, 0.3), basal(3), smb(2, 0.2)))

        val loop = assertIs<JournalItem.Loop>(items.single())
        assertEquals(2, loop.basals)
        assertEquals(2, loop.smbs)
        assertEquals(0.5, loop.insulin, 0.0001)
        assertEquals(2, loop.oldest.timestamp)
    }

    @Test
    fun whatAPersonDidStandsAloneAndSplitsTheLoop() {
        val items = journalItems(listOf(basal(9), basal(8), bolus(7), carbs(6), basal(5), basal(4), basal(3)))

        assertEquals(4, items.size)
        assertEquals(2, assertIs<JournalItem.Loop>(items[0]).basals)
        assertEquals(7, assertIs<JournalItem.One>(items[1]).entry.timestamp)
        assertEquals(6, assertIs<JournalItem.One>(items[2]).entry.timestamp)
        assertEquals(3, assertIs<JournalItem.Loop>(items[3]).basals)
    }

    @Test
    fun oneDecisionIsNotFolded() {
        val items = journalItems(listOf(carbs(3), smb(2, 0.3), carbs(1)))

        assertEquals(listOf(3L, 2L, 1L), items.map { assertIs<JournalItem.One>(it).entry.timestamp })
    }

    @Test
    fun aBasalOfUnknownOriginOrOfTheUserIsNotFolded() {
        val items = journalItems(listOf(basal(4, null), basal(3, null), basal(2, TreatmentSource.Automation), basal(1, TreatmentSource.Client("phone"))))

        assertEquals(4, items.size)
        items.forEach { assertIs<JournalItem.One>(it) }
    }

    @Test
    fun noRecordIsLost() {
        val entries = listOf(basal(9), smb(8, 0.1), carbs(7), basal(6), bolus(5), smb(4, 0.1), smb(3, 0.1), basal(2))

        val back = journalItems(entries).flatMap { if (it is JournalItem.Loop) it.entries else listOf((it as JournalItem.One).entry) }

        assertEquals(entries, back)
    }
}
