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

/** autoISF build: the header of the main screen: the name of the app, search and the bell; over a page, Back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h800dp")
class MainTopBarTest {

    @get:Rule
    val compose = createComposeRule()

    private var searchOpened = false
    private var notificationsOpened = 0
    private var wentBack = 0

    private fun header(searchActive: Boolean = false, notifications: Int = 0, simple: Boolean = false, page: String? = null) {
        compose.setAapsContent(AapsScreenFixture()) {
            MainTopBar(
                title = page ?: "AAPS",
                searchUiState = SearchUiState(isSearchActive = searchActive),
                onSearchQueryChange = {},
                onSearchClear = {},
                onSearchActiveChange = { searchOpened = it },
                notificationCount = notifications,
                highestLevel = if (notifications > 0) NotificationLevel.URGENT else null,
                onNotificationsClick = { notificationsOpened++ },
                isSimpleMode = simple,
                onBack = if (page != null) ({ wentBack++ }) else null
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

    @Test
    fun `the home screen has no menu button and no settings button`() {
        header()

        compose.onNodeWithContentDescription("Open navigation").assertDoesNotExist()
        compose.onNodeWithContentDescription("Settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test
    fun `a page over the home screen has its name and a Back arrow`() {
        header(page = "Manage")

        compose.onNodeWithText("Manage").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, wentBack)
    }

    @Test
    fun `simple mode is marked in the header`() {
        header(simple = true)

        compose.onNodeWithContentDescription("Simple mode").assertExists()
    }
}
