package app.aaps.plugins.source.testsensor

import app.aaps.core.keys.PreferenceType
import app.aaps.core.keys.interfaces.StringPreferenceKey
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.plugins.source.R

/** autoISF build: settings of the test sensor. */
enum class TestSensorStringKey(
    override val key: String,
    override val defaultValue: String,
    titleResId: Int,
    summaryResId: Int,
    entriesResIds: Map<String, Int>,
    override val preferenceType: PreferenceType = PreferenceType.LIST,
    override val isPassword: Boolean = false,
    override val isPin: Boolean = false
) : StringPreferenceKey {

    Scenario(
        key = "test_sensor_scenario",
        defaultValue = TestSensorScenario.DAY.stored,
        titleResId = R.string.test_sensor_scenario,
        summaryResId = R.string.test_sensor_scenario_summary,
        entriesResIds = mapOf(
            TestSensorScenario.DAY.stored to R.string.test_sensor_day,
            TestSensorScenario.STABLE.stored to R.string.test_sensor_stable,
            TestSensorScenario.HIGH.stored to R.string.test_sensor_high,
            TestSensorScenario.LOW.stored to R.string.test_sensor_low,
            TestSensorScenario.LOST.stored to R.string.test_sensor_lost
        )
    );

    override val title: TextRef = TextRef.AndroidRes(titleResId)
    override val summary: TextRef = TextRef.AndroidRes(summaryResId)
    override val entries: Map<String, TextRef> = entriesResIds.mapValues { TextRef.AndroidRes(it.value) }
}
