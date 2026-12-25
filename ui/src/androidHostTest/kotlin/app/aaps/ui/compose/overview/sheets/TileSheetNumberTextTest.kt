package app.aaps.ui.compose.overview.sheets

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.Locale

/** autoISF build: numbers in the tile sheets are written as the language of the phone writes them. */
internal class TileSheetNumberTextTest {

    private val before = Locale.getDefault()

    @AfterEach
    fun restoreLanguage() = Locale.setDefault(before)

    @Test
    fun `a language with a decimal comma gets a comma`() {
        Locale.setDefault(Locale.forLanguageTag("uk-UA"))

        assertThat(0.0.sheetText(0.01)).isEqualTo("0,00")
        assertThat(7.2.sheetText(0.1)).isEqualTo("7,2")
        assertThat(stepChipText(0.5)).isEqualTo("0,5")
    }

    @Test
    fun `a whole step has no decimals`() {
        Locale.setDefault(Locale.forLanguageTag("uk-UA"))

        assertThat(132.0.sheetText(1.0)).isEqualTo("132")
        assertThat(stepChipText(2.0)).isEqualTo("2")
    }

    @Test
    fun `a language with a decimal dot keeps the dot`() {
        Locale.setDefault(Locale.US)

        assertThat(1.5.sheetText(0.05)).isEqualTo("1.50")
        assertThat(stepChipText(0.5)).isEqualTo("0.5")
    }
}
