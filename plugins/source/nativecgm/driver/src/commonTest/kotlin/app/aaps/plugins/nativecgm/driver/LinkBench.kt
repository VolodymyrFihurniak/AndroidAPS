package app.aaps.plugins.nativecgm.driver

import app.aaps.core.interfaces.pump.ble.Advertisement
import app.aaps.core.interfaces.pump.ble.BleFailure
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.BleUuid
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.core.interfaces.pump.ble.DeviceId
import app.aaps.core.interfaces.pump.ble.EmulatedBleCentral
import app.aaps.core.interfaces.pump.ble.EmulatedPeripheral
import app.aaps.core.interfaces.pump.ble.GattServices
import app.aaps.core.interfaces.pump.ble.PeripheralLink
import app.aaps.core.interfaces.pump.ble.WriteType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The radio side of a made up sensor. It is built from what the driver knows, so only a real sensor shows that this is right. */
abstract class TestSensor(address: String, vararg characteristics: Pair<CharacteristicId, CharacteristicProperty>) : EmulatedPeripheral {

    override val device = DeviceId(address)
    override val services = GattServices(characteristics.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() })

    var outOfRange = false
        set(value) {
            field = value
            if (value) link?.drop()
        }
    var name: String? = null
    var advertised: List<BleUuid> = emptyList()
    var manufacturerData: Map<Int, ByteArray> = emptyMap()
    var link: PeripheralLink? = null
        private set
    var links = 0
        private set

    override fun advertisement(): Advertisement? =
        if (outOfRange || link != null) null else Advertisement(device, name, -60, advertised, manufacturerData, emptyMap())

    override suspend fun onConnect(link: PeripheralLink): Boolean {
        if (outOfRange || this.link != null) return false
        this.link = link
        links++
        connected()
        return true
    }

    override fun onDisconnect(link: PeripheralLink) {
        if (this.link === link) this.link = null
    }

    override suspend fun onWrite(link: PeripheralLink, characteristic: CharacteristicId, data: ByteArray, type: WriteType): BleResult<Unit>? {
        written(characteristic, data)
        return BleResult.Ok(Unit)
    }

    override suspend fun onRead(link: PeripheralLink, characteristic: CharacteristicId): BleResult<ByteArray>? =
        read(characteristic)?.let { BleResult.Ok(it) } ?: BleResult.Failed(BleFailure(BleFailure.Kind.NOT_SUPPORTED))

    protected open fun connected() = Unit
    protected abstract fun written(characteristic: CharacteristicId, data: ByteArray)
    protected open fun read(characteristic: CharacteristicId): ByteArray? = null

    fun send(characteristic: CharacteristicId, data: ByteArray): Boolean = link?.send(characteristic, data) ?: false
}

/** A [LinkDriver] with its surroundings, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class LinkBench<D : LinkDriver>(val scope: TestScope, private val make: (LinkDriverParts) -> D) {

    var clockShift = 0L
    val now: Long get() = NOW + scope.currentTime + clockShift
    val central = EmulatedBleCentral(scope = scope.backgroundScope).also { it.advertisingInterval = 1.seconds }
    val log = mutableListOf<String>()
    val readings = mutableListOf<SensorReading>()
    val starts = mutableListOf<Long>()
    var storingFails = false
    private val store = Kept()
    val errors = SensorErrors(Kept(), { now })
    var driver = newDriver()
    private var running: Job? = null

    val phase: SensorPhase? get() = driver.snapshot.value?.phase
    val errorKinds: Set<SensorErrorKind> get() = errors.all.value.map { it.kind }.toSet()

    class Kept : SensorStore {

        var text: String? = null
        override fun load(): String? = text
        override fun save(value: String?) {
            text = value
        }
    }

    private fun newDriver() = make(
        LinkDriverParts(
            central = central, store = store, clock = { now }, errors = errors, log = { log += it }, onStarted = { starts += it },
            onReadings = {
                if (storingFails) error("no storage")
                readings += it
            }
        )
    )

    fun start() {
        running = scope.backgroundScope.launch { driver.run() }
        scope.runCurrent()
    }

    suspend fun restart() {
        running?.cancelAndJoin()
        driver = newDriver()
        start()
    }

    fun pass(time: Duration) {
        scope.testScheduler.advanceTimeBy(time)
        scope.runCurrent()
    }

    /** Lets the time go on, and calls [each] after every [step]. */
    fun pass(time: Duration, step: Duration, each: () -> Unit) {
        repeat((time / step).toInt()) {
            pass(step)
            each()
        }
        scope.runCurrent()
    }

    companion object {

        const val NOW = 1_790_000_000_000L
        val MINUTE = 1.minutes
    }
}
