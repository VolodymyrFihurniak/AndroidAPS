package app.aaps.plugins.nativecgm

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.SystemClock
import app.aaps.core.data.model.GV
import app.aaps.core.data.model.SourceSensor
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.data.time.T
import app.aaps.core.data.ue.Sources
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.configuration.ExternalOptions
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.notifications.NotificationId
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.plugin.PermissionGroup
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.pump.ble.AdapterState
import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleCentral
import app.aaps.core.interfaces.pump.ble.BleException
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.interfaces.source.BgSourceGroup
import app.aaps.core.interfaces.source.CgmAttention
import app.aaps.core.interfaces.source.CgmDriver
import app.aaps.core.interfaces.source.SensorTileSource
import app.aaps.core.interfaces.source.SensorTileState
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.icons.IcGenericCgm
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.plugins.dexcomg7.driver.G7AndroidPlatform
import app.aaps.plugins.dexcomg7.driver.identity.G7SensorIdentity
import app.aaps.plugins.dexcomg7.driver.scan.G7ScanResult
import app.aaps.plugins.dexcomg7.emulator.EmulatedG7Platform
import app.aaps.plugins.dexcomg7.emulator.G7EmulatorClock
import app.aaps.plugins.nativecgm.compose.KeyProblem
import app.aaps.plugins.nativecgm.compose.Libre3Setup
import app.aaps.plugins.nativecgm.compose.NativeCgmComposeContent
import app.aaps.plugins.nativecgm.driver.DriverLog
import app.aaps.plugins.nativecgm.driver.LinkDriver
import app.aaps.plugins.nativecgm.driver.LinkDriverParts
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorDriver
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorErrors
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import app.aaps.plugins.nativecgm.driver.accuchek.AccuChekDriver
import app.aaps.plugins.nativecgm.driver.aidex.AiDexDriver
import app.aaps.plugins.nativecgm.driver.anytime.AnytimeDriver
import app.aaps.plugins.nativecgm.driver.caresens.CareSensAirDriver
import app.aaps.plugins.nativecgm.driver.dexcomg7.DexcomG7Driver
import app.aaps.plugins.nativecgm.driver.glutec.GlutecDriver
import app.aaps.plugins.nativecgm.driver.ican.ICanDriver
import app.aaps.plugins.nativecgm.driver.libre2.Libre2Driver
import app.aaps.plugins.nativecgm.driver.libre2.Libre2Scan
import app.aaps.plugins.nativecgm.driver.libre2.LibreScanResult
import app.aaps.plugins.nativecgm.driver.libre2.NfcTag
import app.aaps.plugins.nativecgm.driver.libre3.HttpsWeb
import app.aaps.plugins.nativecgm.driver.libre3.Libre3Driver
import app.aaps.plugins.nativecgm.driver.libre3.Libre3KeySource
import app.aaps.plugins.nativecgm.driver.libre3.Libre3Keys
import app.aaps.plugins.nativecgm.driver.libre3.Libre3Scan
import app.aaps.plugins.nativecgm.driver.libre3.LibreViewLogin
import app.aaps.plugins.nativecgm.driver.medtrum.MedtrumDriver
import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsDriver
import app.aaps.plugins.source.AbstractBgSourceWithSensorInsertLogPlugin
import app.aaps.plugins.source.LibreOneMinuteFilter
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntKey
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.io.File
import java.security.SecureRandom
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** autoISF build: the BG source for sensors AAPS talks to by itself, one sensor at a time. Each new driver is added here. */
@ContributesIntoMap(AppScope::class, binding = binding<PluginBase>())
@IntKey(405)
@SingleIn(AppScope::class)
@Inject
class NativeCgmPlugin(
    private val context: Context,
    rh: ResourceHelper,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    notificationManager: NotificationManager,
    private val config: Config,
    private val central: BleCentral,
    private val persistenceLayer: PersistenceLayer,
    private val dateUtil: DateUtil,
    private val profileUtil: ProfileUtil
) : AbstractBgSourceWithSensorInsertLogPlugin(
    pluginDescription = PluginDescription()
        .mainType(PluginType.BGSOURCE)
        .composeContent { NativeCgmComposeContent(it as NativeCgmPlugin) }
        .icon(IcGenericCgm)
        .pluginName(TextRef.AndroidRes(R.string.native_cgm))
        .preferencesVisibleInSimpleMode(false)
        .description(TextRef.AndroidRes(R.string.description_source_native_cgm)),
    aapsLogger = aapsLogger,
    rh = rh,
    preferences = preferences,
    notificationManager = notificationManager
), CgmDriver, SensorTileSource {

    private val random = SecureRandom()
    private val scan by lazy { Libre2Scan(clock = dateUtil::now, random = random::nextBytes, log = ::log) }

    /** What went wrong lately, for the user and for whoever looks for the cause. */
    val errors: SensorErrors by lazy { SensorErrors(FileSensorStore(context, "errors"), dateUtil::now) }

    /** Made on first use, so nothing is read from the storage while the app starts. */
    val libre2: Libre2Driver by lazy {
        Libre2Driver(
            central = central,
            store = FileSensorStore(context, "libre2"),
            clock = dateUtil::now,
            random = random::nextBytes,
            onReadings = { store(SourceSensor.LIBRE_2, it) },
            keepAwake = WakeLockKeepAwake(context),
            errors = errors,
            log = ::log
        )
    }

    /** Made up sensors, for a phone without one, or null. */
    private val emulatedG7: EmulatedG7Platform? by lazy {
        if (config.isEnabled(ExternalOptions.EMULATE_DEXCOM_G7)) EmulatedG7Platform(G7AndroidPlatform(context), G7EmulatorClock(elapsedMs = SystemClock::elapsedRealtime)) else null
    }

    val dexcomG7: DexcomG7Driver by lazy {
        DexcomG7Driver(
            platform = emulatedG7 ?: G7AndroidPlatform(context),
            clock = dateUtil::now,
            adapter = if (emulatedG7 == null) central.adapterState else null,
            onReadings = { store(SourceSensor.DEXCOM_G7, it) },
            onStarted = ::recordSensorChange,
            errors = errors,
            log = ::log
        )
    }

    /** What this phone needs for a Libre 3. */
    val libre3Keys: Libre3Keys by lazy { Libre3Keys(FileSensorStore(context, "libre3keys"), random) }
    internal fun libre3Setup() = Libre3Setup(libre3Keys.identities.size, libre3Keys.hasAccount, libre3Keys.useAccount)

    /** Signs in to LibreView once for the ID of the account. Only the number made of it is kept. */
    suspend fun libreViewAccount(email: String, password: String, replaceOther: Boolean): LibreViewLogin.Result = withContext(Dispatchers.IO) {
        val here = Locale.getDefault()
        LibreViewLogin(HttpsWeb(), libre3Keys.device, "${here.language}-${here.country}", Build.VERSION.RELEASE, ::log).account(email, password, replaceOther)
            .also { if (it is LibreViewLogin.Result.Account) libre3Keys.setAccount(it.number) }
    }

    /** Takes the keys from the address of the user. Null when they are in. */
    internal suspend fun libre3KeysFrom(source: Libre3KeySource): KeyProblem? = withContext(Dispatchers.IO) {
        when (val result = source.fetch(HttpsWeb())) {
            is Libre3KeySource.Result.File     -> if (libre3Keys.take(result.text)) null else KeyProblem.NO_KEYS
            is Libre3KeySource.Result.NoAnswer -> KeyProblem.NO_ANSWER.also { log("keys: no answer, ${result.detail}") }
            Libre3KeySource.Result.OtherFile   -> KeyProblem.OTHER_FILE
        }
    }

    private val libre3Scan by lazy { Libre3Scan(libre3Keys, dateUtil::now, ::log) }
    private val libre3: Libre3Driver by lazy { Libre3Driver(parts("libre3"), libre3Keys) }

    /** The families that are connected with a code or a name. */
    private val byCode: List<LinkDriver> by lazy {
        listOf(
            MedtrumDriver(parts("medtrum")) { GregorianCalendar(MEDTRUM_YEAR, Calendar.JANUARY, 1).timeInMillis },
            CareSensAirDriver(parts("caresens"), directory("caresens")),
            AccuChekDriver(parts("accuchek")),
            ICanDriver(parts("ican")),
            SibionicsDriver(parts("sibionics"), directory("sibionics")),
            AiDexDriver(parts("aidex")),
            AnytimeDriver(parts("anytime"), directory("anytime")),
            GlutecDriver(parts("glutec"))
        )
    }

    private val drivers: List<SensorDriver> by lazy { listOf(libre2, dexcomG7, libre3) + byCode }

    private fun parts(name: String): LinkDriverParts = LinkDriverParts(
        central = central,
        store = FileSensorStore(context, name),
        clock = dateUtil::now,
        onReadings = { readings -> sensorNow?.let { store(sourceOf(it), readings) } },
        onStarted = ::recordSensorChange,
        keepAwake = WakeLockKeepAwake(context),
        errors = errors,
        log = ::log
    )

    /** For the measurements a driver needs to go on after a restart. Not in a backup: they belong to the sensor on this phone. */
    private fun directory(name: String) = File(context.noBackupFilesDir, "nativecgm/$name").also { it.mkdirs() }

    /** The sensor in use, or null. Only one: to connect a sensor of another kind forgets the one before. */
    val sensor: Flow<SensorSnapshot?> by lazy { combine(drivers.map { it.snapshot }) { all -> all.firstOrNull { it != null } } }

    /** [sensor] at this moment. */
    val sensorNow: SensorSnapshot? get() = drivers.firstNotNullOfOrNull { it.snapshot.value }

    private var scope: CoroutineScope? = null

    private val _attention = MutableStateFlow<CgmAttention?>(null)
    override val attention: StateFlow<CgmAttention?> = _attention

    private val _sensorTile = MutableStateFlow(SensorTileState(SensorTileState.State.CONNECTING))
    override val sensorTile: StateFlow<SensorTileState> = _sensorTile

    private val driverInUse: SensorDriver? get() = drivers.firstOrNull { it.snapshot.value != null }

    /** Whether the sensor in use can be calibrated with a fingerstick. */
    val takesFingerstick: Boolean get() = driverInUse?.takesCalibration == true

    /** Whether the phone's Bluetooth is on, for the screens. */
    val bluetooth: StateFlow<AdapterState> get() = if (emulatedG7 == null) central.adapterState else MutableStateFlow(AdapterState.ON)

    override val sourceGroup: BgSourceGroup get() = BgSourceGroup.DIRECT

    override val sensorLifetimeHours: Int
        get() = sensorNow?.let { T.msecs(it.endsAtMs - it.startedAtMs).hours().toInt() } ?: 0

    override fun hasSensorError(): Boolean = sensorNow?.phase in OVER

    override fun requiredPermissions(): List<PermissionGroup> = listOf(
        PermissionGroup(
            permissions = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
            rationaleTitle = InterfacesStrings.permission_bluetooth_title,
            rationaleDescription = InterfacesStrings.permission_bluetooth_description
        )
    )

    override suspend fun onStart() {
        super.onStart()
        val running = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = running
        DriverLog.sink = ::log
        drivers.forEach { running.launch { it.run() } }
        running.launch {
            sensor.collect {
                _attention.value = if (it == null) CgmAttention.NOT_PAIRED else null
                _sensorTile.value = tileOf(it)
                keepLink(it != null && it.phase !in OVER)
                alert(it)
            }
        }
    }

    override suspend fun onStop() {
        scope?.cancel()
        scope = null
        DriverLog.sink = null
        keepLink(false)
        notificationManager.dismiss(NotificationId.CGM_SENSOR_PROBLEM)
        posted = null
        super.onStop()
    }

    /** Whether Android was asked to keep the link in the background. */
    private var linkKept = false

    private fun keepLink(wanted: Boolean) {
        if (wanted == linkKept) return
        val refused = SensorLinkService.want(context, wanted)
        // Refused while the app is in the background: asked again with the next message of the sensor
        if (refused == null) linkKept = wanted else log("no service for the link: $refused")
    }

    /** The phone is held to a sensor. [startSerial]: the new sensor the user has confirmed to start, if any. */
    suspend fun scanned(uid: ByteArray, tag: NfcTag, startSerial: String?): LibreScanResult {
        val result = if (Libre2Scan.isLibre3(uid)) libre3Scan.scan(tag, libre3.sensor, startSerial) else scan.scan(tag, uid, libre2.paired, startSerial)
        when (result) {
            is LibreScanResult.Libre3Paired -> {
                forgetOthers(libre3)
                libre3.pair(result.sensor)
                recordSensorChange(result.sensor.startedAtMs)
            }

            is LibreScanResult.Paired       -> {
                forgetOthers(libre2)
                libre2.paired(result)
                recordSensorChange(result.sensor.startedAtMs)
            }

            is LibreScanResult.Over         ->
                if (result.serial == libre2.paired?.serial) libre2.over(result.serial, result.failed)
                else errors.add(SensorErrorKind.SCAN_OVER, if (result.failed) "FAILED" else "ENDED")

            is LibreScanResult.Failed       -> errors.add(
                when (result.step) {
                    LibreScanResult.Failed.Step.IDENTIFY,
                    LibreScanResult.Failed.Step.READ      -> SensorErrorKind.SCAN_MOVED

                    LibreScanResult.Failed.Step.START     -> SensorErrorKind.SCAN_NOT_STARTED
                    LibreScanResult.Failed.Step.BLUETOOTH -> SensorErrorKind.SCAN_NO_BLUETOOTH
                },
                codeOf(result)
            )

            is LibreScanResult.NotSupported -> errors.add(SensorErrorKind.SCAN_NOT_SUPPORTED, codeOf(result))
            is LibreScanResult.NotStarted   -> Unit
        }
        return result
    }

    /** Where a scan stopped, as it is in the list of errors and on the screen. */
    private fun codeOf(result: LibreScanResult): String = when (result) {
        is LibreScanResult.Failed       -> listOf(result.step.name, result.detail)
        is LibreScanResult.NotSupported -> listOf(result.kind.name, result.detail)
        else                             -> emptyList()
    }.filter { it.isNotEmpty() }.joinToString(", ")

    /** The user has picked a Dexcom G7 or ONE+ to use from now on. */
    suspend fun picked(target: G7ScanResult, identity: G7SensorIdentity) {
        forgetOthers(dexcomG7)
        dexcomG7.pair(target, identity)
    }

    /** The user connects [sensor] with its code. */
    suspend fun connect(family: SensorFamily, sensor: LinkedSensor) {
        val driver = byCode.first { it.family == family }
        forgetOthers(driver)
        driver.pair(sensor)
    }

    /** The names of the sensors nearby that [name] knows, as long as it is collected. */
    fun nearby(name: (Advertisement) -> String?): Flow<List<String>> =
        central.scan(ScanFilter()).mapNotNull(name).scan(emptyList<String>()) { all, new -> if (new in all) all else all + new }
            .catch { if (it is BleException) log("no search: ${it.failure}") else throw it }

    /** A fingerstick of [mgdl] for the sensor in use. */
    suspend fun fingerstick(mgdl: Double) {
        driverInUse?.calibrate(mgdl)
    }

    private suspend fun forgetOthers(used: SensorDriver) = drivers.filter { it !== used }.forEach { it.forget() }

    /** The user gives up the sensor on this phone. It goes on running, and can be connected again. */
    suspend fun disconnect() = drivers.forEach { it.forget() }

    /** The settings of the source, with the calibration of the Libre values that also counts here. */
    override fun getPreferenceScreenContent() = PreferenceSubScreenDef(
        key = "native_cgm_settings",
        title = TextRef.AndroidRes(R.string.native_cgm),
        items = listOf(
            BooleanKey.BgSourceUploadToNs,
            BooleanKey.BgSourceCreateSensorChange,
            DoubleKey.FslCalOffset,
            DoubleKey.FslCalSlope,
            DoubleKey.FslSmoothAlpha
        ),
        icon = pluginDescription.icon
    )

    // ---- The readings -----------------------------------------------------------------------------------------------

    internal suspend fun store(sensor: SourceSensor, readings: List<SensorReading>) {
        val now = dateUtil.now()
        val dexcom = sensor == SourceSensor.DEXCOM_G7
        // A Libre 2 has a value every 15 minutes in its history, the others every 5 minutes.
        val close = if (sensor == SourceSensor.LIBRE_2) HISTORY_CLOSE_MS else SAME_READING_MS
        // A Dexcom sends the same reading again, with a time that is some seconds off.
        val mayBeKnown = readings.filter { dexcom || it.fromHistory }
        // A gap may have been filled by another source meanwhile, or the time before the pairing by the app used then.
        val known =
            if (mayBeKnown.isEmpty()) emptyList()
            else persistenceLayer.getBgReadingsDataFromTimeToTime(mayBeKnown.minOf { it.timeMs } - close, mayBeKnown.maxOf { it.timeMs } + close, true).map { it.timestamp }
        val values = readings
            .filter { it.timeMs <= now + LATEST_FUTURE_MS }
            .filter { r -> r !in mayBeKnown || known.none { abs(it - r.timeMs) < close } }
            .map { r ->
                // The offset, slope and smoothing are settings for the values of a Libre, as with xDrip+
                if (sensor !in LIBRE_SENSORS) return@map GV(timestamp = r.timeMs, value = r.mgdl, raw = null, noise = null, trendArrow = arrow(r), sourceSensor = sensor)
                val units = profileUtil.units
                val calibrated: Double
                val value: Double
                if (r.fromHistory) {
                    calibrated = LibreOneMinuteFilter.calibrated(preferences, units, r.mgdl)
                    value = calibrated
                } else {
                    val filtered = LibreOneMinuteFilter.next(preferences, units, r.mgdl, r.timeMs, now)
                    calibrated = filtered.calibrated
                    value = filtered.smoothed
                }
                GV(
                    timestamp = r.timeMs, value = value, raw = calibrated, noise = r.mgdl,
                    trendArrow = arrow(r), sourceSensor = sensor
                )
            }
        if (values.isNotEmpty()) persistenceLayer.insertCgmSourceData(Sources.BG, values, emptyList(), null)
    }

    private fun arrow(reading: SensorReading): TrendArrow = reading.ratePerMinute?.let { TrendArrow.fromSlope(it) } ?: TrendArrow.NONE

    /** What AAPS uses for [reading], in mg/dL: with the calibration and smoothing of the user, or null when it is not stored. */
    suspend fun usedValue(reading: SensorReading): Double? =
        persistenceLayer.getBgReadingsDataFromTimeToTime(reading.timeMs - T.secs(1).msecs(), reading.timeMs + T.secs(1).msecs(), true)
            .firstOrNull { it.isValid && it.sourceSensor in OWN_SENSORS }?.value

    /** Once for a sensor: not when the user, or the app used before, has recorded this change already. */
    internal suspend fun recordSensorChange(startedAtMs: Long) {
        if (!preferences.get(BooleanKey.BgSourceCreateSensorChange)) return
        if (startedAtMs <= 0 || startedAtMs > dateUtil.now()) return
        val last = persistenceLayer.getLastTherapyRecordUpToNow(TE.Type.SENSOR_CHANGE)?.timestamp
        if (last != null && last > startedAtMs - SAME_CHANGE_MS) return
        persistenceLayer.insertCgmSourceData(Sources.BG, emptyList(), emptyList(), startedAtMs)
    }

    // ---- The alerts ---------------------------------------------------------------------------------------------------

    /** The text on the screen now, so it is posted once. */
    private var posted: Int? = null

    private fun alert(snapshot: SensorSnapshot?) {
        val minutes = snapshot?.problemSinceMs?.let { T.msecs(dateUtil.now() - it).mins().toInt() } ?: 0
        val text = when (snapshot?.phase) {
            SensorPhase.NEEDS_SCAN -> if (snapshot.family == SensorFamily.LIBRE_2 || snapshot.family == SensorFamily.LIBRE_3) R.string.native_cgm_needs_scan else R.string.native_cgm_needs_code
            SensorPhase.ENDED      -> R.string.native_cgm_ended
            SensorPhase.FAILED     -> R.string.native_cgm_failed
            SensorPhase.NO_VALUE   ->
                // It does not pass by itself
                if (snapshot.problem == SensorProblem.NEEDS_CALIBRATION) R.string.native_cgm_needs_fingerstick
                else if (minutes < NO_VALUE_ALERT_MINUTES) null
                else when (snapshot.problem) {
                    SensorProblem.NOT_STARTED -> R.string.native_cgm_not_started
                    SensorProblem.TOO_COLD    -> R.string.native_cgm_too_cold
                    SensorProblem.TOO_WARM    -> R.string.native_cgm_too_warm
                    SensorProblem.PHONE_CLOCK -> R.string.native_cgm_phone_clock
                    else                      -> R.string.native_cgm_no_value
                }

            else                   -> null
        }
        if (text == posted) return
        posted = text
        if (text == null) notificationManager.dismiss(NotificationId.CGM_SENSOR_PROBLEM)
        else notificationManager.post(NotificationId.CGM_SENSOR_PROBLEM, rh.gs(TextRef.AndroidRes(text), minutes), validMinutes = 0)
    }

    internal fun tileOf(snapshot: SensorSnapshot?): SensorTileState {
        snapshot ?: return SensorTileState(SensorTileState.State.NONE)
        val state = when (snapshot.phase) {
            SensorPhase.CONNECTING  -> SensorTileState.State.CONNECTING
            SensorPhase.WARMING_UP  -> SensorTileState.State.WARMING_UP
            SensorPhase.WORKING     -> SensorTileState.State.WORKING
            SensorPhase.SIGNAL_LOST -> SensorTileState.State.SIGNAL_LOST
            SensorPhase.NEEDS_SCAN  -> SensorTileState.State.NEEDS_SCAN
            SensorPhase.ENDED,
            SensorPhase.FAILED      -> SensorTileState.State.ENDED

            SensorPhase.NO_VALUE    -> when (snapshot.problem) {
                SensorProblem.TOO_COLD -> SensorTileState.State.NO_VALUE_COLD
                SensorProblem.TOO_WARM -> SensorTileState.State.NO_VALUE_WARM
                else                   -> SensorTileState.State.NO_VALUE
            }
        }
        return SensorTileState(
            state, snapshot.startedAtMs, snapshot.warmupEndsAtMs, snapshot.endsAtMs,
            sinceMs = if (snapshot.phase == SensorPhase.SIGNAL_LOST) snapshot.lastContactMs else snapshot.problemSinceMs
        )
    }

    private fun log(message: String) = aapsLogger.debug(LTag.BGSOURCE, message)

    internal companion object {

        val OVER = setOf(SensorPhase.ENDED, SensorPhase.FAILED)
        val LIBRE_SENSORS = setOf(SourceSensor.LIBRE_2, SourceSensor.LIBRE_3)
        val OWN_SENSORS = LIBRE_SENSORS + setOf(
            SourceSensor.DEXCOM_G7, SourceSensor.MEDTRUM_UNKNOWN, SourceSensor.CARESENS_AIR, SourceSensor.ACCU_CHEK, SourceSensor.SINOCARE,
            SourceSensor.SIBIONIC_GS1, SourceSensor.SIBIONIC_GS3, SourceSensor.SIBIONIC_UNKNOWN, SourceSensor.AIDEX_X, SourceSensor.ANYTIME, SourceSensor.GLUTEC
        )

        fun sourceOf(sensor: SensorSnapshot): SourceSensor = when (sensor.family) {
            SensorFamily.LIBRE_2              -> SourceSensor.LIBRE_2
            SensorFamily.LIBRE_3              -> SourceSensor.LIBRE_3
            SensorFamily.DEXCOM_G7            -> SourceSensor.DEXCOM_G7
            SensorFamily.MEDTRUM_NANO         -> SourceSensor.MEDTRUM_UNKNOWN
            SensorFamily.CARESENS_AIR         -> SourceSensor.CARESENS_AIR
            SensorFamily.ACCU_CHEK_SMARTGUIDE -> SourceSensor.ACCU_CHEK
            SensorFamily.SINOCARE_ICAN        -> SourceSensor.SINOCARE
            SensorFamily.SIBIONICS            -> when {
                "GS1" in sensor.model -> SourceSensor.SIBIONIC_GS1
                "GS3" in sensor.model -> SourceSensor.SIBIONIC_GS3
                else                  -> SourceSensor.SIBIONIC_UNKNOWN
            }

            SensorFamily.AIDEX                -> SourceSensor.AIDEX_X
            SensorFamily.ANYTIME              -> SourceSensor.ANYTIME
            SensorFamily.GLUTEC               -> SourceSensor.GLUTEC
        }

        /** The sensor counts its seconds from this year on. */
        const val MEDTRUM_YEAR = 2014
        val HISTORY_CLOSE_MS = T.mins(7).msecs()
        /** As in the Dexcom driver of AAPS 4.1: a sensor gives a reading every 5 minutes. */
        val SAME_READING_MS = T.mins(4).msecs()
        val LATEST_FUTURE_MS = T.mins(2).msecs()

        /** The start of a running sensor is worked out from its counter, and a change recorded by hand is not exact either. */
        val SAME_CHANGE_MS = T.hours(6).msecs()
        const val NO_VALUE_ALERT_MINUTES = 20
    }
}
