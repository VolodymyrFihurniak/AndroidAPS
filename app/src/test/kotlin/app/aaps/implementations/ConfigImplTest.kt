package app.aaps.implementations

import androidx.documentfile.provider.DocumentFile
import app.aaps.core.interfaces.configuration.ExternalOptions
import app.aaps.core.interfaces.maintenance.FileListProvider
import app.aaps.di.ExternalOptionsOverride
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class ConfigImplTest {

    /** Every option has its file in the extra folder. */
    private val folder = run {
        val files = ExternalOptions.entries.map { option -> mock<DocumentFile> { on { name } doReturn option.filename } }.toTypedArray()
        mock<DocumentFile> { on { listFiles() } doReturn files }
    }
    private val fileListProvider = mock<FileListProvider> { on { ensureExtraDirExists() } doReturn folder }

    @Test
    fun `made up glucose is refused in an app that is not a test app`() {
        // autoISF build: the folder of the test app can be the folder of the app that drives the pump
        val sut = ConfigImpl({ fileListProvider }, ExternalOptionsOverride.NONE)

        assertThat(ExternalOptions.entries.filterNot { sut.isEnabled(it) }).containsExactlyElementsIn(ExternalOptions.entries.filter { it.madeUpGlucose })
        assertThat(ExternalOptions.EMULATE_DEXCOM_G7.madeUpGlucose).isTrue()
    }
}
