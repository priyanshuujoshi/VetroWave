package com.music.bitchord.voice.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Subtle Taptic-style micro-tick haptic + warm phase-continuous soft glass tap cues.
 */
object VioAudioFeedback {
    private const val SAMPLE_RATE = 24_000

    fun vibrateWake(context: Context) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(10L)
            }
        }
    }

    suspend fun playListeningChime() = withContext(Dispatchers.IO) {
        // Gentle warm G4 -> C5 soft glass tap (no harsh high beep or phase click)
        playSmoothChime(fStart = 392.0, fEnd = 523.25, durationMs = 95, gain = 2_800.0)
    }

    suspend fun playSuccessChime() = withContext(Dispatchers.IO) {
        playSmoothChime(fStart = 523.25, fEnd = 659.25, durationMs = 85, gain = 2_200.0)
    }

    private fun playSmoothChime(fStart: Double, fEnd: Double, durationMs: Int, gain: Double) {
        val totalSamples = (SAMPLE_RATE * durationMs) / 1000
        val pcm = ShortArray(totalSamples)
        var phase = 0.0
        for (i in 0 until totalSamples) {
            val u = i.toDouble() / totalSamples
            // Smooth cosine interpolation between frequencies with continuous phase accumulation (zero pop/click)
            val glide = 0.5 - 0.5 * kotlin.math.cos(PI * u)
            val freq = fStart + (fEnd - fStart) * glide
            phase += (2.0 * PI * freq) / SAMPLE_RATE
            val env = sin(PI * u) * exp(-u * 2.2)
            val sample = (sin(phase) * 0.90 + sin(phase * 2.0) * 0.10) * env * gain
            pcm[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return

        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((durationMs + 15).toLong())
        } catch (_: Throwable) {
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
