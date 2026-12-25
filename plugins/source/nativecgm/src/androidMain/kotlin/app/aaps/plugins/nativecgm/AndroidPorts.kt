package app.aaps.plugins.nativecgm

import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.tech.NfcV
import android.os.Bundle
import android.os.PowerManager
import android.util.AtomicFile
import app.aaps.plugins.nativecgm.driver.KeepAwake
import app.aaps.plugins.nativecgm.driver.SensorStore
import app.aaps.plugins.nativecgm.driver.libre2.NfcTag
import java.io.File
import java.io.IOException

/**
 * Keeps a sensor in a file of its own. It holds the keys of the sensor, so it is in the part of the app's storage that
 * no backup takes, and not in the preferences, which the user exports.
 */
internal class FileSensorStore(context: Context, name: String) : SensorStore {

    private val file = AtomicFile(File(File(context.noBackupFilesDir, "nativecgm").also { it.mkdirs() }, "$name.json"))

    override fun load(): String? = try {
        file.readFully().decodeToString()
    } catch (_: IOException) {
        null
    }

    override fun save(value: String?) {
        if (value == null) {
            file.delete()
            return
        }
        val out = file.startWrite()
        try {
            out.write(value.encodeToByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }
}

/** A wake lock with a time limit of its own, so a mistake cannot empty the battery. */
internal class WakeLockKeepAwake(context: Context) : KeepAwake {

    private val lock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager?)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AAPS:NativeCgm")

    override suspend fun <T> during(work: suspend () -> T): T {
        lock?.acquire(LONGEST_MS)
        try {
            return work()
        } finally {
            // The time limit may have released it already.
            runCatching { lock?.release() }
        }
    }

    private companion object {

        const val LONGEST_MS = 60_000L
    }
}

/** Reads the sensor the phone is held to, while a screen asks for it. */
class SensorNfc(private val activity: Activity) {

    enum class State { MISSING, OFF, READY }

    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(activity)

    val state: State
        get() = when {
            adapter == null    -> State.MISSING
            !adapter.isEnabled -> State.OFF
            else               -> State.READY
        }

    /** [onTag] is called on a thread of the system, with the id of the sensor, and may take its time. */
    fun start(onTag: (uid: ByteArray, tag: NfcTag) -> Unit) {
        val options = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, PRESENCE_CHECK_MS) }
        adapter?.enableReaderMode(
            activity,
            { found ->
                NfcV.get(found)?.let { nfc ->
                    try {
                        nfc.connect()
                        onTag(found.id) { nfc.transceive(it) }
                    } catch (_: IOException) {
                        // The phone was moved away before the first command.
                    } finally {
                        runCatching { nfc.close() }
                    }
                }
            },
            NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            options
        )
    }

    fun stop() {
        adapter?.disableReaderMode(activity)
    }

    private companion object {

        /** Long, because Android's own check for the tag would come between the commands of a scan. */
        const val PRESENCE_CHECK_MS = 5_000
    }
}
