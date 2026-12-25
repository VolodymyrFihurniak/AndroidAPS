package app.aaps.plugins.nativecgm.driver.libre2.emulator

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleFailure
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.core.interfaces.pump.ble.DeviceId
import app.aaps.core.interfaces.pump.ble.EmulatedPeripheral
import app.aaps.core.interfaces.pump.ble.GattServices
import app.aaps.core.interfaces.pump.ble.PeripheralLink
import app.aaps.core.interfaces.pump.ble.WriteType
import app.aaps.plugins.nativecgm.driver.SensorClock
import app.aaps.plugins.nativecgm.driver.libre2.Libre2Driver
import app.aaps.plugins.nativecgm.driver.libre2.NfcTag
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Calibration
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Memory
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2Numeric
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.Libre2PatchInfo
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.libreCrc
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.libreSerial
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.put16
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.put32
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.u16
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.u32
import app.aaps.plugins.nativecgm.driver.libre2.algorithm.u8
import app.aaps.plugins.nativecgm.driver.libre2.crypto.Libre2Gen1Crypto
import app.aaps.plugins.nativecgm.driver.libre2.crypto.Libre2Gen2Crypto
import app.aaps.plugins.nativecgm.driver.libre2.crypto.Libre2Gen2Protocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A Libre 2 with no hardware: the NFC tag and the Bluetooth side of one sensor, for tests and for trying the screens.
 *
 * It is built from what the driver knows of the sensor (Juggluco, Glucy), not from recordings, so it shows that the
 * driver keeps to that description. It does not show that the description is right: only a real sensor does.
 * UNVERIFIED, a guess of this emulator: when after a subscription the first message comes (here at the next full minute),
 * and that a login the sensor does not accept ends with status 19 when the data is asked for.
 *
 * @param type the third byte of the patch info: 0x31 is a Libre 2 Plus of the first generation, 0x3a one of the second
 * @param startedAtMs when it was started, or null for a new sensor
 */
class EmulatedLibre2(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    val type: Int = 0x31,
    startedAtMs: Long?,
    val uid: ByteArray = byteArrayOf(0x21, 0x43, 0x65, 0x07, 0x00, 0xa4.toByte(), 0x07, 0xe0.toByte()),
    private val address: String = "02:00:00:00:F2:01"
) : EmulatedPeripheral, NfcTag {

    private val info = byteArrayOf(0x9d.toByte(), 0x08, type.toByte(), 0x02, 0x5a, 0x17)
    private val patch = Libre2PatchInfo(info)
    private val factory = ByteArray(Libre2Memory.SIZE).also { f ->
        // Factory data as a real one has: calibration index 300, made 100 days before it was started or found.
        f.put16(2, 300 shl 3)
        f[0x142] = type.toByte()
        f.put16(0x144, ((((startedAtMs ?: clock()) - MS_TO_2013) / DAY_MS) - 100).toInt())
        f.put16(0x146, patch.wearMinutes + 720)
        f[0x14e] = 14
        f[0x14f] = 40
        f[0x150] = LOWER.toByte()
        f.put16(0x151, UPPER)
        f[0x156] = ((THERMISTOR and 15) shl 4).toByte()
        f[0x157] = (THERMISTOR shr 4).toByte()
    }
    private val storageDays = 100
    private val coefficients = Libre2Calibration.factoryCoefficients(300, storageDays, 0)

    val serial: String = libreSerial(patch.family, uid)

    var startedAtMs: Long? = startedAtMs
        private set

    // ---- What a test can change ------------------------------------------------------------------------------------

    /** The glucose under the sensor at a minute of its life, mg/dL. */
    var glucose: (Int) -> Double = { 120.0 }

    /** The skin temperature at a minute. */
    var temperature: (Int) -> Double = { 32.0 }

    /** True for a minute in which the signal jumps. */
    var spike: (Int) -> Boolean = { false }
    var outOfRange = false
        set(value) {
            field = value
            if (value) link?.drop()
        }

    /** The next answers by NFC that are lost, as when the phone is moved. */
    var loseNfcAnswers = 0

    /** It has stopped itself. */
    var failed = false

    /** Each message comes with one byte changed. */
    var damageMessages = false

    /** It keeps the link and sends nothing. */
    var silent = false

    /** The device gives no address by NFC, so the phone has to find it by its name. */
    var hideAddress = false

    /** How often a phone logged in, and how often one was refused. */
    var logins = 0
        private set
    var refusals = 0
        private set

    /** Another app scans the sensor and takes it: the login of this phone is worth nothing any more. */
    fun takenByAnotherApp() {
        if (patch.generation == 2) extra = newLogin() else enableTime = (enableTime ?: 0) + 12345
        link?.drop()
    }

    val minute: Int get() = startedAtMs?.let { ((clock() - it) / SensorClock.MINUTE_MS).toInt() } ?: 0

    // ---- The memory ------------------------------------------------------------------------------------------------

    private class Record(val adc: Int, val temperature: Int, val delta: Int)

    private fun record(minute: Int): Record {
        val t = temperature(minute)
        // The reverse of the calibration: glucose to signal to ADC, degrees to the resistance of the thermistor.
        val signal = (glucose(minute) - coefficients.offset) * coefficients.divisor * 1.045.pow(t - 32.5)
        val adc = LOWER + signal * (UPPER - LOWER) / 65000.0 + if (spike(minute)) 2500 else 0
        var low = 1.0
        var high = 4095.0
        repeat(40) {
            val middle = (low + high) / 2
            val resistance = 72500.0 * middle / THERMISTOR - 1000
            if (resistance <= 0) low = middle
            else {
                val x = ln(resistance)
                val degrees = 1 / (5.283566e-8 * x * x * x + 7.061775e-7 * x * x + 0.0001964561 * x + 0.0009180023) - 273.15
                if (degrees > t) low = middle else high = middle
            }
        }
        return Record(adc.roundToInt().coerceIn(1, 16383), low.roundToInt(), 0)
    }

    private fun memory(): ByteArray {
        val f = factory.copyOf()
        val m = minute
        f[4] = when {
            startedAtMs == null                -> 1
            failed                             -> 6
            m < patch.warmupMinutes            -> 2
            m <= patch.wearMinutes + 720       -> 3
            else                               -> 5
        }.toByte()
        f.put16(316, m)
        f[26] = (m % 16).toByte()
        val h = Libre2Numeric.completedHistoryIndex(m)
        f[27] = (h % 32).toByte()
        for (i in 0 until minOf(16, m)) put48(f, 28 + 6 * ((m - 1 - i) % 16), record(m - i))
        for (i in 0 until minOf(32, h)) put48(f, 124 + 6 * ((h - 1 - i) % 32), record(15 * (h - i)))
        for ((from, to) in listOf(0 to 24, 24 to 320, 320 to 344)) f.put16(from, libreCrc(f, from + 2, to))
        return f
    }

    private fun put48(f: ByteArray, at: Int, r: Record) {
        val bits = r.adc.toLong() or (r.temperature.toLong() shl 26) or (abs(r.delta).toLong() shl 38) or (if (r.delta < 0) 1L shl 47 else 0L)
        for (i in 0 until 6) f[at + i] = (bits shr (8 * i)).toByte()
    }

    private fun message(): ByteArray {
        val p = ByteArray(44)
        val m = minute
        val h = Libre2Numeric.completedHistoryIndex(m)
        fun put(i: Int, r: Record?) = p.put32(4 * i, r?.let { it.adc.toLong() or (it.temperature.toLong() shl 14) or ((abs(it.delta) and 31).toLong() shl 26) } ?: 0L)
        listOf(0, 2, 4, 6, 7, 12, 15).forEachIndexed { i, lag -> put(i, if (m - lag > 0) record(m - lag) else null) }
        for (i in 0 until 3) put(7 + i, if (h - i > 0) record(15 * (h - i)) else null)
        p.put16(40, m)
        p.put16(42, libreCrc(p, 0, 42))
        return p
    }

    // ---- NFC -------------------------------------------------------------------------------------------------------

    private var enableTime: Int? = null
    private var unlockCount = 0
    private val slot = 1
    private val sensorKey = checkNotNull(Libre2Gen2Crypto.deriveSensorKey(slot, uid))
    private val prefix = byteArrayOf(0x61, 0x62, 0x63, 0x64)
    private val salt = byteArrayOf(0x51, 0x52, 0x53)
    /** Changes each time Bluetooth is switched on, so only the last phone that did it can log in. UNVERIFIED. */
    private var extra = byteArrayOf(10, 11, 12)
    private fun newLogin() = ByteArray(3) { (extra[it] + 1).toByte() }
    private val epoch = byteArrayOf(0x71, 0x72)
    private val sensorRandom = byteArrayOf(1, 2, 3, 4, 5, 6, 7)
    private val context = ByteArray(16) { (0x80 + it).toByte() }
    private val counter = 0x01020304
    private var sessionKey: ByteArray? = null

    override fun transceive(command: ByteArray): ByteArray? {
        if (loseNfcAnswers > 0) {
            loseNfcAnswers--
            return null
        }
        if (command.contentEquals(byteArrayOf(2, 0xa1.toByte(), 7))) return OK + info
        if (command[1].toInt() == 0x23) {
            if (patch.generation != 1) return ERROR
            val encrypted = Libre2Gen1Crypto.cryptMemory(uid, info, memory())
            return OK + encrypted.copyOfRange(8 * command.u8(2), 8 * (command.u8(2) + command.u8(3) + 1))
        }
        if (command[1] != 0xa1.toByte() || command[2] != 7.toByte()) return ERROR
        return if (patch.generation == 1) first(command) else second(command)
    }

    private fun first(command: ByteArray): ByteArray = when (command.u8(3)) {
        0x1b -> if (startedAtMs == null && command.copyOfRange(3, command.size).contentEquals(Libre2Gen1Crypto.activationPayload(uid))) {
            startedAtMs = clock()
            OK
        } else ERROR

        0x1e -> {
            val time = command.u32(4).toInt()
            if (startedAtMs != null && command.copyOfRange(3, command.size).contentEquals(Libre2Gen1Crypto.enableStreamingPayload(uid, info, time))) {
                enableTime = time
                unlockCount = 0
                link?.drop()
                OK + addressBytes()
            } else ERROR
        }

        else -> ERROR
    }

    private fun addressBytes(): ByteArray =
        if (hideAddress) ByteArray(6) else address.split(":").reversed().map { it.toInt(16).toByte() }.toByteArray()

    private fun second(command: ByteArray): ByteArray? = when (val code = command.u8(3)) {
        0x22             -> OK + byteArrayOf(0, 0, slot.toByte(), 0)
        0x20             -> {
            val body = sensorRandom + byteArrayOf(4, 3, 2, 1) + ByteArray(3) + salt + prefix + epoch
            val crc = Libre2Gen2Crypto.crc16(body)
            OK + body + byteArrayOf(crc.toByte(), (crc ushr 8).toByte())
        }

        0x1b, 0x1e, 0x1f -> {
            val host = Libre2Gen2Crypto.cryptCtr(sensorKey, Libre2Gen2Protocol.authNonce(salt, counter, false, 0), command, 4, command.size - 4).copyOf(7)
            when (code) {
                0x1b -> if (startedAtMs != null) ERROR else {
                    startedAtMs = clock()
                    reply(sensorRandom + ByteArray(5) + host)
                }

                0x1e -> if (startedAtMs == null) ERROR else {
                    extra = newLogin()
                    link?.drop()
                    enableTime = 1
                    reply(sensorRandom + addressBytes() + extra + host)
                }

                else -> {
                    sessionKey = Libre2Gen2Crypto.deriveSessionKey(slot, context)
                    reply(host + context)
                }
            }
        }

        0x21             -> sessionKey?.let { key ->
            val from = command.u8(4)
            val count = command.u8(5) + 1
            var plain = memory()
            if (patch.hasClassicPayload) plain = Libre2Gen1Crypto.cryptMemory(uid, info, plain)
            val nonce = ByteArray(2) + prefix.copyOf(3) + byteArrayOf((prefix[3].toInt() and 0x7f).toByte()) + epoch
            OK + ByteArray(8) + Libre2Gen2Crypto.cryptBlocks(key, nonce, from, plain.copyOfRange(8 * from, 8 * (from + count)))
        } ?: ERROR

        else             -> ERROR
    }

    private fun reply(plain: ByteArray): ByteArray {
        val encrypted = Libre2Gen2Crypto.cryptCtr(sensorKey, Libre2Gen2Protocol.authNonce(salt, counter, false, 1), plain)
        val crc = Libre2Gen2Crypto.crc16(encrypted)
        return OK + ByteArray(8) + encrypted + byteArrayOf(crc.toByte(), (crc ushr 8).toByte())
    }

    // ---- Bluetooth -------------------------------------------------------------------------------------------------

    override val device = DeviceId(address)
    override val services = GattServices(
        mapOf(
            Libre2Driver.LOGIN to setOf(CharacteristicProperty.WRITE, CharacteristicProperty.NOTIFY),
            Libre2Driver.DATA to setOf(CharacteristicProperty.NOTIFY)
        )
    )
    private var link: PeripheralLink? = null
    private var accepted = false
    private var sending: Job? = null

    private val advertises: Boolean get() = !outOfRange && startedAtMs != null && enableTime != null && !failed && minute <= patch.wearMinutes + 720

    override fun advertisement(): Advertisement? =
        if (!advertises || link != null) null
        else Advertisement(device, Libre2Driver.NAME_PREFIX + serial, -70, listOf(Libre2Driver.SERVICE), emptyMap(), emptyMap())

    override suspend fun onConnect(link: PeripheralLink): Boolean {
        if (!advertises || this.link != null) return false
        this.link = link
        accepted = false
        return true
    }

    override suspend fun onWrite(link: PeripheralLink, characteristic: CharacteristicId, data: ByteArray, type: WriteType): BleResult<Unit> {
        if (characteristic != Libre2Driver.LOGIN) return BleResult.Failed(BleFailure(BleFailure.Kind.NOT_SUPPORTED))
        if (patch.generation == 1) {
            // Only a number higher than the last one, and only with the time Bluetooth was switched on at.
            val count = data.u32(0).toInt() - (enableTime ?: 0)
            accepted = count > unlockCount && data.contentEquals(Libre2Gen1Crypto.streamingUnlockPayload(uid, info, enableTime ?: 0, count))
            if (accepted) unlockCount = count
        } else if (data.contentEquals(byteArrayOf(Libre2Driver.ASK_CHALLENGE))) {
            link.send(Libre2Driver.LOGIN, sensorRandom + byteArrayOf(4, 3, 2, 1) + ByteArray(3))
        } else if (data.size == 19) {
            val plain = Libre2Gen2Crypto.cryptCtr(sensorKey, Libre2Gen2Protocol.authNonce(salt, counter, true, 0), data, 1, 18)
            accepted = plain.copyOfRange(8, 11).contentEquals(extra) && plain.copyOfRange(11, 18).contentEquals(sensorRandom)
            val key = Libre2Gen2Crypto.cryptCtr(sensorKey, Libre2Gen2Protocol.authNonce(salt, counter, true, 1), plain.copyOf(7) + context) + ByteArray(2)
            if (!accepted) {
                refuse(link)
                return BleResult.Ok(Unit)
            }
            sessionKey = Libre2Gen2Crypto.deriveSessionKey(slot, context)
            link.send(Libre2Driver.LOGIN, key.copyOf(7))
            link.send(Libre2Driver.LOGIN, key.copyOfRange(7, 25))
        }
        return BleResult.Ok(Unit)
    }

    private fun refuse(link: PeripheralLink) {
        refusals++
        link.drop()
    }

    override suspend fun onSubscribe(link: PeripheralLink, characteristic: CharacteristicId): BleResult<Unit>? {
        if (characteristic != Libre2Driver.DATA) return BleResult.Ok(Unit)
        if (!accepted) {
            refuse(link)
            return null
        }
        logins++
        sending = scope.launch {
            while (link.isUp) {
                val start = startedAtMs ?: break
                delay(SensorClock.MINUTE_MS - (clock() - start) % SensorClock.MINUTE_MS)
                if (!silent && link.isUp) send(link)
            }
        }
        return BleResult.Ok(Unit)
    }

    private fun send(link: PeripheralLink) {
        val plain = message()
        val frame = if (patch.generation == 1) Libre2Gen1Crypto.encryptBle(uid, plain, plain.u16(40))
        else {
            val key = checkNotNull(sessionKey)
            // The second generation has its number in front; an inner first-generation message has its own there.
            val inner = if (patch.hasClassicPayload) Libre2Gen1Crypto.encryptBle(uid, plain, plain.u16(40)) else byteArrayOf(plain[40], plain[41]) + plain
            val nonce = ByteArray(2) + prefix.copyOf(3) + byteArrayOf((prefix[3].toInt() or 0x80).toByte(), inner[0], inner[1])
            inner.copyOf(2) + Libre2Gen2Crypto.cryptCtr(key, nonce, inner, 2, 44)
        }
        if (damageMessages) frame[20] = (frame[20].toInt() xor 0x40).toByte()
        link.send(Libre2Driver.DATA, frame.copyOf(20))
        link.send(Libre2Driver.DATA, frame.copyOfRange(20, 38))
        link.send(Libre2Driver.DATA, frame.copyOfRange(38, 46))
    }

    override fun onDisconnect(link: PeripheralLink) {
        if (this.link !== link) return
        this.link = null
        sending?.cancel()
    }

    private companion object {

        val OK = byteArrayOf(0)
        val ERROR = byteArrayOf(1, 0x0f)
        const val LOWER = 20
        const val UPPER = 5000
        const val THERMISTOR = 1400
        const val DAY_MS = 86_400_000L
        const val MS_TO_2013 = 1_356_998_400_000L
    }
}
