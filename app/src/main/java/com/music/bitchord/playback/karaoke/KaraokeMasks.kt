package com.music.bitchord.playback.karaoke

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import android.os.Process
import android.util.Log
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.smart.AudioDecoder
import com.music.bitchord.playback.smart.AutomixModels
import com.music.bitchord.playback.smart.LocalAudioSource
import com.music.bitchord.playback.smart.MelSpectrogram
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Low-latency streaming Karaoke orchestrator for both:
 * - Default **Instant Karaoke** (`mdx_kara_fp16.onnx`, 2-stem Vocals + Instrumental, <= 5s startup)
 * - Optional **Studio Quality (Slower)** (`scnet_cpu.onnx`, 4-stem Vocals/Drums/Bass/Other)
 *
 * Enforces sub-5s audio unlock by decoding an opening 11-12s slice first while decoding the
 * remainder concurrently in the background, prioritizing uncached seeks immediately, keeping a
 * 15s lookahead buffer ahead of playback, logging every chunk's latency and real-time factor
 * under [TAG], and persisting resolved chunks in [KaraokeStemCache].
 */
class KaraokeMasks(context: Context) {
    data class Item(val id: String, val uri: Uri, val durationSeconds: Double)

    data class SessionHandles(
        val studioMasks: TrackMasks?,
        val instantStems: InstantTrackStems?,
        val isInstant: Boolean,
    )

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val threadCount = KaraokeDevice.performanceCoreCount()

    private val mdxSeparator = MdxSeparator(
        modelPath = { AutomixModels.path(AutomixModels.INSTANT_KARAOKE) },
        threads = threadCount,
    )
    private val stemSeparator = StemSeparator(
        modelPath = { AutomixModels.path(AutomixModels.STEMS) },
        threads = threadCount,
    )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val decodeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private data class TrackEntry(
        val item: Item,
        val studioMode: Boolean,
        val masks: TrackMasks?,
        val instantStems: InstantTrackStems?,
    )

    private var currentEntry: TrackEntry? = null
    private var job: Job? = null
    private var decodeJob: Job? = null
    private val seekGeneration = AtomicInteger(0)

    @Volatile private var currentPlayheadSec = 0.0
    @Volatile private var playbackActive = true

    /** True while the required ONNX model checkpoint is downloading. */
    @Volatile var awaitingModel = false
        private set

    init {
        KaraokeStemCache.install(appContext)
    }

    @Synchronized
    fun follow(current: Item?, next: Item?): SessionHandles {
        if (current == null) {
            stop()
            return SessionHandles(null, null, isInstant = true)
        }
        val studioRequested = AppSettings.karaokeStudioQuality.value
        val existing = currentEntry
        if (existing != null && existing.item.id == current.id && existing.studioMode == studioRequested) {
            existing.instantStems?.updateDuration(current.durationSeconds)
            existing.masks?.updateDuration(current.durationSeconds)
            ensureWorkerRunning()
            return SessionHandles(existing.masks, existing.instantStems, isInstant = !existing.studioMode)
        }

        // Switching track or quality tier: abort in-flight work cleanly.
        cancelJobs()
        playbackActive = true
        seekGeneration.incrementAndGet()

        val newEntry = if (studioRequested) {
            val m = TrackMasks(initialDurationSeconds = current.durationSeconds, precomputeAll = false) {
                TrackMasks.Result.NotYet
            }
            TrackEntry(current, studioMode = true, masks = m, instantStems = null)
        } else {
            val stems = InstantTrackStems(initialDurationSeconds = current.durationSeconds)
            KaraokeStemCache.hydrate(current.id, INSTANT_TIER_KEY, stems)
            TrackEntry(current, studioMode = false, masks = null, instantStems = stems)
        }
        currentEntry = newEntry

        if (!LocalAudioSource.isLocal(current.uri)) {
            AudioCache.ensureFullTrackForKaraoke(current.uri)
        }
        ensureWorkerRunning()
        return SessionHandles(newEntry.masks, newEntry.instantStems, isInstant = !newEntry.studioMode)
    }

    fun updatePlayhead(seconds: Double) {
        if (!seconds.isFinite() || seconds < 0.0) return
        val prev = currentPlayheadSec
        currentPlayheadSec = seconds
        val entry = currentEntry ?: return
        entry.masks?.playheadAt(seconds)
        val stems = entry.instantStems
        if (stems != null && kotlin.math.abs(seconds - prev) > SEEK_JUMP_THRESHOLD_SEC && !stems.hasReadySampleAt(seconds)) {
            Log.i(TAG, "Seek to ${"%.2f".format(seconds)}s uncached — prioritizing immediate chunk")
            seekGeneration.incrementAndGet()
        }
    }

    fun notifyPlaybackActive(active: Boolean) {
        playbackActive = active
        if (!active && currentEntry == null) {
            releaseSessions()
        }
    }

    /** Explicit seek hook from ExoPlayer discontinuity listener for sub-2s resume. */
    fun onSeek(positionSeconds: Double) {
        if (!positionSeconds.isFinite() || positionSeconds < 0.0) return
        currentPlayheadSec = positionSeconds
        val entry = currentEntry ?: return
        entry.masks?.playheadAt(positionSeconds)
        val stems = entry.instantStems
        if (stems == null || !stems.hasReadySampleAt(positionSeconds)) {
            Log.i(TAG, "onSeek(${"%.2f".format(positionSeconds)}s): cancelling pending work for seek priority")
            seekGeneration.incrementAndGet()
        }
    }

    /** Karaoke is off or playback stopped: cancel work and release ONNX sessions immediately. */
    @Synchronized
    fun stop() {
        cancelJobs()
        currentEntry = null
        seekGeneration.incrementAndGet()
        scope.launch { releaseSessions() }
    }

    fun releaseSessions() {
        mdxSeparator.close()
        stemSeparator.close()
    }

    private fun cancelJobs() {
        job?.cancel()
        job = null
        decodeJob?.cancel()
        decodeJob = null
    }

    private fun ensureWorkerRunning() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                val entry = synchronized(this@KaraokeMasks) { currentEntry } ?: break
                val done = if (entry.studioMode) {
                    val studioOk = runStudioEntry(entry)
                    if (!studioOk && AppSettings.karaokeEnabled.value) {
                        // Automatic fallback to Instant Karaoke if Studio falls behind real-time.
                        synchronized(this@KaraokeMasks) {
                            if (currentEntry?.item?.id == entry.item.id) {
                                val fallback = InstantTrackStems(entry.item.durationSeconds)
                                KaraokeStemCache.hydrate(entry.item.id, INSTANT_TIER_KEY, fallback)
                                currentEntry = TrackEntry(entry.item, studioMode = false, masks = null, instantStems = fallback)
                                AppSettings.setKaraokeStudioQuality(false)
                            }
                        }
                        false
                    } else {
                        true
                    }
                } else {
                    runInstantEntry(entry)
                }
                if (done) {
                    if (!playbackActive || !AppSettings.karaokeEnabled.value) {
                        releaseSessions()
                    }
                    break
                }
                delay(IDLE_MS)
            }
        }
    }

    private fun isEntryActive(itemId: String, studioMode: Boolean): Boolean =
        synchronized(this) { currentEntry?.let { it.item.id == itemId && it.studioMode == studioMode } == true }

    /**
     * Thread-safe 44.1 kHz planar stereo chunk store backed by fast partial decode +
     * background streaming decode.
     */
    private class StreamingPcmStore(
        private val item: Item,
        private val pageSamples: Int,
        private val openSource: () -> MediaDataSource?,
        private val isActiveCheck: () -> Boolean,
    ) {
        private val pagesL = ConcurrentHashMap<Int, ShortArray>()
        private val pagesR = ConcurrentHashMap<Int, ShortArray>()
        @Volatile var baseStartSeconds: Double = 0.0
        @Volatile var totalSamples: Long = 0L
        @Volatile var reachedEof: Boolean = false
        @Volatile var failed: Boolean = false
        private val decodeLock = Any()

        fun startBackgroundDecode(scope: CoroutineScope, fromSeconds: Double): Job =
            scope.launch {
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                decodeRange(startSeconds = fromSeconds, endSeconds = Double.POSITIVE_INFINITY)
            }

        /**
         * Single-open continuous decode: opens MediaExtractor + MediaCodec ONCE at [startSeconds],
         * completes [headReady] as soon as [readyDurationSec] is available in [pagesL]/[pagesR],
         * and keeps streaming through EOF without closing/reopening HTTP ranges.
         */
        fun startContinuousDecode(
            scope: CoroutineScope,
            startSeconds: Double,
            readyDurationSec: Double,
        ): Pair<Job, CompletableDeferred<Boolean>> {
            val headReady = CompletableDeferred<Boolean>()
            val readySamples = kotlin.math.round((startSeconds + readyDurationSec) * MdxSeparator.RATE).toLong()
            val decodeJob = scope.launch {
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                var ok = false
                try {
                    ok = decodeRange(
                        startSeconds = startSeconds,
                        endSeconds = Double.POSITIVE_INFINITY,
                        readyTargetSample = readySamples,
                        headSignal = headReady,
                    )
                } finally {
                    if (!headReady.isCompleted) {
                        headReady.complete(ok || pagesL.isNotEmpty())
                    }
                }
            }
            return decodeJob to headReady
        }

        /** Synchronous bounded initial decode (e.g. seek fallback) before returning. */
        fun decodeInitialWindow(startSeconds: Double, durationSeconds: Double): Boolean =
            decodeRange(startSeconds = startSeconds, endSeconds = startSeconds + durationSeconds)

        fun decodeRange(
            startSeconds: Double,
            endSeconds: Double,
            readyTargetSample: Long = Long.MAX_VALUE,
            headSignal: CompletableDeferred<Boolean>? = null,
        ): Boolean {
            synchronized(decodeLock) {
                val src = openSource() ?: run {
                    headSignal?.complete(false)
                    return false
                }
                return src.use { dataSource ->
                    decodeIntoPages(dataSource, startSeconds, endSeconds, readyTargetSample, headSignal)
                }
            }
        }

        private fun decodeIntoPages(
            source: MediaDataSource,
            startSeconds: Double,
            endSeconds: Double,
            readyTargetSample: Long = Long.MAX_VALUE,
            headSignal: CompletableDeferred<Boolean>? = null,
        ): Boolean {
            var accL = ShortArray(pageSamples * 2)
            var accR = ShortArray(pageSamples * 2)
            var accLen = 0
            var absSampleCursor = -1L
            var gotSamples = false

            val meta = AudioDecoder.streamStereo(
                source = source,
                startSeconds = startSeconds.coerceAtLeast(0.0),
                endSeconds = endSeconds,
                abort = { !isActiveCheck() },
            ) { chunkL, chunkR, atSeconds, rate ->
                if (rate <= 0 || chunkL.isEmpty()) return@streamStereo
                if (absSampleCursor < 0L) {
                    if (startSeconds <= 0.01 && baseStartSeconds == 0.0) {
                        baseStartSeconds = atSeconds
                    }
                    absSampleCursor = kotlin.math.round(
                        (atSeconds - baseStartSeconds).coerceAtLeast(0.0) * MdxSeparator.RATE,
                    ).toLong().coerceAtLeast(0L)
                }
                val rL = MelSpectrogram.resample(chunkL, rate.toDouble(), MdxSeparator.RATE) ?: return@streamStereo
                val rR = MelSpectrogram.resample(chunkR, rate.toDouble(), MdxSeparator.RATE) ?: return@streamStereo
                val n = minOf(rL.size, rR.size)
                if (n <= 0) return@streamStereo
                gotSamples = true

                if (accLen + n > accL.size) {
                    val newCap = maxOf(accLen + n, accL.size * 2)
                    accL = accL.copyOf(newCap)
                    accR = accR.copyOf(newCap)
                }
                for (i in 0 until n) {
                    accL[accLen + i] = (rL[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    accR[accLen + i] = (rR[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                }
                accLen += n

                // Flush completed pages immediately as decode streams.
                var consumed = 0
                while (accLen - consumed >= pageSamples - (absSampleCursor % pageSamples).toInt()) {
                    val pageIdx = (absSampleCursor / pageSamples).toInt()
                    val pageOff = (absSampleCursor % pageSamples).toInt()
                    val take = pageSamples - pageOff
                    val pL = pagesL.getOrPut(pageIdx) { ShortArray(pageSamples) }
                    val pR = pagesR.getOrPut(pageIdx) { ShortArray(pageSamples) }
                    System.arraycopy(accL, consumed, pL, pageOff, take)
                    System.arraycopy(accR, consumed, pR, pageOff, take)
                    absSampleCursor += take
                    consumed += take
                }
                if (headSignal != null && !headSignal.isCompleted && absSampleCursor >= readyTargetSample) {
                    headSignal.complete(true)
                }
                if (consumed > 0) {
                    val rem = accLen - consumed
                    if (rem > 0) {
                        System.arraycopy(accL, consumed, accL, 0, rem)
                        System.arraycopy(accR, consumed, accR, 0, rem)
                    }
                    accLen = rem
                }
            }

            if (meta == null && !gotSamples) {
                if (startSeconds <= 0.01) failed = true
                return false
            }

            // Flush any trailing partial page at end of window/stream.
            var consumed = 0
            while (consumed < accLen) {
                val pageIdx = (absSampleCursor / pageSamples).toInt()
                val pageOff = (absSampleCursor % pageSamples).toInt()
                val take = minOf(accLen - consumed, pageSamples - pageOff)
                val pL = pagesL.getOrPut(pageIdx) { ShortArray(pageSamples) }
                val pR = pagesR.getOrPut(pageIdx) { ShortArray(pageSamples) }
                System.arraycopy(accL, consumed, pL, pageOff, take)
                System.arraycopy(accR, consumed, pR, pageOff, take)
                absSampleCursor += take
                consumed += take
            }
            if (absSampleCursor > totalSamples) totalSamples = absSampleCursor
            if (!endSeconds.isFinite() && gotSamples) {
                reachedEof = true
            }
            if (headSignal != null && !headSignal.isCompleted) {
                headSignal.complete(gotSamples)
            }
            return gotSamples
        }

        fun readWindow(
            startSample: Long,
            maxLength: Int,
            outL: FloatArray,
            outR: FloatArray,
        ): Int {
            val endLimit = if (reachedEof && totalSamples > 0L) minOf(startSample + maxLength, totalSamples) else startSample + maxLength
            if (endLimit <= startSample) return 0

            val neededLen = (endLimit - startSample).toInt()
            var copied = 0
            while (copied < neededLen) {
                val pos = startSample + copied
                val pageIdx = (pos / pageSamples).toInt()
                val pageOff = (pos % pageSamples).toInt()
                val pL = pagesL[pageIdx]
                val pR = pagesR[pageIdx]
                if (pL == null || pR == null) break
                val take = minOf(neededLen - copied, pageSamples - pageOff)
                for (i in 0 until take) {
                    outL[copied + i] = pL[pageOff + i] / 32768f
                    outR[copied + i] = pR[pageOff + i] / 32768f
                }
                copied += take
            }
            return copied
        }

        fun hasPagesFor(startSample: Long, minRequiredSamples: Int): Boolean {
            if (minRequiredSamples <= 0) return false
            val endSample = startSample + minRequiredSamples - 1
            val firstPage = (startSample / pageSamples).toInt()
            val lastPage = (endSample / pageSamples).toInt()
            return (firstPage..lastPage).all { pagesL.containsKey(it) }
        }
    }

    private fun openStreamSource(uri: Uri): MediaDataSource? {
        if (LocalAudioSource.isLocal(uri)) return LocalAudioSource.open(resolver, uri)
        return AudioCache.karaokeStreamingDataSource(uri)
    }

    private suspend fun runInstantEntry(entry: TrackEntry): Boolean {
        val item = entry.item
        val stems = entry.instantStems ?: return true
        if (stems.isFullyResolved) return true

        if (runCatching { AutomixModels.path(AutomixModels.INSTANT_KARAOKE) }.isFailure) {
            awaitingModel = true
            AutomixModels.downloadKaraoke(studio = false)
            return false
        }
        awaitingModel = false

        val pcmStore = StreamingPcmStore(
            item = item,
            pageSamples = InstantTrackStems.PAGE_SAMPLES,
            openSource = { openStreamSource(item.uri) },
            isActiveCheck = { isEntryActive(item.id, studioMode = false) },
        )

        val anchorSec = currentPlayheadSec.coerceAtLeast(0.0)
        val anchorChunkInitial = floor(maxOf(0.0, anchorSec - SEEK_OVERLAP_MARGIN_SEC) / InstantTrackStems.STEP_SECONDS).toInt()
        val initialWinStart = maxOf(0.0, anchorChunkInitial * InstantTrackStems.STEP_SECONDS - 0.35)

        // Phase 1 (<5s budget): warm up ORT session in parallel with opening continuous PCM stream!
        val startupBeginMs = System.currentTimeMillis()
        val warmTask = scope.async { mdxSeparator.warmUp() }
        if (!stems.isChunkCompleted(anchorChunkInitial)) {
            decodeJob?.cancel()
            val (contJob, headReady) = pcmStore.startContinuousDecode(
                scope = decodeScope,
                startSeconds = initialWinStart,
                readyDurationSec = INSTANT_HEAD_READY_SEC,
            )
            decodeJob = contJob
            if (!headReady.await()) {
                warmTask.cancel()
                if (!isEntryActive(item.id, false)) return true
                return false
            }
            stems.startOffsetSeconds = pcmStore.baseStartSeconds
            KaraokeStemCache.saveMetadata(
                item.id,
                INSTANT_TIER_KEY,
                KaraokeStemCache.CachedMetadata(stems.startOffsetSeconds, stems.eofChunkIndex, stems.totalModelSamples),
            )
        } else {
            decodeJob?.cancel()
            decodeJob = pcmStore.startBackgroundDecode(decodeScope, initialWinStart)
        }
        warmTask.await()
        if (initialWinStart > 0.5) {
            decodeScope.launch { pcmStore.decodeRange(0.0, initialWinStart + 0.5) }
        }

        val winL = FloatArray(MdxSeparator.CHUNK_SAMPLES)
        val winR = FloatArray(MdxSeparator.CHUNK_SAMPLES)
        var lastSeenSeekGen = seekGeneration.get()
        var loggedStartup = false

        while (isEntryActive(item.id, false) && !stems.isFullyResolved) {
            val curSeekGen = seekGeneration.get()
            if (curSeekGen != lastSeenSeekGen) {
                lastSeenSeekGen = curSeekGen
                val targetSec = currentPlayheadSec
                val targetChunk = floor(maxOf(0.0, targetSec - SEEK_OVERLAP_MARGIN_SEC) / InstantTrackStems.STEP_SECONDS).toInt()
                if (!stems.isChunkCompleted(targetChunk)) {
                    val seekWinStart = maxOf(0.0, targetChunk * InstantTrackStems.STEP_SECONDS - 0.35)
                    val targetStartSample = targetChunk.toLong() * InstantTrackStems.STEP_SAMPLES
                    if (!pcmStore.hasPagesFor(targetStartSample, minOf(MdxSeparator.CHUNK_SAMPLES, InstantTrackStems.STEP_SAMPLES))) {
                        decodeJob?.cancel()
                        pcmStore.decodeInitialWindow(seekWinStart, INITIAL_DECODE_WINDOW_SEC)
                        decodeJob = pcmStore.startBackgroundDecode(decodeScope, seekWinStart + INITIAL_DECODE_WINDOW_SEC)
                    }
                }
            }

            val playSec = currentPlayheadSec
            val nextChunk = selectNextChunkIndex(playSec, stems, pcmStore)
            if (nextChunk == null) {
                if (pcmStore.reachedEof && pcmStore.totalSamples > 0L) {
                    val lastChunk = floor((pcmStore.totalSamples - 1).toDouble() / InstantTrackStems.STEP_SAMPLES).toInt().coerceAtLeast(0)
                    stems.markEof(lastChunk, pcmStore.totalSamples)
                    KaraokeStemCache.saveMetadata(
                        item.id,
                        INSTANT_TIER_KEY,
                        KaraokeStemCache.CachedMetadata(stems.startOffsetSeconds, lastChunk, pcmStore.totalSamples),
                    )
                    if (stems.isFullyResolved) break
                }
                delay(40L)
                continue
            }

            val startSample = nextChunk.toLong() * InstantTrackStems.STEP_SAMPLES
            val minNeeded = if (pcmStore.reachedEof && pcmStore.totalSamples > startSample) {
                minOf(MdxSeparator.CHUNK_SAMPLES.toLong(), pcmStore.totalSamples - startSample).toInt()
            } else {
                InstantTrackStems.STEP_SAMPLES + InstantTrackStems.PAGE_SAMPLES / 2
            }

            if (!pcmStore.hasPagesFor(startSample, minOf(minNeeded, MdxSeparator.CHUNK_SAMPLES)) && !pcmStore.reachedEof) {
                if (nextChunk == floor(playSec / InstantTrackStems.STEP_SECONDS).toInt()) {
                    pcmStore.decodeInitialWindow(maxOf(0.0, startSample / MdxSeparator.RATE - 0.3), INITIAL_DECODE_WINDOW_SEC)
                } else {
                    delay(40L)
                    continue
                }
            }

            val validLen = pcmStore.readWindow(startSample, MdxSeparator.CHUNK_SAMPLES, winL, winR)
            if (validLen <= 0) {
                if (pcmStore.reachedEof && startSample >= pcmStore.totalSamples) {
                    stems.markEof((nextChunk - 1).coerceAtLeast(0), pcmStore.totalSamples)
                } else {
                    delay(40L)
                }
                continue
            }

            // If user seeked mid-loop to an uncached position, skip distant lookahead chunk & pivot now.
            if (seekGeneration.get() != lastSeenSeekGen) continue

            val result = mdxSeparator.separate(winL, winR, validLen)
            if (result == null) {
                if (!isEntryActive(item.id, false)) return true
                stems.markFailed()
                return true
            }

            val audioSec = validLen / MdxSeparator.RATE
            val computeSec = result.millis.coerceAtLeast(1L) / 1000.0
            val rtf = audioSec / computeSec
            Log.i(
                TAG,
                "tier=instant chunk=$nextChunk audio=${"%.2f".format(audioSec)}s " +
                    "compute=${result.millis}ms rtf=${"%.2f".format(rtf)}x xnnpack=${mdxSeparator.usingXnnpack}",
            )
            if (!loggedStartup) {
                loggedStartup = true
                Log.i(TAG, "karaoke_unlock_ms=${System.currentTimeMillis() - startupBeginMs} chunk=$nextChunk")
            }

            val isLast = pcmStore.reachedEof && startSample + validLen >= pcmStore.totalSamples
            val savedPages = stems.putChunk(
                chunkIndex = nextChunk,
                vocL = result.vocalsL,
                vocR = result.vocalsR,
                instL = result.instL,
                instR = result.instR,
                sampleCount = result.sampleCount,
                isLastChunk = isLast,
            )
            for ((pIdx, page) in savedPages) {
                KaraokeStemCache.savePage(item.id, INSTANT_TIER_KEY, pIdx, page)
            }
            if (isLast) {
                stems.markEof(nextChunk, startSample + validLen)
                KaraokeStemCache.saveMetadata(
                    item.id,
                    INSTANT_TIER_KEY,
                    KaraokeStemCache.CachedMetadata(stems.startOffsetSeconds, nextChunk, startSample + validLen),
                )
            }
        }
        return true
    }

    private fun selectNextChunkIndex(
        playSec: Double,
        stems: InstantTrackStems,
        pcmStore: StreamingPcmStore,
    ): Int? {
        val currentIdx = floor(maxOf(0.0, playSec - 0.5) / InstantTrackStems.STEP_SECONDS).toInt()
        val lookaheadIdx = ceil((playSec + LOOKAHEAD_SECONDS) / InstantTrackStems.STEP_SECONDS).toInt()
        val maxKnown = if (pcmStore.reachedEof && pcmStore.totalSamples > 0L) {
            floor((pcmStore.totalSamples - 1).toDouble() / InstantTrackStems.STEP_SAMPLES).toInt()
        } else if (stems.trackDurationSeconds > 0.0) {
            ceil(stems.trackDurationSeconds / InstantTrackStems.STEP_SECONDS).toInt()
        } else {
            lookaheadIdx + 4
        }

        // Priority 1: [currentIdx .. lookaheadIdx] within 15s ahead of playhead
        for (idx in currentIdx..minOf(lookaheadIdx, maxKnown)) {
            if (!stems.isChunkCompleted(idx)) return idx
        }
        // Priority 2: once 15s lookahead is safe and playing, backfill remaining chunks sequentially
        if (!playbackActive) return null
        for (idx in 0..maxKnown) {
            if (!stems.isChunkCompleted(idx)) return idx
        }
        return null
    }

    /**
     * Studio Quality (4-stem SCNet) streaming path. Also starts after chunk 0 instead of blocking
     * 4-5 minutes, and falls back to Instant Karaoke if warmup benchmark measures < 1.3x real-time.
     */
    private suspend fun runStudioEntry(entry: TrackEntry): Boolean {
        val item = entry.item
        val track = entry.masks ?: return true
        if (track.ready && track.ended) return true

        if (runCatching { AutomixModels.path(AutomixModels.STEMS) }.isFailure) {
            awaitingModel = true
            AutomixModels.downloadKaraoke(studio = true)
            return false
        }
        awaitingModel = false

        val pcmStore = StreamingPcmStore(
            item = item,
            pageSamples = InstantTrackStems.PAGE_SAMPLES,
            openSource = { openStreamSource(item.uri) },
            isActiveCheck = { isEntryActive(item.id, studioMode = true) },
        )

        val anchorSec = currentPlayheadSec.coerceAtLeast(0.0)
        val stepSamples = kotlin.math.round(TrackMasks.STEP_SECONDS * TrackMasks.MODEL_RATE).toInt().coerceAtLeast(1)
        val anchorIdx = floor(anchorSec / TrackMasks.STEP_SECONDS).toInt()
        val initialWinStart = maxOf(0.0, anchorIdx * TrackMasks.STEP_SECONDS - 0.35)

        val warmTask = scope.async { stemSeparator.warmUp() }
        decodeJob?.cancel()
        val (contJob, headReady) = pcmStore.startContinuousDecode(
            scope = decodeScope,
            startSeconds = initialWinStart,
            readyDurationSec = STUDIO_HEAD_READY_SEC,
        )
        decodeJob = contJob
        if (!headReady.await()) {
            warmTask.cancel()
            return !isEntryActive(item.id, true)
        }
        warmTask.await()
        if (initialWinStart > 0.5) {
            decodeScope.launch { pcmStore.decodeRange(0.0, initialWinStart + 0.5) }
        }

        val winL = FloatArray(StemSeparator.SEGMENT_SAMPLES)
        val winR = FloatArray(StemSeparator.SEGMENT_SAMPLES)
        var completedChunks = 0
        var lastSeenSeekGen = seekGeneration.get()
        var idx = floor(currentPlayheadSec / TrackMasks.STEP_SECONDS).toInt().coerceAtLeast(anchorIdx)
        while (isEntryActive(item.id, true)) {
            val curSeekGen = seekGeneration.get()
            if (curSeekGen != lastSeenSeekGen) {
                lastSeenSeekGen = curSeekGen
                val targetSec = currentPlayheadSec
                val targetIdx = floor(maxOf(0.0, targetSec - 0.5) / TrackMasks.STEP_SECONDS).toInt()
                val seekStartSample = targetIdx.toLong() * stepSamples
                if (!pcmStore.hasPagesFor(seekStartSample, minOf(stepSamples, StemSeparator.SEGMENT_SAMPLES)) && !pcmStore.reachedEof) {
                    decodeJob?.cancel()
                    val seekWinStart = maxOf(0.0, targetIdx * TrackMasks.STEP_SECONDS - 0.35)
                    val (sJob, sHead) = pcmStore.startContinuousDecode(decodeScope, seekWinStart, STUDIO_HEAD_READY_SEC)
                    decodeJob = sJob
                    sHead.await()
                }
                idx = targetIdx
            }
            val playIdx = floor(currentPlayheadSec / TrackMasks.STEP_SECONDS).toInt()
            if (idx < playIdx || idx > playIdx + 2) {
                idx = playIdx
            }
            val startSample = idx.toLong() * stepSamples
            if (!pcmStore.hasPagesFor(startSample, minOf(stepSamples, StemSeparator.SEGMENT_SAMPLES)) && !pcmStore.reachedEof) {
                delay(45L)
                continue
            }
            val validLen = pcmStore.readWindow(startSample, StemSeparator.SEGMENT_SAMPLES, winL, winR)
            if (validLen <= 0) {
                if (pcmStore.reachedEof && startSample >= pcmStore.totalSamples) {
                    track.markComplete((idx - 1).coerceAtLeast(0))
                    break
                }
                delay(45L)
                continue
            }

            val sliceL = if (validLen == winL.size) winL else winL.copyOf(validLen)
            val sliceR = if (validLen == winR.size) winR else winR.copyOf(validLen)
            val result = stemSeparator.separate(sliceL, sliceR)
            if (result == null) {
                if (!isEntryActive(item.id, true)) return true
                track.markFailed()
                return true
            }

            val audioSec = validLen / StemSeparator.RATE
            val computeSec = result.millis.coerceAtLeast(1L) / 1000.0
            val rtf = audioSec / computeSec
            Log.i(
                TAG,
                "tier=studio chunk=$idx audio=${"%.2f".format(audioSec)}s " +
                    "compute=${result.millis}ms rtf=${"%.2f".format(rtf)}x xnnpack=${stemSeparator.usingXnnpack}",
            )
            // Benchmark starting on chunk 1+ so cold ORT XNNPACK warmup on chunk 0 doesn't reject 4-stem SCNet.
            if (completedChunks == 1 && validLen >= StemSeparator.SEGMENT_SAMPLES * 0.9) {
                if (!KaraokeDevice.recordStudioBenchmark(TrackMasks.STEP_SECONDS, result.millis)) {
                    Log.w(TAG, "Studio 4-stem SCNet below 0.90x real-time — switching to Instant Karaoke")
                    return false
                }
            }
            completedChunks++

            val winStart = pcmStore.baseStartSeconds + startSample.toDouble() / TrackMasks.MODEL_RATE
            track.putWindow(idx, TrackMasks.Window(winStart, result.stems))
            idx++
            if (pcmStore.reachedEof && startSample + validLen >= pcmStore.totalSamples) {
                track.markComplete(idx - 1)
                break
            }
            // Wait calmly when 2 windows ahead (~15s lookahead), waking immediately if user seeks.
            while (idx > floor(currentPlayheadSec / TrackMasks.STEP_SECONDS).toInt() + 2 &&
                seekGeneration.get() == lastSeenSeekGen &&
                isEntryActive(item.id, true)
            ) {
                delay(65L)
            }
        }
        return true
    }

    companion object {
        private const val TAG = "VetroKaraoke"
        private const val INSTANT_TIER_KEY = "instant_kim2_fp16_v1"
        private const val IDLE_MS = 200L
        private const val INSTANT_HEAD_READY_SEC = 6.5
        private const val STUDIO_HEAD_READY_SEC = 8.0
        private const val INITIAL_DECODE_WINDOW_SEC = 10.0
        private const val LOOKAHEAD_SECONDS = 18.0
        private const val SEEK_OVERLAP_MARGIN_SEC = 1.5
        private const val SEEK_JUMP_THRESHOLD_SEC = 2.5
    }
}
