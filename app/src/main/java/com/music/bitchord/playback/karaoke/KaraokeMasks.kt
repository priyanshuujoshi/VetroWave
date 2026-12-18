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
        }
        val copy = copyOf(item.uri) ?: return false
        if (!copy.complete) return false

        val source = copy.open() ?: return false
        return source.use { dataSource ->
            separateSequentially(dataSource, item, track)
        }
    }

    private fun separateSequentially(
        source: MediaDataSource,
        item: Item,
        track: TrackMasks,
    ): Boolean {
        var sampleRate = 0
        var baseStartSeconds: Double? = null
        var stepRaw = 0
        var segRaw = 0
        var accL = FloatArray(0)
        var accR = FloatArray(0)
        var accLen = 0
        var rawEmitted = 0L
        var index = 0
        var aborted = false
        var failed = false
        var windowStartedAt = System.currentTimeMillis()

        fun ensureCapacity(needed: Int) {
            if (accL.size >= needed) return
            val newCap = maxOf(needed, accL.size * 2, 65_536)
            accL = accL.copyOf(newCap)
            accR = accR.copyOf(newCap)
        }

        fun emitWindow(takeRaw: Int): Boolean {
            if (failed || aborted) return false
            val sliceL = accL.copyOf(takeRaw)
            val sliceR = accR.copyOf(takeRaw)
            val resampleStart = System.currentTimeMillis()
            val left44 = MelSpectrogram.resample(sliceL, sampleRate.toDouble(), TrackMasks.MODEL_RATE)
            val right44 = MelSpectrogram.resample(sliceR, sampleRate.toDouble(), TrackMasks.MODEL_RATE)
            if (left44 == null || right44 == null) {
                failed = true
                return false
            }
            val samples = minOf(left44.size, StemSeparator.SEGMENT_SAMPLES)
            if (samples <= 0) return true
            val beforeSeparate = System.currentTimeMillis()
            val result = separator.separate(left44.copyOf(samples), right44.copyOf(samples))
            if (result == null) {
                Log.w(TAG, "No stems for ${item.id} window $index")
                failed = true
                return false
            }
            Log.i(
                TAG,
                "Karaoke window $index decoded+resampled=${beforeSeparate - windowStartedAt}ms, " +
                    "resample=${beforeSeparate - resampleStart}ms, infer=${result.millis}ms at ${sampleRate}Hz",
            )
            // Exclude one-time ORT session loading inside separate(), keeping decode + resample + inference.
            val activeMillis = (beforeSeparate - windowStartedAt) + result.millis
            if (samples >= StemSeparator.SEGMENT_SAMPLES * 0.9 &&
                KaraokeDevice.record(TrackMasks.STEP_SECONDS, activeMillis) == KaraokeDevice.Verdict.TooSlow
            ) {
                AutomixModels.deleteKaraoke()
                failed = true
                return false
            }
            val winStart = (baseStartSeconds ?: 0.0) + rawEmitted.toDouble() / sampleRate
            track.putWindow(index, TrackMasks.Window(winStart, result.stems))
            index++
            val advance = minOf(stepRaw, accLen)
            val remaining = accLen - advance
            if (remaining > 0) {
                accL.copyInto(accL, 0, advance, accLen)
                accR.copyInto(accR, 0, advance, accLen)
            }
            accLen = remaining
            rawEmitted += advance
            windowStartedAt = System.currentTimeMillis()
            return true
        }

        val decodedMeta = AudioDecoder.streamStereo(
            source = source,
            startSeconds = 0.0,
            endSeconds = Double.POSITIVE_INFINITY,
            abort = {
                if (failed || !isStillWanted(item.id)) {
                    aborted = true
                    true
                } else {
                    false
                }
            },
        ) { chunkL, chunkR, atSeconds, rate ->
            if (rate <= 0 || chunkL.isEmpty()) return@streamStereo
            if (sampleRate == 0) {
                sampleRate = rate
                stepRaw = kotlin.math.round(TrackMasks.STEP_SECONDS * rate).toInt().coerceAtLeast(1)
                segRaw = kotlin.math.ceil(WINDOW_SECONDS * rate).toInt().coerceAtLeast(stepRaw + 1)
            }
            if (baseStartSeconds == null) {
                baseStartSeconds = atSeconds
            }
            ensureCapacity(accLen + chunkL.size)
            chunkL.copyInto(accL, accLen)
            chunkR.copyInto(accR, accLen)
            accLen += chunkL.size
            while (accLen >= segRaw && !failed && !aborted) {
                if (!emitWindow(segRaw)) break
            }
        }

        if (aborted) return true
        if (failed || decodedMeta == null || sampleRate <= 0) {
            track.markFailed()
            return false
        }

        // Flush any trailing audio after EOS in exact contiguous windows.
        while (accLen > 0 && !failed) {
            val prevAcc = accLen
            val take = minOf(prevAcc, segRaw)
            if (!emitWindow(take)) break
            if (prevAcc <= segRaw) break
        }

        if (failed || index == 0) {
            track.markFailed()
            return false
        }
        track.markComplete(index - 1)
        return true
    }

    private class Copy(val complete: Boolean, val open: () -> MediaDataSource?)

    private fun copyOf(uri: Uri): Copy? {
        if (LocalAudioSource.isLocal(uri)) return Copy(complete = true) { LocalAudioSource.open(resolver, uri) }
        val key = AudioCache.cacheKeyOf(uri)
        val rendition = AudioCache.renditionsOf(uri).firstOrNull { it.key == key } ?: return null
        return Copy(rendition.isComplete) { AudioCache.renditionDataSource(uri, rendition) }
    }

    companion object {
        private const val TAG = "KaraokeMasks"
        private const val IDLE_MS = 250L
        private const val WINDOW_SECONDS = StemSeparator.SEGMENT_SECONDS
    }
}
