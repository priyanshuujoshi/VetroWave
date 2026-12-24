package com.music.bitchord.voice.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Manages temporary Bluetooth HFP SCO routing strictly for Stage 2 voice command capture
 * in Android Auto / car Bluetooth setups:
 * - Never opens SCO during Stage 1 wake-word monitoring (preserves A2DP stereo music quality).
 * - Opens SCO only after wake word or Android Auto mic button tap.
 * - Closes SCO right after command capture finishes so music quality returns before playback/TTS.
 * - Falls back cleanly to the phone microphone whenever Bluetooth permission or SCO fails.
 */
class CarBluetoothScoManager(context: Context) {
    data class ScoSessionResult(
        val scoActive: Boolean,
        val inputDevice: AudioDeviceInfo?,
        val micLabel: String,
        val fallbackReason: String? = null,
    )

    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var scoOpenedByUs = false

    @Volatile
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL

    @Volatile
    private var openedAtMs: Long = 0L

    private fun hasBluetoothConnectPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun findScoInputDevice(mgr: AudioManager): AudioDeviceInfo? =
        mgr.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }

    @SuppressLint("MissingPermission")
    private fun findScoCommDevice(mgr: AudioManager): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return mgr.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        }
        return findScoInputDevice(mgr)
    }

    @SuppressLint("MissingPermission")
    suspend fun acquireForCommand(
        preference: CarMicSource,
        carConnected: Boolean,
        onPausedForSco: suspend () -> Unit = {},
    ): ScoSessionResult = withContext(Dispatchers.IO) {
        val mgr = audioManager
        if (mgr == null) {
            AssistantSettingsStore.log("MIC_SOURCE_USED source=PHONE_MIC reason=no_audio_manager pref=${preference.id} car=$carConnected")
            return@withContext ScoSessionResult(false, null, "PHONE_MIC", "AudioManager unavailable")
        }
        val wantSco = when (preference) {
            CarMicSource.PHONE_MIC -> false
            CarMicSource.CAR_BLUETOOTH -> true
            CarMicSource.AUTO -> carConnected
        }
        if (!wantSco) {
            AssistantSettingsStore.log("MIC_SOURCE_USED source=PHONE_MIC pref=${preference.id} car=$carConnected")
            return@withContext ScoSessionResult(false, null, "PHONE_MIC", null)
        }
        if (!hasBluetoothConnectPermission()) {
            AssistantSettingsStore.log("SCO_OPEN success=false reason=missing_bluetooth_connect_permission -> fallback=PHONE_MIC")
            AssistantSettingsStore.log("MIC_SOURCE_USED source=PHONE_MIC fallback=missing_bt_permission")
            return@withContext ScoSessionResult(false, null, "PHONE_MIC", "Missing BLUETOOTH_CONNECT permission")
        }

        val commDevice = runCatching { findScoCommDevice(mgr) }.getOrNull()
        val inputDevice = runCatching { findScoInputDevice(mgr) }.getOrNull()
        if (commDevice == null && inputDevice == null) {
            AssistantSettingsStore.log("SCO_OPEN success=false reason=no_bt_sco_device -> fallback=PHONE_MIC")
            AssistantSettingsStore.log("MIC_SOURCE_USED source=PHONE_MIC fallback=no_sco_device")
            return@withContext ScoSessionResult(false, null, "PHONE_MIC", "No Bluetooth SCO device connected")
        }

        // Pause stereo media briefly before requesting HFP SCO so car Bluetooth negotiates cleanly
        runCatching { onPausedForSco() }
        delay(80)

        previousAudioMode = runCatching { mgr.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        openedAtMs = System.currentTimeMillis()
        scoOpenedByUs = true

        val connected: Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && commDevice != null) {
            runCatching {
                mgr.mode = AudioManager.MODE_IN_COMMUNICATION
                val accepted = mgr.setCommunicationDevice(commDevice)
                if (!accepted) return@runCatching false
                var ready = false
                repeat(16) {
                    if (mgr.communicationDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                        ready = true
                        return@repeat
                    }
                    delay(100)
                }
                ready
            }.getOrDefault(false)
        } else {
            @Suppress("DEPRECATION")
            val scoDone = CompletableDeferred<Boolean>()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val state = intent.getIntExtra(
                        AudioManager.EXTRA_SCO_AUDIO_STATE,
                        AudioManager.SCO_AUDIO_STATE_DISCONNECTED,
                    )
                    if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED && !scoDone.isCompleted) {
                        scoDone.complete(true)
                    } else if (state == AudioManager.SCO_AUDIO_STATE_DISCONNECTED && !scoDone.isCompleted) {
                        // Ignore initial DISCONNECTED sticky event on older OEMs until after first wait
                    }
                }
            }
            val filter = IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
            ContextCompat.registerReceiver(appCtx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            try {
                runCatching {
                    mgr.mode = AudioManager.MODE_IN_COMMUNICATION
                    mgr.startBluetoothSco()
                }
                withTimeoutOrNull(1_700L) { scoDone.await() } == true ||
                    @Suppress("DEPRECATION") mgr.isBluetoothScoOn
            } finally {
                runCatching { appCtx.unregisterReceiver(receiver) }
            }
        }

        if (!connected) {
            releaseAfterCommand()
            AssistantSettingsStore.log("SCO_OPEN success=false reason=sco_connect_timeout -> fallback=PHONE_MIC")
            AssistantSettingsStore.log("MIC_SOURCE_USED source=PHONE_MIC fallback=sco_timeout")
            return@withContext ScoSessionResult(false, null, "PHONE_MIC", "SCO handshake timed out")
        }

        val resolvedInput = runCatching { findScoInputDevice(mgr) }.getOrNull() ?: inputDevice
        val devLabel = (commDevice?.productName ?: resolvedInput?.productName ?: "Bluetooth HFP").toString()
        AssistantSettingsStore.log("SCO_OPEN success=true device='$devLabel' pref=${preference.id}")
        AssistantSettingsStore.log("MIC_SOURCE_USED source=CAR_BLUETOOTH_SCO device='$devLabel'")
        ScoSessionResult(
            scoActive = true,
            inputDevice = resolvedInput,
            micLabel = "CAR_BLUETOOTH_SCO",
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun releaseAfterCommand() = withContext(Dispatchers.IO) {
        if (!scoOpenedByUs) return@withContext
        scoOpenedByUs = false
        val mgr = audioManager ?: return@withContext
        val heldMs = if (openedAtMs > 0L) (System.currentTimeMillis() - openedAtMs).coerceAtLeast(0L) else 0L
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mgr.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                mgr.stopBluetoothSco()
            }
            val safeRestoreMode = if (previousAudioMode == AudioManager.MODE_IN_COMMUNICATION) {
                AudioManager.MODE_NORMAL
            } else {
                previousAudioMode
            }
            mgr.mode = safeRestoreMode
        }
        // Give Bluetooth stack a short settle window to switch car head unit back to A2DP stereo before TTS/music
        delay(180)
        AssistantSettingsStore.log("SCO_CLOSE restoredMode=${runCatching { mgr.mode }.getOrDefault(-1)} heldMs=$heldMs")
    }
}
