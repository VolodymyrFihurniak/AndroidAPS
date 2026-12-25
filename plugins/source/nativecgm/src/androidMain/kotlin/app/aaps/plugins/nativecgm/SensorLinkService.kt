package app.aaps.plugins.nativecgm

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import app.aaps.core.interfaces.notifications.NotificationHolder
import app.aaps.core.objects.workflow.MetroService
import dev.zacsweers.metro.Inject

/**
 * autoISF build: keeps the Bluetooth link to the sensor alive while the screen is off.
 *
 * It does nothing itself. Android 14 lets an app keep a link in the background for as long as it has a foreground service of
 * the type `connectedDevice`; the service of the permanent notification has another type. As `DexcomG7SessionService` of
 * AAPS 4.1 it shows the permanent notification, so there is no second one.
 */
class SensorLinkService : MetroService() {

    @Inject lateinit var notificationHolder: NotificationHolder

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, notificationHolder.notificationID, notificationHolder.notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        )
        // The plugin asks for it again when it starts
        return START_NOT_STICKY
    }

    companion object {

        /** Asking again is harmless. When Android refuses, the driver goes on without it. Returns the refusal. */
        fun want(context: Context, wanted: Boolean): Throwable? = runCatching {
            val intent = Intent(context, SensorLinkService::class.java)
            if (wanted) context.startForegroundService(intent) else context.stopService(intent)
        }.exceptionOrNull()
    }
}
