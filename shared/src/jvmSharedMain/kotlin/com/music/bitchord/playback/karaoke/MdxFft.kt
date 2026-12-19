package com.music.bitchord.playback.karaoke

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-allocation mixed-radix (3 * 2048) in-place 6144-point complex FFT for
 * UVR MDX-Net spectrogram synthesis and overlap-add resynthesis.
 *
 * Precomputes all twiddle factors and bit-reversal tables once per process.
 * Callers own their [re] and [im] scratch arrays of length [SIZE].
 */
internal object MdxFft {
    const val SIZE = 6144
    private const val RADIX_3 = 3
    private const val SUB_SIZE = SIZE / RADIX_3 // 2048 = 2^11
    private val SQRT3_HALF = (sqrt(3.0) * 0.5).toFloat()

    private val SUB_COS = FloatArray(SUB_SIZE / 2) { cos(2.0 * PI * it / SUB_SIZE).toFloat() }
    private val SUB_SIN = FloatArray(SUB_SIZE / 2) { sin(2.0 * PI * it / SUB_SIZE).toFloat() }

    private val TWIDDLE_1_COS = FloatArray(SUB_SIZE) { cos(2.0 * PI * it / SIZE).toFloat() }
    private val TWIDDLE_1_SIN = FloatArray(SUB_SIZE) { sin(2.0 * PI * it / SIZE).toFloat() }
    private val TWIDDLE_2_COS = FloatArray(SUB_SIZE) { cos(4.0 * PI * it / SIZE).toFloat() }
    private val TWIDDLE_2_SIN = FloatArray(SUB_SIZE) { sin(4.0 * PI * it / SIZE).toFloat() }

    private val REVERSED_2048 = IntArray(SUB_SIZE).also { table ->
        var j = 0
        for (i in 1 until SUB_SIZE) {
            var bit = SUB_SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            table[i] = j
        }
    }

    /** Thread-owned scratch usable from a single worker thread via [transform]. */
    class Scratch {
        val subRe = Array(RADIX_3) { FloatArray(SUB_SIZE) }
        val subIm = Array(RADIX_3) { FloatArray(SUB_SIZE) }
    }

    fun transform(re: FloatArray, im: FloatArray, inverse: Boolean, scratch: Scratch = Scratch()) {
        val sRe = scratch.subRe
        val sIm = scratch.subIm
        val sign = if (inverse) 1f else -1f

        for (r in 0 until RADIX_3) {
            val dstRe = sRe[r]
            val dstIm = sIm[r]
            var srcIdx = r
            for (m in 0 until SUB_SIZE) {
                dstRe[m] = re[srcIdx]
                dstIm[m] = im[srcIdx]
                srcIdx += RADIX_3
            }
            fft2048(dstRe, dstIm, sign)
        }

        val r0Re = sRe[0]; val r0Im = sIm[0]
        val r1Re = sRe[1]; val r1Im = sIm[1]
        val r2Re = sRe[2]; val r2Im = sIm[2]
        val invScale = if (inverse) 1f / SIZE else 1f

        for (k in 0 until SUB_SIZE) {
            val t0r = r0Re[k]
            val t0i = r0Im[k]

            val w1r = TWIDDLE_1_COS[k]
            val w1i = sign * TWIDDLE_1_SIN[k]
            val t1r = r1Re[k] * w1r - r1Im[k] * w1i
            val t1i = r1Re[k] * w1i + r1Im[k] * w1r

            val w2r = TWIDDLE_2_COS[k]
            val w2i = sign * TWIDDLE_2_SIN[k]
            val t2r = r2Re[k] * w2r - r2Im[k] * w2i
            val t2i = r2Re[k] * w2i + r2Im[k] * w2r

            val aRe = t1r + t2r
            val aIm = t1i + t2i
            val bRe = t1r - t2r
            val bIm = t1i - t2i

            val jRe = -sign * SQRT3_HALF * bIm
            val jIm = sign * SQRT3_HALF * bRe

            val base0r = t0r - 0.5f * aRe
            val base0i = t0i - 0.5f * aIm

            re[k] = (t0r + aRe) * invScale
            im[k] = (t0i + aIm) * invScale
            re[k + SUB_SIZE] = (base0r + jRe) * invScale
            im[k + SUB_SIZE] = (base0i + jIm) * invScale
            re[k + 2 * SUB_SIZE] = (base0r - jRe) * invScale
            im[k + 2 * SUB_SIZE] = (base0i - jIm) * invScale
        }
    }

    private fun fft2048(re: FloatArray, im: FloatArray, sign: Float) {
        for (i in 0 until SUB_SIZE) {
            val j = REVERSED_2048[i]
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var length = 2
        while (length <= SUB_SIZE) {
            val half = length shr 1
            val stride = SUB_SIZE / length
            var start = 0
            while (start < SUB_SIZE) {
                for (k in 0 until half) {
                    val wr = SUB_COS[k * stride]
                    val wi = sign * SUB_SIN[k * stride]
                    val a = start + k
                    val b = a + half
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
                start += length
            }
            length = length shl 1
        }
    }
}
