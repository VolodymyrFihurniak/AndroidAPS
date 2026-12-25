package app.aaps.core.ui.compose.preference

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.keys.interfaces.VisibilityContext
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.stringResource

/**
 * Screen for displaying plugin preferences using Compose.
 * Uses the same pages as AllPreferencesScreen, see [PreferencePages].
 *
 * @param plugin The plugin whose preferences to display
 * @param visibilityContext Context for evaluating visibility conditions
 * @param onBackClick Callback when back button is clicked
 */
@Composable
fun PluginPreferencesScreen(
    plugin: PluginBase,
    visibilityContext: VisibilityContext? = null,
    onBackClick: () -> Unit
) {
    val content = plugin.getPreferenceScreenContent()
    if (content is PreferenceSubScreenDef) {
        PreferencePages(
            root = content,
            title = plugin.name,
            onBackClick = onBackClick,
            visibilityContext = visibilityContext ?: LocalVisibilityContext.current
        )
        return
    }
    // Fallback for plugins without compose preferences
    Scaffold(
        topBar = {
            AapsTopAppBar(
                title = { Text(plugin.name) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(CoreUiStrings.back)
                        )
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(CoreUiStrings.no_compose_preferences),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
