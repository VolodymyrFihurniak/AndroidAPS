package app.aaps.ui.compose.preferences

import androidx.compose.runtime.Composable
import app.aaps.core.keys.interfaces.PreferenceKey
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.preference.isPreferenceShown
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.search.removeDiacritics

/** autoISF build: a setting that fits the words of the user. [path] are the names of the pages it is on. */
internal data class FoundSetting(
    val key: PreferenceKey,
    val title: String,
    val summary: String?,
    val path: List<String>,
    val section: PreferenceSubScreenDef
)

/** The settings of [sections] that fit [query], the best first. Rows that are hidden now are left out. */
@Composable
internal fun findSettings(query: String, sections: List<PreferenceSubScreenDef>): List<FoundSetting> {
    val all = mutableListOf<FoundSetting>()

    @Composable
    fun collect(page: PreferenceSubScreenDef, section: PreferenceSubScreenDef, path: List<String>) {
        val here = path + stringResource(page.title)
        for (item in page.items) when (item) {
            is PreferenceKey          -> {
                val title = stringResource(item.title)
                if (title.isNotEmpty()) all.add(FoundSetting(item, title, item.summary?.let { stringResource(it) }, here, section))
            }

            is PreferenceSubScreenDef -> collect(item, section, here)
        }
    }
    for (section in sections) collect(section, section, emptyList())
    return rankSettings(query, all).filter { isPreferenceShown(it.key) }
}

/**
 * Every word of [query] has to be somewhere in the name, the description or the names of the pages. A name that begins
 * with the words stands first, then a name that has them inside, then the rest.
 */
internal fun rankSettings(query: String, settings: List<FoundSetting>): List<FoundSetting> {
    val words = query.forSearch().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return settings
        .mapNotNull { setting ->
            val title = setting.title.forSearch()
            val everything = listOfNotNull(title, setting.summary?.forSearch()).plus(setting.path.map { it.forSearch() }).joinToString(" ")
            when {
                title.startsWith(words.joinToString(" "))              -> setting to 0
                words.all { it in title }                              -> setting to 1
                words.all { it in everything }                         -> setting to 2
                else                                                   -> null
            }
        }
        .distinctBy { (setting, _) -> setting.key.key }
        .sortedBy { (_, rank) -> rank }
        .map { (setting, _) -> setting }
}

private fun String.forSearch(): String = lowercase().removeDiacritics().trim()
