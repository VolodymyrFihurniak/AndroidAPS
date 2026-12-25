package app.aaps.core.ui.compose.preference

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.aaps.core.keys.interfaces.PreferenceItem
import app.aaps.core.keys.interfaces.PreferenceKey
import app.aaps.core.keys.interfaces.VisibilityContext
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTopAppBar
import app.aaps.core.ui.compose.ComposeScreenContent
import app.aaps.core.ui.compose.ListGroup
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalSnackbarHostState
import app.aaps.core.ui.compose.MasterOfflineBanner
import app.aaps.core.ui.compose.masterEditingEnabled
import app.aaps.core.ui.compose.stringResource
import kotlinx.coroutines.launch

/**
 * autoISF build: the settings of [root], each group inside it on a page of its own.
 *
 * Before, everything was one long list of cards that opened in place, one inside the other. Then it was hard to see
 * which part a row belongs to, and a row jumped away when another card closed. Now a page has one name at the top, its
 * settings, and a row for every group under it. "Back" goes up one page.
 *
 * @param title the name of the first page
 * @param highlightKey a setting that was searched for: its page is opened, and the row is scrolled to and marked
 */
@Composable
fun PreferencePages(
    root: PreferenceSubScreenDef,
    title: String,
    onBackClick: () -> Unit,
    highlightKey: String? = null,
    visibilityContext: VisibilityContext? = LocalVisibilityContext.current
) {
    // The keys of the opened groups, from the outermost to the one that is shown
    var path by rememberSaveable(root.key, highlightKey) { mutableStateOf(pathTo(root, highlightKey) ?: emptyList()) }
    // A group that is gone since (another pump, another role) ends the path, so there is never an empty page
    val pages = path.runningFold<String, PreferenceSubScreenDef?>(root) { page, key ->
        page?.items?.filterIsInstance<PreferenceSubScreenDef>()?.firstOrNull { it.key == key }
    }.takeWhile { it != null }.filterNotNull()
    val page = pages.last()

    var composeScreen: ComposeScreenContent? by remember { mutableStateOf(null) }
    fun back() {
        when {
            composeScreen != null -> composeScreen = null
            pages.size > 1        -> path = path.take(pages.size - 2)
            else                  -> onBackClick()
        }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = composeScreen != null || pages.size > 1,
        onBackCompleted = { back() }
    )
    composeScreen?.let { screen ->
        screen.Content(onBack = { composeScreen = null })
        return
    }

    val snackbarHostState = LocalSnackbarHostState.current
    val snackbarScope = rememberCoroutineScope()
    val onShowMessage: (String) -> Unit = { message -> snackbarScope.launch { snackbarHostState.showSnackbar(message) } }

    CompositionLocalProvider(
        LocalHighlightKey provides highlightKey,
        LocalNavigateToCompose provides { screen -> composeScreen = screen }
    ) {
        ProvidePreferenceTheme {
            Scaffold(
                topBar = {
                    AapsTopAppBar(
                        title = { Text(if (pages.size > 1) stringResource(page.title) else title) },
                        navigationIcon = {
                            IconButton(onClick = { back() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(CoreUiStrings.back))
                            }
                        }
                    )
                }
            ) { paddingValues ->
                // Every page starts at its top
                key(page.key) {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .verticalScrollIndicators(listState),
                        contentPadding = PaddingValues(vertical = AapsSpacing.medium),
                        state = listState
                    ) {
                        item { MasterOfflineBanner(editingEnabled = masterEditingEnabled()) }
                        item(key = page.key) {
                            PreferencePageContent(page, onShowMessage, visibilityContext) { group -> path = pages.drop(1).map { it.key } + group.key }
                        }
                    }
                }
            }
        }
    }
}

/** The settings of one page and a row for every group in it, in the order of the definition. */
@Composable
private fun PreferencePageContent(
    page: PreferenceSubScreenDef,
    onShowMessage: (String) -> Unit,
    visibilityContext: VisibilityContext?,
    onOpen: (PreferenceSubScreenDef) -> Unit
) {
    Column {
        for (block in page.items.inBlocks()) ListGroup {
            for (item in block) when (item) {
                is PreferenceKey          -> HighlightablePreference(preferenceKey = item.key) {
                    AdaptivePreferenceItem(key = item, onShowMessage = onShowMessage, visibilityContext = visibilityContext)
                }

                is PreferenceSubScreenDef -> if (shouldShowSubScreenInline(item, visibilityContext) && item.hasShownItems()) ListRow(
                    title = stringResource(item.title),
                    icon = item.icon,
                    text = item.summary?.let { stringResource(it) } ?: item.namesOfItems(),
                    maxTextLines = 2,
                    onClick = { onOpen(item) }
                )
            }
        }
    }
}

/**
 * Whether the page of this group has anything on it. Simple mode hides many settings, and the page "Loop", with its one
 * setting, was empty then: such a group has no row.
 */
@Composable
fun PreferenceSubScreenDef.hasShownItems(): Boolean {
    var shown = items.isEmpty() // a group that draws itself
    // No early end: every call has to happen each time this is composed
    for (item in items) {
        val isShown = when (item) {
            is PreferenceKey          -> isPreferenceShown(item)
            is PreferenceSubScreenDef -> item.hasShownItems()
            else                      -> true
        }
        shown = shown || isShown
    }
    return shown
}

/** "Max bolus, max carbs": what is in a group, for a group that has no better words. */
@Composable
fun PreferenceSubScreenDef.namesOfItems(): String = effectiveSummaryItems().map { stringResource(it) }.joinToString(", ")

/** Settings that stand together share a surface, groups that stand together share the next one. */
internal fun List<PreferenceItem>.inBlocks(): List<List<PreferenceItem>> =
    fold(mutableListOf<MutableList<PreferenceItem>>()) { blocks, item ->
        if (blocks.lastOrNull()?.last()?.let { (it is PreferenceSubScreenDef) == (item is PreferenceSubScreenDef) } == true) blocks.last().add(item)
        else blocks.add(mutableListOf(item))
        blocks
    }

/** The keys of the groups to open to get to the setting [key]. Null when it is not in [root]. */
fun pathTo(root: PreferenceSubScreenDef, key: String?): List<String>? {
    if (key == null) return null
    if (root.items.any { it is PreferenceKey && it.key == key }) return emptyList()
    for (group in root.items.filterIsInstance<PreferenceSubScreenDef>()) pathTo(group, key)?.let { return listOf(group.key) + it }
    return null
}
