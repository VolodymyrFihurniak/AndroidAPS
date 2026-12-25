package app.aaps.plugins.nativecgm

import android.Manifest
import android.content.Context
import app.aaps.core.data.model.GV
import app.aaps.core.data.model.SourceSensor
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.data.time.T
import app.aaps.core.data.ue.Sources
import app.aaps.core.interfaces.InterfacesStrings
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
import app.aaps.core.interfaces.pump.ble.BleCentral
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
import app.aaps.plugins.nativecgm.compose.NativeCgmComposeContent
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorErrors
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import app.aaps.plugins.nativecgm.driver.libre2.Libre2Driver
import app.aaps.plugins.nativecgm.driver.libre2.Libre2Scan
import app.aaps.plugins.nativecgm.driver.libre2.Libre2ScanResult
import app.aaps.plugins.nativecgm.driver.libre2.NfcTag
import app.aaps.plugins.source.AbstractBgSourceWithSensorInsertLogPlugin
import app.aaps.plugins.source.LibreOneMinuteFilter
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntKey
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.security.SecureRandom
import kotlin.math.abs

/** autoISF build: the BG source for sensors AAPS talks to by itself. Now Libre 2; each new driver is added here. */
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

    private var scope: CoroutineScope? = null

    private val _attention = MutableStateFlow<CgmAttention?>(null)
    override val attention: StateFlow<CgmAttention?> = _attention

    private val _sensorTile = MutableStateFlow(SensorTileState(SensorTileState.State.CONNECTING))
    override val sensorTile: StateFlow<SensorTileState> = _sensorTile

    /** Whether the phone's Bluetooth is on, for the screens. */
    val bluetooth: StateFlow<AdapterState> get() = central.adapterState

    override val sourceGroup: BgSourceGroup get() = BgSourceGroup.DIRECT

    override val sensorLifetimeHours: Int
        get() = libre2.snapshot.value?.let { T.msecs(it.endsAtMs - it.startedAtMs).hours().toInt() } ?: 0

    override fun hasSensorError(): Boolean = libre2.snapshot.value?.phase in OVER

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
        running.launch { libre2.run() }
        running.launch {
            libre2.snapshot.collect {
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
    suspend fun scanned(uid: ByteArray, tag: NfcTag, startSerial: String?): Libre2ScanResult {
        val result = scan.scan(tag, uid, libre2.paired, startSerial)
        when (result) {
            is Libre2ScanResult.Paired       -> {
                libre2.paired(result)
                recordSensorChange(result.sensor.startedAtMs)
            }

            is Libre2ScanResult.Over         ->
                if (result.serial == libre2.paired?.serial) libre2.over(result.serial, result.failed)
                else errors.add(SensorErrorKind.SCAN_OVER, if (result.failed) "FAILED" else "ENDED")

            is Libre2ScanResult.Failed       -> errors.add(
                when (result.step) {
                    Libre2ScanResult.Failed.Step.IDENTIFY,
                    Libre2ScanResult.Failed.Step.READ      -> SensorErrorKind.SCAN_MOVED

                    Libre2ScanResult.Failed.Step.START     -> SensorErrorKind.SCAN_NOT_STARTED
                    Libre2ScanResult.Failed.Step.BLUETOOTH -> SensorErrorKind.SCAN_NO_BLUETOOTH
                },
                codeOf(result)
            )

            is Libre2ScanResult.NotSupported -> errors.add(SensorErrorKind.SCAN_NOT_SUPPORTED, codeOf(result))
            is Libre2ScanResult.NotStarted   -> Unit
        }
        return result
    }

    /** Where a scan stopped, as it is in the list of errors and on the screen. */
    private fun codeOf(result: Libre2ScanResult): String = when (result) {
        is Libre2ScanResult.Failed       -> listOf(result.step.name, result.detail)
        is Libre2ScanResult.NotSupported -> listOf(result.kind.name, result.detail)
        else                             -> emptyList()
    }.filter { it.isNotEmpty() }.joinToString(", ")

    /** The user gives up the sensor on this phone. It goes on running, and can be scanned again. */
    suspend fun disconnect() = libre2.forget()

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
        val history = readings.filter { it.fromHistory }
        // A gap may have been filled by another source meanwhile, or the time before the pairing by the app used then.
        val known =
            if (history.isEmpty()) emptyList()
            else persistenceLayer.getBgReadingsDataFromTimeToTime(history.minOf { it.timeMs } - HISTORY_CLOSE_MS, history.maxOf { it.timeMs } + HISTORY_CLOSE_MS, true).map { it.timestamp }
        val values = readings
            .filter { it.timeMs <= now + LATEST_FUTURE_MS }
            .filter { r -> !r.fromHistory || known.none { abs(it - r.timeMs) < HISTORY_CLOSE_MS } }
            .map { r ->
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
                    trendArrow = r.ratePerMinute?.let { TrendArrow.fromSlope(it) } ?: TrendArrow.NONE, sourceSensor = sensor
                )
            }
        if (values.isNotEmpty()) persistenceLayer.insertCgmSourceData(Sources.BG, values, emptyList(), null)
    }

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
            SensorPhase.NEEDS_SCAN -> R.string.native_cgm_needs_scan
            SensorPhase.ENDED      -> R.string.native_cgm_ended
            SensorPhase.FAILED     -> R.string.native_cgm_failed
            SensorPhase.NO_VALUE   ->
                if (minutes < NO_VALUE_ALERT_MINUTES) null
                else when (snapshot.problem) {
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

    private companion object {

        val OVER = setOf(SensorPhase.ENDED, SensorPhase.FAILED)
        val OWN_SENSORS = setOf(SourceSensor.LIBRE_2)
        val HISTORY_CLOSE_MS = T.mins(7).msecs()
        val LATEST_FUTURE_MS = T.mins(2).msecs()

        /** The start of a running sensor is worked out from its counter, and a change recorded by hand is not exact either. */
        val SAME_CHANGE_MS = T.hours(6).msecs()
        const val NO_VALUE_ALERT_MINUTES = 20
    }
}
