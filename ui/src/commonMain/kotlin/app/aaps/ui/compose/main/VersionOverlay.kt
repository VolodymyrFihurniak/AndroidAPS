package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.aaps.core.keys.LongComposedKey
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.LocalPreferences

/**
 * @see VersionOverlayPreview
 */
@Composable
fun VersionOverlay(
    modifier: Modifier = Modifier,
) {
    val config = LocalConfig.current
    val preferences = LocalPreferences.current
    val density = LocalDensity.current
    if (config.APS || config.PUMPCONTROL) {
        val colors = AapsTheme.generalColors
        val versionColor = when {
            config.COMMITTED                                                          -> colors.versionCommitted
            preferences.get(LongComposedKey.AppExpiration, config.VERSION_NAME) != 0L -> colors.versionWarning
            else                                                                      -> colors.versionUncommitted
        }
        Text(
            text = "${config.VERSION_NAME} (${config.HEAD.substring(0, minOf(4, config.HEAD.length))})",
            color = versionColor,
            // autoISF build: sizes in dp. With a big system font the label grew out of its place and lay over the
            // tiles. "Manage" shows the version in the size of the system font.
            fontSize = with(density) { 10.dp.toSp() },
            // Own line height: the inherited one (24 sp) made the box of this one line as tall as a
            // chip, so where it is placed is where its text is.
            lineHeight = with(density) { VERSION_LABEL_HEIGHT.toSp() },
            maxLines = 1,
            modifier = modifier.padding(end = 4.dp)
        )
    }
}

/** The height of the version label. It does not follow the system font, so the label stays inside the header. */
internal val VERSION_LABEL_HEIGHT = 12.dp
