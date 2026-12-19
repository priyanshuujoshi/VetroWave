package com.music.bitchord.playback.karaoke

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InstantTrackStemsTest {
    @Test
    fun `first warmup chunk unlocks immediate playback and overlap-add normalizes adjacent chunks`() {
        val stems = InstantTrackStems(initialDurationSeconds = 180.0)
        val n = MdxSeparator.CHUNK_SAMPLES
        val vocL0 = FloatArray(n) { 0.4f }
        val vocR0 = FloatArray(n) { 0.4f }
        val instL0 = FloatArray(n) { 0.5f }
        val instR0 = FloatArray(n) { 0.5f }

        stems.putChunk(0, vocL0, vocR0, instL0, instR0, n, isLastChunk = false)
        assertTrue(stems.anyReady)
        assertTrue(stems.hasReadySampleAt(0.0))
        // Even before chunk 1 lands, overlap tail normalizes weightedSum / weightSum to full amplitude!
        val outBefore = FloatArray(1024 * 2)
        val tailSample = (MdxSeparator.STEP_SAMPLES + MdxSeparator.OVERLAP_SAMPLES / 2).toLong()
        val res0 = stems.mixBlock(
            startTrackSample = tailSample,
            outputSampleRate = 44_100,
            frames = 1024,
            outInterleaved = outBefore,
            initialVocalGain = 0f,
            targetVocalGain = 0f,
            initialInstGain = 1f,
            targetInstGain = 1f,
            smoothAlpha = 1f,
        )
        assertTrue(res0.applied)
        assertEquals(0.5f, outBefore[0], 0.002f)

        // Now add overlapping chunk 1 (voc = 0.2, inst = 0.7); midpoint of overlap page should blend 50/50 -> 0.60!
        val vocL1 = FloatArray(n) { 0.2f }
        val vocR1 = FloatArray(n) { 0.2f }
        val instL1 = FloatArray(n) { 0.7f }
        val instR1 = FloatArray(n) { 0.7f }
        stems.putChunk(1, vocL1, vocR1, instL1, instR1, n, isLastChunk = false)

        val outBlended = FloatArray(1024 * 2)
        val res1 = stems.mixBlock(
            startTrackSample = tailSample,
            outputSampleRate = 44_100,
            frames = 1024,
            outInterleaved = outBlended,
            initialVocalGain = 0f,
            targetVocalGain = 0f,
            initialInstGain = 1f,
            targetInstGain = 1f,
            smoothAlpha = 1f,
        )
        assertTrue(res1.applied)
        assertEquals(0.60f, outBlended[0], 0.01f)
        assertFalse(stems.hasReadySampleAt(120.0))
    }

    @Test
    fun `soft limiter keeps extreme gain sums strictly inside minus one to plus one`() {
        assertTrue(abs(InstantTrackStems.softLimit(1.8f)) <= 1.0f)
        assertTrue(abs(InstantTrackStems.softLimit(-2.4f)) <= 1.0f)
        assertEquals(0.55f, InstantTrackStems.softLimit(0.55f), 1e-6f)
    }
}
