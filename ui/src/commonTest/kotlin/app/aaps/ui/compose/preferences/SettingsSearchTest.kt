package app.aaps.ui.compose.preferences

import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.IntKey
import app.aaps.core.keys.interfaces.PreferenceKey
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import kotlin.test.Test
import kotlin.test.assertEquals

/** autoISF build: the search of the settings finds a row by its name, its description and the page it is on. */
class SettingsSearchTest {

    private val page = PreferenceSubScreenDef(key = "page", title = TextRef.Literal("page"))
    private fun setting(key: PreferenceKey, title: String, page: String, summary: String? = null) = FoundSetting(key, title, summary, listOf(page), this.page)

    private val bolus = setting(DoubleKey.SafetyMaxBolus, "Найбільший болюс", "Межі безпеки")
    private val carbs = setting(IntKey.SafetyMaxCarbs, "Найбільше вуглеводів", "Межі безпеки", "Захищає від помилки")
    private val alarm = setting(BooleanKey.AlertMissedBgReading, "Сигнал, коли болюс не подано", "Сигнали")
    private val all = listOf(alarm, carbs, bolus)

    @Test
    fun aNameThatBeginsWithTheWordsStandsFirst() {
        assertEquals(listOf(bolus, carbs), rankSettings("найбільш", all).sortedBy { it.title.length })
        assertEquals(listOf(alarm, bolus), rankSettings("болюс", all))
        assertEquals(listOf(bolus), rankSettings("  Найбільший   БОЛЮС ", all))
    }

    @Test
    fun everyWordCountsAndThePageCountsToo() {
        assertEquals(listOf(carbs, bolus), rankSettings("безпеки", all))
        assertEquals(listOf(bolus), rankSettings("безпеки болюс", all))
        assertEquals(listOf(carbs), rankSettings("помилки", all))
        assertEquals(emptyList(), rankSettings("болюс помпа", all))
    }

    @Test
    fun anEmptyQueryFindsNothingAndNothingIsFoundTwice() {
        assertEquals(emptyList(), rankSettings("  ", all))
        assertEquals(listOf(bolus), rankSettings("найбільший", listOf(bolus, bolus)))
    }
}
