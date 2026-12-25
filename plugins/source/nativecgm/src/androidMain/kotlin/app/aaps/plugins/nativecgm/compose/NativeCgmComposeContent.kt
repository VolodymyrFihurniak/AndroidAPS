package app.aaps.plugins.nativecgm.compose

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.core.ui.compose.ToolbarConfig
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.plugins.dexcomg7.driver.identity.G7Gs1ApplicatorParser
import app.aaps.plugins.dexcomg7.driver.identity.G7SensorIdentity
import app.aaps.plugins.dexcomg7.driver.pairing.G7PairingCertsQr
import app.aaps.plugins.dexcomg7.driver.scan.G7ScanResult
import app.aaps.plugins.nativecgm.NativeCgmPlugin
import app.aaps.plugins.nativecgm.R
import app.aaps.plugins.nativecgm.SensorNfc
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.dexcomg7.DexcomG7Driver
import app.aaps.plugins.nativecgm.driver.libre2.LibreScanResult
import app.aaps.plugins.nativecgm.driver.libre3.Libre3KeySource
import app.aaps.plugins.nativecgm.driver.libre3.LibreViewLogin
import app.aaps.plugins.source.compose.BgSourceComposeContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import app.aaps.core.ui.compose.stringResource as refResource

/** autoISF build: the screens of the direct sensor: the sensor in use, or the way to connect one. */
class NativeCgmComposeContent(private val plugin: NativeCgmPlugin) : ComposablePluginContent {

    private enum class Page {
        SENSOR, CHOICE, ERRORS, READINGS,

        // Libre 2
        SCAN, NEW_SENSOR,

        // Dexcom G7
        CERTIFICATE, CERTIFICATE_CAMERA, CODE, CODE_CAMERA, FIND,

        // Libre 3, from its scan
        ACCOUNT, KEYS,

        // All the others
        CONNECT, CONNECT_CAMERA, FINGERSTICK
    }

    @Composable
    override fun Render(setToolbarConfig: (ToolbarConfig) -> Unit, onNavigateBack: () -> Unit, onSettings: (() -> Unit)?) {
        val snapshot by plugin.sensor.collectAsStateWithLifecycle(plugin.sensorNow)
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
        var found by remember { mutableStateOf<LibreScanResult.NotStarted?>(null) }
        var startSerial by remember { mutableStateOf<String?>(null) }
        var progress by remember { mutableStateOf<ScanProgress>(ScanProgress.Waiting) }
        var disconnecting by rememberSaveable { mutableStateOf(false) }

        var code by rememberSaveable { mutableStateOf("") }
        var scannedCode by remember { mutableStateOf<G7SensorIdentity?>(null) }
        var certificateRefused by remember { mutableStateOf(false) }

        /** The family that is being connected. */
        var family by rememberSaveable { mutableStateOf(SensorFamily.LIBRE_2) }
        var input by remember { mutableStateOf(ConnectInput()) }
        var libre3 by remember { mutableStateOf(plugin.libre3Setup()) }
        // Not kept when the system ends the app: a password is in it
        var account by remember { mutableStateOf(AccountInput()) }
        var keys by remember { mutableStateOf(KeyInput()) }
        var removingKeys by remember { mutableStateOf(false) }
        var typedFingerstick by rememberSaveable { mutableStateOf("") }
        /** The serial number of the sensor and what it was given, as text. */
        var fingerstick by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }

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

        /** The first page to connect a sensor of [family]. */
        fun connect(picked: SensorFamily) {
            family = picked
            before = if (page == Page.CHOICE) Page.CHOICE else Page.SENSOR
            when (picked) {
                SensorFamily.LIBRE_2,
                SensorFamily.LIBRE_3   -> scan()

                SensorFamily.DEXCOM_G7 -> {
                    // The same sensor again has the same code
                    code = if (page == Page.SENSOR) plugin.dexcomG7.code.orEmpty() else ""
                    scannedCode = null
                    certificateRefused = false
                    asked = if (plugin.dexcomG7.hasCertificates) Page.CODE else Page.CERTIFICATE
                }

                else                   -> {
                    input = ConnectInput()
                    asked = Page.CONNECT
                }
            }
        }

        fun signIn(replaceOther: Boolean) {
            val sent = account
            account = sent.copy(asking = true, problem = null)
            scope.launch {
                val result = plugin.libreViewAccount(sent.email, sent.password, replaceOther)
                libre3 = plugin.libre3Setup()
                // The password is needed again only when the user has to agree first
                account = if (asked != Page.ACCOUNT) AccountInput() else if (result == LibreViewLogin.Result.OtherPhone) sent.copy(problem = result) else sent.copy(password = "", problem = result.takeIf { it !is LibreViewLogin.Result.Account })
            }
        }

        val back: () -> Unit = {
            when (page) {
                home                    -> onNavigateBack()
                Page.CERTIFICATE_CAMERA -> asked = Page.CERTIFICATE
                Page.CODE_CAMERA,
                Page.FIND               -> asked = Page.CODE
                Page.CONNECT_CAMERA     -> asked = Page.CONNECT
                Page.ACCOUNT, Page.KEYS -> {
                    account = AccountInput()
                    scan()
                }

                Page.SCAN, Page.ERRORS,
                Page.CONNECT,
                Page.CERTIFICATE,
                Page.CODE               -> asked = before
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

        val keyFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                val taken = withContext(Dispatchers.IO) { textOf(context, uri)?.let { plugin.libre3Keys.take(it) } == true }
                keys = KeyInput(problem = KeyProblem.NO_KEYS.takeIf { !taken })
                libre3 = plugin.libre3Setup()
            }
        }

        Toolbar(page, family, setToolbarConfig, back, onSettings) { open(Page.READINGS) }

        when (page) {
            Page.SENSOR     -> if (sensor != null) {
                val reading = sensor.lastReading
                var used by remember { mutableStateOf<Double?>(null) }
                LaunchedEffect(reading?.timeMs) { used = reading?.let { plugin.usedValue(it) } }
                SensorInfoScreen(
                    SensorInfoState(
                        sensor, used, now, bluetoothOn = adapter != AdapterState.OFF,
                        // These settings are only for the values of a Libre
                        calibration = if (onSettings == null || !sensor.family.isLibre()) null else preferences.get(DoubleKey.FslCalOffset) to preferences.get(DoubleKey.FslCalSlope),
                        errors = errors, takesFingerstick = plugin.takesFingerstick, fingerstick = fingerstick?.takeIf { it.first == sensor.serial }?.second
                    ),
                    onAgain = { connect(sensor.family) },
                    onNewSensor = { asked = Page.CHOICE },
                    onDisconnect = { disconnecting = true },
                    onErrors = { open(Page.ERRORS) },
                    onCalibration = { onSettings?.invoke() },
                    onFingerstick = {
                        typedFingerstick = ""
                        open(Page.FINGERSTICK)
                    }
                )
            }

            Page.CHOICE     -> SensorChoiceScreen(errors, now, onPick = { connect(it) }, onErrors = { open(Page.ERRORS) })

            Page.SCAN       -> {
                val nfc = scanning(startSerial, onReading = { progress = ScanProgress.Reading }) { result ->
                    when (result) {
                        is LibreScanResult.Paired,
                        is LibreScanResult.Libre3Paired -> asked = Page.SENSOR
                        // While a start was confirmed, another new sensor is not taken for the confirmed one
                        is LibreScanResult.NotStarted ->
                            if (startSerial != null) progress = ScanProgress.Problem(result)
                            else {
                                found = result
                                asked = Page.NEW_SENSOR
                            }

                        else                           -> {
                            // Also when it was taken for a Libre 2: what is missing can be added on the page of a Libre 3
                            if ((result as? LibreScanResult.NotSupported)?.kind in LIBRE_3_KINDS) family = SensorFamily.LIBRE_3
                            progress = ScanProgress.Problem(result)
                        }
                    }
                }
                SensorScanScreen(
                    nfc, bluetoothOn = adapter != AdapterState.OFF, progress, starting = startSerial != null,
                    onNfcSettings = { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }, onCancel = back,
                    setup = { if (family == SensorFamily.LIBRE_3) Libre3SetupRows(libre3, onAccount = { asked = Page.ACCOUNT }, onKeys = {
                        keys = keys.copy(problem = null)
                        asked = Page.KEYS
                    }) }
                )
            }

            Page.NEW_SENSOR -> found?.let {
                NewSensorScreen(
                    it, recordsChange = preferences.get(BooleanKey.BgSourceCreateSensorChange),
                    replacing = sensor?.isInUse() == true,
                    onStart = { scan(it.serial) }, onNotNow = { asked = Page.SENSOR }
                )
            }

            Page.CERTIFICATE        -> CertificateScreen(certificateRefused, onScan = { asked = Page.CERTIFICATE_CAMERA }, onCancel = back)

            Page.CERTIFICATE_CAMERA -> CameraScreen(
                stringResource(R.string.native_cgm_certificate_camera),
                onScanned = { text ->
                    val parts = G7PairingCertsQr.parse(text)
                    if (parts != null) {
                        plugin.dexcomG7.keepCertificates(parts)
                        asked = Page.CODE
                    } else {
                        certificateRefused = true
                        asked = Page.CERTIFICATE
                    }
                    true
                },
                onCancel = back
            )

            Page.CODE               -> CodeScreen(
                code, bluetoothOn = adapter != AdapterState.OFF, replacing = sensor?.isInUse() == true && sensor?.family != SensorFamily.DEXCOM_G7,
                onCode = { code = it }, onScan = { asked = Page.CODE_CAMERA }, onNext = { asked = Page.FIND }, onCancel = back
            )

            Page.CODE_CAMERA        -> CameraScreen(
                stringResource(R.string.native_cgm_code_camera),
                onScanned = { text ->
                    // Any other code on the box is passed over
                    val identity = G7Gs1ApplicatorParser.parse(text)?.takeIf { it.rawGs1 != null }
                    if (identity != null) {
                        scannedCode = identity
                        code = identity.pin
                        asked = Page.FIND
                    }
                    identity != null
                },
                onCancel = back
            )

            Page.FIND               -> {
                val identity = identityOf(code, scannedCode)
                var sensors by remember { mutableStateOf(emptyList<G7ScanResult>()) }
                fun pick(target: G7ScanResult) {
                    if (identity == null) return
                    scope.launch { plugin.picked(target, identity) }
                    asked = Page.SENSOR
                }
                LaunchedEffect(identity, adapter) {
                    if (identity != null && adapter != AdapterState.OFF) plugin.dexcomG7.search(identity).collect { heard ->
                        sensors = heard
                        DexcomG7Driver.theOne(heard, identity)?.let { pick(it) }
                    }
                }
                FindScreen(sensors, scanned = identity?.serial != null, bluetoothOn = adapter != AdapterState.OFF, onPick = { pick(it) }, onCancel = back)
            }

            Page.ACCOUNT            -> Libre3AccountScreen(
                libre3.hasAccount, account, onInput = { account = it }, onSignIn = { signIn(replaceOther = false) },
                onNumber = { number ->
                    plugin.libre3Keys.setAccount(number)
                    libre3 = plugin.libre3Setup()
                    account = AccountInput()
                },
                onForget = {
                    plugin.libre3Keys.setAccount(null)
                    libre3 = plugin.libre3Setup()
                },
                onDone = back
            )

            Page.KEYS               -> Libre3KeysScreen(
                libre3, keys, onInput = { keys = it },
                onUseAccount = {
                    plugin.libre3Keys.useAccount = it
                    libre3 = plugin.libre3Setup()
                },
                onFile = { keyFile.launch(arrayOf("*/*")) },
                onDownload = { source ->
                    val sent = keys
                    keys = sent.copy(loading = true, problem = null)
                    scope.launch {
                        val problem = plugin.libre3KeysFrom(source)
                        libre3 = plugin.libre3Setup()
                        keys = if (problem == null) KeyInput() else sent.copy(problem = problem)
                    }
                },
                onRemove = { removingKeys = true }, onDone = back
            )

            Page.CONNECT            -> remember(family) { connectForm(family) }?.let { form ->
                val names by remember(form, adapter) {
                    form.nearby?.takeIf { adapter != AdapterState.OFF }?.let { plugin.nearby(it) } ?: flowOf(emptyList())
                }.collectAsStateWithLifecycle(emptyList())
                ConnectScreen(
                    form, input, names, bluetoothOn = adapter != AdapterState.OFF, replacing = sensor?.isInUse() == true && sensor.family != family,
                    onInput = { input = it }, onScan = { asked = Page.CONNECT_CAMERA },
                    onConnect = { new ->
                        scope.launch { plugin.connect(family, new) }
                        asked = Page.SENSOR
                    },
                    onCancel = back
                )
            }

            Page.CONNECT_CAMERA     -> remember(family) { connectForm(family) }?.let { form ->
                CameraScreen(
                    stringResource(R.string.native_cgm_connect_camera),
                    onScanned = { text ->
                        // Any other code on the box is passed over
                        val new = form.scanned(input, text)
                        if (new != null) {
                            input = new
                            asked = Page.CONNECT
                        }
                        new != null
                    },
                    onCancel = back
                )
            }

            Page.FINGERSTICK        -> {
                val profileUtil = LocalProfileUtil.current
                val mgdl = typedValue(typedFingerstick)?.let { profileUtil.convertToMgdl(it, profileUtil.units) }?.takeIf { it in FINGERSTICK_RANGE }
                FingerstickScreen(
                    typedFingerstick, mgdl, sensor?.lastReading?.takeIf { sensor.phase == SensorPhase.WORKING }?.mgdl, onTyped = { typedFingerstick = it },
                    onGive = { value ->
                        scope.launch { plugin.fingerstick(value) }
                        fingerstick = sensor?.let { it.serial to "${profileUtil.fromMgdlToStringInUnits(value)}, ${dateUtil.timeString(dateUtil.now())}" }
                        asked = Page.SENSOR
                    },
                    onCancel = back
                )
            }

            Page.ERRORS     -> SensorErrorsScreen(errors) {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("AAPS", errorsAsText(errors, sensor, dateUtil)))) }
            }

            Page.READINGS   -> BgSourceComposeContent(stringResource(R.string.native_cgm_readings)).Render(setToolbarConfig, back, onSettings)
        }

        if (page == Page.ACCOUNT && account.problem == LibreViewLogin.Result.OtherPhone) OkCancelDialog(
            title = stringResource(R.string.native_cgm_account_other), message = stringResource(R.string.native_cgm_account_other_text),
            onConfirm = { signIn(replaceOther = true) }, onDismiss = { account = account.copy(password = "", problem = null) }
        )

        if (removingKeys) OkCancelDialog(
            title = stringResource(R.string.native_cgm_keys_remove), message = stringResource(R.string.native_cgm_keys_remove_text),
            onConfirm = {
                removingKeys = false
                plugin.libre3Keys.removeIdentities()
                libre3 = plugin.libre3Setup()
            },
            onDismiss = { removingKeys = false }
        )

        if (disconnecting) OkCancelDialog(
            title = stringResource(R.string.native_cgm_disconnect),
            message = stringResource(if (sensor?.family?.isLibre() == true) R.string.native_cgm_disconnect_text else R.string.native_cgm_disconnect_text_code),
            onConfirm = {
                disconnecting = false
                scope.launch { plugin.disconnect() }
            },
            onDismiss = { disconnecting = false }
        )
    }

    @Composable
    private fun Toolbar(page: Page, family: SensorFamily, setToolbarConfig: (ToolbarConfig) -> Unit, back: () -> Unit, onSettings: (() -> Unit)?, onReadings: () -> Unit) {
        // The list of readings makes its own
        if (page == Page.READINGS) return
        val title = when (page) {
            Page.CHOICE      -> stringResource(R.string.native_cgm_new_sensor)
            Page.ERRORS      -> stringResource(R.string.native_cgm_errors)
            Page.FINGERSTICK -> stringResource(R.string.native_cgm_fingerstick)
            Page.ACCOUNT     -> stringResource(R.string.native_cgm_account)
            Page.SENSOR,
            Page.READINGS    -> stringResource(R.string.native_cgm_sensor)
            else             -> SensorChoice.of(family).title
        }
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

    /** The text of a file the user has picked, or null when it cannot be read or is much too long for the one that is meant. */
    private fun textOf(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { file ->
            val read = ByteArray(LONGEST_FILE + 1)
            var size = 0
            while (size < read.size) {
                val more = file.read(read, size, read.size - size)
                if (more <= 0) break
                size += more
            }
            if (size > LONGEST_FILE) null else read.decodeToString(0, size)
        }
    }.getOrNull()

    /** Reads the sensor the phone is held to, while the scan screen is in front. Returns whether NFC is there and on. */
    @Composable
    private fun scanning(startSerial: String?, onReading: () -> Unit, onResult: (LibreScanResult) -> Unit): SensorNfc.State {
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
                vibrator?.vibrate(if (result is LibreScanResult.Failed) VibrationEffect.createWaveform(FAILED_PATTERN, -1) else VibrationEffect.createOneShot(DONE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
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
        const val LONGEST_FILE = Libre3KeySource.LONGEST
        val LIBRE_3_KINDS = setOf(LibreScanResult.NotSupported.Kind.LIBRE_3_NO_IDENTITY, LibreScanResult.NotSupported.Kind.LIBRE_3_OTHER_APP)
        val FAILED_PATTERN = longArrayOf(0, 80, 80, 80)
    }
}
