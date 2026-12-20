package com.music.bitchord.voice.assistant

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.music.bitchord.R

/**
 * Lightweight optional foreground microphone service started only when the user opts into
 * "Keep Listening While Minimized" in Settings -> Vio (Beta).
 */
class VioBackgroundService : Service() {
    companion object {
        private const val CHANNEL_ID = "vetrowave_vio_handsfree"
        private const val NOTIF_ID = 4912

        fun start(context: Context) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return
            val intent = Intent(context.applicationContext, VioBackgroundService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
            }.onFailure {
                AssistantSettingsStore.log("Vio background service start skipped: ${it.message}")
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(Intent(context.applicationContext, VioBackgroundService::class.java))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val wakeName = AssistantSettingsStore.wakeWord.value.displayName
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle("$wakeName (Beta) listening hands-free")
            .setContentText("Say \"Hey $wakeName\" anytime • Turn off anytime in Settings -> Vio")
            .setOngoing(true)
            .setSilent(true)
            .build()
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            stopSelf()
            return START_NOT_STICKY
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, notification)
            }
        }.onFailure {
            AssistantSettingsStore.log("Vio startForeground failed: ${it.message}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        AssistantSettingsStore.log("App task closed — stopping minimized hands-free listener")
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Vio Hands-Free Listener (Beta)",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
        }
        mgr.createNotificationChannel(ch)
    }
}
