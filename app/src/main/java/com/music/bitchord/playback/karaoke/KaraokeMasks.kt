package com.music.bitchord.playback.karaoke

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import android.util.Log
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.smart.AudioDecoder
import com.music.bitchord.playback.smart.AutomixModels
import com.music.bitchord.playback.smart.LocalAudioSource
import com.music.bitchord.playback.smart.MelSpectrogram
import com.music.bitchord.playback.karaoke.TrackMasks.Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * [TrackMasks] for the playing track and the next one, their stems worked out on one
 * background thread while Karaoke is on.
 *
 * Read from the very copy the player is reading: the cached rendition its URI resolves to,
 * or the local file. Automix may measure a lighter sibling rendition, but a mask is only any
 * use lined up sample for sample with the audio it is applied to, and another encode (let
 * alone another cut) is not that. Only bytes already on disk are read; a window the player
 * hasn't downloaded yet waits for it.
 */
class KaraokeMasks(context: Context) {
    data class Item(val id: String, val uri: Uri, val durationSeconds: Double)

    private val resolver = context.applicationContext.contentResolver
    private val separator = StemSeparator(
        modelPath = { AutomixModels.path(AutomixModels.STEMS) },
        // Scale to up to 4 threads so 8-core Snapdragon/mid-upper SoCs use performance cores.
        threads = minOf(4, (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(2)),
    )
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private data class TrackEntry(val item: Item, val masks: TrackMasks)

    private var entries: List<TrackEntry> = emptyList()
    private var job: Job? = null

    /** True while the stem model is still downloading. */
    @Volatile var awaitingModel = false
        private set

    /** Masks for [current] and [next], current worked first; any other track's are let go. */
    @Synchronized
    fun follow(current: Item?, next: Item?): Pair<TrackMasks?, TrackMasks?> {
        val held = entries.associate { it.item.id to it.masks }
        entries = listOfNotNull(current, next).distinctBy { it.id }.map { item ->
            if (!LocalAudioSource.isLocal(item.uri)) {
                AudioCache.ensureFullTrackForKaraoke(item.uri)
            }
            val masks = held[item.id] ?: TrackMasks(
                initialDurationSeconds = item.durationSeconds,
                precomputeAll = true,
            ) { _ -> Result.NotYet }
            TrackEntry(item, masks)
        }
        if (job?.isActive != true && entries.isNotEmpty()) job = scope.launch {
            while (isActive) {
                val pending = synchronized(this@KaraokeMasks) {
                    entries.firstOrNull { !it.masks.ready && !it.masks.failed }
                }
                if (pending == null) break
                if (!processTrack(pending)) delay(IDLE_MS)
            }
        }
        val byId = entries.associate { it.item.id to it.masks }
        return current?.let { byId[it.id] } to next?.let { byId[it.id] }
    }

    /** Karaoke is off: stop working and let every mask go, and the model with its memory. */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        entries = emptyList()
        // On the same single thread, so after any segment still running.
        scope.launch { separator.close() }
    }

    private fun isStillWanted(trackId: String): Boolean =
        synchronized(this) { entries.any { it.item.id == trackId } }

    private fun processTrack(entry: TrackEntry): Boolean {
        val (item, track) = entry
        if (runCatching { AutomixModels.path(AutomixModels.STEMS) }.isFailure) {
            // path() has already asked for the download; this makes sure a recent failure doesn't hold it back.
            awaitingModel = true
            AutomixModels.downloadKaraoke()
            return false
        }
        awaitingModel = false
        if (!LocalAudioSource.isLocal(item.uri)) {
            AudioCache.ensureFullTrackForKaraoke(item.uri)
            val cacheFraction = AudioCache.cachedProgressForKaraoke(item.uri)
            track.updatePreparationProgress(0.02f + 0.05f * cacheFraction)
        }
        val copy = copyOf(item.uri) ?: return false
        if (!copy.complete) return false

        track.updatePreparationProgress(0.08f)
        val source = copy.open() ?: return false
        val decoded = source.use { dataSource ->
            decodeToPcm(dataSource, item, track)
        } ?: return false

        return separateDecoded(decoded, item, track)
    }

    /** Compact resampled 44.1 kHz 16-bit PCM segments ready for sliding-window SCNet inference. */
    private class DecodedPcm(
        val startSeconds: Double,
        val chunksL: ArrayList<ShortArray?>,
        val chunksR: ArrayList<ShortArray?>,
        val chunkOffsets: LongArray,
        val totalSamples: Long,
    )

    /**
     * Decodes [source] and resamples it to [TrackMasks.MODEL_RATE] as compact 16-bit PCM chunks
     * in a single uninterrupted pass (~1 s), closing MediaCodec and the cache source before any
     * heavy ONNX inference starts so codecs never stall 75-85% through a song.
     */
    private fun decodeToPcm(
        source: MediaDataSource,
        item: Item,
        track: TrackMasks,
    ): DecodedPcm? {
        val chunksL = ArrayList<ShortArray?>()
        val chunksR = ArrayList<ShortArray?>()
        var totalSamples = 0L
        var baseStartSeconds: Double? = null
        var aborted = false

        val decodedMeta = AudioDecoder.streamStereo(
            source = source,
            startSeconds = 0.0,
            endSeconds = Double.POSITIVE_INFINITY,
            abort = {
                if (!isStillWanted(item.id)) {
                    aborted = true
                    true
                } else {
                    false
                }
            },
        ) { chunkL, chunkR, atSeconds, rate ->
            if (rate <= 0 || chunkL.isEmpty()) return@streamStereo
            if (baseStartSeconds == null) baseStartSeconds = atSeconds
            val resampledL = MelSpectrogram.resample(chunkL, rate.toDouble(), TrackMasks.MODEL_RATE) ?: return@streamStereo
            val resampledR = MelSpectrogram.resample(chunkR, rate.toDouble(), TrackMasks.MODEL_RATE) ?: return@streamStereo
            val count = minOf(resampledL.size, resampledR.size)
            if (count <= 0) return@streamStereo
            val shortL = ShortArray(count)
            val shortR = ShortArray(count)
            for (i in 0 until count) {
                shortL[i] = (resampledL[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                shortR[i] = (resampledR[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
            chunksL += shortL
            chunksR += shortR
            totalSamples += count
            if (item.durationSeconds > 0.0) {
                val frac = (totalSamples / TrackMasks.MODEL_RATE / item.durationSeconds).toFloat().coerceIn(0f, 1f)
                track.updatePreparationProgress(0.08f + 0.04f * frac)
            }
        }

        if (aborted) return null
        if (decodedMeta == null || totalSamples <= 0L) {
            track.markFailed()
            return null
        }
        val offsets = LongArray(chunksL.size)
        var acc = 0L
        for (i in chunksL.indices) {
            offsets[i] = acc
            acc += chunksL[i]?.size ?: 0
        }
        track.updatePreparationProgress(0.12f)
        return DecodedPcm(
            startSeconds = baseStartSeconds ?: decodedMeta.second,
            chunksL = chunksL,
            chunksR = chunksR,
            chunkOffsets = offsets,
            totalSamples = totalSamples,
        )
    }

    private fun separateDecoded(
        pcm: DecodedPcm,
        item: Item,
        track: TrackMasks,
    ): Boolean {
        val stepSamples = kotlin.math.round(TrackMasks.STEP_SECONDS * TrackMasks.MODEL_RATE).toInt().coerceAtLeast(1)
        val segSamples = StemSeparator.SEGMENT_SAMPLES
        val windowStarts = ArrayList<Long>()
        var startSample = 0L
        while (startSample < pcm.totalSamples) {
            windowStarts += startSample
            if (startSample + segSamples >= pcm.totalSamples) break
            startSample += stepSamples
        }
        if (windowStarts.isEmpty()) {
            track.markFailed()
            return false
        }
        track.setTotalWindows(windowStarts.size)

        var firstRetainedChunk = 0
        for ((index, winStartSample) in windowStarts.withIndex()) {
            if (!isStillWanted(item.id)) {
                closeSeparatorIfIdle()
                return true
            }
            val length = minOf(segSamples.toLong(), pcm.totalSamples - winStartSample).toInt().coerceAtLeast(1)
            val winL = FloatArray(length)
            val winR = FloatArray(length)
            copyWindowSamples(pcm, winStartSample, length, winL, winR, startChunkHint = firstRetainedChunk)

            // Free earlier PCM chunks as soon as later windows move completely past them.
            while (firstRetainedChunk < pcm.chunksL.size) {
                val chunkEnd = pcm.chunkOffsets[firstRetainedChunk] + (pcm.chunksL[firstRetainedChunk]?.size ?: 0)
                if (chunkEnd <= winStartSample + stepSamples) {
                    pcm.chunksL[firstRetainedChunk] = null
                    pcm.chunksR[firstRetainedChunk] = null
                    firstRetainedChunk++
                } else {
                    break
                }
            }

            var result = separator.separate(winL, winR)
            if (result == null && isStillWanted(item.id)) {
                // Recover cleanly from any transient ONNX Runtime allocation or session glitch.
                separator.close()
                result = separator.separate(winL, winR)
            }
            if (result == null) {
                Log.w(TAG, "No stems for ${item.id} window $index/${windowStarts.size}")
                closeSeparatorIfIdle()
                track.markFailed()
                return false
            }

            Log.i(
                TAG,
                "Karaoke window ${index + 1}/${windowStarts.size} infer=${result.millis}ms",
            )
            // Only judge device capability on early warm windows so late-song thermal dips never kill progress.
            if (index in 1..3 &&
                length >= segSamples * 0.9 &&
                KaraokeDevice.record(TrackMasks.STEP_SECONDS, result.millis) == KaraokeDevice.Verdict.TooSlow
            ) {
                closeSeparatorIfIdle()
                AutomixModels.deleteKaraoke()
                track.markFailed()
                return false
            }
            val winStartSec = pcm.startSeconds + winStartSample.toDouble() / TrackMasks.MODEL_RATE
            track.putWindow(index, TrackMasks.Window(winStartSec, result.stems))
        }

        track.markComplete(windowStarts.size - 1)
        closeSeparatorIfIdle()
        return true
    }

    private fun copyWindowSamples(
        pcm: DecodedPcm,
        startSample: Long,
        length: Int,
        outL: FloatArray,
        outR: FloatArray,
        startChunkHint: Int,
    ) {
        var outPos = 0
        val endSample = startSample + length
        for (c in startChunkHint until pcm.chunksL.size) {
            val cL = pcm.chunksL[c] ?: continue
            val cR = pcm.chunksR[c] ?: continue
            val cStart = pcm.chunkOffsets[c]
            val cEnd = cStart + cL.size
            if (cEnd <= startSample) continue
            if (cStart >= endSample) break
            val from = (startSample - cStart).coerceAtLeast(0L).toInt()
            val to = (endSample - cStart).coerceAtMost(cL.size.toLong()).toInt()
            for (i in from until to) {
                outL[outPos] = cL[i] / 32768f
                outR[outPos] = cR[i] / 32768f
                outPos++
            }
        }
    }

    private fun closeSeparatorIfIdle() {
        val hasMoreWork = synchronized(this) {
            entries.any { !it.masks.ready && !it.masks.failed }
        }
        if (!hasMoreWork) {
            separator.close()
        }
    }

    private class Copy(val complete: Boolean, val open: () -> MediaDataSource?)

    private fun copyOf(uri: Uri): Copy? {
        if (LocalAudioSource.isLocal(uri)) return Copy(complete = true) { LocalAudioSource.open(resolver, uri) }
        val key = AudioCache.cacheKeyOf(uri)
        val renditions = AudioCache.renditionsOf(uri)
        val rendition = renditions.firstOrNull { it.key == key }
            ?: renditions.firstOrNull { it.isComplete }
            ?: return null
        return Copy(rendition.isComplete) { AudioCache.renditionDataSource(uri, rendition) }
    }

    companion object {
        private const val TAG = "KaraokeMasks"
        private const val IDLE_MS = 250L
    }
}
