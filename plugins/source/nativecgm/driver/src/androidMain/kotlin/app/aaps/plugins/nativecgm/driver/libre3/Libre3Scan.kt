package app.aaps.plugins.nativecgm.driver.libre3

import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.libre2.LibreScanResult
import app.aaps.plugins.nativecgm.driver.libre2.NfcTag
import kotlin.math.roundToLong

/** The NFC side of Libre 3: starts a new sensor, or takes over one that this phone has started. */
class Libre3Scan(private val keys: Libre3Keys, private val clock: () -> Long, private val log: (String) -> Unit = {}) {

    /**
     * @param known the sensor paired now, if any
     * @param startSerial the new sensor the user has confirmed to start. Any other new one is only reported.
     */
    fun scan(tag: NfcTag, known: LinkedSensor?, startSerial: String?): LibreScanResult {
        val info = ask(tag, Libre3Nfc.patchInfoCommand(), ATTEMPTS) { Libre3Nfc.parsePatchInfo(it) } ?: return failed(LibreScanResult.Failed.Step.IDENTIFY)
        log("scan: Libre 3 ${info.serial} state ${info.state}, firmware ${info.firmwareVersion}, security ${info.securityVersion}, wear ${info.wearDurationMinutes}")
        if (info.isTerminated) return LibreScanResult.Over(info.serial, failed = false)
        // To start it, or to take it from its app, is no use when this phone cannot log in afterwards
        if (keys.identities.isEmpty()) return LibreScanResult.NotSupported(LibreScanResult.NotSupported.Kind.LIBRE_3_NO_IDENTITY)
        val model = if (info.wearDurationMinutes > LIBRE_3_WEAR) "Libre 3 Plus" else "Libre 3"
        if (info.isNotActivated && startSerial != info.serial) return LibreScanResult.NotStarted(info.serial, model, info.warmupMinutes, info.wearDurationMinutes)

        val nowSeconds = (clock() / 1000.0).roundToLong()
        val command = if (info.isNotActivated) Libre3Nfc.CMD_ACTIVATE else Libre3Nfc.CMD_SWITCH_RECEIVER
        val step = if (info.isNotActivated) LibreScanResult.Failed.Step.START else LibreScanResult.Failed.Step.BLUETOOTH
        // A new sensor takes the number it gets. One that was started answers only the number it knows
        val numbers = if (info.isNotActivated) listOf(keys.receiver) else keys.receiversFor(info.serial)
        var number = numbers.first()
        var result: Libre3Nfc.ActivationResult? = null
        for (candidate in numbers) {
            number = candidate
            // Only once: after a start whose answer was lost, the next scan finds the sensor started, and takes it over
            val answer = ask(tag, Libre3Nfc.activationCommand(command, nowSeconds, number), 1) { it } ?: return failed(step)
            result = Libre3Nfc.parseActivationResponse(answer, nowSeconds)
            if ((result as? Libre3Nfc.ActivationResult.SensorError)?.isWrongReceiver != true) break
        }
        if (result is Libre3Nfc.ActivationResult.Success) keys.connected(info.serial, number)
        return when (result) {
            null                                      -> failed(step)
            is Libre3Nfc.ActivationResult.Malformed   -> failed(step, "${result.length} bytes")
            is Libre3Nfc.ActivationResult.SensorError ->
                if (result.isWrongReceiver) LibreScanResult.NotSupported(LibreScanResult.NotSupported.Kind.LIBRE_3_OTHER_APP) else failed(step, "error ${result.code}")

            is Libre3Nfc.ActivationResult.Success     -> LibreScanResult.Libre3Paired(
                LinkedSensor(
                    serial = info.serial, model = model, warmupMs = info.warmupMinutes * MINUTE_MS, lifeMs = info.wearDurationMinutes * MINUTE_MS, address = result.bleAddress,
                    startedAtMs = when {
                        result.reportedActivationTime || info.isNotActivated -> result.activationTimeSeconds * 1000
                        // The time of the scan is not its start. The first message tells it
                        else                                                 -> known?.takeIf { it.serial == info.serial }?.startedAtMs ?: 0
                    },
                    own = mapOf(Libre3Driver.PIN to Libre3Bytes.hex(result.blePin))
                ), justStarted = info.isNotActivated
            )
        }
    }

    private fun <T : Any> ask(tag: NfcTag, command: ByteArray, attempts: Int, understand: (ByteArray) -> T?): T? {
        repeat(attempts) {
            // A tag that was taken away throws on Android
            runCatching { tag.transceive(command) }.getOrNull()?.let(understand)?.let { return it }
        }
        return null
    }

    private fun failed(step: LibreScanResult.Failed.Step, detail: String = ""): LibreScanResult {
        log("scan: Libre 3 failed at $step $detail")
        return LibreScanResult.Failed(step, detail)
    }

    private companion object {

        const val MINUTE_MS = 60_000L
        const val ATTEMPTS = 5
        const val LIBRE_3_WEAR = 14 * 24 * 60
    }
}
