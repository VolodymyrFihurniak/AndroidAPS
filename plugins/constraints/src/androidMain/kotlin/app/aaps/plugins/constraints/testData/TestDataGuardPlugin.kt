package app.aaps.plugins.constraints.testData

import app.aaps.core.data.plugin.PluginType
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.constraints.Constraint
import app.aaps.core.interfaces.constraints.PluginConstraints
import app.aaps.core.interfaces.di.APS
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.plugin.EnforcedState
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.pump.VirtualPump
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.LongNonKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.plugins.constraints.ConstraintsStrings
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntKey
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding

/**
 * autoISF build: made up glucose never drives a real pump.
 *
 * The test sources (Random BG and the test sensor) can only be on while a simulated pump is selected. But their
 * readings stay in the database after the user picks a real pump, and the loop, the sensitivity detection and the
 * bolus wizard would still use them. So on a real pump:
 * - the loop is off (also in open loop) for [LOOP_BLOCK] after the last made up reading: that is how far back the
 *   sensitivity detection looks,
 * - a bolus is limited to 0 for [BOLUS_BLOCK] after it: that is how long a reading can still be "the current one"
 *   for the bolus wizard and its trend.
 *
 * On a simulated pump, and on a phone that never used a test source, this plugin changes nothing.
 */
@ContributesIntoMap(AppScope::class, binding = binding<PluginBase>())
@APS
@IntKey(870)
@SingleIn(AppScope::class)
@Inject
class TestDataGuardPlugin(
    aapsLogger: AAPSLogger,
    override val rh: TextResolver,
    private val activePlugin: ActivePlugin,
    private val preferences: Preferences,
    private val dateUtil: DateUtil,
    notificationManager: NotificationManager
) : PluginBase(
    PluginDescription()
        .mainType(PluginType.CONSTRAINTS)
        .enforce(EnforcedState.Enabled)
        .showInList { false }
        .pluginName(ConstraintsStrings.test_data_guard),
    aapsLogger, rh, notificationManager
), PluginConstraints {

    override fun isLoopInvocationAllowed(value: Constraint<Boolean>): Constraint<Boolean> {
        if (testDataOnRealPump(LOOP_BLOCK)) value.set(false, rh.gs(ConstraintsStrings.test_data_loop_disabled), this)
        return value
    }

    override suspend fun isClosedLoopAllowed(value: Constraint<Boolean>): Constraint<Boolean> {
        if (testDataOnRealPump(LOOP_BLOCK)) value.set(false, rh.gs(ConstraintsStrings.test_data_loop_disabled), this)
        return value
    }

    override fun applyBolusConstraints(insulin: Constraint<Double>): Constraint<Double> {
        if (testDataOnRealPump(BOLUS_BLOCK)) insulin.setIfSmaller(0.0, rh.gs(ConstraintsStrings.test_data_bolus_disabled), this)
        return insulin
    }

    /** The cheap check first: on a phone that never used a test source the pump is not even asked. */
    private fun testDataOnRealPump(age: Long): Boolean {
        val lastTestReading = preferences.get(LongNonKey.LastTestBgTime)
        if (lastTestReading <= 0L || lastTestReading < dateUtil.now() - age) return false
        return activePlugin.activePump.selectedActivePump() !is VirtualPump
    }

    companion object {

        val LOOP_BLOCK = T.hours(24).msecs()
        val BOLUS_BLOCK = T.mins(15).msecs()
    }
}
