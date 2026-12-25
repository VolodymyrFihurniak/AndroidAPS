package app.aaps.ui.compose.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.preference.PreferencePages
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.core.ui.compose.stringResource

/**
 * Screen that displays a preference screen definition.
 * Used when navigating from search results to a specific screen.
 *
 * @param screenDef The preference screen definition to display
 * @param highlightKey Optional preference key to highlight (for search navigation)
 * @param onBackClick Callback when back button is clicked
 */
@Composable
fun PreferenceScreenView(
    screenDef: PreferenceSubScreenDef,
    highlightKey: String? = null,
    onBackClick: () -> Unit
) {
    // A screen built with titleResId = 0 has no title of its own and falls back to its key.
    val titleRef = screenDef.title
    val title = if (titleRef is TextRef.AndroidRes && titleRef.id == 0) screenDef.key else stringResource(titleRef)

    PreferencePages(root = screenDef, title = title, onBackClick = onBackClick, highlightKey = highlightKey)
}
