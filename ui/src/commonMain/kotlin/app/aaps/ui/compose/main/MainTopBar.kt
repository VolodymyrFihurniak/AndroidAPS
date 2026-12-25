package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import app.aaps.core.interfaces.notifications.NotificationLevel
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.icons.IcSettingsOff
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.notificationsSheet.NotificationBell
import app.aaps.ui.search.M3SearchBar
import app.aaps.ui.search.SearchUiState

/**
 * The header of the main screen.
 *
 * autoISF build: [name of the app] [Search] [Bell]. While the search is open, the search field takes the place of the
 * name and of the search button. The side menu and the settings button are gone: "Manage" has what they had. Over a
 * page, such as "Manage", [title] is the name of the page and there is a Back arrow.
 *
 * @param searchUiState Current search UI state
 * @param onSearchQueryChange Called when search query changes
 * @param onSearchClear Called when search query is cleared
 * @param onSearchActiveChange Called when search active state changes
 * @param isSimpleMode When true, shows a simple-mode indicator, which is not a button
 * @param title The name of the app, or of the page that is open
 * @param notificationCount The notifications there are; the bell shows while there is one
 * @param highestLevel The most urgent of them, for the colour of the badge
 * @param onNotificationsClick Called when the bell is tapped
 * @param onBack Null on the home screen. Over a page, the action that goes back to the home screen
 * @param modifier Modifier for the component
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTopBar(
    title: String,
    searchUiState: SearchUiState,
    onSearchQueryChange: (String) -> Unit,
    onSearchClear: () -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    isSimpleMode: Boolean = false,
    notificationCount: Int = 0,
    highestLevel: NotificationLevel? = null,
    onNotificationsClick: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    TopAppBar(
        title = {
            if (searchUiState.isSearchActive) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = AapsSpacing.medium)
                ) {
                    M3SearchBar(
                        query = searchUiState.query,
                        isActive = true,
                        onQueryChange = onSearchQueryChange,
                        onClearClick = onSearchClear,
                        onActiveChange = onSearchActiveChange,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(CoreUiStrings.back))
            }
        },
        actions = {
            if (!searchUiState.isSearchActive) {
                IconButton(onClick = { onSearchActiveChange(true) }) {
                    Icon(imageVector = Icons.Default.Search, contentDescription = stringResource(CoreUiStrings.search))
                }
            }
            NotificationBell(notificationCount = notificationCount, highestLevel = highestLevel, onClick = onNotificationsClick)
            // In simple mode the app hides things: say so, as the crossed gear of the old header did
            if (isSimpleMode) Icon(
                imageVector = IcSettingsOff,
                contentDescription = stringResource(UiStrings.a11y_simple_mode),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = AapsSpacing.medium)
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent
        ),
        windowInsets = WindowInsets(0),
        modifier = modifier
    )
}
