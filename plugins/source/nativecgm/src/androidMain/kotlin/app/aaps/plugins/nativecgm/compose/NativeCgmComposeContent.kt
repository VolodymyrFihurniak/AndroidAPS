package app.aaps.plugins.nativecgm.compose

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.interfaces.pump.ble.AdapterState
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.ComposablePluginContent
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.LocalPreferences
import app.aaps.core.ui.compose.ToolbarConfig
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.plugins.nativecgm.NativeCgmPlugin
import app.aaps.plugins.nativecgm.R
import app.aaps.plugins.nativecgm.SensorNfc
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.libre2.Libre2ScanResult
import app.aaps.plugins.source.compose.BgSourceComposeContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import app.aaps.core.ui.compose.stringResource as refResource

/** autoISF build: the screens of the direct sensor: the sensor in use, or the way to connect one. */
class NativeCgmComposeContent(private val plugin: NativeCgmPlugin) : ComposablePluginContent {

    private enum class Page { SENSOR, CHOICE, SCAN, NEW_SENSOR, ERRORS, READINGS }

    @Composable
    override fun Render(setToolbarConfig: (ToolbarConfig) -> Unit, onNavigateBack: () -> Unit, onSettings: (() -> Unit)?) {
        val snapshot by plugin.libre2.snapshot.collectAsStateWithLifecycle()
        val errors by plugin.errors.all.collectAsStateWithLifecycle()
        val adapter by plugin.bluetooth.collectAsStateWithLifecycle()
        val dateUtil = LocalDateUtil.current
        val preferences = LocalPreferences.current
        val context = LocalContext.current
        val clipboard = LocalClipboard.current
        val scope = rememberCoroutineScope()

        var asked by rememberSaveable { mutableStateOf(Page.SENSOR) }
        /** Where Back leads from the scan and the errors. */
        var before by rememberSaveable { mutableStateOf(Page.SENSOR) }
        // Lost when the system ends the app: then the sensor is scanned once more, and nothing was started
        var found by remember { mutableStateOf<Libre2ScanResult.NotStarted?>(null) }
        var startSerial by remember { mutableStateOf<String?>(null) }
        var progress by remember { mutableStateOf<ScanProgress>(ScanProgress.Waiting) }
        var disconnecting by rememberSaveable { mutableStateOf(false) }

        val sensor = snapshot
        val home = if (sensor == null) Page.CHOICE else Page.SENSOR
        val page = when {
            asked == Page.SENSOR                        -> home
            asked == Page.NEW_SENSOR && found == null   -> home
            else                                        -> asked
        }

        fun open(next: Page) {
            before = if (page == Page.CHOICE) Page.CHOICE else Page.SENSOR
            asked = next
        }

        fun scan(serial: String? = null) {
            startSerial = serial
            progress = ScanProgress.Waiting
            asked = Page.SCAN
        }

        val back: () -> Unit = {
            when (page) {
                home                    -> onNavigateBack()
                Page.SCAN, Page.ERRORS  -> asked = before
                else                    -> asked = Page.SENSOR
            }
        }
        BackHandler(enabled = page != home, onBack = back)

        var now by remember { mutableLongStateOf(dateUtil.now()) }
        LaunchedEffect(snapshot, errors) {
            while (true) {
                now = dateUtil.now()
                delay(CLOCK_MS)
            }
        }

        Toolbar(page, setToolbarConfig, back, onSettings) { open(Page.READINGS) }

        when (page) {
            Page.SENSOR     -> if (sensor != null) {
                val reading = sensor.lastReading
                var used by remember { mutableStateOf<Double?>(null) }
                LaunchedEffect(reading?.timeMs) { used = reading?.let { plugin.usedValue(it) } }
                SensorInfoScreen(
                    SensorInfoState(
                        sensor, used, now, bluetoothOn = adapter != AdapterState.OFF,
                        calibration = if (onSettings == null) null else preferences.get(DoubleKey.FslCalOffset) to preferences.get(DoubleKey.FslCalSlope),
                        errors = errors
                    ),
                    onScan = { before = Page.SENSOR; scan() },
                    onNewSensor = { asked = Page.CHOICE },
                    onDisconnect = { disconnecting = true },
                    onErrors = { open(Page.ERRORS) },
                    onCalibration = { onSettings?.invoke() }
                )
            }

            Page.CHOICE     -> SensorChoiceScreen(errors, now, onPick = { before = Page.CHOICE; scan() }, onErrors = { open(Page.ERRORS) })

            Page.SCAN       -> {
                val nfc = scanning(startSerial, onReading = { progress = ScanProgress.Reading }) { result ->
                    when (result) {
                        is Libre2ScanResult.Paired     -> asked = Page.SENSOR
                        // While a start was confirmed, another new sensor is not taken for the confirmed one
                        is Libre2ScanResult.NotStarted ->
                            if (startSerial != null) progress = ScanProgress.Problem(result)
                            else {
                                found = result
                                asked = Page.NEW_SENSOR
                            }

                        else                           -> progress = ScanProgress.Problem(result)
                    }
                }
                SensorScanScreen(
                    nfc, bluetoothOn = adapter != AdapterState.OFF, progress, starting = startSerial != null,
                    onNfcSettings = { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }, onCancel = back
                )
            }

            Page.NEW_SENSOR -> found?.let {
                NewSensorScreen(
                    it, recordsChange = preferences.get(BooleanKey.BgSourceCreateSensorChange),
                    replacing = sensor != null && sensor.phase !in setOf(SensorPhase.ENDED, SensorPhase.FAILED),
                    onStart = { scan(it.serial) }, onNotNow = { asked = Page.SENSOR }
                )
            }

            Page.ERRORS     -> SensorErrorsScreen(errors) {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("AAPS", errorsAsText(errors, sensor, dateUtil)))) }
            }

            Page.READINGS   -> BgSourceComposeContent(stringResource(R.string.native_cgm_readings)).Render(setToolbarConfig, back, onSettings)
        }

        if (disconnecting) OkCancelDialog(
            title = stringResource(R.string.native_cgm_disconnect),
            message = stringResource(R.string.native_cgm_disconnect_text),
            onConfirm = {
                disconnecting = false
                scope.launch { plugin.disconnect() }
            },
            onDismiss = { disconnecting = false }
        )
    }

    @Composable
    private fun Toolbar(page: Page, setToolbarConfig: (ToolbarConfig) -> Unit, back: () -> Unit, onSettings: (() -> Unit)?, onReadings: () -> Unit) {
        // The list of readings makes its own
        if (page == Page.READINGS) return
        val title = stringResource(
            when (page) {
                Page.CHOICE     -> R.string.native_cgm_new_sensor
                Page.SCAN,
                Page.NEW_SENSOR -> R.string.native_cgm_libre2
                Page.ERRORS     -> R.string.native_cgm_errors
                else            -> R.string.native_cgm_sensor
            }
        )
        val currentBack by rememberUpdatedState(back)
        val actions: @Composable RowScope.() -> Unit = {
            if (page == Page.SENSOR) IconButton(onClick = onReadings) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = stringResource(R.string.native_cgm_readings))
            }
            if (onSettings != null && (page == Page.SENSOR || page == Page.CHOICE)) IconButton(onClick = onSettings) {
                Icon(Icons.Default.Settings, contentDescription = refResource(CoreUiStrings.settings))
            }
        }
        LaunchedEffect(page, title) {
            setToolbarConfig(
                ToolbarConfig(
                    title = title,
                    navigationIcon = { IconButton(onClick = { currentBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = refResource(CoreUiStrings.back)) } },
                    actions = actions
                )
            )
        }
    }

    /** Reads the sensor the phone is held to, while the scan screen is in front. Returns whether NFC is there and on. */
    @Composable
    private fun scanning(startSerial: String?, onReading: () -> Unit, onResult: (Libre2ScanResult) -> Unit): SensorNfc.State {
        val activity: Activity? = LocalActivity.current
        val nfc = remember(activity) { activity?.let { SensorNfc(it) } }
        val vibrator = LocalContext.current.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator?
        val scope = rememberCoroutineScope()
        val currentResult by rememberUpdatedState(onResult)
        var state by remember { mutableStateOf(nfc?.state ?: SensorNfc.State.MISSING) }
        // NFC can be switched on from the quick settings, with this screen still in front
        LaunchedEffect(nfc) {
            while (true) {
                state = nfc?.state ?: SensorNfc.State.MISSING
                delay(NFC_CHECK_MS)
            }
        }
        LifecycleResumeEffect(nfc, state, startSerial) {
            if (state == SensorNfc.State.READY) nfc?.start { uid, tag ->
                onReading()
                // On a thread of the system. Finished also when the user leaves the screen: the sensor may be started by then.
                val result = runBlocking { plugin.scanned(uid, tag, startSerial) }
                vibrator?.vibrate(if (result is Libre2ScanResult.Failed) VibrationEffect.createWaveform(FAILED_PATTERN, -1) else VibrationEffect.createOneShot(DONE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
                scope.launch { currentResult(result) }
            }
            onPauseOrDispose { nfc?.stop() }
        }
        return state
    }

    private companion object {

        const val CLOCK_MS = 10_000L
        const val NFC_CHECK_MS = 1_000L
        const val DONE_MS = 250L
        val FAILED_PATTERN = longArrayOf(0, 80, 80, 80)
    }
}
