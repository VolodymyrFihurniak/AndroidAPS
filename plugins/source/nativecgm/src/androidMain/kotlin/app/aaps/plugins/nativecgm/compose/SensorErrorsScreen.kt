package app.aaps.plugins.nativecgm.compose

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.plugins.nativecgm.R
import app.aaps.plugins.nativecgm.driver.SensorError
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorSnapshot

/** The errors as a row on another screen: the last one, or that there was none. */
@Composable
internal fun ErrorsLink(errors: List<SensorError>, now: Long, onClick: () -> Unit) {
    val last = errors.firstOrNull()
    ListRow(
        title = stringResource(R.string.native_cgm_errors),
        text = if (last == null) stringResource(R.string.native_cgm_errors_none)
        else stringResource(R.string.native_cgm_errors_last, stringResource(last.kind.title()), agoText(now - last.lastMs)),
        onClick = onClick
    )
}

/** autoISF build: what went wrong lately: when, in plain words, what to do, and the code of the sensor or the phone. */
@Composable
internal fun SensorErrorsScreen(errors: List<SensorError>, onCopy: () -> Unit) {
    SensorPage(buttons = { if (errors.isNotEmpty()) OtherButton(stringResource(R.string.native_cgm_errors_copy), onCopy) }) {
        if (errors.isEmpty()) StateCard(Tone.PLAIN, Icons.Default.CheckCircle, stringResource(R.string.native_cgm_errors_none), stringResource(R.string.native_cgm_errors_none_text))
        errors.forEach { error ->
            SensorCard {
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                        Text(text = stringResource(error.kind.title()), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (error.count > 1) Text(
                            text = stringResource(R.string.native_cgm_errors_times, error.count),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(text = timesOf(error, LocalDateUtil.current), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = stringResource(error.kind.text()), style = MaterialTheme.typography.bodyMedium)
                    if (error.code.isNotEmpty()) Text(
                        text = stringResource(R.string.native_cgm_errors_code, error.code),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** From the first to the last time, or the one time when both are in the same minute. */
private fun timesOf(error: SensorError, dateUtil: DateUtil): String {
    val first = dateUtil.dateAndTimeString(error.firstMs)
    val last = dateUtil.dateAndTimeString(error.lastMs)
    return when {
        first == last                                                                -> first
        dateUtil.dateString(error.firstMs) == dateUtil.dateString(error.lastMs) -> "$first – ${dateUtil.timeString(error.lastMs)}"
        else                                                                         -> "$first – $last"
    }
}

/**
 * The list as text, for a report. In the names of the code, so it reads the same in every language. With the kind of the
 * sensor and the phone, and without its serial number, address or keys.
 */
internal fun errorsAsText(errors: List<SensorError>, sensor: SensorSnapshot?, dateUtil: DateUtil): String = buildString {
    appendLine("AAPS native CGM, ${sensor?.let { "${it.model}, ${it.phase}" } ?: "no sensor"}")
    appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
    errors.forEach { appendLine("${timesOf(it, dateUtil)}  ${it.kind} x${it.count}${if (it.code.isEmpty()) "" else "  ${it.code}"}") }
}

@StringRes
internal fun SensorErrorKind.title(): Int = when (this) {
    SensorErrorKind.SCAN_MOVED          -> R.string.native_cgm_err_scan_moved
    SensorErrorKind.SCAN_NOT_STARTED    -> R.string.native_cgm_err_scan_not_started
    SensorErrorKind.SCAN_NO_BLUETOOTH   -> R.string.native_cgm_err_scan_no_bluetooth
    SensorErrorKind.SCAN_NOT_SUPPORTED  -> R.string.native_cgm_err_scan_not_supported
    SensorErrorKind.SCAN_OVER           -> R.string.native_cgm_err_scan_over
    SensorErrorKind.BLUETOOTH_OFF       -> R.string.native_cgm_err_bluetooth_off
    SensorErrorKind.NOT_ALLOWED         -> R.string.native_cgm_err_not_allowed
    SensorErrorKind.NOT_FOUND           -> R.string.native_cgm_err_not_found
    SensorErrorKind.LINK_LOST           -> R.string.native_cgm_err_link_lost
    SensorErrorKind.SILENT              -> R.string.native_cgm_err_silent
    SensorErrorKind.LOGIN_REFUSED       -> R.string.native_cgm_err_login_refused
    SensorErrorKind.NEEDS_SCAN          -> R.string.native_cgm_err_needs_scan
    SensorErrorKind.DAMAGED             -> R.string.native_cgm_err_damaged
    SensorErrorKind.PHONE_CLOCK         -> R.string.native_cgm_err_phone_clock
    SensorErrorKind.TOO_COLD            -> R.string.native_cgm_err_too_cold
    SensorErrorKind.TOO_WARM            -> R.string.native_cgm_err_too_warm
    SensorErrorKind.UNSTABLE            -> R.string.native_cgm_err_unstable
    SensorErrorKind.NOT_STORED          -> R.string.native_cgm_err_not_stored
    SensorErrorKind.NEEDS_CALIBRATION   -> R.string.native_cgm_err_needs_fingerstick
    SensorErrorKind.NOT_STARTED         -> R.string.native_cgm_err_not_started
    SensorErrorKind.CALIBRATION_REFUSED -> R.string.native_cgm_err_fingerstick_refused
    SensorErrorKind.ENDED               -> R.string.native_cgm_err_ended
    SensorErrorKind.FAILED              -> R.string.native_cgm_err_failed
}

@StringRes
internal fun SensorErrorKind.text(): Int = when (this) {
    SensorErrorKind.SCAN_MOVED          -> R.string.native_cgm_scan_moved
    SensorErrorKind.SCAN_NOT_STARTED    -> R.string.native_cgm_scan_not_started
    SensorErrorKind.SCAN_NO_BLUETOOTH   -> R.string.native_cgm_scan_no_bluetooth
    SensorErrorKind.SCAN_NOT_SUPPORTED  -> R.string.native_cgm_scan_unknown
    SensorErrorKind.SCAN_OVER           -> R.string.native_cgm_scan_over
    SensorErrorKind.BLUETOOTH_OFF       -> R.string.native_cgm_bluetooth_off_text
    SensorErrorKind.NOT_ALLOWED         -> R.string.native_cgm_err_not_allowed_text
    SensorErrorKind.NOT_FOUND           -> R.string.native_cgm_err_not_found_text
    SensorErrorKind.LINK_LOST           -> R.string.native_cgm_err_link_lost_text
    SensorErrorKind.SILENT              -> R.string.native_cgm_err_silent_text
    SensorErrorKind.LOGIN_REFUSED       -> R.string.native_cgm_err_login_refused_text
    SensorErrorKind.NEEDS_SCAN          -> R.string.native_cgm_taken_text
    SensorErrorKind.DAMAGED             -> R.string.native_cgm_err_damaged_text
    SensorErrorKind.PHONE_CLOCK         -> R.string.native_cgm_phone_clock
    SensorErrorKind.TOO_COLD            -> R.string.native_cgm_err_too_cold_text
    SensorErrorKind.TOO_WARM            -> R.string.native_cgm_err_too_warm_text
    SensorErrorKind.UNSTABLE            -> R.string.native_cgm_unstable_text
    SensorErrorKind.NOT_STORED          -> R.string.native_cgm_err_not_stored_text
    SensorErrorKind.NEEDS_CALIBRATION   -> R.string.native_cgm_needs_fingerstick
    SensorErrorKind.NOT_STARTED         -> R.string.native_cgm_not_started
    SensorErrorKind.CALIBRATION_REFUSED -> R.string.native_cgm_err_fingerstick_refused_text
    SensorErrorKind.ENDED               -> R.string.native_cgm_ended
    SensorErrorKind.FAILED              -> R.string.native_cgm_failed
}
