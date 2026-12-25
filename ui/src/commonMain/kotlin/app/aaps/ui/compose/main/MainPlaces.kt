package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.aaps.core.ui.compose.navigation.NavigationRequest

/** autoISF build: the places of the bottom bar that stay chosen while their page is open. "+" is not one, it opens a sheet. */
enum class MainPlace { HOME, LOG, STATISTICS, MANAGE }

/**
 * autoISF build: the bar stands under the log and the statistics too, but those are screens of their own. So they leave
 * here what the home screen has to open when it comes back, and the home screen leaves here which buttons its bar has.
 */
object MainPlaces {

    /** What the home screen opens as soon as it is there: one of its pages, or with [ADD] the sheet of the "+" */
    internal var asked: String? by mutableStateOf(null)
    internal var paired: Boolean by mutableStateOf(true)
    internal var hasShortcuts: Boolean by mutableStateOf(false)
    internal var hasLog: Boolean by mutableStateOf(true)

    internal const val ADD = "ADD"
}

/** The same bar under a page that is not the home screen. [toHome] goes back to the home screen, [onNavigate] opens the other page. */
@Composable
fun PlaceBar(place: MainPlace, toHome: () -> Unit, onNavigate: (NavigationRequest) -> Unit) {
    fun ask(what: String) {
        MainPlaces.asked = what
        toHome()
    }
    Surface(color = MaterialTheme.colorScheme.surface) {
        MainNavigationBar(
            place = place,
            onHomeClick = { ask(MainPlace.HOME.name) },
            onManageClick = { ask(MainPlace.MANAGE.name) },
            onTreatmentClick = { ask(MainPlaces.ADD) },
            masterOrPairedClient = MainPlaces.paired,
            treatmentsHistoryEnabled = MainPlaces.hasLog,
            hasShortcuts = MainPlaces.hasShortcuts,
            onNavigate = onNavigate,
            modifier = Modifier.navigationBarsPadding()
        )
    }
}
