package com.music.bitchord.playback.karaoke

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class MdxFftTest {
    @Test
    fun `forward and inverse 6144-point FFT roundtrips to float precision and matches DFT bins`() {
        val n = MdxFft.SIZE
        val origRe = FloatArray(n) {
            (0.4 * sin(2 * PI * 440.0 * it / 44100.0) + 0.25 * cos(2 * PI * 1760.0 * it / 44100.0)).toFloat()
        }
        val re = origRe.copyOf()
        val im = FloatArray(n)
        val scratch = MdxFft.Scratch()

        MdxFft.transform(re, im, inverse = false, scratch = scratch)

        // Compare three sample bins against exact direct DFT formula.
        for (k in intArrayOf(1, 61, 317, 1500)) {
            var dftRe = 0.0
            var dftIm = 0.0
            for (t in 0 until n) {
                val angle = -2.0 * PI * k * t / n
                dftRe += origRe[t] * cos(angle)
                dftIm += origRe[t] * sin(angle)
            }
            val errRe = abs(re[k] - dftRe.toFloat())
            val errIm = abs(im[k] - dftIm.toFloat())
            assertTrue(errRe < 0.02f && errIm < 0.02f, "Bin $k error ($errRe, $errIm)")
        }

        MdxFft.transform(re, im, inverse = true, scratch = scratch)
        var maxErr = 0f
        for (i in 0 until n) {
            maxErr = maxOf(maxErr, abs(re[i] - origRe[i]), abs(im[i]))
        }
        assertTrue(maxErr < 1e-4f, "Roundtrip max error $maxErr")
    }
}
