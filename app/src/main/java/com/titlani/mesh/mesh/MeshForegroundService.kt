package com.titlani.mesh.mesh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.titlani.mesh.MainActivity
import com.titlani.mesh.R
import com.titlani.mesh.TitlaniApp
import com.titlani.mesh.model.AppLanguage

/**
 * Servicio en primer plano que mantiene activa la escucha BLE / Wi-Fi Direct
 * y reenvia paquetes cifrados cuando el modo repetidor esta encendido.
 * Compatible desde Android 5.0 (API 21) hasta Android 15+ (API 35).
 */
class MeshForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? TitlaniApp
        val settings = app?.preferencesStore?.loadSettings()
        val isEn = settings?.language == AppLanguage.EN

        val notification = buildNotification(isEn)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }

        app?.startMeshRadios()
        return START_STICKY
    }

    override fun onDestroy() {
        (application as? TitlaniApp)?.stopMeshRadios()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Titlani Mesh",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Offline encrypted mesh communication via Bluetooth and Wi-Fi Direct"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(isEnglish: Boolean): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, launchIntent, piFlags)

        val title = if (isEnglish) "Titlani Mesh Active" else "Red Titlani Activa"
        val text = if (isEnglish) {
            "Listening offline via Bluetooth & Wi-Fi Direct · 100% encrypted"
        } else {
            "Escuchando sin internet por Bluetooth y Wi-Fi Direct · 100% cifrado"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_titlani)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "titlani_mesh_channel"
        private const val NOTIFICATION_ID = 1042

        fun start(context: Context) {
            val intent = Intent(context, MeshForegroundService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
