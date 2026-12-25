package app.aaps.plugins.source.testsensor

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import androidx.annotation.VisibleForTesting
import app.aaps.core.data.model.GV
import app.aaps.core.data.model.SourceSensor
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.data.time.T
import app.aaps.core.data.ue.Sources
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.di.TestDevices
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.plugin.EnforcedState
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.pump.VirtualPump
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.interfaces.source.BgSource
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.LongNonKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.icons.IcPluginRandomBg
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.plugins.source.AbstractBgSourcePlugin
import app.aaps.plugins.source.R
import app.aaps.plugins.source.compose.BgSourceComposeContent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntKey
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * autoISF build: a glucose source for testing the app on a phone without a sensor.
 *
 * It makes up one reading every 5 minutes (see [TestSensorScenario]) and, on its first start, the 24 hours before,
 * so the graphs are not empty.
 *
 * It exists only next to a simulated pump: with a real pump it is forced off and not even in the list. What the
 * readings can still do after the user picks a real pump is the job of `TestDataGuardPlugin`.
 */
@ContributesIntoMap(AppScope::class, binding = binding<PluginBase>())
@TestDevices
@IntKey(560)
@SingleIn(AppScope::class)
@Inject
class TestSensorPlugin(
    private val context: Context,
    rh: ResourceHelper,
    aapsLogger: AAPSLogger,
    private val persistenceLayer: PersistenceLayer,
    private val activePlugin: ActivePlugin,
    private val dateUtil: DateUtil,
    preferences: Preferences,
    config: Config,
    notificationManager: NotificationManager
) : AbstractBgSourcePlugin(
    PluginDescription()
        .mainType(PluginType.BGSOURCE)
        .composeContent { BgSourceComposeContent(title = rh.gs(R.string.test_sensor)) }
        .icon(IcPluginRandomBg)
        .pluginName(TextRef.AndroidRes(R.string.test_sensor))
        .description(TextRef.AndroidRes(R.string.description_test_sensor))
        // Reads the pump plugins, not `activePump`: that one throws while no pump is elected yet. A pump must
        // never get an enforcement that reads a glucose source back (see Enforcement).
        .enforce(EnforcedState.Disabled) {
            activePlugin.getSpecificPluginsList(PluginType.PUMP).firstOrNull { it.isEnabled(PluginType.PUMP) } !is VirtualPump
        },
    ownPreferences = TestSensorStringKey.entries,
    aapsLogger = aapsLogger,
    rh = rh,
    preferences = preferences,
    config = config,
    notificationManager = notificationManager
), BgSource {

    private var scope: CoroutineScope? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @SuppressLint("WakelockTimeout")
    override suspend fun onStart() {
        super.onStart()
        wakeLock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager?)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AAPS:TestSensorPlugin")
        wakeLock?.acquire()
        scope = CoroutineScope(Dispatchers.Default + SupervisorJob()).also { newScope ->
            newScope.launch {
                // At app start the pump is chosen a moment after this
                delay(T.secs(5).msecs())
                while (isActive) {
                    try {
                        makeReadings()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        aapsLogger.error(LTag.BGSOURCE, "Test sensor failed to store a reading", e)
                    }
                    delay(INTERVAL - dateUtil.now() % INTERVAL + T.secs(1).msecs())
                }
            }
        }
    }

    override suspend fun onStop() {
        scope?.cancel()
        scope = null
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
        super.onStop()
    }

    /** Stores the reading of the current 5 minutes, and the day before it when there are no readings at all. */
    @VisibleForTesting
    internal suspend fun makeReadings() {
        if (!isEnabled()) return
        val scenario = TestSensorScenario.fromStored(preferences.get(TestSensorStringKey.Scenario))
        val current = dateUtil.now() / INTERVAL * INTERVAL
        val readings = mutableListOf<GV>()
        if (persistenceLayer.getBgReadingsDataFromTime(current - HISTORY, true).isEmpty())
            for (time in current - HISTORY until current step INTERVAL) reading(TestSensorScenario.DAY, time)?.let { readings += it }
        reading(scenario, current)?.let { readings += it }
        if (readings.isEmpty()) return
        // Before the insert: the guard must know about the readings also when the insert is cut off half way
        preferences.put(LongNonKey.LastTestBgTime, readings.last().timestamp)
        persistenceLayer.insertCgmSourceData(Sources.Random, readings, emptyList(), null)
    }

    /** [SourceSensor.RANDOM] marks it as made up for the whole app, see `SourceSensor.isTestData`. */
    private fun reading(scenario: TestSensorScenario, time: Long): GV? =
        scenario.valueAt(time)?.let { value ->
            GV(
                timestamp = time,
                value = value,
                raw = null,
                noise = null,
                trendArrow = scenario.trendAt(time),
                sourceSensor = SourceSensor.RANDOM
            )
        }

    override fun getPreferenceScreenContent() = PreferenceSubScreenDef(
        key = "test_sensor_settings",
        titleResId = R.string.test_sensor,
        items = listOf(TestSensorStringKey.Scenario),
        icon = pluginDescription.icon
    )

    companion object {

        private val INTERVAL = T.mins(5).msecs()
        private val HISTORY = T.hours(24).msecs()
    }
}
