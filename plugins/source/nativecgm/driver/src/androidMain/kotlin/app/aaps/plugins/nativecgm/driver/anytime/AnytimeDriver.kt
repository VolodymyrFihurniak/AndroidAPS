package app.aaps.plugins.nativecgm.driver.anytime

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.Incoming
import app.aaps.core.interfaces.pump.ble.ScanFilter
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.plugins.nativecgm.driver.LinkDriver
import app.aaps.plugins.nativecgm.driver.LinkDriverParts
import app.aaps.plugins.nativecgm.driver.LinkedSensor
import app.aaps.plugins.nativecgm.driver.SensorClock
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorHint
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.Talk
import app.aaps.plugins.nativecgm.driver.TalkEnd
import app.aaps.plugins.nativecgm.driver.anytime.AnytimeConstants.Family
import app.aaps.plugins.nativecgm.driver.anytime.AnytimeFrames.Builders
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.Calendar
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Yuwell Anytime by Bluetooth: the transmitters SN04 to SN98 and the Anytime 5. The protocols are those of Glucy
 * 1.3.4-Alpha (AnytimeBleManager), and so are the models for the glucose.
 *
 * The Anytime 5 works out its value itself. The others send the raw current each three minutes, and the glucose is
 * worked out here, with the sensitivity from the code of the sensor. The state of that is kept in [directory].
 *
 * What differs from Glucy: a sensor that is bound already is not started again, a CT3 gives no value before its whole
 * history was read (its model needs it, and is a third too high without), and records of the history go through the
 * same model as the live ones.
 */
class AnytimeDriver(parts: LinkDriverParts, private val directory: File) : LinkDriver(SensorFamily.ANYTIME, parts) {

    private val random = SecureRandom()
    private val stateFile get() = File(directory, "anytime.bin")

    /** Only the Anytime 5 takes a fingerstick. */
    override val takesCalibration: Boolean get() = sensor?.let { familyOf(it) } == Family.CT5

    override fun filter(sensor: LinkedSensor) = ScanFilter()

    override fun isIt(found: Advertisement, sensor: LinkedSensor): Boolean = found.name?.trim().equals(sensor.serial, ignoreCase = true)

    override fun hint(sensor: LinkedSensor): SensorHint? = SensorHint.UNKNOWN_SENSITIVITY.takeIf { sensor[DEFAULT_K] != null }

    override suspend fun forgotten() {
        stateFile.delete()
    }

    /** One record of the sensor. */
    private class Sample(val id: Int, val live: Boolean, val raw: AnytimeRawRecord? = null, val done: AnytimeComputedRecord? = null)

    private inner class Session(val talk: Talk, val sensor: LinkedSensor) {

        val family = familyOf(sensor)
        val notify = if (family.needsLegacyUuids) OLD_NOTIFY else NOTIFY
        val write = if (family.needsLegacyUuids) OLD_WRITE else WRITE

        /** These say each record as two whole numbers, and put a sum behind each command. */
        val wide = family !in setOf(Family.CT2, Family.CT3)

        /** Several records with one command. */
        var series = wide
        var historyWorks = true
        val algorithm = if (family == Family.CT5) null else sensor[CODE].let { AnytimeQr.parse(it) }.let { AnytimeAlgorithm(family, it?.k, it?.r) }

        /** The next record that is not yet given. */
        var next = 0
            private set

        /** Live records that wait for their turn. */
        val waiting = ArrayDeque<Sample>()

        /** The cipher of an Anytime 5. */
        var key: Int? = null

        /** The cipher was only found by trying, and the next record has to agree with it. */
        var unproven = false
        var lastSeen = -1

        init {
            load()
        }

        private fun load() {
            next = runCatching {
                DataInputStream(stateFile.inputStream().buffered()).use { input ->
                    if (input.readUTF() != sensor.serial) return@use 0
                    val at = input.readInt()
                    val state = input.readBytes()
                    if (algorithm == null || algorithm.load(state)) at else 0
                }
            }.getOrDefault(0)
        }

        fun save(at: Int) {
            directory.mkdirs()
            val fresh = File(directory, "anytime.new")
            DataOutputStream(fresh.outputStream().buffered()).use {
                it.writeUTF(sensor.serial)
                it.writeInt(at)
                algorithm?.let { a -> it.write(a.save()) }
            }
            if (!fresh.renameTo(stateFile)) throw IOException("the state of the algorithm was not kept")
            next = at
        }

        /** Back to what the file has. */
        fun undo() {
            algorithm?.reset()
            load()
        }

        fun anew() {
            stateFile.delete()
            undo()
        }

        suspend fun send(frame: ByteArray) = talk.send(write, frame)
    }

    override suspend fun talk(sensor: LinkedSensor, talk: Talk) {
        val session = Session(talk, sensor)
        if (!talk.has(session.notify) || !talk.has(session.write)) {
            change { it.copy(address = null) }
            throw TalkEnd.NotUnderstood("no Anytime service")
        }
        talk.link.requestMtu(MTU)
        talk.subscribe(session.notify, Subscription.NOTIFY)
        when (session.family) {
            Family.CT2 -> openOld(session)
            Family.CT5 -> openCt5(session)
            else       -> open(session)
        }
        session.send(if (session.family == Family.CT2) Builders.ct2LowPower() else if (session.wide) Builders.lowPowerSummed() else Builders.lowPower())
        clock()?.let { fill(session, ((parts.clock() - it.originMs) / RECORD_MS).toInt()) }
        while (true) {
            while (session.waiting.isNotEmpty()) live(session, session.waiting.removeFirst())
            calibrate(session)
            val message = talk.nextOrNull(SILENCE) ?: throw TalkEnd.Silent()
            samples(session, message).filter { it.live }.forEach { session.waiting += it }
        }
    }

    // ---- What the messages say ---------------------------------------------------------------------------------------

    private suspend fun samples(session: Session, message: Incoming): List<Sample> {
        val data = message.data
        if (data.isEmpty() || message.characteristic != session.notify) return emptyList()
        return when (session.family) {
            Family.CT2 -> AnytimeFrames.parseCt2GlucoseRecord(data)?.takeIf { !it.isEndOfHistory }?.let { listOf(Sample(it.record.glucoseId, !it.isHistorical, it.record)) }.orEmpty()
            Family.CT5 -> when (data[0]) {
                AnytimeConstants.RX_CT5_PUSH_GLUCOSE -> {
                    session.send(Builders.ct5PushAck())
                    decipher(session, data)?.let { listOf(Sample(it.glucoseId, true, done = it)) }.orEmpty()
                }

                AnytimeConstants.RX_CT5_SERIES       -> {
                    val size = data.size - 4
                    val voltages = size % AnytimeConstants.CT5_VOLTAGE_CHUNK_SIZE == 0 && size % AnytimeConstants.CT5_RAW_CHUNK_SIZE != 0
                    val key = session.key ?: return emptyList()
                    AnytimeFrames.parseCt5SeriesRecords(data, key, voltages).ifEmpty { AnytimeFrames.parseCt5SeriesRecords(data, key, !voltages) }.map { Sample(it.glucoseId, false, done = it) }
                }

                else                                 -> emptyList()
            }

            else       -> when (data[0]) {
                AnytimeConstants.RX_PUSH_GLUCOSE -> AnytimeFrames.parseRawRecords(data, session.wide).map { Sample(it.glucoseId, true, it) }
                AnytimeConstants.RX_PULL_GLUCOSE -> AnytimeFrames.parseRawRecords(data, session.wide).map { Sample(it.glucoseId, false, it) }
                AnytimeConstants.RX_SERIES       -> AnytimeFrames.parseWideRawSeriesRecords(data).map { Sample(it.glucoseId, false, it) }
                else                             -> emptyList()
            }
        }
    }

    /** Sends [frame] and waits for an answer that starts with one of [opcodes]. Live records that come meanwhile are put aside. */
    private suspend fun ask(session: Session, frame: ByteArray, vararg opcodes: Byte, within: Duration = ANSWER_TIME): ByteArray? {
        session.send(frame)
        return hear(session, within) { it.data.isNotEmpty() && it.data[0] in opcodes }?.data
    }

    private suspend fun hear(session: Session, within: Duration, isAnswer: (Incoming) -> Boolean): Incoming? {
        val until = parts.clock() + within.inWholeMilliseconds
        while (true) {
            val message = session.talk.nextOrNull((until - parts.clock()).coerceAtLeast(1).milliseconds) ?: return null
            if (message.characteristic == session.notify && isAnswer(message)) return message
            samples(session, message).filter { it.live }.forEach { session.waiting += it }
            if (parts.clock() >= until) return null
        }
    }

    // ---- The start of a link -----------------------------------------------------------------------------------------

    private fun now() = Calendar.getInstance().also { it.timeInMillis = parts.clock() }

    private suspend fun openOld(session: Session) {
        ask(session, Builders.ct2Handshake(session.sensor.serial), AnytimeConstants.RX_CT2_HANDSHAKE_ACK) ?: throw TalkEnd.Refused("name")
        ask(session, Builders.ct2SetDate(now()), AnytimeConstants.RX_CT2_SET_DATE_ACK) ?: throw TalkEnd.Refused("date")
        ask(session, Builders.ct2Init(), AnytimeConstants.RX_CT2_INIT_ACK) ?: throw TalkEnd.Refused("init")
    }

    private suspend fun open(session: Session) {
        val wide = session.wide
        // A sensor that measures already is not started again
        val state = ask(session, if (wide) Builders.resetSummed() else Builders.reset(), AnytimeConstants.RX_RESET)?.let { AnytimeFrames.parseResetResponse(it) }
        log("bound: ${state?.isBound}")
        if (state?.isBound == true || session.waiting.isNotEmpty()) return
        val code = AnytimeQr.parse(session.sensor[CODE])
        val oneVolt = session.family == Family.CT4 && code?.voltageFlag == 1
        if (wide && session.family != Family.CT2_5 && !oneVolt) {
            val version = ask(session, Builders.transmitterFormalSummed(), AnytimeConstants.RX_TRANSMITTER_FORMAL)?.let { AnytimeFrames.parseFormalVersion(it) }.orEmpty()
            log("transmitter $version")
            if (code != null && NEEDS_VOLTAGE.containsMatchIn(version)) {
                ask(session, Builders.modifyVoltage(code.voltageFlag), AnytimeConstants.RX_MODIFY_VOLTAGE) ?: throw TalkEnd.Refused("voltage")
            }
        }
        val check = ask(session, if (wide) Builders.checkSummed() else Builders.check(), AnytimeConstants.RX_CHECK)
            ?: ask(session, Builders.check(), AnytimeConstants.RX_CHECK) ?: throw TalkEnd.Refused("check")
        if (check.size < CHECK_SIZE) throw TalkEnd.Refused("check, ${check.size} bytes")
        // Some do not answer the date, and some not the start. The first value then shows that it runs
        ask(session, if (wide) Builders.setDateSummed(now()) else Builders.setDate(now()), AnytimeConstants.RX_SET_DATE_ACK_A, AnytimeConstants.RX_SET_DATE_ACK_B, within = SHORT)
        val started = ask(session, if (wide) Builders.initSummed() else Builders.init(), AnytimeConstants.RX_INIT, within = SHORT)
        log("started, answer ${started != null}")
    }

    /**
     * An Anytime 5 talks in a cipher that it agrees on with the phone that starts it. When another app has started it, the
     * cipher is found from its live records, and the sensor is left as it is.
     */
    private suspend fun openCt5(session: Session) {
        val sensor = session.sensor
        val known = sensor[CIPHER]?.toIntOrNull()
        val mine = sensor[RANDOM]?.split(' ')?.mapNotNull { it.toIntOrNull() }?.toIntArray()?.takeIf { it.size == 4 }
        if (sensor[BOUND] != null && known != null && mine != null) {
            val same = ask(session, Builders.ct5CheckId(mine), AnytimeConstants.RX_CT5_CHECK_ID)
            if (same != null && same.size >= 6 && AnytimeFrames.verifySum(same) && same[5].toInt() == 1) {
                session.key = known
                ask(session, Builders.ct5GetDate(), AnytimeConstants.RX_SET_DATE_ACK_A, AnytimeConstants.RX_SET_DATE_ACK_B)
                return
            }
            log("the sensor does not know this phone any more")
        }
        val state = ask(session, Builders.ct5BindStateQuery(), AnytimeConstants.RX_RESET)?.let { AnytimeFrames.parseCt5BindState(it) }
        log("bound: ${state?.isBound}")
        if (state?.isBound == true) return
        if (state == null && hear(session, LIVE_WAIT) { it.data.isNotEmpty() && it.data[0] == AnytimeConstants.RX_CT5_PUSH_GLUCOSE } != null) return
        bindCt5(session)
    }

    private suspend fun bindCt5(session: Session) {
        ask(session, Builders.ct5GetDate(), AnytimeConstants.RX_SET_DATE_ACK_A, AnytimeConstants.RX_SET_DATE_ACK_B)?.takeIf { AnytimeFrames.verifySum(it) } ?: throw TalkEnd.Refused("date")
        ask(session, Builders.checkSummed(), AnytimeConstants.RX_CHECK)?.takeIf { it.size == CT5_CHECK_SIZE && AnytimeFrames.verifySum(it) } ?: throw TalkEnd.Refused("check")
        val first = IntArray(4) { random.nextInt(256) }
        val second = IntArray(4) { random.nextInt(256) }
        val answer = ask(session, Builders.ct5SetId(first, second), AnytimeConstants.TX_CT5_SET_ID) ?: throw TalkEnd.Refused("identity")
        val key = AnytimeFrames.ct5SessionKeyFromSetIdResponse(answer, first).takeIf { it in 0..255 } ?: throw TalkEnd.Refused("identity")
        change { it.with(CIPHER to "$key", RANDOM to second.joinToString(" "), BOUND to null) }
        // The sensor knows its own sensitivity. If that can not be read the one from the code is used, and last an average one
        val own = ask(session, Builders.ct5QuerySsn(), AnytimeConstants.RX_CT5_QUERY_SSN)?.let { ownCode(it, key) }
        val code = own ?: AnytimeQr.parse(session.sensor[CODE])?.takeIf { it.hasTransmitterKr }
        val use = code ?: AnytimeQr.ct5Default(0)
        ask(session, Builders.ct5SetParameters(use.k, use.r, key, (1000 + random.nextInt(9000)).toString()), AnytimeConstants.RX_CT5_SET_PARAMETERS)
            ?.takeIf { it.size == CT5_PARAMETERS_SIZE && AnytimeFrames.verifySum(it) } ?: throw TalkEnd.Refused("sensitivity")
        ask(session, Builders.initSummed(), AnytimeConstants.RX_INIT) ?: throw TalkEnd.Refused("init")
        log("started, sensitivity ${if (own != null) "of the sensor" else if (code != null) "of the code" else "average"}")
        session.key = key
        session.anew()
        change { it.with(BOUND to "1", DEFAULT_K to if (code == null) "1" else null, ORIGIN to null, ORIGIN_AT to null) }
    }

    private fun ownCode(answer: ByteArray, key: Int): AnytimeQrCalibration? {
        val whole = AnytimeFrames.parseCt5QuerySsnResponse(answer, key).orEmpty()
        val withoutSum = AnytimeFrames.ct5Encode(answer.copyOfRange(1, answer.size - 1), key).toString(Charsets.US_ASCII).trim { it <= ' ' || it.code > 0x7E }
        return listOf(whole, withoutSum).flatMap { listOf(it, it.filter(Char::isLetterOrDigit)) }.firstNotNullOfOrNull { AnytimeQr.parse(it) }?.takeIf { it.hasTransmitterKr }
    }

    private suspend fun decipher(session: Session, data: ByteArray): AnytimeComputedRecord? {
        val key = session.key
        val record = if (key != null) AnytimeFrames.parseCt5CurrentRecord(data, key) else {
            AnytimeFrames.inferCt5CipherFromCurrentRecord(data, CT5_LAST_RECORD)?.let {
                session.key = it.cipherKey
                session.unproven = true
                it.record
            }
        }
        if (record == null) {
            log("a value could not be read")
            error(SensorErrorKind.DAMAGED, if (key == null) "cipher" else "record")
            if (session.unproven) session.key = null
            return null
        }
        if (!session.unproven) return record
        // Any wrong cipher gives some value. The right one goes on counting
        val goesOn = record.glucoseId - session.lastSeen in 1..2 || clock()?.let { parts.clock() - it.timeOf(record.glucoseId * RECORD_MINUTES) in -RECORD_MS..RECORD_MS } == true
        session.lastSeen = record.glucoseId
        if (goesOn) session.unproven = false else if (key != null) session.key = null
        return record.takeIf { goesOn }
    }

    // ---- Records -----------------------------------------------------------------------------------------------------

    private suspend fun live(session: Session, sample: Sample) {
        heard()
        if (sample.id > LAST_RECORD) return
        if (session.next > 0 && sample.id < session.next - 1 - ROLLED_BACK) {
            // The transmitter counts from the start again: it sits on a new sensor, which has another code
            log("the sensor counts from the start again")
            if (session.algorithm != null) return over(false, "new sensor")
            session.anew()
            change { it.with(ORIGIN to null, ORIGIN_AT to null) }
        }
        val clock = tick(sample.id * RECORD_MINUTES)
        startedAt(clock.originMs)
        if (sample.id < session.next) return
        fill(session, sample.id - 1)
        if (session.next > 0 || sample.id <= FIRST_RECORDS || !session.needsAll) take(session, listOf(sample)) else trouble(SensorProblem.UNSTABLE, "no history")
    }

    /** The CT3 model counts its warm-up from the first record. Started later it gives values that are far too high. */
    private val Session.needsAll: Boolean get() = family in setOf(Family.CT3, Family.CT3_PLUS, Family.CT3_YUWELL, Family.CT3_ULTRASONIC)

    /** Asks for all records up to [newest] that are missing. */
    private suspend fun fill(session: Session, newest: Int) {
        if (!session.historyWorks) return
        if (session.family == Family.CT5 && (session.key == null || session.unproven)) return
        var next = if (session.needsAll) session.next else maxOf(session.next, newest - DAY_RECORDS)
        var silent = 0
        var empty = 0
        val got = mutableListOf<Sample>()
        while (next <= newest) {
            val count = if (session.series) minOf(PAGE, newest - next + 1) else 1
            val frame = when {
                session.family == Family.CT2 -> Builders.ct2PullGlucose(next)
                session.family == Family.CT5 -> Builders.ct5PullGlucoseSeries(next, count)
                session.series               -> Builders.pullGlucoseSeriesSummed(next, count)
                session.wide                 -> Builders.pullGlucoseSummed(next)
                else                         -> Builders.pullGlucose(next)
            }
            session.send(frame)
            val answer = hear(session, ANSWER_TIME) { it.data.isNotEmpty() && it.data[0] in HISTORY }
            if (answer == null && ++silent < 2) continue
            if (answer == null && session.series && session.family != Family.CT5) {
                session.series = false
                silent = 0
                continue
            }
            if (answer == null) {
                log("no history")
                session.historyWorks = false
                break
            }
            silent = 0
            val page = samples(session, answer).filter { it.id in next..newest }.sortedBy { it.id }
            if (page.isEmpty()) {
                if (++empty >= EMPTY_ENDS) break
                next += count
                continue
            }
            empty = 0
            got += page
            next = page.last().id + 1
            if (got.size >= FLUSH) {
                if (!take(session, got)) return
                got.clear()
            }
        }
        take(session, got)
    }

    /** Works out the values of [samples], and gives them. */
    private suspend fun take(session: Session, samples: List<Sample>): Boolean {
        val clock = clock() ?: return false
        val fresh = samples.filter { it.id >= session.next }
        if (fresh.isEmpty()) return true
        if (session.needsAll && session.next == 0 && fresh.first().id > FIRST_RECORDS) {
            // The start of the sensor is not in its history any more
            session.historyWorks = false
            return false
        }
        var problem: String? = null
        val readings = fresh.mapNotNull { sample ->
            val (mgdl, code) = when {
                sample.raw != null  -> requireNotNull(session.algorithm).process(sample.raw).let { it.mgdl to it.errorCode }
                sample.done != null -> (if (sample.done.hasGlucose) sample.done.gluMgdl.toDouble() else 0.0) to sample.done.errorCode
                else                -> return@mapNotNull null
            }
            problem = if (code != 0) "code $code" else if (mgdl <= 0) "no value" else null
            if (problem == null) SensorReading(clock.timeOf(sample.id * RECORD_MINUTES), mgdl, null, fromHistory = !sample.live) else null
        }
        val last = fresh.last()
        if (last.live) {
            (last.raw?.temperatureC ?: last.done?.temperatureC)?.let { temperatureIs(it.toDouble()) }
            log("record ${last.id}: ${problem ?: "${readings.lastOrNull()?.mgdl}"}")
            if (last.id * RECORD_MS > session.sensor.warmupMs) trouble(if (problem == null) null else SensorProblem.UNSTABLE, problem.orEmpty())
        }
        val recent = readings.filter { it.timeMs > parts.clock() - DAY_MS }
        if (give(recent)) session.save(last.id + 1) else {
            // Not stored: they are asked for again
            session.undo()
            return false
        }
        return true
    }

    private suspend fun calibrate(session: Session) {
        if (session.family != Family.CT5 || session.unproven || session.key == null) return
        val mgdl = calibration() ?: return
        val answer = ask(session, Builders.ct5InputBgMg(mgdl.toInt()), AnytimeConstants.RX_INPUT_BG_ACK)
        calibrated(answer != null, "answer ${answer?.size ?: "none"}")
    }

    private fun clock(): SensorClock? {
        val origin = sensor?.get(ORIGIN)?.toLongOrNull() ?: return null
        return SensorClock(origin, sensor?.get(ORIGIN_AT)?.toIntOrNull() ?: return null)
    }

    private suspend fun tick(minute: Int): SensorClock {
        val now = parts.clock()
        val clock = clock()?.heard(minute, now) ?: SensorClock.first(minute, now)
        change { it.with(ORIGIN to "${clock.originMs}", ORIGIN_AT to "${clock.atMinute}") }
        return clock
    }

    companion object {

        private fun id(service: String, characteristic: String) = CharacteristicId(BleUuid.of(service), BleUuid.of(characteristic))
        private const val SERVICE = "00001000-1212-efde-1523-785feabcd123"
        private const val OLD_SERVICE = "0000fff0-0000-1000-8000-00805f9b34fb"
        internal val NOTIFY = id(SERVICE, "00001001-1212-efde-1523-785feabcd123")
        internal val WRITE = id(SERVICE, "00001002-1212-efde-1523-785feabcd123")
        internal val OLD_NOTIFY = id(OLD_SERVICE, "0000fff2-0000-1000-8000-00805f9b34fb")
        internal val OLD_WRITE = id(OLD_SERVICE, "0000fff1-0000-1000-8000-00805f9b34fb")

        private const val CODE = "code"
        private const val DEFAULT_K = "defaultK"
        private const val CIPHER = "cipher"
        private const val RANDOM = "random"
        private const val BOUND = "bound"
        private const val ORIGIN = "origin"
        private const val ORIGIN_AT = "originAt"

        private const val MTU = 247
        private const val CHECK_SIZE = 12
        private const val CT5_CHECK_SIZE = 20
        private const val CT5_PARAMETERS_SIZE = 14
        private const val RECORD_MINUTES = 3
        private const val RECORD_MS = RECORD_MINUTES * MINUTE_MS
        private const val DAY_RECORDS = 480
        private const val CT5_LAST_RECORD = 7695
        private const val LAST_RECORD = 20 * DAY_RECORDS
        private const val FIRST_RECORDS = 20
        private const val ROLLED_BACK = 5
        private const val PAGE = 15
        private const val FLUSH = 480
        private const val EMPTY_ENDS = 3
        private val HISTORY = setOf(AnytimeConstants.RX_PULL_GLUCOSE, AnytimeConstants.RX_SERIES, AnytimeConstants.RX_CT5_SERIES, AnytimeConstants.RX_CT2_PULL_RESPONSE)
        private val NEEDS_VOLTAGE = Regex("V1[34]\\d{2}", RegexOption.IGNORE_CASE)
        private val ANSWER_TIME = 8.seconds
        private val SHORT = 1.seconds
        private val LIVE_WAIT = 4.minutes
        private val SILENCE = 10.minutes

        private fun familyOf(sensor: LinkedSensor) = AnytimeConstants.resolveFamily(sensor.serial).family

        /** The name of a sensor nearby, or null when it is none of these. */
        fun nearby(found: Advertisement): String? = found.name?.trim()?.takeIf { AnytimeConstants.resolveFamily(it).family != Family.UNKNOWN }

        /** The glucose of these can not be worked out without the code of the sensor. */
        fun needsCode(name: String): Boolean = when (AnytimeConstants.resolveFamily(name).family) {
            Family.CT2, Family.CT4, Family.CT5, Family.UNKNOWN -> false
            else                                               -> true
        }

        fun isCode(code: String): Boolean = AnytimeQr.parse(code)?.isFactoryCalibration == true

        /**
         * [name] is what the sensor or its transmitter advertises, and is printed on it: SN and ten digits, or Anytime and
         * more. [code] is the one of the sensor, with its sensitivity.
         */
        fun sensor(name: String, code: String): LinkedSensor? {
            val family = AnytimeConstants.resolveFamily(name)
            if (family.family == Family.UNKNOWN) return null
            val read = AnytimeQr.parse(code)?.takeIf { it.isFactoryCalibration }
            if (read == null && (code.isNotBlank() || needsCode(name))) return null
            val warmupMinutes = when {
                family.prefix == "SN06" || family.prefix == "SN12" -> 180
                family.family == Family.CT5                        -> AnytimeConstants.CT5_WARMUP_MINUTES
                else                                               -> 60
            }
            val average = family.family == Family.CT2 || family.family == Family.CT4 && read == null
            return LinkedSensor(
                serial = name.trim(), model = if (family.family == Family.CT5) "Anytime 5" else "Anytime ${family.prefix}",
                warmupMs = warmupMinutes * MINUTE_MS, lifeMs = family.ratedLifetimeDays * DAY_MS
            ).with(CODE to code.trim().ifEmpty { null }, DEFAULT_K to if (average) "1" else null)
        }
    }
}
