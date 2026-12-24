package com.music.bitchord.voice.assistant

import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Lock-free 16 kHz mono circular speaker-reference buffer tapped directly from
 * [PrecisionAudioSink] (Zero heap allocations on ExoPlayer's audio thread).
 * Provides:
 * 1) Accurate ground truth on whether music PCM is actually reaching the speaker ([isRenderingAudio]),
 *    eliminating `music=true/false` state flicker caused by buffering or UI Compose delays.
 * 2) Far-end reference audio frames for software WebRTC AEC3 ([VioAec3Engine]).
 */
object VioPlaybackRefBuffer {
    const val REF_SAMPLE_RATE = 16_000
    private const val CAPACITY = 32_768 // Power of 2 (~2.04s @ 16 kHz)
    private const val MASK = CAPACITY - 1

    private val ring = ShortArray(CAPACITY)
    private val writeSeq = AtomicLong(0L)
    private val readSeq = AtomicLong(0L)
    private val lastRenderAtMs = AtomicLong(0L)
    @Volatile
    private var playerActivelyPlaying: Boolean = false
    private var resamplePhase = 0.0

    fun setPlayerActive(active: Boolean) {
        playerActivelyPlaying = active
        if (active) {
            lastRenderAtMs.set(System.currentTimeMillis())
        } else {
            lastRenderAtMs.set(0L)
        }
    }

    fun isRenderingAudio(windowMs: Long = 1_500L): Boolean {
        if (playerActivelyPlaying) return true
        val last = lastRenderAtMs.get()
        return last > 0L && (System.currentTimeMillis() - last) <= windowMs
    }

    /**
     * Called on ExoPlayer's audio thread immediately after DSP processing for the audible sink.
     * Downmixes interleaved Float32 samples to 16 kHz mono PCM16 with zero allocations.
     */
    fun onAudioBlock(
        samples: FloatArray,
        channelCount: Int,
        frameCount: Int,
        sampleRate: Int,
    ) {
        if (channelCount <= 0 || frameCount <= 0 || sampleRate <= 0) return
        val step = sampleRate.toDouble() / REF_SAMPLE_RATE.toDouble()
        var pos = resamplePhase
        var seq = writeSeq.get()
        var wroteAny = false
        while (pos < frameCount) {
            val frameIdx = pos.toInt()
            val base = frameIdx * channelCount
            if (base + channelCount > samples.size) break
            var acc = 0f
            for (ch in 0 until channelCount) {
                acc += samples[base + ch]
            }
            val mono = acc / channelCount.toFloat()
            val s16 = (mono * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            ring[(seq and MASK.toLong()).toInt()] = s16
            seq++
            pos += step
            wroteAny = true
        }
        resamplePhase = pos - frameCount.toDouble()
        if (resamplePhase < 0.0) resamplePhase = 0.0
        if (wroteAny) {
            writeSeq.lazySet(seq)
            lastRenderAtMs.lazySet(System.currentTimeMillis())
        }
    }

    fun resetPlaybackMarker() {
        lastRenderAtMs.set(0L)
    }

    /**
     * Aligns read pointer close to live render output and drains [count] far-end samples
     * (160 samples = 10ms). Returns true when speaker audio is actively available.
     */
    fun readNextFarFrame(dst: ShortArray, dstOffset: Int, count: Int): Boolean {
        if (!isRenderingAudio()) return false
        val w = writeSeq.get()
        if (w < count.toLong()) return false
        var r = readSeq.get()
        // Keep read cursor ~150-600ms behind latest render write to match AudioTrack speaker output latency
        val backlog = w - r
        if (backlog > 9_600L || backlog < count.toLong()) {
            r = (w - 2_400L).coerceAtLeast(0L)
        }
        if (w - r < count.toLong()) return false
        for (i in 0 until count) {
            dst[dstOffset + i] = ring[((r + i) and MASK.toLong()).toInt()]
        }
        readSeq.lazySet(r + count)
        return true
    }
}

/**
 * Software WebRTC AEC3 JNI wrapper (BSD-3-Clause, `libvio_aec3_jni.so`) that subtracts speaker music
 * using [VioPlaybackRefBuffer] even when hardware `VOICE_COMMUNICATION` AEC ignores `STREAM_MUSIC`.
 */
object VioAec3Engine {
    private val nativeReady: Boolean by lazy {
        runCatching {
            System.loadLibrary("vio_aec3_jni")
            true
        }.getOrElse {
            AssistantSettingsStore.log("libvio_aec3_jni unavailable: ${it.message}")
            false
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeProcess10ms(
        handle: Long,
        nearPcm: ShortArray,
        nearOffset: Int,
        farPcm: ShortArray?,
        farOffset: Int,
        outPcm: ShortArray,
        outOffset: Int,
        farValid: Boolean,
    ): Float
    private external fun nativeDestroy(handle: Long)

    class Session internal constructor(private var handle: Long) : AutoCloseable {
        private val farScratch = ShortArray(160)
        private val tmpOut = ShortArray(160)

        /**
         * Processes a 512-sample (or multiple of 160) capture buffer in 10ms chunks through AEC3
         * when far-end music reference is present. Returns average ERLE dB (positive = echo reduced).
         */
        fun processInPlaceIfMusic(nearPcm: ShortArray, count: Int): Float {
            if (handle == 0L || count < 160) return 0f
            val farActive = VioPlaybackRefBuffer.isRenderingAudio()
            if (!farActive) return 0f
            var offset = 0
            var erleSum = 0f
            var chunks = 0
            while (offset + 160 <= count) {
                val gotFar = VioPlaybackRefBuffer.readNextFarFrame(farScratch, 0, 160)
                val erle = nativeProcess10ms(
                    handle = handle,
                    nearPcm = nearPcm,
                    nearOffset = offset,
                    farPcm = farScratch,
                    farOffset = 0,
                    outPcm = tmpOut,
                    outOffset = 0,
                    farValid = gotFar,
                )
                System.arraycopy(tmpOut, 0, nearPcm, offset, 160)
                if (gotFar) {
                    erleSum += erle
                    chunks++
                }
                offset += 160
            }
            return if (chunks > 0) erleSum / chunks.toFloat() else 0f
        }

        override fun close() {
            if (handle != 0L) {
                runCatching { nativeDestroy(handle) }
                handle = 0L
            }
        }
    }

    fun openSession(): Session? {
        if (!nativeReady) return null
        val h = runCatching { nativeCreate() }.getOrDefault(0L)
        return if (h != 0L) Session(h) else null
    }
}
