package com.music.bitchord.voice.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.music.bitchord.MainActivity
import com.music.bitchord.R

/**
 * Optional foreground microphone service used for "Keep Listening While Minimized" and
 * Android Auto drives with the phone screen off. Handles Android 14+ background microphone FGS
 * restrictions gracefully via a user-tappable phone notification.
 */
class VioBackgroundService : Service() {
    enum class StartOutcome {
        STARTED,
        BLOCKED_BG_FGS,
        NO_MIC_PERMISSION,
        FAILED,
    }

    companion object {
        private const val CHANNEL_ID = "vetrowave_vio_handsfree"
        private const val CAR_PROMPT_CHANNEL_ID = "vetrowave_vio_car_prompt"
        private const val NOTIF_ID = 4912
        private const val CAR_PROMPT_NOTIF_ID = 4913
        const val EXTRA_ENABLE_VIO_DRIVE = "com.music.bitchord.extra.ENABLE_VIO_DRIVE"

        fun start(context: Context, forCarDrive: Boolean = false): StartOutcome {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return StartOutcome.NO_MIC_PERMISSION
            val intent = Intent(context.applicationContext, VioBackgroundService::class.java).apply {
                putExtra("for_car_drive", forCarDrive)
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
                dismissCarEnableNotification(context)
                StartOutcome.STARTED
            } catch (e: Throwable) {
                val isBgBlocked = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    e is ForegroundServiceStartNotAllowedException) ||
                    e is SecurityException ||
                    e.message?.contains("ForegroundServiceStartNotAllowed", ignoreCase = true) == true
                AssistantSettingsStore.log(
                    "Vio mic FGS start ${if (isBgBlocked) "blocked_by_os" else "failed"}: ${e.javaClass.simpleName}: ${e.message}",
                )
                if (isBgBlocked) StartOutcome.BLOCKED_BG_FGS else StartOutcome.FAILED
            }
        }

        fun showCarEnableNotification(context: Context, reasonHint: String? = null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                AssistantSettingsStore.log("Car enable notification skipped: POST_NOTIFICATIONS not granted")
                return
            }
            val mgr = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                mgr.getNotificationChannel(CAR_PROMPT_CHANNEL_ID) == null
            ) {
                val ch = NotificationChannel(
                    CAR_PROMPT_CHANNEL_ID,
                    "Vio Car Drive Prompt",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Prompts to arm Vio hands-free voice assistant when Android Auto connects"
                    setSound(null, null)
                }
                mgr.createNotificationChannel(ch)
            }
            val wakeName = AssistantSettingsStore.wakeWord.value.displayName
            val launchIntent = Intent(context.applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_ENABLE_VIO_DRIVE, true)
            }
            val pi = PendingIntent.getActivity(
                context.applicationContext,
                CAR_PROMPT_NOTIF_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val body = reasonHint ?: "Allow \"Hey $wakeName\" while driving with Android Auto"
            val notif = NotificationCompat.Builder(context, CAR_PROMPT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_logo)
                .setContentTitle("Tap to enable Vio for this drive")
                .setContentText(body)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setSilent(true)
                .build()
            runCatching { mgr.notify(CAR_PROMPT_NOTIF_ID, notif) }
                .onSuccess { AssistantSettingsStore.log("Posted car drive enable notification ($body)") }
        }

        fun dismissCarEnableNotification(context: Context) {
            runCatching {
                context.getSystemService(NotificationManager::class.java)?.cancel(CAR_PROMPT_NOTIF_ID)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(Intent(context.applicationContext, VioBackgroundService::class.java))
            }
        }
    }

    private var carWakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("WakelockTimeout")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val wakeName = AssistantSettingsStore.wakeWord.value.displayName
        val forCar = intent?.getBooleanExtra("for_car_drive", false) == true
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle(if (forCar) "$wakeName active for Android Auto" else "$wakeName (Beta) listening hands-free")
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
            if (forCar) {
                val pm = getSystemService(PowerManager::class.java)
                if (pm != null && carWakeLock?.isHeld != true) {
                    carWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VetroWave:VioCarDrive").apply {
                        setReferenceCounted(false)
                        acquire(4 * 60 * 60 * 1000L) // capped safety timeout per drive
                    }
                }
            } else {
                releaseCarWakeLock()
            }
        }.onFailure {
            AssistantSettingsStore.log("Vio startForeground failed: ${it.message}")
            if (forCar) showCarEnableNotification(this, "Tap to re-arm hands-free listening on Android 14+")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun releaseCarWakeLock() {
        runCatching {
            if (carWakeLock?.isHeld == true) carWakeLock?.release()
        }
        carWakeLock = null
    }

    override fun onDestroy() {
        releaseCarWakeLock()
        super.onDestroy()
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
