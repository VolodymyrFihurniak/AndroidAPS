package app.aaps.plugins.nativecgm.driver.libre2

import app.aaps.plugins.nativecgm.driver.SensorClock
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Algorithm
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Memory
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2PatchInfo
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.libreSerial
import app.aaps.plugins.nativecgm.driver.libre2.crypto.Libre2Gen1Crypto
import app.aaps.plugins.nativecgm.driver.libre2.crypto.Libre2Gen2Nfc

/** Sends one ISO 15693 command to the tag at the phone and returns the answer, status byte first, or null when none came. */
fun interface NfcTag {

    fun transceive(command: ByteArray): ByteArray?
}

/** What came out of holding the phone to a sensor. */
sealed interface Libre2ScanResult {

    /** Not a sensor this driver can use. */
    data class NotSupported(val kind: Kind, val detail: String = "") : Libre2ScanResult {

        enum class Kind {

            /** It has no Bluetooth: it can only be scanned by hand. */
            LIBRE_1,

            /** Its own driver is needed. */
            LIBRE_3,

            /** A Libre 2 of a region whose Bluetooth is not known here, or another tag. */
            UNKNOWN
        }
    }

    /** The phone was moved away, or the answer was damaged. Scanning again is safe. */
    data class Failed(val step: Step, val detail: String = "") : Libre2ScanResult {

        enum class Step { IDENTIFY, READ, START, BLUETOOTH }
    }

    /** A new sensor. Starting it cannot be undone, so it is done only when the user has said so for this very sensor: scan again with its serial number. */
    data class NotStarted(val serial: String, val model: String, val warmupMinutes: Int, val wearMinutes: Int) : Libre2ScanResult

    /** Its time is over, or it has stopped itself. */
    data class Over(val serial: String, val failed: Boolean) : Libre2ScanResult

    /** The sensor is paired, and Bluetooth is on for this phone. Give it to [Libre2Driver.paired]. */
    class Paired internal constructor(val sensor: Libre2Sensor, val justStarted: Boolean, internal val memory: Libre2Memory, internal val readAtMs: Long) : Libre2ScanResult
}

/** The NFC side of Libre 2: reads the sensor, starts a new one, and switches its Bluetooth on for this phone. */
class Libre2Scan(
    private val algorithm: Libre2Algorithm = Libre2Algorithm(),
    private val clock: () -> Long,
    /** Fills the array with numbers nobody can guess. */
    private val random: (ByteArray) -> Unit,
    private val log: (String) -> Unit = {}
) {

    /**
     * @param uid the NFC id as the phone gives it
     * @param known the sensor paired now, if any. The same one keeps its calculation and its start.
     * @param startSerial the new sensor the user has confirmed to start. Any other new one is only reported.
     */
    fun scan(tag: NfcTag, uid: ByteArray, known: Libre2Sensor?, startSerial: String?): Libre2ScanResult {
        if (uid.size != 8) return Libre2ScanResult.NotSupported(Libre2ScanResult.NotSupported.Kind.UNKNOWN)
        if (uid[6].toInt() and 0xff != TI_MANUFACTURER) return Libre2ScanResult.NotSupported(
            if (uid[6].toInt() and 0xff == LIBRE_3_MANUFACTURER) Libre2ScanResult.NotSupported.Kind.LIBRE_3 else Libre2ScanResult.NotSupported.Kind.UNKNOWN
        )
        val info = command(tag, byteArrayOf(2, 0xa1.toByte(), uid[6]))?.takeIf { it.size >= Libre2PatchInfo.SIZE }?.copyOf(Libre2PatchInfo.SIZE)
            ?: return failed(Libre2ScanResult.Failed.Step.IDENTIFY)
        val patch = Libre2PatchInfo(info)
        if (patch.generation == 0) {
            log("scan: patch type ${info[0].toInt() and 0xff}/${info[2].toInt() and 0xff} is not supported")
            return Libre2ScanResult.NotSupported(
                if (info[0].toInt() and 0xff in LIBRE_1_TYPES) Libre2ScanResult.NotSupported.Kind.LIBRE_1 else Libre2ScanResult.NotSupported.Kind.UNKNOWN,
                "patch type ${(info[0].toInt() and 0xff).toString(16)} ${(info[2].toInt() and 0xff).toString(16)}"
            )
        }
        val serial = libreSerial(patch.family, uid)
        val same = known?.takeIf { it.uidBytes.contentEquals(uid) }
        val gen2 = if (patch.generation == 2) Libre2Gen2Nfc({ transceive(tag, it) }, random) else null

        val memory = read(tag, uid, patch, gen2) ?: return failed(Libre2ScanResult.Failed.Step.READ, gen2)
        log("scan: $serial generation ${patch.generation}, ${memory.phase}, minute ${memory.ageMinutes}")
        when (memory.phase) {
            Libre2Memory.Phase.ENDED   -> return Libre2ScanResult.Over(serial, failed = false)
            Libre2Memory.Phase.FAILED  -> return Libre2ScanResult.Over(serial, failed = true)
            Libre2Memory.Phase.UNKNOWN -> return failed(Libre2ScanResult.Failed.Step.READ)
            else                       -> Unit
        }
        var justStarted = false
        if (memory.needsActivation) {
            if (startSerial != serial) return Libre2ScanResult.NotStarted(serial, Libre2Sensor.modelOf(patch), patch.warmupMinutes, patch.wearMinutes)
            if (!activate(tag, uid, gen2)) return failed(Libre2ScanResult.Failed.Step.START, gen2)
            justStarted = true
            log("scan: $serial started")
        } else if (memory.phase == Libre2Memory.Phase.NOT_STARTED) return failed(Libre2ScanResult.Failed.Step.READ)

        val now = clock()
        val nowSeconds = Libre2Algorithm.libreSeconds(now)
        val startSeconds = when {
            justStarted  -> nowSeconds
            same != null -> Libre2Algorithm.libreSeconds(same.startedAtMs)
            else         -> memory.estimatedStart(nowSeconds)
        }
        val state = same?.decodedState()
            ?: algorithm.started(memory, patch, startSeconds)
            ?: return failed(Libre2ScanResult.Failed.Step.READ)
        val found = same ?: Libre2Sensor(
            uid = Libre2Sensor.text(uid), patchInfo = Libre2Sensor.text(info), startedAtMs = Libre2Algorithm.epochMillis(startSeconds), state = Libre2Sensor.text(state.encode())
        )
        // Always anew: the user scans because Bluetooth does not work, or because another app had the sensor.
        val sensor = streaming(tag, uid, patch, gen2, found, nowSeconds) ?: return failed(Libre2ScanResult.Failed.Step.BLUETOOTH, gen2)
        return Libre2ScanResult.Paired(sensor.copy(needsScan = false, ended = false, failed = false), justStarted, memory, now)
    }

    private fun read(tag: NfcTag, uid: ByteArray, patch: Libre2PatchInfo, gen2: Libre2Gen2Nfc?): Libre2Memory? {
        val raw = if (gen2 != null) retry { gen2.readFram(uid, 0, Libre2Memory.SIZE) } ?: return null
        else {
            val out = ByteArray(Libre2Memory.SIZE)
            for (block in 0 until Libre2Memory.SIZE / BLOCK step BLOCKS_AT_ONCE) {
                val count = minOf(BLOCKS_AT_ONCE, Libre2Memory.SIZE / BLOCK - block)
                val part = command(tag, byteArrayOf(2, 0x23, block.toByte(), (count - 1).toByte())) ?: return null
                if (part.size < count * BLOCK) return null
                part.copyInto(out, block * BLOCK, 0, count * BLOCK)
            }
            out
        }
        val plain = if (patch.hasClassicPayload) Libre2Gen1Crypto.cryptMemory(uid, patch.bytes, raw) else raw
        return Libre2Memory(plain).takeIf { it.valid }
    }

    private fun activate(tag: NfcTag, uid: ByteArray, gen2: Libre2Gen2Nfc?): Boolean =
        if (gen2 != null) gen2.activate(uid)
        else Libre2Gen1Crypto.activationPayload(uid)?.let { command(tag, PREFIX + it, attempts = 1) } != null

    private fun streaming(tag: NfcTag, uid: ByteArray, patch: Libre2PatchInfo, gen2: Libre2Gen2Nfc?, sensor: Libre2Sensor, nowSeconds: Long): Libre2Sensor? {
        if (gen2 != null) {
            val grant = retry { gen2.enableStreaming(uid) } ?: return null
            return sensor.copy(login = Libre2Sensor.text(grant.provisioning.toBytes()), address = addressOf(grant.bleAddress))
        }
        val enableTime = nowSeconds.toInt()
        val payload = Libre2Gen1Crypto.enableStreamingPayload(uid, patch.bytes, enableTime) ?: return null
        val answer = command(tag, PREFIX + payload)?.takeIf { it.size >= ADDRESS_SIZE } ?: return null
        return sensor.copy(enableTime = enableTime, unlockCount = 0, address = addressOf(answer))
    }

    /** The sensor sends its address with the last byte first. */
    private fun addressOf(reversed: ByteArray): String? =
        reversed.takeIf { it.size >= ADDRESS_SIZE && it.take(ADDRESS_SIZE).any { b -> b.toInt() != 0 } }
            ?.copyOf(ADDRESS_SIZE)?.reversed()?.joinToString(":") { (it.toInt() and 0xff).toString(16).padStart(2, '0').uppercase() }

    /** The answer without its status byte, or null when the sensor reported an error each time. */
    private fun command(tag: NfcTag, command: ByteArray, attempts: Int = ATTEMPTS): ByteArray? {
        repeat(attempts) {
            val answer = transceive(tag, command)
            if (answer != null && answer.isNotEmpty() && answer[0].toInt() and 1 == 0) return answer.copyOfRange(1, answer.size)
        }
        return null
    }

    /** A tag that was taken away throws on Android. That is an answer that did not come. */
    private fun transceive(tag: NfcTag, command: ByteArray): ByteArray? = runCatching { tag.transceive(command) }.getOrNull()

    private fun <T> retry(work: () -> T?): T? {
        repeat(ATTEMPTS_OF_A_SESSION) { work()?.let { return it } }
        return null
    }

    private fun failed(step: Libre2ScanResult.Failed.Step, gen2: Libre2Gen2Nfc? = null): Libre2ScanResult {
        log("scan: failed at $step${gen2?.lastFailure?.let { ": $it" } ?: ""}")
        return Libre2ScanResult.Failed(step, gen2?.lastFailure.orEmpty())
    }

    private companion object {

        const val TI_MANUFACTURER = 0x07
        const val LIBRE_3_MANUFACTURER = 0x7a
        val LIBRE_1_TYPES = setOf(0xdf, 0xa2)
        val PREFIX = byteArrayOf(2, 0xa1.toByte(), 7)
        const val BLOCK = 8
        const val BLOCKS_AT_ONCE = 3
        const val ADDRESS_SIZE = 6
        const val ATTEMPTS = 5
        const val ATTEMPTS_OF_A_SESSION = 3
    }
}
