package app.aaps.ui.compose.main

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.aaps.core.interfaces.notifications.NotificationLevel
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import app.aaps.ui.search.SearchUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** autoISF build: the header of the main screen: the name of the app, search and the bell. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h800dp")
class MainTopBarTest {

    @get:Rule
    val compose = createComposeRule()

    private var searchOpened = false
    private var notificationsOpened = 0

    private fun header(searchActive: Boolean = false, notifications: Int = 0) {
        compose.setAapsContent(AapsScreenFixture()) {
            MainTopBar(
                title = "AAPS",
                searchUiState = SearchUiState(isSearchActive = searchActive),
                onMenuClick = {},
                onPreferencesClick = {},
                onSearchQueryChange = {},
                onSearchClear = {},
                onSearchActiveChange = { searchOpened = it },
                notificationCount = notifications,
                highestLevel = if (notifications > 0) NotificationLevel.URGENT else null,
                onNotificationsClick = { notificationsOpened++ }
            )
        }
    }

    @Test
    fun `the header shows the name and a search button that opens the search`() {
        header()

        compose.onNodeWithText("AAPS").assertExists()
        compose.onNodeWithContentDescription("Search").performClick()
        assertTrue(searchOpened)
    }

    @Test
    fun `an open search takes the place of the name`() {
        header(searchActive = true)

        compose.onNodeWithText("AAPS").assertDoesNotExist()
        compose.onNodeWithText("Search").assertExists()
    }

    @Test
    fun `the bell says how many notifications there are and opens them`() {
        header(notifications = 2)

        compose.onNodeWithContentDescription("Notifications: 2").performClick()
        assertEquals(1, notificationsOpened)
    }

    @Test
    fun `without notifications there is no bell`() {
        header()

        compose.onNodeWithContentDescription("Notifications: 0").assertDoesNotExist()
    }
}
