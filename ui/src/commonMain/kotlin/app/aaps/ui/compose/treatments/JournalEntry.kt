package app.aaps.ui.compose.treatments

import app.aaps.core.data.model.BS
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.EB
import app.aaps.core.data.model.PS
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TB
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TT

/** autoISF build: the chips of the journal, in the order they are shown. [ALL] is one list of every record. */
enum class JournalFilter { ALL, BOLUS, CARBS, BASAL, EXTENDED, TARGET, PROFILE, EVENTS, MODE, ACTIONS }

/** autoISF build: one record in the list of every record */
sealed interface JournalEntry {

    val timestamp: Long

    /** The id of the record in its table, to keep the place in the list when new records arrive */
    val recordId: Long

    /** The chip where this record can be removed, and where removed records can be shown */
    val filter: JournalFilter

    data class Bolus(val bolus: BS, val source: TreatmentSource?) : JournalEntry {

        override val timestamp: Long get() = bolus.timestamp
        override val recordId: Long get() = bolus.id
        override val filter get() = JournalFilter.BOLUS
    }

    data class Carbs(val carbs: CA) : JournalEntry {

        override val timestamp: Long get() = carbs.timestamp
        override val recordId: Long get() = carbs.id
        override val filter get() = JournalFilter.CARBS
    }

    data class Basal(val tempBasal: TB, val source: TreatmentSource?) : JournalEntry {

        override val timestamp: Long get() = tempBasal.timestamp
        override val recordId: Long get() = tempBasal.id
        override val filter get() = JournalFilter.BASAL
    }

    data class Extended(val extendedBolus: EB) : JournalEntry {

        override val timestamp: Long get() = extendedBolus.timestamp
        override val recordId: Long get() = extendedBolus.id
        override val filter get() = JournalFilter.EXTENDED
    }

    data class Target(val target: TT) : JournalEntry {

        override val timestamp: Long get() = target.timestamp
        override val recordId: Long get() = target.id
        override val filter get() = JournalFilter.TARGET
    }

    data class ProfileChange(val profileSwitch: PS) : JournalEntry {

        override val timestamp: Long get() = profileSwitch.timestamp
        override val recordId: Long get() = profileSwitch.id
        override val filter get() = JournalFilter.PROFILE
    }

    data class Event(val event: TE) : JournalEntry {

        override val timestamp: Long get() = event.timestamp
        override val recordId: Long get() = event.id
        override val filter get() = JournalFilter.EVENTS
    }

    data class Mode(val mode: RM) : JournalEntry {

        override val timestamp: Long get() = mode.timestamp
        override val recordId: Long get() = mode.id
        override val filter get() = JournalFilter.MODE
    }
}

/** autoISF build: the bolus insulin and the carbs of one day */
data class JournalTotals(val insulin: Double, val carbs: Double)

/** autoISF build: adds up the boluses (without priming, which does not reach the body) and the carbs */
fun journalTotals(entries: List<JournalEntry>): JournalTotals {
    var insulin = 0.0
    var carbs = 0.0
    entries.forEach { entry ->
        when (entry) {
            is JournalEntry.Bolus    -> if (entry.bolus.type != BS.Type.PRIMING) insulin += entry.bolus.amount
            is JournalEntry.Extended -> insulin += entry.extendedBolus.amount
            is JournalEntry.Carbs    -> carbs += entry.carbs.amount
            else                     -> Unit
        }
    }
    return JournalTotals(insulin, carbs)
}
