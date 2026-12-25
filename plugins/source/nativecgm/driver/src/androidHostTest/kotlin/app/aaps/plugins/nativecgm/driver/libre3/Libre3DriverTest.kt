package app.aaps.plugins.nativecgm.driver.libre3

import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.plugins.nativecgm.driver.LinkBench
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.TestSensor
import app.aaps.plugins.nativecgm.driver.libre2.LibreScanResult
import app.aaps.plugins.nativecgm.driver.libre2.NfcTag
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.math.BigInteger
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Against a made up sensor with made up keys, built from what the driver knows. Only a real sensor shows that this is right. */
class Libre3DriverTest {

    /** The NFC and the Bluetooth side of one sensor. */
    private class Sensor(private val now: () -> Long, val serial: String = "0MADEUP01") : TestSensor(
        "CC:22:00:00:00:01",
        *(Libre3Gatt.SECURITY_NOTIFY_ORDER.map { Libre3Driver.security(it) } + Libre3Gatt.DATA_NOTIFY_ORDER.map { Libre3Driver.data(it) })
            .flatMap { listOf(it to CharacteristicProperty.WRITE, it to CharacteristicProperty.NOTIFY) }.toTypedArray()
    ), NfcTag {

        val signing = Libre3P256.generateKeyPair()
        private val static = Libre3P256.generateKeyPair()
        private val ephemeral = Libre3P256.generateKeyPair()
        private val r1 = ByteArray(16) { (0xA0 + it).toByte() }
        private val nonce5 = ByteArray(7) { (0xB1 + it).toByte() }
        private val nonce6 = ByteArray(7) { (0xC1 + it).toByte() }
        private val iv = ByteArray(8) { (0x30 + it).toByte() }
        var pin = byteArrayOf(1, 2, 3, 4)

        /** 1: new, 4: running, 6: over. */
        var state = 1
        var receiver = 0L
        var startedAtMs = 0L
        var starts = 0
        var loseAnswer = false

        private var auth: ByteArray? = null
        var takesIdentity = true
        var fullLogins = 0
        var shortLogins = 0
        private var session: Libre3DataPlaneSession? = null
        private var key = ByteArray(16)
        private var sequence = 0
        private val command = mutableMapOf<CharacteristicId, ByteArray>()
        private var phoneEphemeral = ByteArray(0)
        private var controls = 0
        var historyStops = false
        val asked = mutableListOf<Int>()

        /** mg/dL, or the whole word of the sensor, for a minute. */
        var word: (Int) -> Int = { 100 + it % 50 }
        val minute: Int get() = ((now() - startedAtMs) / 60_000).toInt() - 1

        // NFC

        override fun transceive(command: ByteArray): ByteArray? = when (command[1]) {
            Libre3Nfc.CMD_PATCH_INFO -> byteArrayOf(0, 0xA5.toByte(), 0) + ByteArray(26).also {
                Libre3Bytes.putU16le(it, 0, 3)
                Libre3Bytes.putU16le(it, 6, 14 * 1440)
                it[13] = 12
                it[14] = state.toByte()
                serial.encodeToByteArray().copyInto(it, 15)
            }

            else                     -> {
                val asks = Libre3Bytes.u32le(command, 7)
                val start = command[1] == Libre3Nfc.CMD_ACTIVATE
                when {
                    start && state != 1       -> byteArrayOf(0, 0xA5.toByte(), 1, 0x10)
                    !start && receiver != asks -> byteArrayOf(0, 0xA5.toByte(), 1, 0xB1.toByte())
                    else                      -> {
                        if (start) {
                            state = 4
                            starts++
                            receiver = asks
                            startedAtMs = now()
                        }
                        val answer = byteArrayOf(0, 0xA5.toByte(), 0) + ByteArray(16).also {
                            byteArrayOf(1, 0, 0, 0, 0x22, 0xCC.toByte()).copyInto(it)
                            pin.copyInto(it, 6)
                            Libre3Bytes.putU32le(it, 10, startedAtMs / 1000)
                        }
                        answer.takeUnless { loseAnswer.also { loseAnswer = false } }
                    }
                }
            }
        }

        // Bluetooth

        override fun connected() {
            session = null
            sequence = 0
            command.clear()
        }

        private fun notify(on: java.util.UUID, message: ByteArray) = (message.indices step 19).forEachIndexed { i, at ->
            send(Libre3Driver.security(on), byteArrayOf(i.toByte()) + message.copyOfRange(at, minOf(at + 19, message.size)))
        }

        private fun say(vararg answer: Int) = send(Libre3Driver.security(Libre3Gatt.SEC_COMMAND_RESPONSE), ByteArray(answer.size) { answer[it].toByte() })

        private fun taken(on: java.util.UUID): ByteArray = command.remove(Libre3Driver.security(on)) ?: ByteArray(0)

        override fun written(characteristic: CharacteristicId, data: ByteArray) {
            when (characteristic) {
                Libre3Driver.security(Libre3Gatt.SEC_COMMAND_RESPONSE) -> command(data.single().toInt())
                Libre3Driver.data(Libre3Gatt.PATCH_CONTROL)            -> control(data)
                else                                                   -> command[characteristic] = (command[characteristic] ?: ByteArray(0)) + data.copyOfRange(2, 20)
            }
        }

        private fun command(what: Int) {
            when (what) {
                Libre3Handshake.CMD_CERTIFICATE_LOAD_DONE -> {
                    val certificate = taken(Libre3Gatt.SEC_CERT_DATA)
                    check(certificate.size == 162)
                    appKey = certificate.copyOfRange(33, 98)
                    if (takesIdentity) say(4) else link?.drop()
                }

                Libre3Handshake.CMD_GET_CERTIFICATE       -> {
                    val body = byteArrayOf(1) + ByteArray(10) + Libre3P256.encode(static.public as ECPublicKey)
                    say(0x0A, 140)
                    notify(Libre3Gatt.SEC_CERT_DATA, body + raw(Signature.getInstance("SHA256withECDSA").run { initSign(signing.private); update(body); sign() }))
                }

                Libre3Handshake.CMD_EPHEMERAL_DONE        -> {
                    phoneEphemeral = taken(Libre3Gatt.SEC_CERT_DATA).copyOf(65)
                    say(0x0F, 65)
                    val ze = Libre3P256.ecdh(ephemeral.private as ECPrivateKey, Libre3P256.publicKey(phoneEphemeral))
                    val zs = Libre3P256.ecdh(static.private as ECPrivateKey, Libre3P256.publicKey(appKey))
                    auth = MessageDigest.getInstance("SHA-256").digest(byteArrayOf(0, 0, 0, 1) + ze + zs).copyOf(16)
                    fullLogins++
                    notify(Libre3Gatt.SEC_CERT_DATA, Libre3P256.encode(ephemeral.public as ECPublicKey))
                }

                Libre3Handshake.CMD_START_AUTHORIZATION   -> {
                    say(8, 23)
                    notify(Libre3Gatt.SEC_CHALLENGE_DATA, r1 + nonce5)
                }

                Libre3Handshake.CMD_CHALLENGE_LOAD_DONE   -> {
                    val plain = runCatching { Libre3AesCcm(auth ?: ByteArray(16)).decrypt(nonce5, taken(Libre3Gatt.SEC_CHALLENGE_DATA).copyOf(40), 4) }.getOrNull()
                    if (plain == null || !plain.copyOfRange(32, 36).contentEquals(pin)) link?.drop()
                    else {
                        shortLogins++
                        key = ByteArray(16) { (shortLogins + it).toByte() }
                        say(8, 67)
                        notify(Libre3Gatt.SEC_CHALLENGE_DATA, Libre3AesCcm(auth!!).encrypt(nonce6, plain.copyOfRange(16, 32) + r1 + key + iv, 4) + nonce6)
                        session = Libre3DataPlaneSession(key, iv)
                        controls = 0
                    }
                }
            }
        }

        private var appKey = ByteArray(0)

        fun forgetsPhone() {
            auth = ByteArray(16) { 9 }
        }

        private fun seal(channel: Libre3Channel, plain: ByteArray) {
            val session = session ?: return
            val number = ++sequence
            val sealed = Libre3AesCcm(key).encrypt(session.nonce(number, channel.descriptorKind), plain, 4)
            val frame = sealed + byteArrayOf(number.toByte(), (number shr 8).toByte())
            // The glucose is longer than one message
            if (channel == Libre3Channel.GLUCOSE_DATA) listOf(frame.copyOf(20), frame.copyOfRange(20, frame.size)).forEach { send(Libre3Driver.data(channel.uuid), it) }
            else send(Libre3Driver.data(channel.uuid), frame)
        }

        private fun control(data: ByteArray) {
            val session = session ?: return
            val number = Libre3Bytes.u16le(data, data.size - 2)
            check(number == ++controls)
            val plain = Libre3AesCcm(key).decrypt(session.nonce(number, 0), data.copyOf(data.size - 2), 4)
            val from = Libre3Bytes.u16le(plain, 3)
            asked += from
            if (historyStops) return
            if (plain[1].toInt() == 1) for (m in from..minute) seal(Libre3Channel.CLINICAL_DATA, words(m, 0, 0, 0, 0, word(m), 0))
            else for (m in from..minute - 17 step 30) seal(Libre3Channel.HISTORIC_DATA, words(m, *IntArray(6) { word(m + it * 5) }))
            seal(Libre3Channel.PATCH_CONTROL, ByteArray(7))
        }

        private fun words(vararg all: Int) = ByteArray(all.size * 2).also { out -> all.forEachIndexed { i, w -> Libre3Bytes.putU16le(out, i * 2, w) } }

        fun live() {
            val m = minute
            if (state != 4 || m < 0) return
            seal(Libre3Channel.GLUCOSE_DATA, ByteArray(29).also {
                Libre3Bytes.putU16le(it, 0, m)
                Libre3Bytes.putU16le(it, 2, word(m))
                Libre3Bytes.putU16le(it, 4, 150)
                it[14] = 0x0C
            })
        }

        fun status(state: Int, error: Int) = seal(Libre3Channel.PATCH_STATUS, words(minute, error, 0, state shl 8, minute, 0))

        private fun raw(der: ByteArray): ByteArray {
            val r = der[3].toInt()
            val s = der[5 + r].toInt()
            return raw32(BigInteger(1, der.copyOfRange(4, 4 + r))) + raw32(BigInteger(1, der.copyOfRange(6 + r, 6 + r + s)))
        }

        private fun raw32(v: BigInteger) = v.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it }
    }

    private class Bench(scope: TestScope) {

        val keys = Libre3Keys(LinkBench.Kept())
        lateinit var sensor: Sensor
        private var signing = listOf<ByteArray>()
        val link = LinkBench(scope) { Libre3Driver(it, keys, signing) }

        init {
            sensor = Sensor({ link.now })
            signing = listOf(Libre3P256.encode(sensor.signing.public as ECPublicKey))
            link.central.add(sensor)
        }

        val scan = Libre3Scan(keys, { link.now })

        suspend fun connect(): LinkedSensor {
            assertTrue(keys.take(IDENTITY))
            link.restart()
            val result = assertIs<LibreScanResult.Libre3Paired>(scan.scan(sensor, null, sensor.serial))
            link.driver.pair(result.sensor)
            return result.sensor
        }

        fun pass(minutes: Int) = link.pass(minutes.minutes, 1.minutes) { sensor.live() }
    }

    @Test
    fun `starts a new sensor only when the user has confirmed it and the identity is there`() = runTest {
        val b = Bench(this)
        assertEquals(LibreScanResult.NotSupported.Kind.LIBRE_3_NO_IDENTITY, assertIs<LibreScanResult.NotSupported>(b.scan.scan(b.sensor, null, b.sensor.serial)).kind)
        assertFalse(b.keys.take("not such a file"))
        assertTrue(b.keys.take(IDENTITY))
        val new = assertIs<LibreScanResult.NotStarted>(b.scan.scan(b.sensor, null, null))
        assertEquals("Libre 3", new.model)
        assertEquals(60, new.warmupMinutes)
        assertEquals(0, b.sensor.starts)

        // The answer to the start is lost: the next scan takes the sensor over instead of starting it again
        b.sensor.loseAnswer = true
        assertEquals(LibreScanResult.Failed.Step.START, assertIs<LibreScanResult.Failed>(b.scan.scan(b.sensor, null, new.serial)).step)
        val paired = assertIs<LibreScanResult.Libre3Paired>(b.scan.scan(b.sensor, null, new.serial))
        assertFalse(paired.justStarted)
        assertEquals(1, b.sensor.starts)
        assertEquals("CC:22:00:00:00:01", paired.sensor.address)
        assertTrue(kotlin.math.abs(paired.sensor.startedAtMs - b.sensor.startedAtMs) < 1000)

        b.sensor.receiver++
        assertEquals(LibreScanResult.NotSupported.Kind.LIBRE_3_OTHER_APP, assertIs<LibreScanResult.NotSupported>(b.scan.scan(b.sensor, null, null)).kind)
        b.sensor.state = 6
        assertIs<LibreScanResult.Over>(b.scan.scan(b.sensor, null, null))
    }

    @Test
    fun `a sensor of Abbott's app moves here with the number of the account`() = runTest {
        val b = Bench(this)
        assertTrue(b.keys.take(IDENTITY))
        b.sensor.state = 4
        b.sensor.startedAtMs = b.link.now
        b.sensor.receiver = ACCOUNT
        assertEquals(LibreScanResult.NotSupported.Kind.LIBRE_3_OTHER_APP, assertIs<LibreScanResult.NotSupported>(b.scan.scan(b.sensor, null, null)).kind)
        b.keys.setAccount(ACCOUNT)
        assertTrue(b.keys.useAccount)
        assertFalse(assertIs<LibreScanResult.Libre3Paired>(b.scan.scan(b.sensor, null, null)).justStarted)
        assertEquals(0, b.sensor.starts)
        // It keeps this number, whatever is chosen or forgotten later
        b.keys.useAccount = false
        b.keys.setAccount(null)
        assertFalse(b.keys.hasAccount)
        assertIs<LibreScanResult.Libre3Paired>(b.scan.scan(b.sensor, null, null))
    }

    @Test
    fun `a sensor started with the number of this phone keeps it when an account is added`() = runTest {
        val store = LinkBench.Kept()
        val b = Bench(this)
        b.connect()
        val number = b.sensor.receiver
        b.keys.setAccount(ACCOUNT)
        assertEquals(ACCOUNT, b.keys.receiver)
        assertIs<LibreScanResult.Libre3Paired>(b.scan.scan(b.sensor, null, null))
        assertEquals(number, b.sensor.receiver)

        // The version before this one kept only its number and the file, and not which sensor has which number
        store.save("{\"receiver\":$number,\"identities\":${kotlinx.serialization.json.JsonPrimitive(IDENTITY)}}")
        val old = Libre3Keys(store)
        assertEquals(number, old.receiver)
        old.setAccount(ACCOUNT)
        assertIs<LibreScanResult.Libre3Paired>(Libre3Scan(old, { b.link.now }).scan(b.sensor, null, null))
        assertEquals(number, Libre3Keys(store).receiversFor(b.sensor.serial).first())
        // Without an account the number is the one of the phone again
        old.setAccount(null)
        assertEquals(number, Libre3Keys(store).receiver)
    }

    @Test
    fun `a new sensor is started with the chosen number, and with no other`() = runTest {
        val b = Bench(this)
        b.keys.setAccount(ACCOUNT)
        b.connect()
        assertEquals(ACCOUNT, b.sensor.receiver)
        assertEquals(1, b.sensor.starts)
        val device = b.keys.device
        assertEquals(device, b.keys.device)
        b.keys.removeIdentities()
        assertTrue(b.keys.identities.isEmpty())
        assertEquals(ACCOUNT, b.keys.receiver)
    }

    @Test
    fun `gives values after the warm-up, and fills a gap once`() = runTest {
        val b = Bench(this)
        b.connect()
        b.pass(58)
        assertEquals(SensorPhase.WARMING_UP, b.link.phase)
        assertTrue(b.link.readings.isEmpty())
        b.pass(32)
        assertEquals(SensorPhase.WORKING, b.link.phase, b.link.log.takeLast(9).joinToString("\n"))
        assertEquals(1.5, b.link.readings.last().ratePerMinute)
        b.link.readings.filter { !it.fromHistory }.forEach { assertEquals(b.sensor.word(((it.timeMs - b.sensor.startedAtMs) / 60_000.0).toInt() - 1).toDouble(), it.mgdl) }
        assertEquals(1, b.sensor.fullLogins)

        val before = b.link.readings.size
        val asked = b.sensor.asked.size
        b.sensor.outOfRange = true
        b.pass(120)
        assertEquals(SensorPhase.SIGNAL_LOST, b.link.phase)
        b.sensor.outOfRange = false
        b.pass(20)
        assertEquals(SensorPhase.WORKING, b.link.phase)
        val times = b.link.readings.drop(before).map { it.timeMs }.sorted()
        assertTrue(times.zipWithNext().all { (x, y) -> y - x <= 7 * 60_000 }, "$times")
        assertEquals(asked + 2, b.sensor.asked.size)
        // The key of the first login still counts
        assertEquals(1, b.sensor.fullLogins)
        b.link.restart()
        b.pass(5)
        assertEquals(SensorPhase.WORKING, b.link.phase)
        assertEquals(1, b.sensor.fullLogins)
        assertEquals(asked + 2, b.sensor.asked.size)
        assertTrue(b.link.errorKinds.none { it == SensorErrorKind.LOGIN_REFUSED || it == SensorErrorKind.DAMAGED }, "${b.link.errorKinds}")
    }

    @Test
    fun `a history that stops does not stop the live values, and is asked for again`() = runTest {
        val b = Bench(this)
        b.connect()
        b.pass(70)
        b.sensor.outOfRange = true
        b.pass(60)
        b.sensor.outOfRange = false
        b.sensor.historyStops = true
        b.pass(10)
        assertEquals(SensorPhase.WORKING, b.link.phase)
        assertTrue(b.link.now - b.link.readings.last { !it.fromHistory }.timeMs < 2 * 60_000)
        b.sensor.historyStops = false
        b.sensor.link?.drop()
        b.pass(5)
        val times = b.link.readings.map { it.timeMs }.sorted()
        assertTrue(times.zipWithNext().all { (x, y) -> y - x <= 7 * 60_000 }, "$times")
    }

    @Test
    fun `a doubtful value is none, and a low one is a low one`() = runTest {
        val b = Bench(this)
        b.connect()
        b.pass(70)
        b.sensor.word = { 0x8000 or 120 }
        val before = b.link.readings.size
        b.pass(5)
        assertEquals(before, b.link.readings.size)
        assertEquals(SensorPhase.NO_VALUE, b.link.phase)
        b.sensor.word = { 0x2000 or 120 }
        b.pass(2)
        assertEquals(before, b.link.readings.size)
        b.sensor.word = { 35 }
        b.pass(1)
        assertEquals(40.0, b.link.readings.last().mgdl)
        assertEquals(SensorPhase.WORKING, b.link.phase)
    }

    @Test
    fun `logs in anew when the sensor has forgotten the key, and asks for a scan when it takes no login`() = runTest {
        val b = Bench(this)
        b.connect()
        b.pass(70)
        b.sensor.forgetsPhone()
        b.sensor.link?.drop()
        b.pass(5)
        assertEquals(2, b.sensor.fullLogins)
        assertEquals(SensorPhase.WORKING, b.link.phase)

        b.sensor.pin = byteArrayOf(9, 9, 9, 9)
        b.sensor.link?.drop()
        b.pass(20)
        assertEquals(SensorPhase.NEEDS_SCAN, b.link.phase)
        b.link.driver.pair(assertIs<LibreScanResult.Libre3Paired>(b.scan.scan(b.sensor, b.link.driver.sensor, null)).sensor)
        b.pass(5)
        assertEquals(SensorPhase.WORKING, b.link.phase, b.link.log.takeLast(9).joinToString("\n"))
    }

    @Test
    fun `a sensor that stops itself has failed, and one at its end is over`() = runTest {
        val b = Bench(this)
        b.connect()
        b.pass(70)
        b.sensor.status(state = 8, error = 6)
        b.link.pass(5.seconds)
        assertEquals(SensorPhase.FAILED, b.link.phase)

        val c = Bench(this)
        c.connect()
        c.link.pass(14.minutes * 24 * 60, 6.hours) { c.sensor.live() }
        c.pass(10)
        c.sensor.status(state = 6, error = 6)
        c.link.pass(5.seconds)
        assertEquals(SensorPhase.ENDED, c.link.phase)
    }

    private companion object {

        const val ACCOUNT = 0x12345678L

        /** Made up: the private key is 0x4444, and the certificate holds its public key and nothing of the maker. */
        val IDENTITY = """{"format":1,"curve":"P-256","identities":[{"label":"made up","privateKeyHex":"${"0".repeat(60)}4444","certificateHex":"${
            "03000102030405060708090a0b0c0d0e0f1000005f92a79201000000000000000004a85b3aad6f3a346d85523141cb434e1caf4c642b2b3cc952cb07a635cb6a1df1bcbdadb66bae8eb25eca92f8b08b67be02cc736150dd7ffcd3f019c875f9ffde" + "0".repeat(128)
        }"}]}"""
    }
}
