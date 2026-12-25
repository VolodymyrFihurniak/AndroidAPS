package app.aaps.ui.compose.wizardDialog

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** autoISF build: no insulin on board reads "0.00", a real value keeps its sign */
class WithoutMinusZeroTest {

    @Test
    fun aValueThatRoundsToNothingHasNoSign() {
        assertThat("%.2f".format(java.util.Locale.ROOT, withoutMinusZero(-0.0))).isEqualTo("0.00")
        assertThat("%.2f".format(java.util.Locale.ROOT, withoutMinusZero(-0.004))).isEqualTo("0.00")
    }

    @Test
    fun aRealValueStaysAsItIs() {
        assertThat(withoutMinusZero(-0.006)).isEqualTo(-0.006)
        assertThat(withoutMinusZero(-1.2)).isEqualTo(-1.2)
        assertThat(withoutMinusZero(0.7)).isEqualTo(0.7)
    }
}
