package app.aaps.plugins.nativecgm.driver

/** Where the code that was taken from other projects writes its messages: only faults, and to the log of AAPS. */
object DriverLog {

    /** Set by the plugin. */
    var sink: ((String) -> Unit)? = null

    fun w(tag: String, message: String) {
        sink?.invoke("$tag: $message")
    }

    fun e(tag: String, message: String) = w(tag, message)
}
