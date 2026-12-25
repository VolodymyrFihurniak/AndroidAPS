package app.aaps.plugins.nativecgm.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aaps.core.data.time.T
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.icons.IcCgmInsert
import app.aaps.plugins.nativecgm.R
import app.aaps.plugins.nativecgm.SensorNfc
import app.aaps.plugins.nativecgm.driver.SensorError
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.libre2.LibreScanResult

/** The families as the user knows them. [tested]: it was used with a real sensor, and gave right values. */
internal enum class SensorChoice(val title: String, val how: Int, val family: SensorFamily, val tested: Boolean = false) {

    LIBRE_2("Libre 2 / Libre 2 Plus", R.string.native_cgm_how_nfc, SensorFamily.LIBRE_2),
    LIBRE_3("Libre 3 / 3 Plus", R.string.native_cgm_how_nfc_file, SensorFamily.LIBRE_3),
    DEXCOM_G7("Dexcom G7 / ONE+", R.string.native_cgm_how_code_certificate, SensorFamily.DEXCOM_G7),
    MEDTRUM_NANO("Medtrum Nano", R.string.native_cgm_how_serial_fingerstick, SensorFamily.MEDTRUM_NANO),
    CARESENS_AIR("CareSens Air", R.string.native_cgm_how_qr, SensorFamily.CARESENS_AIR),
    ACCU_CHEK("Accu-Chek SmartGuide", R.string.native_cgm_how_qr_pin, SensorFamily.ACCU_CHEK_SMARTGUIDE),
    SINOCARE("Sinocare iCan", R.string.native_cgm_how_serial_app, SensorFamily.SINOCARE_ICAN),
    SIBIONICS("Sibionics GS1 / 2 / GS3", R.string.native_cgm_how_qr, SensorFamily.SIBIONICS),
    AIDEX("AiDEX X / LinX", R.string.native_cgm_how_serial, SensorFamily.AIDEX),
    ANYTIME("Yuwell Anytime", R.string.native_cgm_how_name_code, SensorFamily.ANYTIME),
    GLUTEC("Glutec MQ", R.string.native_cgm_how_name_fingerstick, SensorFamily.GLUTEC);

    companion object {

        fun of(family: SensorFamily): SensorChoice = entries.first { it.family == family }
    }
}

/** 1. Which sensor. */
@Composable
internal fun SensorChoiceScreen(errors: List<SensorError>, now: Long, onPick: (SensorFamily) -> Unit, onErrors: () -> Unit) {
    SensorPage(buttons = {}) {
        if (SensorChoice.entries.any { !it.tested }) StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_untested), stringResource(R.string.native_cgm_untested_text))
        SensorChoice.entries.forEach { choice ->
            SensorCard(Tone.INFO, onClick = { onPick(choice.family) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                    Icon(IcCgmInsert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = choice.title, style = MaterialTheme.typography.titleSmall)
                        Text(text = stringResource(choice.how), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = stringResource(if (choice.tested) R.string.native_cgm_ready else R.string.native_cgm_not_tested), style = MaterialTheme.typography.labelLarge,
                        color = if (choice.tested) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        // A sensor that cannot be connected has no screen of its own to look for the cause on
        if (errors.isNotEmpty()) ErrorsLink(errors, now, onErrors)
    }
}

/** What the scan screen shows after the phone was held to something. */
internal sealed interface ScanProgress {

    data object Waiting : ScanProgress
    data object Reading : ScanProgress

    /** [result] is one that does not lead to another screen. */
    data class Problem(val result: LibreScanResult) : ScanProgress
}

/** 2. Holding the phone to the sensor. [starting]: the user has confirmed the start of a new one. */
@Composable
internal fun SensorScanScreen(nfc: SensorNfc.State, bluetoothOn: Boolean, progress: ScanProgress, starting: Boolean, onNfcSettings: () -> Unit, onCancel: () -> Unit) {
    SensorPage(
        buttons = {
            if (nfc == SensorNfc.State.OFF) MainButton(stringResource(R.string.native_cgm_nfc_settings), onNfcSettings)
            OtherButton(stringResource(R.string.native_cgm_cancel), onCancel)
        }
    ) {
        if (progress is ScanProgress.Problem) StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_scan_no), problemText(progress.result))
        SensorCard(Tone.INFO, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium), modifier = Modifier.fillMaxWidth()) {
                if (progress == ScanProgress.Reading) CircularProgressIndicator(modifier = Modifier.size(PICTURE_HEIGHT)) else HoldPicture()
                Text(
                    text = stringResource(
                        when {
                            progress == ScanProgress.Reading -> R.string.native_cgm_reading
                            starting                         -> R.string.native_cgm_hold_to_start
                            else                             -> R.string.native_cgm_hold
                        }
                    ),
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(if (progress == ScanProgress.Reading) R.string.native_cgm_do_not_move else R.string.native_cgm_hold_text),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
                )
            }
        }
        SensorCard {
            Ready(nfc == SensorNfc.State.READY, stringResource(R.string.native_cgm_nfc_on), stringResource(if (nfc == SensorNfc.State.MISSING) R.string.native_cgm_nfc_missing else R.string.native_cgm_nfc_off))
            Ready(bluetoothOn, stringResource(R.string.native_cgm_bluetooth_on), stringResource(R.string.native_cgm_bluetooth_off))
        }
        if (!starting) SensorCard(Tone.WARNING) {
            Text(text = stringResource(R.string.native_cgm_takes_over), style = MaterialTheme.typography.titleSmall)
            Text(text = stringResource(R.string.native_cgm_takes_over_text), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun Ready(ok: Boolean, yes: String, no: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        Icon(if (ok) Icons.Default.Check else Icons.Default.Close, contentDescription = null, tint = if (ok) AapsTheme.generalColors.bgInRange else MaterialTheme.colorScheme.error)
        Text(text = if (ok) yes else no, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun problemText(result: LibreScanResult): String = stringResource(
    when (result) {
        is LibreScanResult.Failed       -> when (result.step) {
            LibreScanResult.Failed.Step.IDENTIFY,
            LibreScanResult.Failed.Step.READ      -> R.string.native_cgm_scan_moved
            LibreScanResult.Failed.Step.START     -> R.string.native_cgm_scan_not_started
            LibreScanResult.Failed.Step.BLUETOOTH -> R.string.native_cgm_scan_no_bluetooth
        }

        is LibreScanResult.NotSupported -> when (result.kind) {
            LibreScanResult.NotSupported.Kind.LIBRE_1             -> R.string.native_cgm_scan_libre1
            LibreScanResult.NotSupported.Kind.LIBRE_3_NO_IDENTITY -> R.string.native_cgm_scan_libre3
            LibreScanResult.NotSupported.Kind.LIBRE_3_OTHER_APP   -> R.string.native_cgm_scan_libre3_other
            LibreScanResult.NotSupported.Kind.UNKNOWN             -> R.string.native_cgm_scan_unknown
        }

        is LibreScanResult.Over         -> if (result.failed) R.string.native_cgm_scan_failed_sensor else R.string.native_cgm_scan_over
        is LibreScanResult.NotStarted   -> R.string.native_cgm_scan_other_sensor
        is LibreScanResult.Paired,
        is LibreScanResult.Libre3Paired -> R.string.native_cgm_hold_text
    }
)

/** 3. A sensor that was not started yet. [replacing]: another one still works, and is given up. */
@Composable
internal fun NewSensorScreen(found: LibreScanResult.NotStarted, recordsChange: Boolean, replacing: Boolean, onStart: () -> Unit, onNotNow: () -> Unit) {
    val days = T.mins(found.wearMinutes.toLong()).days().toInt()
    SensorPage(
        buttons = {
            MainButton(stringResource(R.string.native_cgm_start), onStart)
            OtherButton(stringResource(R.string.native_cgm_not_now), onNotNow)
        }
    ) {
        StateCard(Tone.INFO, IcCgmInsert, stringResource(R.string.native_cgm_new_found), stringResource(R.string.native_cgm_model_serial, found.model, found.serial))
        SensorCard {
            ValueRow(stringResource(R.string.native_cgm_warmup), stringResource(R.string.native_cgm_minutes, found.warmupMinutes))
            ValueRow(stringResource(R.string.native_cgm_will_work), stringResource(R.string.native_cgm_days, days))
            ValueRow(stringResource(R.string.native_cgm_log_entry), stringResource(if (recordsChange) R.string.native_cgm_log_change else R.string.native_cgm_log_off))
        }
        SensorCard(Tone.WARNING) {
            Text(text = stringResource(R.string.native_cgm_no_undo), style = MaterialTheme.typography.titleSmall)
            Text(text = stringResource(R.string.native_cgm_no_undo_text, days), style = MaterialTheme.typography.bodyMedium)
            if (replacing) Text(text = stringResource(R.string.native_cgm_replaces), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A phone held to a sensor on the arm. */
@Composable
private fun HoldPicture() {
    val arm = AapsTheme.elementColors.carbs.copy(alpha = 0.45f)
    val body = MaterialTheme.colorScheme.surfaceContainerLowest
    val edge = MaterialTheme.colorScheme.outline
    val phone = MaterialTheme.colorScheme.onSurface
    val waves = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.width(PICTURE_WIDTH).height(PICTURE_HEIGHT)) {
        // Drawn in the units of the mockup: 210 by 170
        scale(size.width / 210f, size.height / 170f, pivot = Offset.Zero) {
            drawPath(Path().apply { moveTo(0f, 170f); cubicTo(10f, 124f, 52f, 110f, 105f, 110f); cubicTo(158f, 110f, 200f, 124f, 210f, 170f); close() }, arm)
            drawOval(edge, Offset(67f, 100f), Size(76f, 24f))
            drawOval(body, Offset(67f, 94f), Size(76f, 24f))
            drawCircle(edge, 2.6f, Offset(105f, 106f))
            rotate(-14f, Offset(105f, 50f)) { drawRoundRect(phone, Offset(42f, 30f), Size(130f, 26f), CornerRadius(8f)) }
            val stroke = Stroke(width = 3f, cap = StrokeCap.Round)
            drawPath(Path().apply { moveTo(85f, 90f); quadraticTo(105f, 78f, 125f, 90f) }, waves, style = stroke)
            drawPath(Path().apply { moveTo(92f, 81f); quadraticTo(105f, 73f, 119f, 81f) }, waves, style = stroke)
        }
    }
}

private val PICTURE_WIDTH = 168.dp
private val PICTURE_HEIGHT = 136.dp
