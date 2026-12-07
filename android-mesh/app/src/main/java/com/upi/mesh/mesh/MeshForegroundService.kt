package com.upi.mesh.mesh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.upi.mesh.R
import com.upi.mesh.data.AppContainer
import kotlinx.coroutines.*

class MeshForegroundService : Service() {
    companion object {
        const val ACTION_START = "com.upi.mesh.action.START_MESH"
        const val ACTION_STOP = "com.upi.mesh.action.STOP_MESH"
        private const val CHANNEL_ID = "mesh_channel"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            val i = Intent(context, MeshForegroundService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
        }
        fun stop(context: Context) {
            context.startService(Intent(context, MeshForegroundService::class.java).setAction(ACTION_STOP))
        }
    }

    private var manager: NearbyMeshManager? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                manager?.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForeground(NOTIF_ID, notification("Mesh relay active (store-and-forward)"))
                val container = AppContainer.get(this)
                container.settings.meshEnabled = true
                if (manager == null) {
                    manager = NearbyMeshManager(this, container.repository, container.settings).also { it.start() }
                }
                // Trigger upload when service starts (in case internet is available)
                SyncScheduler.enqueueUpload(this)
                scope.launch {
                    manager?.connected?.collect { peers ->
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(NOTIF_ID, notification("Mesh active • peers: ${peers.size} • device: ${container.settings.deviceLabel}"))
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        AppContainer.get(this).settings.meshEnabled = false
        manager?.onCleared()
        manager = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("UPI Mesh Relay")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Mesh Relay", NotificationManager.IMPORTANCE_LOW)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(ch)
        }
    }
}
