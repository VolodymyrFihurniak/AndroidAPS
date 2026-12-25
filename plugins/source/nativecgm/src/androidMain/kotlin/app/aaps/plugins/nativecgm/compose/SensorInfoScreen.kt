package app.aaps.plugins.nativecgm.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.time.T
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.ListRow
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.LocalPreferences
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.core.ui.compose.stringResource as refResource
import app.aaps.core.ui.extensions.directionToDescription
import app.aaps.core.ui.extensions.directionToIcon
import app.aaps.plugins.nativecgm.R
import app.aaps.plugins.nativecgm.driver.SensorError
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorHint
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import java.util.Locale

/** @param usedMgdl the last value as AAPS uses it: with the calibration and smoothing of the user */
internal class SensorInfoState(
    val sensor: SensorSnapshot,
    val usedMgdl: Double?,
    val now: Long,
    val bluetoothOn: Boolean,
    /** The offset in the units of the user, and the slope, of the Libre settings. */
    val calibration: Pair<Double, Double>?,
    /** The newest first. */
    val errors: List<SensorError> = emptyList(),
    /** The sensor can be calibrated with a fingerstick. */
    val takesFingerstick: Boolean = false,
    /** The last fingerstick the user has given it, as text, or null. */
    val fingerstick: String? = null
)

/** It is scanned with NFC, and has no code. */
internal fun SensorFamily.isLibre(): Boolean = this == SensorFamily.LIBRE_2 || this == SensorFamily.LIBRE_3

/** autoISF build: the sensor in use. The card on top says how it is doing and what to do, the data under it are always the same. */
@Composable
internal fun SensorInfoScreen(state: SensorInfoState, onAgain: () -> Unit, onNewSensor: () -> Unit, onDisconnect: () -> Unit, onErrors: () -> Unit, onCalibration: () -> Unit, onFingerstick: () -> Unit) {
    val sensor = state.sensor
    val over = !sensor.isInUse()
    val again = stringResource(if (sensor.family.isLibre()) R.string.native_cgm_scan_again else R.string.native_cgm_connect_again)
    SensorPage(
        buttons = {
            when (sensor.phase) {
                SensorPhase.ENDED,
                SensorPhase.FAILED      -> MainButton(stringResource(R.string.native_cgm_connect_new), onNewSensor)

                SensorPhase.NEEDS_SCAN  -> MainButton(if (sensor.family.isLibre()) stringResource(R.string.native_cgm_scan) else again, onAgain)
                // Without Bluetooth a scan does not help. The others are found again without the user
                SensorPhase.SIGNAL_LOST ->
                    if (!sensor.family.isLibre() && sensor.family != SensorFamily.DEXCOM_G7) Unit
                    else if (state.bluetoothOn) MainButton(again, onAgain)
                    else OtherButton(again, onAgain)

                SensorPhase.NO_VALUE    -> if (sensor.problem == SensorProblem.NEEDS_CALIBRATION) MainButton(stringResource(R.string.native_cgm_fingerstick_enter), onFingerstick)

                // A scan also fills a gap in the values. The others do that by themselves.
                SensorPhase.WORKING     -> if (sensor.family == SensorFamily.LIBRE_2) OtherButton(again, onAgain)
                else                    -> Unit
            }
            if (!over) OtherButton(stringResource(R.string.native_cgm_disconnect), onDisconnect)
        }
    ) {
        StateOf(state)
        if (sensor.phase != SensorPhase.WORKING) LastValue(state)
        Lifetime(sensor, state.now)
        val hint = sensor.hint
        if (!over && hint != null) StateCard(
            Tone.WARNING, Icons.Default.Warning, stringResource(R.string.native_cgm_hint),
            stringResource(
                when (hint) {
                    SensorHint.UNKNOWN_SENSITIVITY -> R.string.native_cgm_hint_sensitivity
                    SensorHint.WITHOUT_CORRECTION  -> R.string.native_cgm_hint_correction
                }
            )
        )
        if (!over) Link(state)
        SensorRows {
            if (!over && state.takesFingerstick) ListRow(
                title = stringResource(R.string.native_cgm_fingerstick),
                text = state.fingerstick?.let { stringResource(R.string.native_cgm_fingerstick_given, it) } ?: stringResource(R.string.native_cgm_fingerstick_none), onClick = onFingerstick
            )
            ErrorsLink(state.errors, state.now, onErrors)
            val calibration = state.calibration
            if (!over && calibration != null) ListRow(
                title = stringResource(R.string.native_cgm_calibration),
                text = stringResource(R.string.native_cgm_calibration_values, number(calibration.first, if (LocalProfileUtil.current.units == GlucoseUnit.MMOL) 1 else 0), number(calibration.second, 2)),
                onClick = onCalibration
            )
        }
    }
}

/** Its time is not over, and it has not failed. */
internal fun SensorSnapshot.isInUse(): Boolean = phase != SensorPhase.ENDED && phase != SensorPhase.FAILED

@Composable
private fun StateOf(state: SensorInfoState) {
    val sensor = state.sensor
    val dateUtil = LocalDateUtil.current
    if (!state.bluetoothOn && sensor.isInUse()) {
        StateCard(Tone.WARNING, Icons.Default.BluetoothDisabled, stringResource(R.string.native_cgm_bluetooth_off), stringResource(R.string.native_cgm_bluetooth_off_text))
        return
    }
    val putOnNew = if (sensor.family.isLibre()) R.string.native_cgm_put_on_new else R.string.native_cgm_put_on_new_code
    when (sensor.phase) {
        SensorPhase.CONNECTING  -> StateCard(Tone.INFO, Icons.Default.Bluetooth, stringResource(R.string.native_cgm_connecting), stringResource(R.string.native_cgm_connecting_text))

        SensorPhase.WARMING_UP  -> {
            val left = leftMs(sensor.warmupEndsAtMs, state.now)
            val all = (sensor.warmupEndsAtMs - sensor.startedAtMs).coerceAtLeast(1)
            StateCard(
                Tone.INFO, null, stringResource(R.string.native_cgm_warmup_left, durationText(left)),
                stringResource(R.string.native_cgm_first_value, dateUtil.timeString(sensor.warmupEndsAtMs))
            ) { WarmupRing(1f - (left.toFloat() / all).coerceIn(0f, 1f), (left / T.mins(1).msecs()).toInt()) }
        }

        SensorPhase.WORKING     -> Value(state)

        SensorPhase.SIGNAL_LOST -> StateCard(
            Tone.WARNING, Icons.Default.BluetoothDisabled,
            sensor.lastContactMs?.let { stringResource(R.string.native_cgm_lost_for, durationText(state.now - it)) } ?: stringResource(R.string.native_cgm_lost),
            stringResource(R.string.native_cgm_lost_text)
        )

        SensorPhase.NO_VALUE    -> StateCard(
            Tone.BAD, Icons.Default.Warning,
            stringResource(R.string.native_cgm_no_value_for, durationText(state.now - (sensor.problemSinceMs ?: state.now))),
            stringResource(
                when (sensor.problem) {
                    SensorProblem.TOO_COLD          -> R.string.native_cgm_cold_text
                    SensorProblem.TOO_WARM          -> R.string.native_cgm_warm_text
                    SensorProblem.PHONE_CLOCK       -> R.string.native_cgm_phone_clock
                    SensorProblem.NEEDS_CALIBRATION -> R.string.native_cgm_needs_fingerstick
                    SensorProblem.NOT_STARTED       -> R.string.native_cgm_not_started
                    SensorProblem.UNSTABLE,
                    null                            -> R.string.native_cgm_unstable_text
                }
            )
        )

        SensorPhase.NEEDS_SCAN  ->
            if (sensor.family.isLibre()) StateCard(Tone.WARNING, Icons.Default.Nfc, stringResource(R.string.native_cgm_scan_once_more), stringResource(R.string.native_cgm_taken_text))
            else StateCard(
                Tone.WARNING, Icons.Default.Key, stringResource(R.string.native_cgm_refused),
                stringResource(if (sensor.family == SensorFamily.DEXCOM_G7) R.string.native_cgm_refused_text else R.string.native_cgm_refused_text_other)
            )

        SensorPhase.ENDED       -> StateCard(
            Tone.BAD, Icons.Default.CheckCircle,
            stringResource(R.string.native_cgm_worked_days, T.msecs(sensor.endsAtMs - sensor.startedAtMs).days().toInt()), stringResource(putOnNew)
        )

        SensorPhase.FAILED      -> StateCard(Tone.BAD, Icons.Default.Warning, stringResource(R.string.native_cgm_stopped_itself), stringResource(putOnNew))
    }
}

@Composable
private fun WarmupRing(done: Float, minutes: Int) {
    Box(contentAlignment = Alignment.Center) {
        CircularProgressIndicator(progress = { done }, strokeWidth = RING_WIDTH, trackColor = MaterialTheme.colorScheme.primary.copy(alpha = TRACK_ALPHA), modifier = Modifier.size(RING))
        Text(text = "$minutes", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun Value(state: SensorInfoState) {
    val reading = state.sensor.lastReading ?: return
    val trend = reading.ratePerMinute?.let { TrendArrow.fromSlope(it) }
    val color = rangeColor(state.usedMgdl ?: reading.mgdl)
    SensorCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            BigValue(state, color)
            if (trend != null) Icon(imageVector = trend.directionToIcon(), contentDescription = null, tint = color, modifier = Modifier.size(TREND))
            Column(modifier = Modifier.weight(1f)) {
                if (trend != null) Text(text = refResource(trend.directionToDescription()), style = MaterialTheme.typography.bodyLarge, color = color)
                Text(
                    text = stringResource(R.string.native_cgm_units_ago, unitText(), agoText(state.now - reading.timeMs)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** The last value, grey: it is old. */
@Composable
private fun LastValue(state: SensorInfoState) {
    val reading = state.sensor.lastReading ?: return
    SensorCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            BigValue(state, MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = stringResource(R.string.native_cgm_last_value, LocalDateUtil.current.timeString(reading.timeMs), unitText()),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BigValue(state: SensorInfoState, color: Color) {
    val mgdl = state.usedMgdl ?: state.sensor.lastReading?.mgdl
    Text(text = LocalProfileUtil.current.fromMgdlToStringInUnits(mgdl), style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold), color = color)
}

@Composable
internal fun unitText(): String = refResource(if (LocalProfileUtil.current.units == GlucoseUnit.MGDL) CoreUiStrings.mgdl else CoreUiStrings.mmol)

@Composable
private fun rangeColor(mgdl: Double): Color {
    val value = LocalProfileUtil.current.fromMgdlToUnits(mgdl)
    val preferences = LocalPreferences.current
    return when {
        value > preferences.get(UnitDoubleKey.OverviewHighMark) -> AapsTheme.generalColors.bgHigh
        value < preferences.get(UnitDoubleKey.OverviewLowMark)  -> AapsTheme.generalColors.bgLow
        else                                                    -> AapsTheme.generalColors.bgInRange
    }
}

@Composable
private fun Lifetime(sensor: SensorSnapshot, now: Long) {
    val over = sensor.phase == SensorPhase.ENDED || sensor.phase == SensorPhase.FAILED
    val all = (sensor.endsAtMs - sensor.startedAtMs).coerceAtLeast(1)
    val used = if (over) 1f else ((now - sensor.startedAtMs).toFloat() / all).coerceIn(0f, 1f)
    val left = leftMs(sensor.endsAtMs, now)
    val color = when {
        over                         -> Tone.BAD.accent()
        left < T.days(1).msecs()     -> Tone.WARNING.accent()
        else                         -> AapsTheme.generalColors.bgInRange
    }
    SensorCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = sensor.model, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            // The sensor says when it started with its first message
            if (sensor.startedAtMs != 0L) Text(
                text = if (over) stringResource(R.string.native_cgm_over) else stringResource(R.string.native_cgm_left, durationText(left)),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (sensor.startedAtMs == 0L) return@SensorCard
        LinearProgressIndicator(progress = { used }, color = color, trackColor = MaterialTheme.colorScheme.surfaceVariant, drawStopIndicator = {}, modifier = Modifier.fillMaxWidth())
        val dateUtil = LocalDateUtil.current
        ValueRow(stringResource(R.string.native_cgm_started_at), dateUtil.dateAndTimeString(sensor.startedAtMs))
        ValueRow(stringResource(if (over) R.string.native_cgm_ended_at else R.string.native_cgm_ends_at), dateUtil.dateAndTimeString(sensor.endsAtMs))
    }
}

@Composable
private fun Link(state: SensorInfoState) {
    val sensor = state.sensor
    SensorCard {
        ValueRow(
            stringResource(R.string.native_cgm_link),
            stringResource(
                when {
                    sensor.phase == SensorPhase.NEEDS_SCAN -> R.string.native_cgm_link_refused
                    !state.bluetoothOn                     -> R.string.native_cgm_bluetooth_off
                    sensor.linked                          -> R.string.native_cgm_link_up
                    else                                   -> R.string.native_cgm_link_searching
                }
            )
        )
        ValueRow(stringResource(R.string.native_cgm_last_message), sensor.lastContactMs?.let { agoText(state.now - it) } ?: stringResource(R.string.native_cgm_none_yet))
        val temperature = sensor.temperature
        if (temperature != null) ValueRow(
            stringResource(R.string.native_cgm_skin), stringResource(R.string.native_cgm_celsius, number(temperature, 1)),
            if (sensor.problem == SensorProblem.TOO_COLD || sensor.problem == SensorProblem.TOO_WARM) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        ValueRow(stringResource(R.string.native_cgm_serial), sensor.serial)
    }
}

@Composable
internal fun agoText(ms: Long): String = if (ms < T.mins(2).msecs()) stringResource(R.string.native_cgm_just_now) else stringResource(R.string.native_cgm_ago, durationText(ms))

/** With the decimal sign of the user's language. */
private fun number(value: Double, decimals: Int): String = String.format(Locale.getDefault(), "%.${decimals}f", value)

private val RING = 76.dp
private val RING_WIDTH = 7.dp
private val TREND = 34.dp
private const val TRACK_ALPHA = 0.22f
