package app.aaps.plugins.nativecgm.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.ListRow
import app.aaps.plugins.nativecgm.R
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.accuchek.AccuChekDriver
import app.aaps.plugins.nativecgm.driver.aidex.AiDexDriver
import app.aaps.plugins.nativecgm.driver.anytime.AnytimeDriver
import app.aaps.plugins.nativecgm.driver.caresens.CareSensAirDriver
import app.aaps.plugins.nativecgm.driver.glutec.GlutecDriver
import app.aaps.plugins.nativecgm.driver.ican.ICanDriver
import app.aaps.plugins.nativecgm.driver.medtrum.MedtrumDriver
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsDriver
import kotlin.math.abs

/** What the user has given so far to connect a sensor. */
internal data class ConnectInput(val code: String = "", val extra: String = "", val type: String = "")

/** The page to connect a sensor by its code: what a family asks for, and what makes a sensor of it. */
internal class ConnectForm(
    @StringRes val text: Int,
    @StringRes val codeLabel: Int,
    /** What to know before the sensor is connected. */
    @StringRes val before: Int,
    @StringRes val extraLabel: Int? = null,
    val camera: Camera = Camera.NONE,
    /** The kinds the user chooses from, by id, for a code. Empty: nothing to choose. */
    val types: (String) -> List<Pair<String, String>> = { emptyList() },
    /** The name of a sensor nearby, or null when it is another device. Null: AAPS does not look for them. */
    val nearby: ((Advertisement) -> String?)? = null,
    /** Why a sensor with this code cannot be connected at all. */
    val impossible: (String) -> Int? = { null },
    /** Null while something is missing or wrong. */
    val sensor: (ConnectInput) -> LinkedSensor?
) {

    /** What the camera reads. */
    enum class Camera { NONE, CODE, EXTRA }

    /** The kind that counts: the chosen one, or the only one. */
    fun typeOf(input: ConnectInput): String = types(input.code).let { all -> all.firstOrNull { it.first == input.type } ?: all.singleOrNull() }?.first.orEmpty()

    /** [input] with what the camera has read, or null when that is another code. */
    fun scanned(input: ConnectInput, text: String): ConnectInput? = when (camera) {
        Camera.NONE  -> null
        Camera.EXTRA -> input.copy(extra = text).takeIf { AnytimeDriver.isCode(text) }
        Camera.CODE  -> input.copy(code = text).takeIf { new -> (types(text).map { it.first }.ifEmpty { listOf("") }).any { sensor(new.copy(type = it, extra = "")) != null } }
    }
}

/** Null: the family has pages of its own. */
internal fun connectForm(family: SensorFamily): ConnectForm? = when (family) {
    SensorFamily.LIBRE_2,
    SensorFamily.LIBRE_3,
    SensorFamily.DEXCOM_G7            -> null

    SensorFamily.MEDTRUM_NANO         -> ConnectForm(R.string.native_cgm_medtrum_text, R.string.native_cgm_serial, R.string.native_cgm_medtrum_before) { MedtrumDriver.sensor(it.code) }

    SensorFamily.CARESENS_AIR         ->
        ConnectForm(R.string.native_cgm_caresens_text, R.string.native_cgm_code_whole, R.string.native_cgm_one_app_text, camera = ConnectForm.Camera.CODE) { CareSensAirDriver.sensor(it.code) }

    SensorFamily.ACCU_CHEK_SMARTGUIDE -> ConnectForm(
        R.string.native_cgm_accuchek_text, R.string.native_cgm_code_whole, R.string.native_cgm_accuchek_before, extraLabel = R.string.native_cgm_accuchek_pin, camera = ConnectForm.Camera.CODE
    ) { AccuChekDriver.sensor(it.code, it.extra.trim()) }

    SensorFamily.SINOCARE_ICAN        ->
        ConnectForm(R.string.native_cgm_ican_text, R.string.native_cgm_serial, R.string.native_cgm_ican_before, camera = ConnectForm.Camera.CODE) { ICanDriver.sensor(it.code) }

    SensorFamily.SIBIONICS            -> ConnectForm(
        R.string.native_cgm_sibionics_text, R.string.native_cgm_code_or_name, R.string.native_cgm_one_app_text, extraLabel = R.string.native_cgm_sibionics_transmitter, camera = ConnectForm.Camera.CODE,
        types = { code -> SibionicsDriver.typesOf(code)?.let { ids -> SibionicsDriver.TYPES.filter { it.first in ids } } ?: SibionicsDriver.TYPES }
    ) { SibionicsDriver.sensor(it.type, it.code, it.extra) }

    SensorFamily.AIDEX                -> ConnectForm(
        R.string.native_cgm_aidex_text, R.string.native_cgm_serial, R.string.native_cgm_aidex_before, camera = ConnectForm.Camera.CODE, nearby = AiDexDriver::nearby,
        impossible = { if (AiDexDriver.needsKeys(it)) R.string.native_cgm_aidex_f else null }
    ) { AiDexDriver.sensor(it.code) }

    SensorFamily.ANYTIME              -> ConnectForm(
        R.string.native_cgm_anytime_text, R.string.native_cgm_name, R.string.native_cgm_one_app_text, extraLabel = R.string.native_cgm_anytime_code, camera = ConnectForm.Camera.EXTRA, nearby = AnytimeDriver::nearby
    ) { AnytimeDriver.sensor(it.code, it.extra) }

    SensorFamily.GLUTEC               ->
        ConnectForm(R.string.native_cgm_glutec_text, R.string.native_cgm_name, R.string.native_cgm_glutec_before, nearby = GlutecDriver::nearby) { GlutecDriver.sensor(it.code, null) }
}

/** The code of a sensor: scanned, typed, or picked from those [nearby]. [replacing]: another sensor still works, and is given up. */
@Composable
internal fun ConnectScreen(
    form: ConnectForm, input: ConnectInput, nearby: List<String>, bluetoothOn: Boolean, replacing: Boolean,
    onInput: (ConnectInput) -> Unit, onScan: () -> Unit, onConnect: (LinkedSensor) -> Unit, onCancel: () -> Unit
) {
    val types = form.types(input.code)
    val type = form.typeOf(input)
    val sensor = form.sensor(input.copy(type = type))
    val impossible = form.impossible(input.code)
    SensorPage(
        buttons = {
            if (sensor != null) MainButton(stringResource(R.string.native_cgm_connect)) { onConnect(sensor) }
            else if (form.camera != ConnectForm.Camera.NONE) MainButton(stringResource(R.string.native_cgm_code_scan), onScan)
            OtherButton(stringResource(R.string.native_cgm_cancel), onCancel)
        }
    ) {
        StateCard(Tone.INFO, Icons.Default.QrCodeScanner, stringResource(R.string.native_cgm_code_title), stringResource(form.text))
        if (nearby.isNotEmpty()) SensorRows {
            nearby.forEach { name ->
                ListRow(
                    title = name, text = stringResource(R.string.native_cgm_nearby), opensPage = false,
                    leading = { RadioButton(selected = name == input.code, onClick = null) }, onClick = { onInput(input.copy(code = name)) }
                )
            }
        }
        SensorCard {
            Field(input.code, form.codeLabel, last = form.extraLabel == null) { onInput(input.copy(code = it)) }
            if (form.extraLabel != null) Field(input.extra, form.extraLabel, last = true) { onInput(input.copy(extra = it)) }
            if (input.code.isNotEmpty() && types.size > 1) {
                Text(text = stringResource(R.string.native_cgm_which), style = MaterialTheme.typography.titleSmall)
                Column(modifier = Modifier.selectableGroup()) {
                    types.forEach { (id, name) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
                            modifier = Modifier.fillMaxWidth().selectable(selected = id == type, role = Role.RadioButton) { onInput(input.copy(type = id)) }
                        ) {
                            RadioButton(selected = id == type, onClick = null, modifier = Modifier.padding(vertical = AapsSpacing.medium))
                            Text(text = name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            // With a kind still to choose, the question above says what is missing
            if (input.code.isNotEmpty() && sensor == null && impossible == null && (types.size < 2 || type.isNotEmpty())) Text(
                text = stringResource(R.string.native_cgm_code_not_yet), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (impossible != null) StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_cannot), stringResource(impossible))
        SensorCard { Ready(bluetoothOn, stringResource(R.string.native_cgm_bluetooth_on), stringResource(R.string.native_cgm_bluetooth_off)) }
        SensorCard(Tone.WARNING) {
            Text(text = stringResource(R.string.native_cgm_before), style = MaterialTheme.typography.titleSmall)
            Text(text = stringResource(form.before), style = MaterialTheme.typography.bodyMedium)
            if (replacing) Text(text = stringResource(R.string.native_cgm_replaces), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Field(value: String, @StringRes label: Int, last: Boolean, onValue: (String) -> Unit) = OutlinedTextField(
    value = value, onValueChange = onValue, label = { Text(stringResource(label)) }, singleLine = true,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = if (last) ImeAction.Done else ImeAction.Next),
    modifier = Modifier.fillMaxWidth()
)

/** Once on a phone: the file a Libre 3 needs. AAPS does not have it, so the user brings it in. */
@Composable
internal fun IdentityScreen(refused: Boolean, onChoose: () -> Unit, onCancel: () -> Unit) {
    SensorPage(
        buttons = {
            MainButton(stringResource(R.string.native_cgm_identity_choose), onChoose)
            OtherButton(stringResource(R.string.native_cgm_cancel), onCancel)
        }
    ) {
        if (refused) StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_identity_no), stringResource(R.string.native_cgm_identity_no_text))
        StateCard(Tone.INFO, Icons.Default.Key, stringResource(R.string.native_cgm_identity), stringResource(R.string.native_cgm_identity_text))
        SensorCard {
            Text(text = stringResource(R.string.native_cgm_identity_what), style = MaterialTheme.typography.titleSmall)
            Text(text = stringResource(R.string.native_cgm_identity_what_text), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * A fingerstick for the sensor. [typed] is in the units of the user, [mgdl] the same in mg/dL or null when it is no usable
 * number, and [sensorMgdl] what the sensor says now.
 */
@Composable
internal fun FingerstickScreen(typed: String, mgdl: Double?, sensorMgdl: Double?, onTyped: (String) -> Unit, onGive: (Double) -> Unit, onCancel: () -> Unit) {
    SensorPage(
        buttons = {
            if (mgdl != null) MainButton(stringResource(R.string.native_cgm_fingerstick_give)) { onGive(mgdl) }
            OtherButton(stringResource(R.string.native_cgm_cancel), onCancel)
        }
    ) {
        StateCard(Tone.INFO, Icons.Default.WaterDrop, stringResource(R.string.native_cgm_fingerstick), stringResource(R.string.native_cgm_fingerstick_text))
        SensorCard {
            OutlinedTextField(
                value = typed, onValueChange = { text -> onTyped(text.filter { it.isDigit() || it == '.' || it == ',' }.take(LONGEST_VALUE)) },
                label = { Text(unitText()) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth()
            )
        }
        if (mgdl != null && sensorMgdl != null && abs(mgdl - sensorMgdl) > sensorMgdl * FAR_OFF)
            StateCard(Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_fingerstick_far), stringResource(R.string.native_cgm_fingerstick_far_text))
        SensorCard(Tone.WARNING) {
            Text(text = stringResource(R.string.native_cgm_before), style = MaterialTheme.typography.titleSmall)
            Text(text = stringResource(R.string.native_cgm_fingerstick_before), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The typed value as a number, with a point or a comma. */
internal fun typedValue(text: String): Double? = text.replace(',', '.').toDoubleOrNull()

/** What a meter can measure and a sensor may be corrected with (mg/dL). */
internal val FINGERSTICK_RANGE = 40.0..400.0

private const val LONGEST_VALUE = 5
private const val FAR_OFF = 0.3
