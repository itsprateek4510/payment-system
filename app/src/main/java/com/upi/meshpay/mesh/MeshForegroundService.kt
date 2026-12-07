package com.upi.meshpay.mesh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.upi.meshpay.R
import com.upi.meshpay.data.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MeshForegroundService : Service() {
    companion object {
        const val ACTION_START = "com.upi.meshpay.action.START_MESH"
        const val ACTION_STOP = "com.upi.meshpay.action.STOP_MESH"
        private const val CHANNEL_ID = "mesh_relay_channel"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, MeshForegroundService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MeshForegroundService::class.java).setAction(ACTION_STOP))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var peerObserverJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = AppContainer.get(this)
        when (intent?.action) {
            ACTION_STOP -> {
                container.nearbyMeshManager.stop()
                container.settings.meshEnabled = false
                peerObserverJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForeground(NOTIF_ID, notification("Mesh relay active (${container.settings.deviceLabel})"))
                container.settings.meshEnabled = true
                container.nearbyMeshManager.start()
                SyncScheduler.enqueueUpload(this)

                peerObserverJob?.cancel()
                peerObserverJob = scope.launch {
                    container.nearbyMeshManager.connectedPeers.collect { peers ->
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(
                            NOTIF_ID,
                            notification("Mesh active • ${peers.size} peer(s) • ${container.settings.deviceLabel}")
                        )
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        val container = AppContainer.get(this)
        container.settings.meshEnabled = false
        container.nearbyMeshManager.stop()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
