package com.music.bitchord.playback.karaoke

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Lock-free, page-indexed stereo stem store for real-time 2-stem Karaoke playback (`44.1 kHz`).
 *
 * Chunks (`261,120` samples = `5.921s`) align on exact `STEP_SAMPLES = 3 * PAGE_SAMPLES` (`195,840`)
 * boundaries with `25%` (`PAGE_SAMPLES = 65,280`) symmetric Hann overlap on adjacent chunk edges.
 * Every sample read or persisted divides `weightedSum[i] / weightSum[i]` so playback unlocks
 * immediately after chunk 0 without volume dips while crossfading seamlessly when neighbors land.
 */
class InstantTrackStems(
    initialDurationSeconds: Double = 0.0,
) {
    /** Compact finalized 16-bit planar stereo PCM page for low RAM and 0-latency playback. */
    class StemPage(
        val vocL: ShortArray,
        val vocR: ShortArray,
        val instL: ShortArray,
        val instR: ShortArray,
        val length: Int,
        val contributors: Int,
    )

    private class AccumulatorPage(val length: Int) {
        val wVocL = FloatArray(length)
        val wVocR = FloatArray(length)
        val wInstL = FloatArray(length)
        val wInstR = FloatArray(length)
        val wSum = FloatArray(length)
        var mask: Int = 0 // Bit 0 = left chunk contributing its tail; Bit 1 = right chunk contributing its head
    }

    private val pages = ConcurrentHashMap<Int, StemPage>()
    private val accumulators = HashMap<Int, AccumulatorPage>()
    private val completedChunks = ConcurrentHashMap.newKeySet<Int>()
    private val mergeLock = Any()

    @Volatile var startOffsetSeconds: Double = 0.0
    @Volatile var totalModelSamples: Long = -1L
        private set
    @Volatile var eofChunkIndex: Int = -1
        private set
    @Volatile var trackDurationSeconds: Double = initialDurationSeconds
        private set
    @Volatile var failed: Boolean = false
        private set

    fun updateDuration(seconds: Double) {
        if (seconds > 0.0) trackDurationSeconds = seconds
    }

    fun markFailed() {
        failed = true
    }

    fun markEof(lastChunkIndex: Int, exactTotalModelSamples: Long) {
        if (exactTotalModelSamples > 0L) totalModelSamples = exactTotalModelSamples
        eofChunkIndex = lastChunkIndex
    }

    fun isChunkCompleted(chunkIndex: Int): Boolean = completedChunks.contains(chunkIndex)

    fun completedChunkIndices(): Set<Int> = completedChunks.toSet()

    fun hasReadySampleAt(seconds: Double): Boolean {
        val modelSample = ((seconds - startOffsetSeconds) * MODEL_RATE).toLong().coerceAtLeast(0L)
        val pageIndex = (modelSample / PAGE_SAMPLES).toInt()
        return pages.containsKey(pageIndex)
    }

    val anyReady: Boolean get() = pages.isNotEmpty()

    val isFullyResolved: Boolean
        get() {
            val last = eofChunkIndex
            if (last < 0) return false
            return (0..last).all { completedChunks.contains(it) }
        }

    /** Normalized 0..1 progress reflecting completed chunks vs known track duration. */
    val progress: Float
        get() {
            if (isFullyResolved) return 1f
            val totalChunks = when {
                eofChunkIndex >= 0 -> eofChunkIndex + 1
                trackDurationSeconds > 0.0 ->
                    kotlin.math.ceil(trackDurationSeconds / STEP_SECONDS).toInt().coerceAtLeast(1)
                else -> 1
            }
            return (completedChunks.size.toFloat() / totalChunks).coerceIn(0f, 0.99f)
        }

    /**
     * Merges separated chunk [chunkIndex] (`len <= CHUNK_SAMPLES`) into [pages] using
     * symmetric Hann overlap-add (`weightedSum[i] / weightSum[i]`).
     */
    fun putChunk(
        chunkIndex: Int,
        vocL: FloatArray,
        vocR: FloatArray,
        instL: FloatArray,
        instR: FloatArray,
        sampleCount: Int,
        isLastChunk: Boolean = false,
    ): List<Pair<Int, StemPage>> {
        if (sampleCount <= 0) return emptyList()
        val updatedPages = ArrayList<Pair<Int, StemPage>>(4)
        val chunkStartSample = chunkIndex.toLong() * STEP_SAMPLES
        val hasLeftNeighbor = chunkIndex > 0
        val hasRightNeighbor = !isLastChunk && sampleCount > STEP_SAMPLES

        synchronized(mergeLock) {
            var localOffset = 0
            while (localOffset < sampleCount) {
                val absSample = chunkStartSample + localOffset
                val pageIdx = (absSample / PAGE_SAMPLES).toInt()
                val pageOffset = (absSample % PAGE_SAMPLES).toInt()
                val take = minOf(sampleCount - localOffset, PAGE_SAMPLES - pageOffset)

                // Relative page role within this 4-page chunk:
                // relPage == 0 (first 25%): fade-in when hasLeftNeighbor
                // relPage == 3 (last 25%): fade-out when hasRightNeighbor
                val relPage = (absSample / PAGE_SAMPLES - chunkIndex.toLong() * 3L).toInt()
                val roleBit = if (relPage == 0 && hasLeftNeighbor) 2 else 1

                val acc = accumulators.getOrPut(pageIdx) { AccumulatorPage(PAGE_SAMPLES) }
                for (j in 0 until take) {
                    val idxInChunk = localOffset + j
                    val idxInPage = pageOffset + j
                    val w = weightForSample(
                        idxInChunk = idxInChunk,
                        chunkLen = sampleCount,
                        hasLeftNeighbor = hasLeftNeighbor,
                        hasRightNeighbor = hasRightNeighbor,
                    )
                    acc.wVocL[idxInPage] += w * vocL[idxInChunk]
                    acc.wVocR[idxInPage] += w * vocR[idxInChunk]
                    acc.wInstL[idxInPage] += w * instL[idxInChunk]
                    acc.wInstR[idxInPage] += w * instR[idxInChunk]
                    acc.wSum[idxInPage] += w
                }
                acc.mask = acc.mask or roleBit

                val published = normalizeAccumulatorPage(acc, validLen = maxOf(pageOffset + take, pages[pageIdx]?.length ?: 0))
                pages[pageIdx] = published
                updatedPages += pageIdx to published

                // Drop float accumulator once both halves of an overlap boundary have landed.
                if (acc.mask == 3 || (!hasLeftNeighbor && relPage == 0) || (relPage in 1..2)) {
                    accumulators.remove(pageIdx)
                }

                localOffset += take
            }
            completedChunks += chunkIndex
        }
        return updatedPages
    }

    /** Hydrates a cached page directly from disk (0ms inference). */
    fun putCachedPage(pageIndex: Int, page: StemPage, coveredChunkIndex: Int) {
        pages[pageIndex] = page
        if (coveredChunkIndex >= 0) completedChunks += coveredChunkIndex
    }

    fun markChunkCached(chunkIndex: Int) {
        completedChunks += chunkIndex
    }

    /**
     * Mixes [frames] interleaved stereo output frames directly into [outInterleaved]
     * using smoothed 20 ms [vocalGain] and [instGain] gains, linearly resampled from
     * `44.1 kHz` to [outputSampleRate], with soft peak limiting into `[-1.0f, 1.0f]`.
     *
     * Returns true if at least the starting sample has resolved stem audio on hand.
     */
    fun mixBlock(
        startTrackSample: Long,
        outputSampleRate: Int,
        frames: Int,
        outInterleaved: FloatArray,
        initialVocalGain: Float,
        targetVocalGain: Float,
        initialInstGain: Float,
        targetInstGain: Float,
        smoothAlpha: Float,
    ): MixResult {
        if (frames <= 0 || outputSampleRate <= 0) return MixResult(false, initialVocalGain, initialInstGain)
        val rateRatio = MODEL_RATE / outputSampleRate
        val startOffsetSamples = startOffsetSeconds * MODEL_RATE

        // Verify start and midpoint are covered so missing uncached seeks bail out immediately.
        val firstModelPos = (startTrackSample * rateRatio - startOffsetSamples).coerceAtLeast(0.0)
        val midModelPos = ((startTrackSample + frames / 2) * rateRatio - startOffsetSamples).coerceAtLeast(0.0)
        val firstPage = pages[(firstModelPos.toLong() / PAGE_SAMPLES).toInt()] ?: return MixResult(false, targetVocalGain, targetInstGain)
        pages[(midModelPos.toLong() / PAGE_SAMPLES).toInt()] ?: return MixResult(false, targetVocalGain, targetInstGain)

        var vocGain = initialVocalGain
        var instGain = initialInstGain
        var cachedPageIdx = (firstModelPos.toLong() / PAGE_SAMPLES).toInt()
        var cachedPage: StemPage? = firstPage

        for (i in 0 until frames) {
            vocGain += smoothAlpha * (targetVocalGain - vocGain)
            instGain += smoothAlpha * (targetInstGain - instGain)

            val modelPos = ((startTrackSample + i) * rateRatio - startOffsetSamples).coerceAtLeast(0.0)
            val s0 = floor(modelPos).toLong()
            val frac = (modelPos - s0).toFloat()
            val s1 = s0 + 1L

            val p0Idx = (s0 / PAGE_SAMPLES).toInt()
            val o0 = (s0 % PAGE_SAMPLES).toInt()
            val p0 = if (p0Idx == cachedPageIdx) cachedPage else {
                cachedPageIdx = p0Idx
                pages[p0Idx].also { cachedPage = it }
            }
            if (p0 == null || o0 >= p0.length) {
                return MixResult(i > 0, vocGain, instGain)
            }

            val vL0 = p0.vocL[o0] / 32767f
            val vR0 = p0.vocR[o0] / 32767f
            val iL0 = p0.instL[o0] / 32767f
            val iR0 = p0.instR[o0] / 32767f

            val p1Idx = (s1 / PAGE_SAMPLES).toInt()
            val o1 = (s1 % PAGE_SAMPLES).toInt()
            val p1 = if (p1Idx == cachedPageIdx) cachedPage else pages[p1Idx]

            val vocL: Float
            val vocR: Float
            val instL: Float
            val instR: Float
            if (p1 != null && o1 < p1.length && frac > 1e-4f) {
                vocL = vL0 + (p1.vocL[o1] / 32767f - vL0) * frac
                vocR = vR0 + (p1.vocR[o1] / 32767f - vR0) * frac
                instL = iL0 + (p1.instL[o1] / 32767f - iL0) * frac
                instR = iR0 + (p1.instR[o1] / 32767f - iR0) * frac
            } else {
                vocL = vL0
                vocR = vR0
                instL = iL0
                instR = iR0
            }

            val mixL = instL * instGain + vocL * vocGain
            val mixR = instR * instGain + vocR * vocGain
            outInterleaved[i * 2] = softLimit(mixL)
            outInterleaved[i * 2 + 1] = softLimit(mixR)
        }
        return MixResult(true, vocGain, instGain)
    }

    class MixResult(val applied: Boolean, val endingVocalGain: Float, val endingInstGain: Float)

    private fun normalizeAccumulatorPage(acc: AccumulatorPage, validLen: Int): StemPage {
        val len = validLen.coerceIn(1, acc.length)
        val vocL = ShortArray(len)
        val vocR = ShortArray(len)
        val instL = ShortArray(len)
        val instR = ShortArray(len)
        for (i in 0 until len) {
            val w = acc.wSum[i]
            if (w > 1e-5f) {
                val inv = 1f / w
                vocL[i] = ((acc.wVocL[i] * inv).coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
                vocR[i] = ((acc.wVocR[i] * inv).coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
                instL[i] = ((acc.wInstL[i] * inv).coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
                instR[i] = ((acc.wInstR[i] * inv).coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
            }
        }
        return StemPage(vocL, vocR, instL, instR, len, acc.mask)
    }

    companion object {
        const val MODEL_RATE = MdxSeparator.RATE
        const val PAGE_SAMPLES = MdxSeparator.OVERLAP_SAMPLES // 65_280 samples (~1.48s)
        const val STEP_SAMPLES = MdxSeparator.STEP_SAMPLES // 195_840 samples (~4.44s = 3 * PAGE_SAMPLES)
        const val STEP_SECONDS = MdxSeparator.STEP_SECONDS
        const val CHUNK_SAMPLES = MdxSeparator.CHUNK_SAMPLES // 261_120 samples (~5.92s = 4 * PAGE_SAMPLES)
        const val OVERLAP_SECONDS = PAGE_SAMPLES / MODEL_RATE

        private val HANN_FADE_IN = FloatArray(PAGE_SAMPLES) { i ->
            (0.5 - 0.5 * cos(PI * i / PAGE_SAMPLES)).toFloat().coerceAtLeast(1e-4f)
        }
        private val HANN_FADE_OUT = FloatArray(PAGE_SAMPLES) { i ->
            (0.5 + 0.5 * cos(PI * i / PAGE_SAMPLES)).toFloat().coerceAtLeast(1e-4f)
        }

        internal fun weightForSample(
            idxInChunk: Int,
            chunkLen: Int,
            hasLeftNeighbor: Boolean,
            hasRightNeighbor: Boolean,
        ): Float {
            if (hasLeftNeighbor && idxInChunk < PAGE_SAMPLES) {
                return HANN_FADE_IN[idxInChunk]
            }
            val rightStart = chunkLen - PAGE_SAMPLES
            if (hasRightNeighbor && idxInChunk >= rightStart && rightStart >= PAGE_SAMPLES) {
                return HANN_FADE_OUT[idxInChunk - rightStart]
            }
            return 1f
        }

        /** Smoothly compresses signal peaks above 0.90 into [-1.0f, 1.0f] without hard clipping. */
        internal fun softLimit(x: Float): Float {
            val abs = kotlin.math.abs(x)
            if (abs <= 0.90f) return x
            val excess = (abs - 0.90f) / 0.10f
            val shaped = 0.90f + 0.10f * kotlin.math.tanh(excess.toDouble()).toFloat()
            return if (x >= 0f) shaped.coerceAtMost(1f) else -shaped.coerceAtMost(1f)
        }
    }
}
