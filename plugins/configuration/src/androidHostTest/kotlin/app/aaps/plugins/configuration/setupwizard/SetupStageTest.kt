package app.aaps.plugins.configuration.setupwizard

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** autoISF build: the first run says the stage and the page in it, also when some pages are hidden. */
class SetupStageTest {

    private val pages = listOf(null, null, SetupStage.PHONE, SetupStage.PHONE, SetupStage.SENSOR, SetupStage.PROFILE, SetupStage.PROFILE, SetupStage.PUMP, SetupStage.ALGORITHM)

    @Test fun `the welcome and the license are of no stage`() {
        assertThat(setupPlace(pages, 0)).isNull()
        assertThat(setupPlace(pages, 1)).isNull()
        assertThat(setupPlace(pages, 99)).isNull()
    }

    @Test fun `a page knows its stage and its number in it`() {
        assertThat(setupPlace(pages, 2)).isEqualTo(SetupPlace(SetupStage.PHONE, number = 1, count = 5, page = 1, pages = 2))
        assertThat(setupPlace(pages, 6)).isEqualTo(SetupPlace(SetupStage.PROFILE, number = 3, count = 5, page = 2, pages = 2))
        assertThat(setupPlace(pages, 8)).isEqualTo(SetupPlace(SetupStage.ALGORITHM, number = 5, count = 5, page = 1, pages = 1))
    }

    @Test fun `a client has only its own stages`() {
        val client = listOf(null, SetupStage.PHONE, SetupStage.MASTER, SetupStage.MASTER)

        assertThat(stagesOf(client)).containsExactly(SetupStage.PHONE, SetupStage.MASTER).inOrder()
        assertThat(setupPlace(client, 3)).isEqualTo(SetupPlace(SetupStage.MASTER, number = 2, count = 2, page = 2, pages = 2))
    }
}
