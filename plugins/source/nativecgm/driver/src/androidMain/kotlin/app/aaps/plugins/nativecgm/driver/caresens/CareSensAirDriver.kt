package app.aaps.plugins.nativecgm.driver.caresens

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.BondState
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.WriteType
import app.aaps.plugins.nativecgm.driver.LinkDriver
import app.aaps.plugins.nativecgm.driver.LinkDriverParts
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.Talk
import app.aaps.plugins.nativecgm.driver.TalkEnd
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.TreeMap
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * CareSens Air by Bluetooth, with the square code from its box.
 *
 * Every five minutes the phone connects, takes the raw measurements that are new, and works out the glucose from all of
 * them since the start. So they are kept in a file, and a gap is filled when the sensor is near again. The protocol, the
 * file and the calculation are those of Glucy 1.3.4-Alpha, which compared its calculation with the maker's library.
 *
 * @param directory where the measurements of the sensor are kept, for this driver only
 */
class CareSensAirDriver(parts: LinkDriverParts, private val directory: File) : LinkDriver(SensorFamily.CARESENS_AIR, parts) {

    private var session: CareSensAirSession? = null

    /** Since when the record after the cursor is missing, and how often the sensor was asked for it. */
    private var gapAt = -1
    private var gapAsked = 0

    /** So many records before the last one the sensor is asked from when it has had nothing new for too long. */
    private var askEarlier = 0

    override fun filter(sensor: LinkedSensor) = ScanFilter(services = listOf(SERVICE))

    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean = found.name?.startsWith(NAME + sensor.serial.takeLast(4)) == true

    override val signalLostMs: Long get() = 20 * MINUTE_MS

    override suspend fun forgotten() {
        session = null
        directory.deleteRecursively()
    }

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        if (listOf(SERIAL, SOFTWARE, DATA, CONTROL).any { !talk.has(it) }) throw TalkEnd.NotUnderstood("no CareSens service")
        talk.link.requestMtu(MTU)
        val serial = talk.read(SERIAL).text()
        if (serial != sensor.serial) {
            // Another sensor with the same last digits, or one that has this address now
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("another serial number")
        }
        val software = CareSensAirVersion.parse(talk.read(SOFTWARE).text())
        val journal = CareSensAirJournal(directory, ENGINE, serial)
        val current = session ?: open(journal)
        if (software >= CareSensAirVersion.V1_5) register(sensor, talk, unused = current == null)
        bond(sensor, talk)
        talk.subscribe(DATA)
        talk.subscribe(CONTROL)
        delay(BEFORE_LOGIN)
        val info = logIn(talk, software, serial)
        heard()
        val ready = current ?: begin(talk, software, journal)
        session = ready
        startedAt(ready.config.startSeconds * 1000)
        if (abs(now() - info.deviceTimeSeconds) >= info.adcInterval / 5000) {
            talk.command(CONTROL, CareSensAirProtocol.syncTime(now()))
            talk.answer(CONTROL) { it.hasHeader(0xC3, 2) }
        }
        records(talk, ready)
    }

    private fun now(): Long = parts.clock() / 1000

    /** What was kept before a restart of the app, or null for a new sensor. */
    private fun open(journal: CareSensAirJournal): CareSensAirSession? = try {
        directory.mkdirs()
        journal.loadConfig()?.let { config ->
            CareSensAirSession(journal, config, openCareSensAirEngine(config)).also {
                val known = it.recover().size
                log("$known values from ${it.cursor} kept records")
            }
        }
    } catch (e: CareSensAirJournal.CorruptJournal) {
        // The sensor keeps its measurements for some time, so it can be asked for them again
        log("the kept records are damaged: ${e.message}")
        error(SensorErrorKind.DAMAGED, "kept records")
        journal.quarantine()
        directory.mkdirs()
        null
    }

    /** The sensor of the newer firmware takes one app only: the first one, until the sensor is over. */
    private suspend fun register(sensor: LinkedSensor, talk: Talk, unused: Boolean) {
        if (!talk.has(REGISTRATION)) throw TalkEnd.NotUnderstood("no registration")
        talk.subscribe(REGISTRATION)
        delay(SHORT)
        val first = unused && sensor[REGISTERED] == null
        talk.command(REGISTRATION, CareSensAirProtocol.registerApp(first))
        val reply = CareSensAirProtocol.parseRegistration(talk.answer(REGISTRATION) { it.hasHeader(0xC0, 3) })
        if (reply?.accepted != true) {
            // It is in use already: the next try says so
            if (first && reply != null && reply.statusCode in 1..127) change { it.with(REGISTERED to "0") }
            throw TalkEnd.Refused("registration ${reply?.statusCode}")
        }
        change { it.with(REGISTERED to "1") }
    }

    /** With the PIN from the box, so the user is not asked for it. */
    private suspend fun bond(sensor: LinkedSensor, talk: Talk) {
        val bonding = parts.central.bonding ?: return
        val device = talk.link.device
        if (bonding.bondState(device).first() == BondState.BONDED) return
        val result = bonding.createBond(device, BOND_TIME, sensor[PIN])
        if (result is BleResult.Failed) throw TalkEnd.Refused("bond, ${result.failure.kind.name}")
    }

    private suspend fun logIn(talk: Talk, software: CareSensAirVersion, serial: String): CareSensAirProtocol.ApplicationInfo {
        talk.command(CONTROL, CareSensAirProtocol.authentication(software, serial) ?: throw TalkEnd.Refused("serial"))
        val info = CareSensAirProtocol.parseApplicationInfo(talk.answer(CONTROL) { it.hasHeader(0xC0, 1) }, software) ?: throw TalkEnd.NotUnderstood("login")
        if (info.keyCheckResult == 0) {
            parts.central.bonding?.removeBond(talk.link.device)
            throw TalkEnd.Refused("key")
        }
        return info
    }

    /** A sensor this phone knows nothing about: its factory data are read, and all its records follow. */
    private suspend fun begin(talk: Talk, software: CareSensAirVersion, journal: CareSensAirJournal): CareSensAirSession {
        talk.command(CONTROL, CareSensAirProtocol.requestStartInfo())
        val start = CareSensAirProtocol.parseStartInfo(talk.answer(CONTROL) { it.hasHeader(0xC0, 2) }, software) ?: throw TalkEnd.NotUnderstood("start")
        val startSeconds = now() - start.elapsedSeconds
        talk.command(CONTROL, CareSensAirProtocol.requestFactoryInfo())
        val assembler = CareSensAirInfoAssembler()
        while (true) {
            when (val result = assembler.accept(talk.answer(CONTROL) { it.size >= 2 && it[0] == 0xC2.toByte() })) {
                CareSensAirInfoAssembler.Result.Pending     -> Unit
                is CareSensAirInfoAssembler.Result.Rejected -> throw TalkEnd.NotUnderstood("factory data ${result.failure}")
                is CareSensAirInfoAssembler.Result.Verified -> {
                    val wire = result.payloadWithChecksum()
                    val sizes = result.wireChunkSizes()
                    val block = careSensAirFactoryBlock(startSeconds, start.eapp, start.vref, wire, sizes) ?: throw TalkEnd.NotUnderstood("factory data")
                    val config = CareSensAirJournal.Config(block, wire, sizes, startSeconds = startSeconds)
                    val engine = openCareSensAirEngine(config)
                    journal.saveConfig(config)
                    return CareSensAirSession(journal, config, engine)
                }
            }
        }
    }

    private class Record(val frame: ByteArray, val atSeconds: Long, val count: Int, val index: Int)

    private suspend fun records(talk: Talk, session: CareSensAirSession) {
        talk.command(DATA, CareSensAirProtocol.requestRecords((session.cursor - askEarlier).coerceAtLeast(0).toLong()))
        val waiting = TreeMap<Int, Record>()
        val seen = mutableSetOf<Int>()
        val values = mutableListOf<CareSensAirSession.Computed>()
        var count = 0
        var index = 0
        var counted = false
        var over = false
        while (true) {
            // The number the sensor says first is only a hint, so the end is when nothing more comes
            val wait = if (seen.isEmpty() && !counted) FIRST_RECORD else if (count > seen.size) 3.seconds else 1.seconds
            val next = talk.nextOrNull(wait) ?: break
            val frame = next.data
            if (next.characteristic == CONTROL) {
                if (frame.hasHeader(0xCC, 2)) over = true
                if (frame.hasHeader(0xCD, 2)) throw TalkEnd.NotUnderstood("sensor reset")
                continue
            }
            CareSensAirProtocol.parseRecordCount(frame)?.let {
                count = it
                index = 0
                if (!counted) talk.command(DATA, CareSensAirProtocol.requestRecordCount())
                counted = true
            }
            val record = CareSensAirProtocol.parseRecord(frame) ?: continue
            index++
            val number = record.sequence.takeIf { it in 1..CareSensAirFactoryConfig.MAX_SEQUENCE }?.toInt() ?: continue
            if (seen.add(number) && number > session.cursor) waiting[number] = Record(frame, now(), count, index)
            while (true) values += session.take(waiting.remove(session.cursor + 1) ?: break) ?: continue
        }
        while (waiting.isNotEmpty()) {
            // A record is missing. Asked for once more, then the sensor does not have it any more.
            if (gapAt != session.cursor) gapAsked = 0
            gapAt = session.cursor
            if (++gapAsked < ASK_FOR_A_GAP) {
                giveValues(values)
                throw TalkEnd.Done(pause)
            }
            log("records ${session.cursor + 1} to ${waiting.firstKey() - 1} are lost")
            val first = checkNotNull(waiting.pollFirstEntry()).value
            session.take(first, afterGap = true)?.let { values += it }
            while (true) values += session.take(waiting.remove(session.cursor + 1) ?: break) ?: continue
        }
        giveValues(values)
        val fault = session.lastFault
        when {
            seen.isEmpty()                                                   -> Unit
            now() < session.config.startSeconds + WARM_UP_MS / 1000          -> trouble(null)
            fault != null                                                    -> trouble(SensorProblem.UNSTABLE, fault)
            else                                                             -> trouble(null)
        }
        if (over && parts.clock() >= (sensor?.endsAtMs ?: Long.MAX_VALUE)) over(failed = false)
        val last = session.lastMeasurementSeconds
        val late = last != null && now() - last > OVERDUE_SECONDS
        askEarlier = if (seen.isEmpty() && late) minOf(askEarlier + 1, ASK_EARLIER_MOST) else 0
        val nextRecord = last?.let { it + RECORD_EVERY_SECONDS - now() } ?: 0
        throw TalkEnd.Done(if (nextRecord > 0) nextRecord.seconds else RETRY)
    }

    private fun CareSensAirSession.take(record: Record, afterGap: Boolean = false): CareSensAirSession.Computed? = try {
        (receive(record.frame, record.atSeconds, record.count, record.index, afterGap) as? CareSensAirSession.Arrival.Accepted)?.computed
    } catch (e: Exception) {
        // What is in the memory may not fit the file any more: the next link starts from the file
        session = null
        throw e
    }

    private suspend fun giveValues(values: List<CareSensAirSession.Computed>) {
        val newest = values.lastOrNull()
        give(values.map {
            val rate = it.output.rate.takeIf { r -> r.isFinite() && abs(r) < NO_RATE }
            SensorReading(it.output.timestampSeconds * 1000, it.output.glucoseMgdl, rate, fromHistory = it !== newest || now() - it.output.timestampSeconds > OLD_SECONDS)
        })
    }

    // The maker's app writes everything without an answer
    private suspend fun Talk.command(to: CharacteristicId, data: ByteArray) = send(to, data, WriteType.WITHOUT_RESPONSE)

    private suspend fun Talk.answer(from: CharacteristicId, fits: (ByteArray) -> Boolean): ByteArray {
        while (true) {
            val next = next(ANSWER_TIME)
            if (next.characteristic == CONTROL && next.data.hasHeader(0xCD, 2)) throw TalkEnd.NotUnderstood("sensor reset")
            if (next.characteristic == from && fits(next.data)) return next.data
        }
    }

    private fun ByteArray.text(): String = String(this, Charsets.US_ASCII).trimEnd('\u0000')

    companion object {

        val SERVICE = id("c4de9a20")
        internal val SERIAL = CharacteristicId(SERVICE, id("c4de8544"))
        internal val SOFTWARE = CharacteristicId(SERVICE, id("c4de89ae"))
        internal val DATA = CharacteristicId(SERVICE, id("c4de9b74"))
        internal val CONTROL = CharacteristicId(SERVICE, id("c4de9ee4"))
        internal val REGISTRATION = CharacteristicId(SERVICE, id("c4dec61c"))
        internal const val NAME = "CSAir "
        private const val ENGINE = "kotlin-calibration-v1"
        private const val PIN = "pin"
        private const val REGISTERED = "registered"

        private const val MTU = 512
        private const val WARM_UP_MS = 30 * MINUTE_MS
        private const val ASK_FOR_A_GAP = 2
        private const val ASK_EARLIER_MOST = 2
        private const val RECORD_EVERY_SECONDS = 299L
        private const val OVERDUE_SECONDS = 310L
        private const val OLD_SECONDS = 330L
        private const val NO_RATE = 99.0
        private val SHORT = 100.milliseconds
        private val BEFORE_LOGIN = 500.milliseconds
        private val BOND_TIME = 45.seconds
        private val ANSWER_TIME = 15.seconds
        private val FIRST_RECORD = 15.seconds
        private val RETRY: Duration = 60.seconds

        private fun id(first: String) = BleUuid.of("$first-5a9d-11e9-8647-d663bd873d93")

        /** [code] is the square code on the box, as the camera reads it. Null when it is another one. */
        fun sensor(code: String): LinkedSensor? {
            val qr = CareSensAirQr.parse(withSeparators(code)) ?: return null
            return LinkedSensor(serial = qr.serial, model = "CareSens Air", warmupMs = WARM_UP_MS, lifeMs = 15 * DAY_MS)
                .with(PIN to String(qr.pairingPin(), Charsets.US_ASCII))
        }

        /** Some readers leave out the mark before the first field, or put the name of the code there. */
        private fun withSeparators(code: String): String {
            val bare = code.removePrefix("]d2").removePrefix("]C1").trimStart(SEPARATOR)
            return SEPARATOR + bare
        }

        private const val SEPARATOR = '\u001d'
    }
}
