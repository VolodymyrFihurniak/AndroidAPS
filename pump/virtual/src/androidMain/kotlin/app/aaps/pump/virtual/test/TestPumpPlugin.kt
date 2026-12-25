package app.aaps.pump.virtual.test

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.di.TestDevices
import app.aaps.core.interfaces.insulin.ConcentrationHelper
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.pump.BolusProgressData
import app.aaps.core.interfaces.pump.DetailedBolusInfo
import app.aaps.core.interfaces.pump.PumpEnactResult
import app.aaps.core.interfaces.pump.PumpSync
import app.aaps.core.interfaces.queue.CommandQueue
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.pump.virtual.VirtualPumpPlugin
import app.aaps.pump.virtual.VirtualStrings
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * autoISF build: a pump for testing the app on a phone without a pump. It gives no insulin.
 *
 * It is the virtual pump, so everything that asks `is VirtualPump` treats it as simulated. The difference: its
 * reservoir and battery change (see [TestPumpLevels]), on the virtual pump both are always 50.
 */
@ContributesIntoMap(AppScope::class, binding = binding<PluginBase>())
@TestDevices
@IntKey(1005)
@SingleIn(AppScope::class)
@Inject
class TestPumpPlugin(
    aapsLogger: AAPSLogger,
    rxBus: RxBus,
    rh: TextResolver,
    preferences: Preferences,
    commandQueue: CommandQueue,
    pumpSync: PumpSync,
    config: Config,
    private val dateUtil: DateUtil,
    persistenceLayer: PersistenceLayer,
    pumpEnactResultProvider: () -> PumpEnactResult,
    ch: ConcentrationHelper,
    profileFunction: ProfileFunction,
    bolusProgressData: BolusProgressData,
    applicationScope: CoroutineScope,
    notificationManager: NotificationManager
) : VirtualPumpPlugin(
    aapsLogger, rxBus, rh, preferences, commandQueue, pumpSync, config, dateUtil, persistenceLayer, pumpEnactResultProvider, ch,
    profileFunction, bolusProgressData, applicationScope, notificationManager
) {

    private var levelScope: CoroutineScope? = null
    private var levels: TestPumpLevels? = null

    init {
        pluginDescription.pluginName(VirtualStrings.test_pump)
        pluginDescription.description(VirtualStrings.description_test_pump)
        // The virtual pump stays the default one
        pluginDescription.defaultPlugin = false
    }

    override suspend fun onStart() {
        super.onStart()
        levels = levels ?: TestPumpLevels(dateUtil.now())
        showLevels()
        levelScope = CoroutineScope(Dispatchers.Default + SupervisorJob()).also { newScope ->
            newScope.launch {
                while (isActive) {
                    delay(T.mins(5).msecs())
                    passTime()
                }
            }
        }
    }

    override suspend fun onStop() {
        levelScope?.cancel()
        levelScope = null
        super.onStop()
    }

    override suspend fun deliverTreatment(detailedBolusInfo: DetailedBolusInfo): PumpEnactResult =
        super.deliverTreatment(detailedBolusInfo).also { result ->
            levels?.use(result.bolusDelivered)
            showLevels()
        }

    private fun passTime() {
        levels?.passTime(dateUtil.now(), baseBasalRate.cU)
        showLevels()
    }

    private fun showLevels() {
        val current = levels ?: return
        _reservoirInUnitsFlow.value = current.reservoir.toInt()
        _batteryPercentFlow.value = current.battery.toInt()
    }

    override fun getPreferenceScreenContent() = PreferenceSubScreenDef(
        key = "test_pump_settings",
        title = VirtualStrings.test_pump_settings,
        items = super.getPreferenceScreenContent().items,
        icon = pluginDescription.icon
    )
}
