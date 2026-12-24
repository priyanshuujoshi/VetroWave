package com.music.bitchord.voice.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Enforces foreground-only mic usage and manages transient audio ducking (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`)
 * plus direct player volume ducking while listening or speaking.
 */
class ForegroundAudioGuard(
    context: Context,
    private val duckPlayerVolume: (Float) -> Unit,
    private val onBackgrounded: () -> Unit,
) {
    private val appCtx = context.applicationContext
    private val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var ducked = false

    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    fun onForegroundChanged(inForeground: Boolean) {
        if (_isForeground.value == inForeground) return
        _isForeground.value = inForeground
        AssistantSettingsStore.log("Foreground state changed: $inForeground")
        if (!inForeground) {
            releaseDuck()
            onBackgrounded()
        }
    }

    fun acquireDuck(targetVolume: Float = 0.06f) {
        duckPlayerVolume(targetVolume)
        if (ducked) return
        ducked = true
        val mgr = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(false)
                    .build()
                focusRequest = req
                mgr.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                mgr.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    fun releaseDuck() {
        if (!ducked) return
        ducked = false
        duckPlayerVolume(1.0f)
        val mgr = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { mgr.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                mgr.abandonAudioFocus(null)
            }
        }
    }
}
