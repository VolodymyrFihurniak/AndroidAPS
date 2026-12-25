package app.aaps.core.ui.compose.preference

import androidx.compose.runtime.Composable
import app.aaps.core.data.format.NumberFormat
import app.aaps.core.keys.interfaces.BooleanPreferenceKey
import app.aaps.core.keys.interfaces.DoublePreferenceKey
import app.aaps.core.keys.interfaces.IntPreferenceKey
import app.aaps.core.keys.interfaces.LongPreferenceKey
import app.aaps.core.keys.interfaces.PreferenceKey
import app.aaps.core.keys.interfaces.StringPreferenceKey
import app.aaps.core.keys.interfaces.UnitDoublePreferenceKey
import app.aaps.core.keys.decimalPlaces
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.LocalPreferences
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.core.ui.compose.formatSliderDisplayValue
import app.aaps.core.ui.compose.isDuration
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.unitLabel
import app.aaps.core.ui.compose.valueFormat

/**
 * autoISF build: what a setting is set to now, in words, for a list of settings. Null when there is nothing to say, and
 * always for a password or a key of an account.
 */
@Composable
fun preferenceValueText(key: PreferenceKey): String? {
    val preferences = LocalPreferences.current
    return when (key) {
        is BooleanPreferenceKey    -> stringResource(if (preferences.get(key)) CoreUiStrings.value_on else CoreUiStrings.value_off)

        is IntPreferenceKey        -> {
            val value = preferences.get(key)
            key.entries[value]?.let { stringResource(it) }
                ?: formatSliderDisplayValue(value.toDouble(), key.unitType.unitLabel(), key.unitType.valueFormat(), true, NumberFormat.INTEGER, key.unitType.isDuration())
        }

        is DoublePreferenceKey     ->
            formatSliderDisplayValue(preferences.get(key), key.unitType.unitLabel(), key.unitType.valueFormat(), false, NumberFormat.withDecimals(key.unitType.decimalPlaces()), key.unitType.isDuration())

        is UnitDoublePreferenceKey -> LocalProfileUtil.current.fromMgdlToStringInUnits(preferences.get(key))

        // Only a choice from a list: free text can be a password or the address of a private server
        is StringPreferenceKey     -> if (key.isPassword || key.isPin) null else key.entries[preferences.get(key)]?.let { stringResource(it) }
        else                       -> null
    }
}

/** autoISF build: whether the row of [key] is drawn at all, so a search does not find what cannot be opened. */
@Composable
fun isPreferenceShown(key: PreferenceKey): Boolean {
    val engineeringModeOnly = when (key) {
        is BooleanPreferenceKey -> key.engineeringModeOnly
        is IntPreferenceKey     -> key.engineeringModeOnly
        is LongPreferenceKey    -> key.engineeringModeOnly
        else                    -> false
    }
    if (key is DoublePreferenceKey && LocalPreferences.current.simpleMode && key.calculatedBySM) return false
    return calculatePreferenceVisibility(preferenceKey = key, engineeringModeOnly = engineeringModeOnly, visibilityContext = LocalVisibilityContext.current).visible
}
