package me.priyanshu.vetrowave.desktop.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin stereo PCM DSP pipeline (`48 kHz`, 16-bit signed interleaved):
 * 10-band peaking equalizer (`31 Hz .. 16 kHz`), loudness normalization (`loudnessDb`),
 * master logarithmic volume, and soft limiter to prevent digital clipping.
 */
class DesktopPcmDsp(private val sampleRate: Double = 48_000.0) {

    companion object {
        val BAND_CENTERS_HZ = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
        val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

        val EQ_PRESETS: LinkedHashMap<String, List<Float>> = linkedMapOf(
            "Flat" to List(10) { 0f },
            "Bass Boost" to listOf(5.5f, 4.5f, 3.0f, 1.5f, 0f, 0f, 0f, 0f, 0.5f, 1f),
            "Vocal" to listOf(-2f, -1.5f, 0f, 1.5f, 3.5f, 4f, 3.5f, 2f, 0.5f, 0f),
            "Pop" to listOf(1.5f, 2.5f, 1.5f, 0f, -1f, 0f, 1.5f, 2.5f, 3f, 2f),
            "Rock" to listOf(4f, 3f, 1.5f, -0.5f, -1.5f, 0.5f, 2.5f, 3.5f, 4f, 3.5f),
            "Electronic" to listOf(5f, 4f, 2f, 0f, -1f, 0f, 1.5f, 3f, 4.5f, 4f),
            "Late Night" to listOf(3f, 2f, 1f, 0.5f, 0.5f, 0.5f, 0f, -1f, -1.5f, -2f),
        )
    }

    private class Biquad {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0
        var a1 = 0.0; var a2 = 0.0
        var x1L = 0.0; var x2L = 0.0; var y1L = 0.0; var y2L = 0.0
        var x1R = 0.0; var x2R = 0.0; var y1R = 0.0; var y2R = 0.0

        fun configurePeaking(freq: Double, q: Double, gainDb: Double, sampleRate: Double) {
            if (kotlin.math.abs(gainDb) < 0.05) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freq / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cosW) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha / a) / a0
        }

        fun reset() {
            x1L = 0.0; x2L = 0.0; y1L = 0.0; y2L = 0.0
            x1R = 0.0; x2R = 0.0; y1R = 0.0; y2R = 0.0
        }

        fun processLeft(x: Double): Double {
            val y = b0 * x + b1 * x1L + b2 * x2L - a1 * y1L - a2 * y2L
            x2L = x1L; x1L = x; y2L = y1L; y1L = y
            return y
        }

        fun processRight(x: Double): Double {
            val y = b0 * x + b1 * x1R + b2 * x2R - a1 * y1R - a2 * y2R
            x2R = x1R; x1R = x; y2R = y1R; y1R = y
            return y
        }
    }

    private val filters = Array(BAND_CENTERS_HZ.size) { Biquad() }

    @Volatile
    private var eqActive = false

    @Volatile
    private var currentBands = List(BAND_CENTERS_HZ.size) { 0f }

    @Synchronized
    fun updateEq(enabled: Boolean, bandsDb: List<Float>) {
        eqActive = enabled && bandsDb.any { kotlin.math.abs(it) >= 0.05f }
        currentBands = bandsDb
        BAND_CENTERS_HZ.forEachIndexed { idx, freq ->
            val gain = if (enabled) bandsDb.getOrElse(idx) { 0f }.toDouble() else 0.0
            filters[idx].configurePeaking(freq, q = 1.25, gainDb = gain, sampleRate = sampleRate)
        }
    }

    @Synchronized
    fun resetStates() {
        filters.forEach { it.reset() }
    }

    /**
     * Applies EQ, loudness normalization, [masterVolume] (`0..1`), and crossfade [fadeEnvelope] (`0..1`)
     * directly in-place on little-endian 16-bit stereo [pcmBytes].
     */
    @Synchronized
    fun processStereo16Le(
        pcmBytes: ByteArray,
        byteCount: Int,
        masterVolume: Float,
        fadeEnvelope: Float,
        normalizeLoudness: Boolean,
        trackLoudnessDb: Double?,
    ) {
        val normLinear = if (normalizeLoudness && trackLoudnessDb != null) {
            // Target ~ -14 LUFS relative to YouTube's reported loudnessDb (negative means loud track).
            val adjustDb = (-trackLoudnessDb).coerceIn(-12.0, 6.0)
            10.0.pow(adjustDb / 20.0)
        } else {
            1.0
        }
        val vol = masterVolume.coerceIn(0f, 1f).let { v -> v * v } // smooth perceptual volume curve
        val totalGain = vol.toDouble() * fadeEnvelope.coerceIn(0f, 1f) * normLinear

        var i = 0
        while (i + 3 < byteCount) {
            val sL = ((pcmBytes[i + 1].toInt() shl 8) or (pcmBytes[i].toInt() and 0xFF)).toShort().toDouble() / 32768.0
            val sR = ((pcmBytes[i + 3].toInt() shl 8) or (pcmBytes[i + 2].toInt() and 0xFF)).toShort().toDouble() / 32768.0

            var outL = sL
            var outR = sR
            if (eqActive) {
                for (f in filters) {
                    outL = f.processLeft(outL)
                    outR = f.processRight(outR)
                }
            }

            outL *= totalGain
            outR *= totalGain

            // Gentle soft-knee limiting above 0.92 so heavy EQ boosts never wrap or crackle.
            outL = softLimit(outL)
            outR = softLimit(outR)

            val qL = (outL * 32767.0).toInt().coerceIn(-32768, 32767)
            val qR = (outR * 32767.0).toInt().coerceIn(-32768, 32767)
            pcmBytes[i] = (qL and 0xFF).toByte()
            pcmBytes[i + 1] = ((qL ushr 8) and 0xFF).toByte()
            pcmBytes[i + 2] = (qR and 0xFF).toByte()
            pcmBytes[i + 3] = ((qR ushr 8) and 0xFF).toByte()
            i += 4
        }
    }

    private fun softLimit(x: Double): Double {
        val ax = kotlin.math.abs(x)
        if (ax <= 0.92) return x
        val excess = ax - 0.92
        val compressed = 0.92 + 0.08 * (excess / (excess + 0.08))
        return if (x >= 0) compressed else -compressed
    }

    /** Approximates a quick RMS loudness scalar for visual feedback or tests. */
    fun peakRms(pcmBytes: ByteArray, byteCount: Int): Double {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < byteCount) {
            val s = ((pcmBytes[i + 1].toInt() shl 8) or (pcmBytes[i].toInt() and 0xFF)).toShort().toDouble() / 32768.0
            sum += s * s
            count++
            i += 2
        }
        return if (count > 0) sqrt(sum / count) else 0.0
    }
}
