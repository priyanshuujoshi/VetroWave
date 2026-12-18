package com.music.bitchord.playback.karaoke

import com.music.bitchord.playback.KaraokeMaskSource
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * One track's stems, worked out a model segment at a time just ahead of where the sink is
 * asking, and let go of once it has passed them.
 *
 * Window `k` covers [STEP_SECONDS]` * k` for ~7.8 s (the model's fixed segment), so each
 * overlaps the next by ~0.5 s. The edges of a segment are the least trustworthy part of its
 * stems, so a frame reads the earlier window until [EDGE_SECONDS] into the overlap and the
 * later one after.
 *
 * A phone that falls behind (one heating up, or a seek) doesn't chase the playhead through
 * the window it is already in: it starts from the window the playhead will be in by the
 * time one is done, so the cut is back after one gap instead of trailing from then on.
 *
 * [step] does one unit of work (or none) and is driven by [KaraokeMasks] on its single
 * inference thread; [sharesAt] is called from the audio thread.
 */
class TrackMasks(
    initialDurationSeconds: Double = 0.0,
    private val precomputeAll: Boolean = false,
    private val compute: (index: Int) -> Result,
) : KaraokeMaskSource {

    class Window(val startSeconds: Double, val stems: StemSeparator.Stems) {
        val endSeconds: Double get() = startSeconds + stems.frames / MODEL_FPS
    }

    sealed interface Result {
        class Ready(val window: Window) : Result
        /** The audio for it isn't on disk yet. */
        data object NotYet : Result
        data object PastEnd : Result
        data object Failed : Result
    }

    private val windows = ConcurrentHashMap<Int, Window>()
    @Volatile private var wantedSeconds = 0.0
    @Volatile private var lastIndex = Int.MAX_VALUE
    @Volatile private var pastEndSeen = false
    @Volatile private var knownTotalWindows = 0
    @Volatile private var prephaseProgress = 0f
    @Volatile private var trackDurationSeconds = initialDurationSeconds
    /** How long the last window took to work out, decode included. */
    @Volatile private var computeSeconds = 0.0

    @Volatile var failed = false
        private set

    fun updateDuration(seconds: Double) {
        if (seconds > 0.0) trackDurationSeconds = seconds
    }

    /** Records the exact decoded window count ahead of inference so progress never plateaus early. */
    fun setTotalWindows(count: Int) {
        if (count > 0) knownTotalWindows = count
    }

    /** Reports bounded 0..0.12 preparation progress while buffering/decoding audio before window 0. */
    fun updatePreparationProgress(fraction: Float) {
        prephaseProgress = fraction.coerceIn(0f, 0.12f)
    }

    fun putWindow(index: Int, window: Window) {
        windows[index] = window
    }

    fun markComplete(lastValidIndex: Int) {
        lastIndex = lastValidIndex
        pastEndSeen = true
    }

    fun markFailed() {
        failed = true
    }

    /** Normalized 0..1 completion of full-song conversion (or 1f once [ready]). */
    val progress: Float
        get() {
            if (ready) return 1f
            if (windows.isEmpty()) return prephaseProgress
            val total = when {
                pastEndSeen -> (lastIndex + 1).coerceAtLeast(1)
                knownTotalWindows > 0 -> knownTotalWindows
                trackDurationSeconds > 0.0 -> kotlin.math.ceil(trackDurationSeconds / STEP_SECONDS).toInt().coerceAtLeast(1)
                else -> 1
            }
            val doneFraction = windows.size.toFloat() / total.coerceAtLeast(1)
            return (0.12f + 0.87f * doneFraction).coerceIn(0.12f, 0.99f)
        }

    /** Nothing more to compute: every window to the end of the track is done. */
    val ended: Boolean get() = neededIndices().none { it <= lastIndex && !windows.containsKey(it) }

    /** Where the player is, from the service, so windows are worked out ahead of it before the sink asks. */
    fun playheadAt(seconds: Double) {
        wantedSeconds = seconds
    }

    /**
     * In streaming mode, true once the playhead window is ready.
     * In [precomputeAll] mode, true only once every window across the entire song is ready.
     */
    val ready: Boolean
        get() = if (precomputeAll) {
            pastEndSeen && (lastIndex < 0 || (0..lastIndex).all { windows.containsKey(it) })
        } else {
            windowFor(wantedSeconds) != null
        }

    /** One window computed, or false when there was nothing to do (or nothing yet possible). */
    fun step(): Boolean {
        if (failed) return false
        if (!precomputeAll) {
            val playing = indexAt(wantedSeconds)
            windows.keys.filter { it < playing }.forEach(windows::remove)
        }
        val index = neededIndices().firstOrNull { it <= lastIndex && !windows.containsKey(it) } ?: return false
        val began = System.nanoTime()
        return when (val result = compute(index)) {
            is Result.Ready -> {
                windows[index] = result.window
                computeSeconds = (System.nanoTime() - began) / 1e9
                true
            }
            Result.NotYet -> false
            Result.PastEnd -> {
                lastIndex = index - 1
                pastEndSeen = true
                true
            }
            Result.Failed -> { failed = true; false }
        }
    }

    override fun sharesAt(trackSample: Long, sampleRate: Int, channel: Int, into: FloatArray): Boolean {
        val seconds = trackSample.toDouble() / sampleRate
        wantedSeconds = seconds
        val window = windowFor(seconds) ?: return false
        val stems = window.stems
        val frame = ((seconds - window.startSeconds) * MODEL_FPS).roundToInt()
        if (frame !in 0 until stems.frames) return false
        // The cut's bins are at the stream's rate, the model's at 44.1 kHz: each takes the
        // model bin nearest its frequency.
        val scale = sampleRate / MODEL_RATE
        val bins = StemSeparator.BINS
        for (bin in 0 until bins) {
            val source = (bin * scale + 0.5).toInt().coerceAtMost(bins - 1)
            for (stem in 0 until StemSeparator.STEMS) {
                into[stem * bins + bin] = stems.share(stem, channel, source, frame) / 255f
            }
        }
        return true
    }

    /**
     * The window under the sink and the two after it, ~15 s of song in hand; or, with the
     * sink already past what is done, the three from where it will be once one more is.
     */
    private fun neededIndices(): IntRange {
        if (precomputeAll) {
            val end = if (pastEndSeen) lastIndex else Int.MAX_VALUE
            return 0..end
        }
        val ahead = if (windowFor(wantedSeconds) != null) 0.0 else computeSeconds
        val first = indexAt(wantedSeconds + ahead)
        return first..first + 2
    }

    /** The window a frame at [seconds] reads, by index. */
    private fun indexAt(seconds: Double): Int = floor(seconds / STEP_SECONDS).toInt().let { k ->
        if (k > 0 && seconds - k * STEP_SECONDS < EDGE_SECONDS) k - 1 else k
    }

    private fun windowFor(seconds: Double): Window? {
        val k = floor(seconds / STEP_SECONDS).toInt()
        val own = windows[k]?.takeIf { seconds >= it.startSeconds && seconds < it.endSeconds }
        val earlier = windows[k - 1]?.takeIf { seconds >= it.startSeconds && seconds < it.endSeconds - EDGE_SECONDS }
        return if (own != null && (seconds - own.startSeconds >= EDGE_SECONDS || earlier == null)) own else earlier ?: own
    }

    companion object {
        const val STEP_SECONDS = 7.3
        const val EDGE_SECONDS = 0.25
        const val MODEL_RATE = StemSeparator.RATE
        const val MODEL_FPS = MODEL_RATE / StemSeparator.HOP
    }
}
