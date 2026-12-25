package app.aaps.plugins.nativecgm.driver

import app.aaps.core.interfaces.pump.ble.BleFailure
import app.aaps.core.interfaces.pump.ble.BleLink
import app.aaps.core.interfaces.pump.ble.BleResult
import app.aaps.core.interfaces.pump.ble.CharacteristicId
import app.aaps.core.interfaces.pump.ble.CharacteristicProperty
import app.aaps.core.interfaces.pump.ble.Incoming
import app.aaps.core.interfaces.pump.ble.Subscription
import app.aaps.core.interfaces.pump.ble.WriteType
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/** Why a talk with a sensor ended. */
sealed class TalkEnd(message: String) : Exception(message) {

    /** The link is gone, or a step on it failed. */
    class Lost(val failure: BleFailure?) : TalkEnd("lost: $failure")

    /** The sensor sent nothing in the time it should have. */
    class Silent : TalkEnd("silent")

    /** The sensor does not take this phone, or the code from the box is wrong. */
    class Refused(val code: String) : TalkEnd("refused: $code")

    /** It is not the sensor, or it speaks another protocol. */
    class NotUnderstood(val code: String) : TalkEnd("not understood: $code")

    /** All is said until the sensor has news: the link is not needed now. */
    class Done(val nextIn: Duration) : TalkEnd("done")
}

/** One link with a sensor, for its driver: each step works or throws a [TalkEnd]. */
class Talk(val link: BleLink, private val inbox: ReceiveChannel<Incoming>) {

    fun has(characteristic: CharacteristicId): Boolean = characteristic in link.services.characteristics

    suspend fun subscribe(characteristic: CharacteristicId, kind: Subscription = Subscription.AUTO) {
        link.subscribe(characteristic, kind).orThrow()
    }

    /** With an answer of the phone's Bluetooth when the sensor offers it. */
    suspend fun send(characteristic: CharacteristicId, data: ByteArray) {
        val confirmed = CharacteristicProperty.WRITE in link.services.characteristics[characteristic].orEmpty()
        send(characteristic, data, if (confirmed) WriteType.WITH_RESPONSE else WriteType.WITHOUT_RESPONSE)
    }

    suspend fun send(characteristic: CharacteristicId, data: ByteArray, type: WriteType) {
        link.write(characteristic, data, type).orThrow()
    }

    suspend fun read(characteristic: CharacteristicId): ByteArray = link.read(characteristic).orThrow()

    /** What the sensor sends next, or null when nothing comes [within] this time. */
    suspend fun nextOrNull(within: Duration): Incoming? {
        var closed = false
        val next = withTimeoutOrNull(within) { inbox.receiveCatching().getOrNull().also { closed = it == null } }
        if (closed) throw TalkEnd.Lost(null)
        return next
    }

    suspend fun next(within: Duration): Incoming = nextOrNull(within) ?: throw TalkEnd.Silent()

    private fun <T> BleResult<T>.orThrow(): T = when (this) {
        is BleResult.Ok     -> value
        is BleResult.Failed -> throw TalkEnd.Lost(failure)
    }
}
