package app.aaps.plugins.nativecgm.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SignalCellularAlt1Bar
import androidx.compose.material.icons.filled.SignalCellularAlt2Bar
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.plugins.dexcomg7.driver.identity.G7Gs1ApplicatorParser
import app.aaps.plugins.dexcomg7.driver.identity.G7SensorIdentity
import app.aaps.plugins.dexcomg7.driver.scan.G7ScanResult
import app.aaps.plugins.dexcomg7.driver.session.G7SessionStart
import app.aaps.plugins.nativecgm.R

/** Once on a phone: the certificates a new sensor asks for. AAPS does not have them, so the user brings them in. */
@Composable
internal fun CertificateScreen(refused: Boolean, onScan: () -> Unit, onCancel: () -> Unit) {
    SensorPage(
        buttons = {
            MainButton(stringResource(R.string.native_cgm_certificate_scan), onScan)
            OtherButton(stringResource(R.string.native_cgm_cancel), onCancel)
        }
    ) {
        if (refused) StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_certificate_no), stringResource(R.string.native_cgm_certificate_no_text))
        StateCard(Tone.INFO, Icons.Default.Key, stringResource(R.string.native_cgm_certificate), stringResource(R.string.native_cgm_certificate_text))
        SensorCard {
            Text(text = stringResource(R.string.native_cgm_certificate_where), style = MaterialTheme.typography.titleSmall)
            Text(text = stringResource(R.string.native_cgm_certificate_where_text), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The code on the applicator: scanned, or its 4 digits typed. [replacing]: another sensor still works, and is given up. */
@Composable
internal fun CodeScreen(code: String, bluetoothOn: Boolean, replacing: Boolean, onCode: (String) -> Unit, onScan: () -> Unit, onNext: () -> Unit, onCancel: () -> Unit) {
    val complete = G7SessionStart.isValidPairingCode(code)
    SensorPage(
        buttons = {
            if (complete) MainButton(stringResource(R.string.native_cgm_next), onNext) else MainButton(stringResource(R.string.native_cgm_code_scan), onScan)
            OtherButton(stringResource(R.string.native_cgm_cancel), onCancel)
        }
    ) {
        StateCard(Tone.INFO, Icons.Default.QrCodeScanner, stringResource(R.string.native_cgm_code_title), stringResource(R.string.native_cgm_code_text))
        SensorCard {
            OutlinedTextField(
                value = code, onValueChange = { text -> onCode(text.filter { it.isDigit() }.take(G7SessionStart.EXPECTED_CODE_LENGTH)) },
                label = { Text(stringResource(R.string.native_cgm_code_label)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { if (complete) onNext() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        SensorCard { Ready(bluetoothOn, stringResource(R.string.native_cgm_bluetooth_on), stringResource(R.string.native_cgm_bluetooth_off)) }
        SensorCard(Tone.WARNING) {
            Text(text = stringResource(R.string.native_cgm_g7_one_app), style = MaterialTheme.typography.titleSmall)
            Text(text = stringResource(R.string.native_cgm_g7_one_app_text), style = MaterialTheme.typography.bodyMedium)
            if (replacing) Text(text = stringResource(R.string.native_cgm_replaces), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The sensors near the phone. With a scanned code AAPS finds the right one, with a typed one only the user knows it. */
@Composable
internal fun FindScreen(found: List<G7ScanResult>, scanned: Boolean, bluetoothOn: Boolean, onPick: (G7ScanResult) -> Unit, onCancel: () -> Unit) {
    SensorPage(buttons = { OtherButton(stringResource(R.string.native_cgm_cancel), onCancel) }) {
        if (bluetoothOn) StateCard(Tone.INFO, null, stringResource(R.string.native_cgm_find), stringResource(if (scanned) R.string.native_cgm_find_scanned else R.string.native_cgm_find_pick)) {
            CircularProgressIndicator(modifier = Modifier.size(PROGRESS))
        }
        else StateCard(Tone.WARNING, Icons.Default.Bluetooth, stringResource(R.string.native_cgm_bluetooth_off), stringResource(R.string.native_cgm_bluetooth_off_text))
        found.forEach { sensor ->
            SensorCard(onClick = { onPick(sensor) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = sensor.name ?: sensor.address, style = MaterialTheme.typography.titleSmall)
                        if (sensor.phoneSlotHeld == true) Text(
                            text = stringResource(R.string.native_cgm_find_busy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        when {
                            sensor.rssi >= STRONG -> Icons.Default.SignalCellularAlt
                            sensor.rssi >= MIDDLE -> Icons.Default.SignalCellularAlt2Bar
                            else                  -> Icons.Default.SignalCellularAlt1Bar
                        },
                        contentDescription = stringResource(R.string.native_cgm_find_signal, sensor.rssi), tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** The camera with a line that says what to hold in front of it. */
@Composable
internal fun CameraScreen(hint: String, onScanned: (String) -> Boolean, onCancel: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium), modifier = Modifier.fillMaxSize().padding(horizontal = AapsSpacing.extraLarge, vertical = AapsSpacing.medium)) {
        Text(text = hint, style = MaterialTheme.typography.bodyLarge)
        CodeCamera(onScanned, Modifier.weight(1f).fillMaxWidth())
        OtherButton(stringResource(R.string.native_cgm_cancel), onCancel)
    }
}

/** The sensor of the typed digits. [scanned] is the last whole code the camera has read: the user sees only its digits. */
internal fun identityOf(code: String, scanned: G7SensorIdentity?): G7SensorIdentity? = scanned?.takeIf { it.pin == code } ?: G7Gs1ApplicatorParser.parse(code)

private val PROGRESS = 34.dp
private const val STRONG = -65
private const val MIDDLE = -80
